package com.aft.tracker

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TrainingTest {
    private val course = CourseRequirements()
    private fun session(kind: WorkoutKind = WorkoutKind.RUCK) = RuckSession(id = "ruck", startedAt = 1700000000000,
        plan = RuckPlan(distanceGoalMeters = if (kind == WorkoutKind.RUCK) course.ruckMeters else FOUR_MILE_METERS, timeGoalSeconds = 6300),
        kind = kind, eventType = EventType.RECORD, loadPounds = 48.0, distanceMeters = if (kind == WorkoutKind.RUCK) course.ruckMeters else FOUR_MILE_METERS,
        elapsedMillis = 6299000, requirements = course, source = RunSource.MANUAL)

    @Test fun `class defaults use exact distance load and strict ruck deadline`() {
        assertEquals(6.2 * 1609.344, course.ruckMeters, .0000001)
        val ruck = session()
        assertTrue(ruck.meetsCourse(course))
        assertFalse(ruck.copy(elapsedMillis = 6300000).meetsCourse(course))
        assertFalse(ruck.copy(distanceMeters = course.ruckMeters - .01).meetsCourse(course))
        assertTrue(ruck.copy(distanceMeters = Math.nextDown(course.ruckMeters), loadPounds = Math.nextDown(48.0)).meetsCourse(course))
        assertFalse(ruck.copy(loadPounds = 47.99).meetsCourse(course))
        assertFalse(ruck.copy(loadPounds = null).meetsCourse(course))
        assertFalse(ruck.copy(interrupted = true).meetsCourse(course))
        val run = session(WorkoutKind.FOUR_MILE_RUN).copy(elapsedMillis = 2400000)
        assertTrue(run.meetsCourse(course))
        assertFalse(run.copy(elapsedMillis = 2400001).meetsCourse(course))
        assertFalse(ruck.canPause())
        assertTrue(ruck.copy(eventType = EventType.PRACTICE).canPause())
        assertFalse(run.copy(eventType = EventType.PRACTICE).canPause())
        assertFalse(ruck.copy(source = RunSource.GPS, pauseCount = 1).meetsCourse(course))
    }
    @Test fun `split interpolation handles multiple boundaries flat updates and preserves prior splits`() {
        val base = session().copy(distanceMeters = 1500.0, elapsedMillis = 900000, distanceElapsedMillis = 900000, source = RunSource.GPS)
        val splits = appendSplits(base, 3500.0, 2100000)
        assertEquals(2, splits.size)
        assertEquals(965606.0, splits[0].elapsedMillis.toDouble(), 1.0)
        assertEquals(1931212.0, splits[1].elapsedMillis.toDouble(), 1.0)
        val updated = base.copy(distanceMeters = 3500.0, elapsedMillis = 2100000, distanceElapsedMillis = 2100000, splits = splits)
        assertEquals(splits, appendSplits(updated, 3500.0, 2200000))
        assertEquals(splits, appendSplits(updated, 3600.0, 2300000))
        val km = base.copy(distanceMeters = 900.0, distanceElapsedMillis = 600000, plan = RuckPlan(DistanceUnit.KILOMETERS))
        assertEquals(660000, appendSplits(km, 1100.0, 720000).single().elapsedMillis)
    }
    @Test fun `legacy partial split history keeps real mile numbering and validates`() {
        val prior = session().copy(source = RunSource.GPS, distanceMeters = 6300.0, elapsedMillis = 2300000, distanceElapsedMillis = 2300000)
        val splits = appendSplits(prior, 6500.0, 2400000)
        assertEquals(1, splits.size)
        val next = prior.copy(distanceMeters = 6500.0, elapsedMillis = 2400000, splits = splits, distanceElapsedMillis = 2400000)
        assertEquals(next, RuckCodec.decode(RuckCodec.encode(next)))
        val cue = splitCue(next, 0)
        assertTrue(cue.startsWith("Mile 4."))
        assertFalse(cue.contains("Split "))
        assertTrue(cue.contains("Average pace") && cue.contains("target pace"))
    }
    @Test fun `metadata edits keep GPS splits while corrected metrics clear splits and keep same ID`() {
        val gps = session().copy(source = RunSource.GPS, distanceElapsedMillis = 6299000, splits = listOf(WorkoutSplit(1609.344, 900000)))
        val metadata = gps.corrected(gps.startedAt, gps.distanceMeters, gps.elapsedMillis, EventType.PRACTICE, 50.0, " hills ", " practice ", 1700006400000)
        assertEquals(gps.splits, metadata.splits)
        assertEquals(RunSource.GPS, metadata.source)
        assertEquals("hills", metadata.terrain)
        val corrected = metadata.corrected(gps.startedAt, gps.distanceMeters, 6200000, EventType.PRACTICE, 50.0, "hills", "practice", 1700006500000)
        assertTrue(corrected.splits.isEmpty())
        assertEquals(RunSource.EDITED_GPS, corrected.source)
        assertEquals(gps.id, corrected.id)
        val other = RuckRecord(gps.copy(id = "other"), 1700006400000)
        val data = AppData(rucks = listOf(RuckRecord(gps, 1700006400000), other)).withWorkout(RuckRecord(corrected, 1700006400000))
        assertEquals(2, data.rucks.size)
        assertTrue(data.rucks.contains(other))
        assertTrue(runCatching { data.copy(activeRuck = gps).withWorkout(RuckRecord(corrected, 1700006400000)) }.isFailure)
    }
    @Test fun `schema four preserves labels settings requirements and splits while old backups default to unspecified`() {
        val table = ScoreTable(File("src/main/assets/aft_scores.csv").reader())
        val fitness = FitnessRecord(id = "aft", date = "2025-06-01", age = 25, standard = Standard.COMBAT, results = listOf(340, 58, 89, 220, 802), eventType = EventType.RECORD)
        val s = session().copy(splits = listOf(WorkoutSplit(1609.344, 900000)), distanceElapsedMillis = 6299000, terrain = "Track", notes = "48 lb", audioCues = true)
        val data = AppData(fitness = listOf(fitness), rucks = listOf(RuckRecord(s, 1700006400000)), training = TrainingPreferences(goals = PersonalGoals(2300, 6200, 450), audioCues = true, lastBackupAt = 1700006400000))
        assertEquals(data, DataCodec.decode(DataCodec.encode(data)))
        assertEquals(1, trendPoints(data, table, TrendCategory.AFT, "total", EventType.RECORD).size)
        assertTrue(trendPoints(data, table, TrendCategory.AFT, "total", EventType.PRACTICE).isEmpty())
        val old = JSONObject(DataCodec.encode(data)).apply { put("schemaVersion", 3); remove("training"); getJSONArray("fitness").getJSONObject(0).remove("eventType") }
        assertEquals(EventType.UNSPECIFIED, DataCodec.decode(old.toString()).fitness.single().eventType)
        assertEquals(TrainingPreferences(), DataCodec.decode(old.toString()).training)
        val invalid = JSONObject(DataCodec.encode(data)).apply { getJSONObject("training").getJSONObject("course").put("ruckLoadPounds", -1) }
        assertTrue(runCatching { DataCodec.decode(invalid.toString()) }.isFailure)
        val badSplit = JSONObject(DataCodec.encode(data)).apply { getJSONArray("rucks").getJSONObject(0).getJSONObject("session").getJSONArray("splits").getJSONObject(0).put("elapsedMillis", 999999999) }
        assertTrue(runCatching { DataCodec.decode(badSplit.toString()) }.isFailure)
    }
    @Test fun `weekly reminders only clear with a recent JSON backup and can be disabled`() {
        val now = 1700006400000L
        val data = AppData(rucks = listOf(RuckRecord(session(), now)))
        assertFalse(backupDue(AppData(), now))
        assertTrue(backupDue(data, now))
        assertFalse(backupDue(data.copy(training = data.training.copy(lastBackupAt = now - 1000)), now))
        assertTrue(backupDue(data.copy(training = data.training.copy(lastBackupAt = now - 7 * 86400000L)), now))
        assertFalse(backupDue(data.copy(training = data.training.copy(backupReminders = false)), now))
    }
    @Test fun `CSV quotes commas newlines and formula-like user text without missing histories`() {
        val table = ScoreTable(File("src/main/assets/aft_scores.csv").reader())
        val record = session().copy(notes = "=SUM(1,2)\n\"note\"", terrain = "paved, hills")
        val csv = CsvExport.encode(AppData(rucks = listOf(RuckRecord(record, 1700006400000))), table)
        assertTrue(csv.contains("\"'=SUM(1,2)\n\"\"note\"\"\""))
        assertTrue(csv.contains("\"Ruck\"") && csv.contains("\"Record event\"") && csv.contains("\"load\",\"48.0\",\"lb\""))
        assertTrue(csv.contains("paved, hills"))
    }
}
