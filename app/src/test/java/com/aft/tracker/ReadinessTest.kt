package com.aft.tracker

import java.io.File
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ReadinessTest {
    private val table = ScoreTable(File("src/main/assets/aft_scores.csv").reader())
    private val today = LocalDate.of(2026, 12, 9)
    private val zone = ZoneId.of("America/Chicago")
    private fun aft(day: LocalDate = today, type: EventType = EventType.RECORD) = FitnessRecord(date = day.toString(), age = 20,
        standard = Standard.GENERAL_MALE, results = listOf(340, 58, 89, 220, 802), eventType = type)
    private fun workout(run: Boolean = false, day: LocalDate = today, time: Long = if (run) 2400000 else 6299999): RuckRecord {
        val start = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        return RuckRecord(RuckSession(startedAt = start, plan = RuckPlan(), source = RunSource.MANUAL, eventType = EventType.RECORD,
            kind = if (run) WorkoutKind.FOUR_MILE_RUN else WorkoutKind.RUCK, elapsedMillis = time,
            distanceMeters = if (run) FOUR_MILE_METERS else 6.2 * DistanceUnit.MILES.meters, loadPounds = 48.0), start + time)
    }
    private fun report(data: AppData) = readiness(data, table, today, zone)

    @Test fun `missing and practice results do not imply readiness and filters are explicit`() {
        assertTrue(report(AppData()).all { it.status == ReadinessStatus.MISSING })
        val practice = AppData(fitness = listOf(aft(type = EventType.PRACTICE)))
        assertEquals(ReadinessStatus.MISSING, report(practice)[0].status)
        assertEquals(ReadinessStatus.MET, report(practice.copy(training = practice.training.copy(readinessIncludePractice = true)))[0].status)
        assertEquals(ReadinessStatus.MISSING, report(practice.copy(fitness = listOf(aft(type = EventType.UNSPECIFIED)), training = practice.training.copy(readinessIncludePractice = true)))[0].status)
    }
    @Test fun `recency includes day ninety excludes day ninety one and ignores future events`() {
        assertEquals(ReadinessStatus.MET, report(AppData(fitness = listOf(aft(today.minusDays(90)))))[0].status)
        assertEquals(ReadinessStatus.STALE, report(AppData(fitness = listOf(aft(today.minusDays(91)))))[0].status)
        assertEquals(ReadinessStatus.MISSING, report(AppData(fitness = listOf(aft(today.plusDays(1)))))[0].status)
        val old = AppData(fitness = listOf(aft(today.minusDays(60))), training = TrainingPreferences(readinessDays = 30))
        assertEquals(ReadinessStatus.STALE, report(old)[0].status)
    }
    @Test fun `newest failed AFT replaces older pass and saved scoring age is preserved`() {
        val failed = aft().copy(results = listOf(130, 58, 89, 220, 802))
        val data = AppData(fitness = listOf(aft(today.minusDays(1)), failed), profile = Profile(age = 60))
        assertEquals(ReadinessStatus.BELOW, report(data)[0].status)
        assertTrue(report(data)[0].feedback.any { it.contains("more points needed") })
        assertEquals(ReadinessStatus.MET, report(data.copy(fitness = listOf(aft())))[0].status)
        assertEquals(ReadinessStatus.BELOW, report(data.copy(fitness = listOf(aft(), failed)))[0].status)
    }
    @Test fun `combat requirement needs explicit combat scoring even with a high general score`() {
        val data = AppData(fitness = listOf(aft()), training = TrainingPreferences(course = CourseRequirements(combatAft = true)))
        assertEquals(ReadinessStatus.BELOW, report(data)[0].status)
        assertEquals(ReadinessStatus.MET, report(data.copy(fitness = listOf(aft().copy(standard = Standard.COMBAT))))[0].status)
    }
    @Test fun `run deadline is inclusive ruck deadline is strict and tiny overruns remain failures`() {
        assertEquals(ReadinessStatus.MET, report(AppData(rucks = listOf(workout(run = true))))[1].status)
        val lateRun = report(AppData(rucks = listOf(workout(run = true, time = 2400001))))[1]
        assertEquals(ReadinessStatus.BELOW, lateRun.status)
        assertTrue(lateRun.feedback.any { it.contains("0:01 over") })
        assertEquals(ReadinessStatus.MET, report(AppData(rucks = listOf(workout())))[2].status)
        assertEquals(ReadinessStatus.BELOW, report(AppData(rucks = listOf(workout(time = 6300000))))[2].status)
    }
    @Test fun `new interrupted or paused attempts never fall back to an old passing workout`() {
        for (run in listOf(false, true)) {
            val item = if (run) 1 else 2
            val current = workout(run)
            for (session in listOf(current.session.copy(interrupted = true), current.session.copy(pauseCount = 1), current.session.copy(running = true), current.session.copy(elapsedMillis = 0))) {
                val data = AppData(rucks = listOf(workout(run, today.minusDays(1)), current.copy(session = session)))
                assertEquals(ReadinessStatus.BELOW, report(data)[item].status)
                assertEquals(today, report(data)[item].date)
            }
        }
    }
    @Test fun `ruck checks distance load and current requirements with metric feedback`() {
        val ruck = workout()
        for (session in listOf(ruck.session.copy(loadPounds = null), ruck.session.copy(loadPounds = 47.99), ruck.session.copy(distanceMeters = ruck.session.distanceMeters - 1))) {
            assertEquals(ReadinessStatus.BELOW, report(AppData(rucks = listOf(ruck.copy(session = session))))[2].status)
        }
        val data = AppData(rucks = listOf(ruck.copy(session = ruck.session.copy(requirements = CourseRequirements()))),
            profile = Profile(metric = true), training = TrainingPreferences(course = CourseRequirements(ruckLoadPounds = 60.0)))
        val result = report(data)[2]
        assertEquals(ReadinessStatus.BELOW, result.status)
        assertTrue(result.feedback.any { it.contains("kg below") })
        assertTrue(result.target.contains("km"))
    }
    @Test fun `readiness uses local workout dates and ignores personal goals and body measurements`() {
        val data = AppData(fitness = listOf(aft()), rucks = listOf(workout(true), workout()),
            training = TrainingPreferences(goals = PersonalGoals(runSeconds = 1800, ruckSeconds = 3600, aftPoints = 500)))
        assertTrue(report(data).all { it.status == ReadinessStatus.MET })
        assertEquals(today, report(data)[1].date)
        assertEquals(3, report(data).size)
        val midnightUtc = Instant.parse("2026-12-09T02:00:00Z").toEpochMilli()
        val run = workout(true)
        val local = data.copy(rucks = listOf(run.copy(session = run.session.copy(startedAt = midnightUtc), finishedAt = midnightUtc + run.session.elapsedMillis)))
        assertEquals(today.minusDays(1), report(local)[1].date)
        assertEquals(today, readiness(local, table, today, ZoneId.of("UTC"))[1].date)
    }
    @Test fun `readiness filters survive backups older backups default safely and invalid windows are rejected`() {
        val data = AppData(training = TrainingPreferences(readinessDays = 180, readinessIncludePractice = true))
        assertEquals(data, DataCodec.decode(DataCodec.encode(data)))
        val legacy = JSONObject(DataCodec.encode(data))
        legacy.getJSONObject("training").apply { remove("readinessDays"); remove("readinessIncludePractice") }
        assertEquals(90, DataCodec.decode(legacy.toString()).training.readinessDays)
        assertFalse(DataCodec.decode(legacy.toString()).training.readinessIncludePractice)
        legacy.getJSONObject("training").put("readinessDays", 0)
        assertThrows(IllegalArgumentException::class.java) { DataCodec.decode(legacy.toString()) }
    }
}
