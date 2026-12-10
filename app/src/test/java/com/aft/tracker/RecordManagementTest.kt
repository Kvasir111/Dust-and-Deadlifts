package com.aft.tracker

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import java.io.File

class RecordManagementTest {
    private val table = ScoreTable(File("src/main/assets/aft_scores.csv").reader())
    private val practice = EventPractice(id = "practice", date = "2025-06-01", age = 25, standard = Standard.GENERAL_MALE, event = Event.HRP, result = 30, notes = "Practice only")
    private val fitness = FitnessRecord(id = "aft", date = "2025-06-01", age = 25, standard = Standard.COMBAT, results = listOf(340,58,89,220,802))
    private val body = BodyRecord(id = "body", date = "2025-06-01", heightInches = 70.0, waistInches = 35.0)
    private val workout = RuckRecord(RuckSession(plan = RuckPlan(), id = "ruck", startedAt = 1_700_000_000_000, distanceMeters = 1000.0, elapsedMillis = 900000), 1_700_000_900_000)

    @Test fun `practice round trips and version 5 backups default to empty practice`() {
        val data = AppData(eventPractice = listOf(practice))
        assertEquals(data, DataCodec.decode(DataCodec.encode(data)))
        val old = JSONObject(DataCodec.encode(AppData())).put("schemaVersion", 5).apply { remove("eventPractice") }
        assertTrue(DataCodec.decode(old.toString()).eventPractice.isEmpty())
        val incomplete = JSONObject(DataCodec.encode(data)).apply { remove("eventPractice") }
        assertTrue(runCatching { DataCodec.decode(incomplete.toString()) }.isFailure)
    }
    @Test fun `invalid practice cannot be imported or persisted`() {
        listOf(practice.copy(result = -1), practice.copy(result = 1001), practice.copy(event = Event.RUN, result = 0), practice.copy(event = Event.PLK, result = 6000), practice.copy(age = 16), practice.copy(date = "2999-01-01"), practice.copy(tableVersion = "unknown")).forEach {
            assertTrue(runCatching { DataCodec.decode(DataCodec.encode(AppData(eventPractice = listOf(it)))) }.isFailure)
        }
        assertTrue(runCatching { DataCodec.decode(DataCodec.encode(AppData(fitness = listOf(fitness), eventPractice = listOf(practice.copy(id = fitness.id))))) }.isFailure)
    }
    @Test fun `practice charts and CSV use saved scoring context without creating full tests`() {
        val data = AppData(eventPractice = listOf(practice, practice.copy(id = "run", event = Event.RUN, result = 900)))
        assertTrue(trendPoints(data, table, TrendCategory.AFT, "total").isEmpty())
        assertTrue(trendPoints(data, table, TrendCategory.PRACTICE, "raw.HRP", EventType.RECORD).isEmpty())
        val points = trendPoints(data, table, TrendCategory.PRACTICE, "points.HRP").single()
        assertEquals(table.points(Event.HRP, 30, 25, Standard.GENERAL_MALE).toDouble(), points.value, 0.0)
        assertEquals(900.0, trendPoints(data, table, TrendCategory.PRACTICE, "raw.RUN").single().value, 0.0)
        assertTrue(readiness(data, table, java.time.LocalDate.of(2025,6,1)).all { it.status == ReadinessStatus.MISSING })
        assertTrue(CsvExport.encode(data, table).contains("AFT practice"))
    }
    @Test fun `merge is idempotent and preserves distinct entries with identical values`() {
        val current = AppData(fitness = listOf(fitness), body = listOf(body))
        val backup = AppData(fitness = listOf(fitness.copy(id = "another-id")), eventPractice = listOf(practice), rucks = listOf(workout))
        val first = mergeRecords(current, backup)
        assertEquals(3, first.added); assertEquals(0, first.duplicates); assertEquals(0, first.conflicts)
        val second = mergeRecords(first.data, backup)
        assertEquals(first.data, second.data); assertEquals(0, second.added); assertEquals(3, second.duplicates)
        assertEquals(first.data, DataCodec.decode(DataCodec.encode(first.data)))
    }
    @Test fun `same ID edits and cross-category collisions keep existing records`() {
        val current = AppData(fitness = listOf(fitness))
        val backup = AppData(fitness = listOf(fitness.copy(notes = "Changed elsewhere")), body = listOf(body.copy(id = "aft")))
        val result = mergeRecords(current, backup)
        assertEquals(2, result.conflicts); assertEquals(current, result.data)
    }
    @Test fun `merge preserves local preferences and never imports an active workout`() {
        val local = AppData(profile = Profile(age = 32), training = TrainingPreferences(readinessDays = 30))
        val incoming = AppData(profile = Profile(age = 45), activeRuck = workout.session.copy(id = "active", running = true), eventPractice = listOf(practice))
        val result = mergeRecords(local, incoming).data
        assertEquals(local.profile, result.profile); assertEquals(local.training, result.training); assertNull(result.activeRuck)
        val active = local.copy(activeRuck = workout.session.copy(id = "practice"))
        assertEquals(1, mergeRecords(active, incoming).conflicts)
    }
    @Test fun `undo restores all record types without discarding later changes`() {
        val before = AppData(fitness = listOf(fitness), body = listOf(body), rucks = listOf(workout), eventPractice = listOf(practice))
        val removed = removedRecords(before, AppData())
        val later = AppData(profile = Profile(age = 40), fitness = listOf(fitness.copy(id = "new")), activeRuck = workout.session.copy(id = "active"))
        val restored = restoreDeleted(later, removed)
        assertEquals(2, restored.fitness.size); assertEquals(listOf(body), restored.body); assertEquals(listOf(workout), restored.rucks); assertEquals(listOf(practice), restored.eventPractice)
        assertEquals(later.profile, restored.profile); assertEquals(later.activeRuck, restored.activeRuck)
        assertEquals(restored, restoreDeleted(restored, removed))
    }
    @Test fun `undo preserves same-day ordering and does not replace the latest readiness evidence`() {
        val old = fitness.copy(eventType = EventType.RECORD)
        val newer = old.copy(id = "newer", results = listOf(0,58,89,220,802))
        val before = AppData(fitness = listOf(old, newer))
        val after = before.copy(fitness = listOf(newer))
        val restored = restoreDeleted(after, removedRecords(before, after))
        assertEquals(before.fitness, restored.fitness)
        assertEquals(ReadinessStatus.BELOW, readiness(restored, table, java.time.LocalDate.of(2025,6,1)).first().status)
        val later = newer.copy(id = "later")
        assertEquals(listOf(old, newer, later), restoreDeleted(after.copy(fitness = listOf(newer, later)), removedRecords(before, after)).fitness)
        assertEquals(listOf(old, newer, later), restoreDeleted(AppData(fitness = listOf(later)), removedRecords(before, AppData())).fitness)
    }
    @Test fun `undo never overwrites a record with a reused ID`() {
        val edited = fitness.copy(notes = "New current record")
        assertEquals(listOf(edited), restoreDeleted(AppData(fitness = listOf(edited)), RecordBatch(fitness = listOf(fitness))).fitness)
    }
}
