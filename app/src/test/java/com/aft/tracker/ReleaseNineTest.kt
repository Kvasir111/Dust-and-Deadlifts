package com.aft.tracker

import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ReleaseNineTest {
    private val table = ScoreTable(File("src/main/assets/aft_scores.csv").reader())
    private val start = LocalDate.of(2026, 5, 4).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val two = RuckSession(id = "two", startedAt = start, plan = RuckPlan(distanceGoalMeters = TWO_MILE_METERS, timeGoalSeconds = 1200),
        kind = WorkoutKind.TWO_MILE_RUN, eventType = EventType.PRACTICE, distanceMeters = TWO_MILE_METERS + 3, elapsedMillis = 1_000_400, distanceElapsedMillis = 1_000_400)
    private fun record(session: RuckSession) = RuckRecord(session, start + session.elapsedMillis)

    @Test fun `finished two mile run becomes linked event practice and rounds time up`() {
        val data = AppData(profile = Profile(age = 30, standard = Standard.GENERAL_FEMALE)).withWorkout(record(two))
        val practice = data.eventPractice.single()
        assertEquals(1001, practice.result); assertEquals("2026-05-04", practice.date)
        assertEquals(30, practice.age); assertEquals(Standard.GENERAL_FEMALE, practice.standard)
        assertEquals(data, DataCodec.decode(DataCodec.encode(data)))
        assertTrue(AppData().withWorkout(record(two.copy(distanceMeters = 3000.0))).eventPractice.isEmpty())
        assertTrue(AppData().withWorkout(record(two.copy(interrupted = true))).eventPractice.isEmpty())
    }
    @Test fun `editing and deleting a two mile run keep practice in step without recreating it`() {
        val data = AppData().withWorkout(record(two))
        val edited = data.withWorkout(record(two.copy(elapsedMillis = 960_000, distanceElapsedMillis = 960_000)))
        assertEquals(960, edited.eventPractice.single().result)
        val removed = edited.withoutWorkout("two")
        assertTrue(removed.rucks.isEmpty() && removed.eventPractice.isEmpty())
        assertEquals(edited, restoreDeleted(removed, removedRecords(edited, removed)))
        assertTrue(data.copy(eventPractice = emptyList()).withWorkout(record(two)).eventPractice.isEmpty())
    }
    @Test fun `two mile runs never count as four mile runs, course results or readiness`() {
        val data = AppData().withWorkout(record(two))
        assertFalse(two.meetsCourse(CourseRequirements()))
        assertFalse(two.canPause()); assertEquals(TWO_MILE_METERS, two.finishDistance()!!, 0.0)
        val badges = AchievementEngine.evaluate(data, table).associateBy { it.definition.id }
        listOf("first_four", "run_sub40", "first_ruck", "first_aft").forEach { assertFalse(it, badges.getValue(it).earned) }
        assertTrue(trendPoints(data, table, TrendCategory.RUN, "time").isEmpty())
        assertTrue(trendPoints(data, table, TrendCategory.RUCK, "distance").isEmpty())
        assertTrue(readiness(data, table, LocalDate.of(2026, 5, 5)).all { it.status == ReadinessStatus.MISSING })
    }
    @Test fun `checkpoint recovers a workout unless history already has it`() {
        val active = two.copy(running = true, distanceMeters = 100.0)
        assertEquals(active, withCheckpoint(AppData(), active).activeRuck)
        assertNull(withCheckpoint(AppData(rucks = listOf(record(two))), active).activeRuck)
        assertEquals(active, withCheckpoint(AppData(activeRuck = active), null).activeRuck)
        assertEquals(backupFingerprint(AppData()), backupFingerprint(AppData(activeRuck = active)))
    }
    @Test fun `date styles change display only and survive backups`() {
        assertEquals(listOf("2026-02-03", "02/03/2026", "03/02/2026", "02/03/26", "03/02/26", "03 FEB 2026"), DateStyle.entries.map { it.format("2026-02-03") })
        assertEquals("not a date", DateStyle.MDY.format("not a date"))
        val data = AppData(profile = Profile(dateStyle = DateStyle.DMY_SHORT))
        assertEquals(data, DataCodec.decode(DataCodec.encodeCompact(data)))
        val old = JSONObject(DataCodec.encode(data)).put("schemaVersion", 9).apply { getJSONObject("profile").remove("dateStyle") }
        assertEquals(DateStyle.ISO, DataCodec.decode(old.toString()).profile.dateStyle)
        assertEquals(LocalDate.of(2026, 2, 3), pickedDate(LocalDate.of(2026, 2, 3).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()))
    }
    @Test fun `later saved test wins when two share a date`() {
        fun test(id: String, date: String) = FitnessRecord(id, date, 25, Standard.COMBAT, listOf(200, 30, 120, 120, 1000), eventType = EventType.RECORD)
        assertEquals(listOf("c", "b", "a"), listOf(test("a", "2026-01-01"), test("b", "2026-02-01"), test("c", "2026-02-01")).latestFirst().map { it.id })
    }
    @Test fun `event clock banks time and rounds against the athlete`() {
        val stopped = EventClock().start(1000).start(5000).stop(3500)
        assertEquals(EventClock(null, 2500), stopped)
        assertEquals(3500, stopped.start(10_000).elapsed(11_000))
        assertEquals(91, recordedSeconds(Event.SDC, 90_001)); assertEquals(90, recordedSeconds(Event.PLK, 90_999)); assertEquals(90, recordedSeconds(Event.RUN, 90_000))
        assertEquals("1:30.9", stopwatchText(90_999)); assertEquals("2:00", countdownText(119_001)); assertEquals("0:00", countdownText(-5))
    }
    @Test fun `test day keeps results across restarts but drops clocks from before a reboot`() {
        var day = TestDay().edit("250", EventClock()).advance(1000)
        assertEquals(Event.HRP, day.event); assertEquals(301_000L, day.restEndsAt)
        day = day.copy(restEndsAt = null).edit("40", EventClock(startedAt = 9000))
        assertEquals(day, TestDay.fromJson(day.toJson(4), 4))
        val rebooted = TestDay.fromJson(day.toJson(4), 5)
        assertNull(rebooted.clock.startedAt); assertEquals(day.values, rebooted.values)
        repeat(3) { day = day.advance(0) }
        assertEquals(600_000L, day.restEndsAt)
        day = day.advance(0); assertTrue(day.finished); assertNull(day.restEndsAt)
        assertEquals(day, TestDay.fromJson(day.toJson(4), 4))
        assertNull(day.result(Event.RUN)); assertEquals(250, day.result(Event.MDL))
    }
    @Test fun `next gain is the closest result worth more points`() {
        for (event in Event.entries) for (standard in Standard.entries) {
            val pass = table.resultForPoints(event, 60, 25, standard)!!
            val gain = nextGain(event, pass, 25, standard, table)!!
            val oneShort = if (event.lowerIsBetter) gain.to + 1 else gain.to - 1
            assertTrue(gain.points > 0)
            assertEquals(table.points(event, pass, 25, standard), table.points(event, oneShort, 25, standard))
            assertNull(nextGain(event, table.resultForPoints(event, 100, 25, standard)!!, 25, standard, table))
        }
    }
    @Test fun `best returns are positive, sorted and move each event the right way`() {
        val results = Event.entries.associateWith { table.resultForPoints(it, 60, 25, Standard.GENERAL_MALE)!! }
        val gains = bestReturns(results, 25, Standard.GENERAL_MALE, table)
        assertTrue(gains.isNotEmpty())
        assertEquals(gains.map { it.points }.sortedDescending(), gains.map { it.points })
        gains.forEach { assertTrue(it.points > 0 && if (it.event.lowerIsBetter) it.to < it.from else it.to > it.from) }
        gains.find { it.event == Event.MDL }?.let { assertEquals(0, (it.to - it.from) % 10) }
        assertTrue(bestReturns(Event.entries.associateWith { table.resultForPoints(it, 100, 25, Standard.GENERAL_MALE)!! }, 25, Standard.GENERAL_MALE, table).isEmpty())
    }
    @Test fun `folder cleanup only touches old files this app named`() {
        val ours = (1..9).map { autoBackupName(LocalDateTime.of(2026, 1, it, 8, 0)) }
        val others = listOf("dust-and-deadlifts-backup-2026-01-01.json", "taxes.json", "dust-and-deadlifts-auto-backup.json", ours[0] + ".bak", "x" + ours[0])
        assertEquals(listOf(ours[1], ours[0]), expiredBackups(others + ours.shuffled()))
        assertTrue(expiredBackups(ours.take(7)).isEmpty())
    }
    @Test fun `weight buttons start from the latest lift, or the passing weight without one`() {
        val pass = table.resultForPoints(Event.MDL, 60, 25, Standard.GENERAL_MALE)!!
        assertEquals(WeightStart(pass, false), weightStart(AppData(), table, 25, Standard.GENERAL_MALE))
        fun lift(id: String, date: String, pounds: Int) = EventPractice(id = id, date = date, age = 25, standard = Standard.GENERAL_MALE, event = Event.MDL, result = pounds, notes = "")
        val data = AppData(eventPractice = listOf(lift("new", "2026-03-01", 285), lift("old", "2026-01-01", 340)))
        assertEquals(WeightStart(285, true), weightStart(data, table, 25, Standard.GENERAL_MALE))
        assertEquals(WeightStart(pass, false), weightStart(AppData(eventPractice = listOf(lift("zero", "2026-03-01", 0))), table, 25, Standard.GENERAL_MALE))
    }
}
