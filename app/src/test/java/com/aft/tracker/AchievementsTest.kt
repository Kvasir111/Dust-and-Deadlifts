package com.aft.tracker

import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AchievementsTest {
    private val table = ScoreTable(File("src/main/assets/aft_scores.csv").reader())
    private fun badges(data: AppData = AppData()) = AchievementEngine.evaluate(data, table).associateBy { it.definition.id }
    private fun aft(date: String = "2025-01-01", standard: Standard = Standard.GENERAL_MALE, max: Boolean = true) = FitnessRecord(date = date, age = 20, standard = standard,
        results = if (max) listOf(340,58,89,220,802) else listOf(150,15,148,90,1197))
    private fun workout(date: String = "2025-01-01", run: Boolean = false, millis: Long = 2399000, miles: Double = if (run) 4.0 else 6.2): RuckRecord {
        val start = LocalDate.parse(date).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return RuckRecord(RuckSession(startedAt = start, plan = RuckPlan(timeGoalSeconds = 2400), source = RunSource.MANUAL,
            eventType = EventType.PRACTICE, kind = if (run) WorkoutKind.FOUR_MILE_RUN else WorkoutKind.RUCK,
            elapsedMillis = millis, distanceMeters = miles * DistanceUnit.MILES.meters, loadPounds = 48.0), start + millis)
    }
    @Test fun `catalog is stable unique and empty history earns nothing`() {
        val all = badges()
        assertEquals(38, all.size)
        assertTrue(all.values.none { it.earned })
        assertTrue(all.values.all { it.fraction in 0.0..1.0 })
    }
    @Test fun `AFT requires event minima and explicit combat scoring`() {
        val general = badges(AppData(fitness = listOf(aft())))
        assertTrue(general.getValue("aft_pass").earned)
        assertTrue(general.getValue("aft_500").earned)
        assertFalse(general.getValue("aft_combat").earned)
        assertTrue(badges(AppData(fitness = listOf(aft(standard = Standard.COMBAT)))).getValue("aft_combat").earned)
        assertFalse(badges(AppData(fitness = listOf(aft(standard = Standard.COMBAT, max = false)))).getValue("aft_combat").earned)
        val failed = aft().copy(results = listOf(130,58,89,220,802))
        assertFalse(badges(AppData(fitness = listOf(failed))).getValue("aft_400").earned)
    }
    @Test fun `run time boundaries are strict and only complete continuous runs count`() {
        listOf(40 to "run_sub40",36 to "run_sub36",32 to "run_sub32").forEach { (minute,id) ->
            val exact = workout(run = true, millis = minute * 60000L)
            assertFalse(badges(AppData(rucks = listOf(exact))).getValue(id).earned)
            assertTrue(badges(AppData(rucks = listOf(exact.copy(session = exact.session.copy(elapsedMillis = minute * 60000L - 1))))).getValue(id).earned)
        }
        val run = workout(run = true)
        listOf(run.session.copy(interrupted = true), run.session.copy(running = true), run.session.copy(pauseCount = 1), run.session.copy(distanceMeters = FOUR_MILE_METERS - 1)).forEach {
            assertFalse(badges(AppData(rucks = listOf(run.copy(session = it)))).getValue("first_four").earned)
        }
    }
    @Test fun `ruck requires distance load strict time and known continuous timing`() {
        val record = workout(millis = 6299999)
        assertTrue(badges(AppData(rucks = listOf(record))).getValue("ruck_sub105").earned)
        listOf(record.session.copy(elapsedMillis = 6300000), record.session.copy(loadPounds = 47.99), record.session.copy(loadPounds = null),
            record.session.copy(distanceMeters = record.session.distanceMeters - 1), record.session.copy(pauseCount = 1),
            record.session.copy(source = RunSource.GPS, eventType = EventType.UNSPECIFIED), record.session.copy(interrupted = true)).forEach {
            assertFalse(badges(AppData(rucks = listOf(record.copy(session = it)))).getValue("ruck_sub105").earned)
        }
    }
    @Test fun `goal badges use saved run target and comparable improvement uses earlier dates`() {
        val run = workout(run = true, millis = 2400000)
        assertTrue(badges(AppData(rucks = listOf(run), training = TrainingPreferences(goals = PersonalGoals(runSeconds = 1800)))).getValue("run_goal").earned)
        val slow = workout(run = true, millis = 2460000)
        assertFalse(badges(AppData(rucks = listOf(slow, run))).getValue("run_improve_60").earned)
        assertTrue(badges(AppData(rucks = listOf(slow, workout("2025-01-02", true, 2400000)))).getValue("run_improve_60").earned)
        val low = aft(max = false)
        val high = aft("2025-01-02")
        assertTrue(badges(AppData(fitness = listOf(high, low))).getValue("aft_improve_20").earned)
        assertFalse(badges(AppData(fitness = listOf(high.copy(age = 22), low))).getValue("aft_improve_20").earned)
        assertFalse(badges(AppData(fitness = listOf(high.copy(standard = Standard.COMBAT), low))).getValue("aft_improve_20").earned)
    }
    @Test fun `calendar consistency spans year boundaries counts dates once and survives gaps`() {
        val dates = listOf("2024-12-23","2024-12-30","2025-01-06","2025-01-13")
        val data = AppData(fitness = dates.map { aft(it) })
        assertEquals(LocalDate.parse("2025-01-13"), badges(data).getValue("four_weeks").earnedOn)
        assertFalse(badges(data.copy(fitness = data.fitness.drop(1))).getValue("four_weeks").earned)
        val sameDay = AppData(fitness = List(12) { aft() })
        assertFalse(badges(sameDay).getValue("three_days").earned)
        val rolling = AppData(fitness = listOf("2025-01-01","2025-01-02","2025-01-14").map { aft(it) })
        assertTrue(badges(rolling).getValue("three_days").earned)
        assertFalse(badges(rolling.copy(fitness = rolling.fitness.dropLast(1) + aft("2025-01-15"))).getValue("three_days").earned)
    }
    @Test fun `cumulative distance and weekly measurements use chronological evidence`() {
        val records = (0..4).map { workout("2025-01-0${it+1}", miles = 5.0) }.reversed()
        assertEquals(LocalDate.parse("2025-01-05"), badges(AppData(rucks = records)).getValue("ruck_total25").earnedOn)
        assertFalse(badges(AppData(rucks = records.drop(1))).getValue("ruck_total25").earned)
        val body = listOf(1,8,15,22).map { BodyRecord(date = "2025-01-${it.toString().padStart(2,'0')}", heightInches = 70.0, waistInches = 35.0) }
        assertTrue(badges(AppData(body = body)).getValue("measurement_trend").earned)
        assertFalse(badges(AppData(body = body.dropLast(1) + body.last().copy(date = "2025-01-21"))).getValue("measurement_trend").earned)
    }
    @Test fun `migration is quiet new awards are unseen and edits can revoke without repeat celebrations`() {
        val existing = AchievementEngine.baseline(AppData(fitness = listOf(aft())), table)
        assertTrue(AchievementEngine.unseen(existing, badges(existing).values.toList()).isEmpty())
        val next = existing.copy(fitness = existing.fitness + aft("2025-02-01", Standard.COMBAT))
        assertEquals(listOf("aft_combat"), AchievementEngine.unseen(next, badges(next).values.toList()).map { it.definition.id })
        val seen = next.copy(achievementPreferences = next.achievementPreferences.copy(seenIds = next.achievementPreferences.seenIds + "aft_combat"))
        assertFalse(badges(seen.copy(fitness = existing.fitness)).getValue("aft_combat").earned)
        assertTrue(AchievementEngine.unseen(seen, badges(seen).values.toList()).isEmpty())
        assertTrue(AchievementEngine.unseen(next.copy(achievementPreferences = next.achievementPreferences.copy(celebrations = false)), badges(next).values.toList()).isEmpty())
    }
    @Test fun `schema five round trips preferences and migrates older backups`() {
        val prefs = AchievementPreferences(false,true,setOf("aft_pass","future_badge"),1700000000000)
        val original = AppData(achievementPreferences = prefs)
        assertEquals(original, DataCodec.decode(DataCodec.encode(original)))
        for (version in 1..4) {
            val json = JSONObject(DataCodec.encode(original)).put("schemaVersion", version).apply { remove("achievements") }
            assertEquals(AchievementPreferences(), DataCodec.decode(json.toString()).achievementPreferences)
        }
        val malformed = JSONObject(DataCodec.encode(original)).apply { getJSONObject("achievements").put("seenIds", org.json.JSONArray(listOf("bad id"))) }
        assertThrows(IllegalArgumentException::class.java) { DataCodec.decode(malformed.toString()) }
        val noPrefs = JSONObject(DataCodec.encode(original)).apply { remove("achievements") }
        assertThrows(IllegalArgumentException::class.java) { DataCodec.decode(noPrefs.toString()) }
        val backedUp = original.copy(training = original.training.copy(lastBackupAt = 1800000000000))
        assertEquals(LocalDate.parse(trendDate(1700000000000)), badges(backedUp).getValue("backup").earnedOn)
    }
    @Test fun `holiday badges use saved dates persist across years and revoke after edits`() {
        val data = AppData(fitness = listOf(aft("2024-12-25"), aft("2025-01-01"), aft("2025-12-25")))
        val earned = badges(data)
        assertEquals(LocalDate.parse("2024-12-25"), earned.getValue("holiday_christmas").earnedOn)
        assertEquals(LocalDate.parse("2025-01-01"), earned.getValue("holiday_new_year").earnedOn)
        val edited = data.copy(fitness = data.fitness.map { it.copy(date = "2025-12-24") })
        assertFalse(badges(edited).getValue("holiday_christmas").earned)
        assertFalse(badges(edited).getValue("holiday_new_year").earned)
        assertFalse(badges(AppData(fitness = listOf(aft("2025-12-31"), aft("2025-01-02")))).getValue("holiday_new_year").earned)
    }
    @Test fun `holiday workouts include practice manual and GPS but exclude incomplete sessions and measurements`() {
        for (holiday in Holiday.entries) {
            val date = holiday.dateIn(2025).toString()
            val id = holiday.badgeId
            val ruck = workout(date, miles = 1.0)
            assertTrue(badges(AppData(rucks = listOf(ruck))).getValue(id).earned)
            assertTrue(badges(AppData(rucks = listOf(ruck.copy(session = ruck.session.copy(source = RunSource.GPS, eventType = EventType.RECORD))))).getValue(id).earned)
            assertTrue(badges(AppData(rucks = listOf(workout(date, run = true)))).getValue(id).earned)
            for (session in listOf(ruck.session.copy(distanceMeters = DistanceUnit.MILES.meters - 1), ruck.session.copy(running = true), ruck.session.copy(interrupted = true), ruck.session.copy(elapsedMillis = 0))) {
                assertFalse(badges(AppData(rucks = listOf(ruck.copy(session = session)))).getValue(id).earned)
            }
            assertFalse(badges(AppData(rucks = listOf(workout(date, run = true, miles = 3.99)))).getValue(id).earned)
            assertFalse(badges(AppData(body = listOf(BodyRecord(date = date, heightInches = 70.0, waistInches = 35.0)))) .getValue(id).earned)
        }
    }

    @Test fun `all seasonal badges use earliest saved holiday and revoke with records`() {
        for (holiday in Holiday.entries) {
            val first = holiday.dateIn(2024)
            val data = AppData(fitness = listOf(aft(holiday.dateIn(2025).toString()), aft(first.toString())))
            assertEquals(first, badges(data).getValue(holiday.badgeId).earnedOn)
            assertFalse(badges(data.copy(fitness = data.fitness.map { it.copy(date = LocalDate.parse(it.date).plusDays(1).toString()) })).getValue(holiday.badgeId).earned)
            assertFalse(badges(data.copy(fitness = emptyList())).getValue(holiday.badgeId).earned)
        }
    }

    @Test fun `individual event practice earns only the matching seasonal badge`() {
        for (holiday in Holiday.entries) {
            val practice = EventPractice(date = holiday.dateIn(2025).toString(), age = 25,
                standard = Standard.GENERAL_MALE, event = Event.HRP, result = 20)
            val earned = badges(AppData(eventPractice = listOf(practice))).values.filter { it.earned }
            assertEquals(listOf(holiday.badgeId), earned.map { it.definition.id })
            assertFalse(badges(AppData(eventPractice = listOf(practice.copy(date = holiday.dateIn(2025).plusDays(1).toString())))).getValue(holiday.badgeId).earned)
            assertTrue(badges(AppData()).values.none { it.earned })
        }
    }

}
