package com.aft.tracker

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class TrendsTest {
    private val table = ScoreTable(File("src/main/assets/aft_scores.csv").reader())
    private fun fitness(id: String, date: String, age: Int = 20, standard: Standard = Standard.GENERAL_MALE) = FitnessRecord(
        id = id, date = date, age = age, standard = standard, results = listOf(340, 58, 89, 220, 802))
    private fun workout(id: String, kind: WorkoutKind, distance: Double = FOUR_MILE_METERS, interrupted: Boolean = false) = RuckRecord(
        RuckSession(id = id, startedAt = 1700000000000, plan = if (kind == WorkoutKind.RUCK) RuckPlan() else RuckPlan(distanceGoalMeters = FOUR_MILE_METERS, timeGoalSeconds = 2400),
            distanceMeters = distance, elapsedMillis = 2400000, kind = kind, interrupted = interrupted), 1700002400000)

    @Test fun `all AFT observations survive round trip and use their saved standard`() {
        val records = listOf(fitness("latest", "2025-06-03", 32, Standard.GENERAL_FEMALE), fitness("old", "2025-06-01"), fitness("same-date", "2025-06-01", 27))
        val data = DataCodec.decode(DataCodec.encode(AppData(fitness = records)))
        val points = trendPoints(data, table, TrendCategory.AFT, "total")
        assertEquals(listOf("old", "same-date", "latest"), points.map { it.id })
        assertEquals(records.size, points.size)
        records.forEach { r -> assertEquals(table.scores(r).sum().toDouble(), points.single { it.id == r.id }.value, 0.0) }
        assertEquals(802.0, trendPoints(data, table, TrendCategory.AFT, "raw.RUN").first().value, 0.0)
        assertEquals(table.scores(records[1])[0].toDouble(), trendPoints(data, table, TrendCategory.AFT, "points.MDL").first().value, 0.0)
    }
    @Test fun `missing optional body measurements are skipped and units convert`() {
        val data = AppData(profile = Profile(metric = true), body = listOf(
            BodyRecord(id = "a", date = "2025-06-01", heightInches = 70.0, waistInches = 35.0),
            BodyRecord(id = "b", date = "2025-06-02", heightInches = 70.0, waistInches = 34.0, weightPounds = 200.0, bodyFatPercent = 20.0)))
        assertEquals(2, trendPoints(data, table, TrendCategory.BODY, "ratio").size)
        assertEquals(.5, trendPoints(data, table, TrendCategory.BODY, "ratio").first().value, 0.0)
        assertEquals(88.9, trendPoints(data, table, TrendCategory.BODY, "waist").first().value, .000001)
        assertEquals(90.718474, trendPoints(data, table, TrendCategory.BODY, "weight").single().value, .000001)
        assertEquals(20.0, trendPoints(data, table, TrendCategory.BODY, "fat").single().value, 0.0)
    }
    @Test fun `four mile trend excludes early and interrupted runs but retains them in history`() {
        val records = listOf(workout("done", WorkoutKind.FOUR_MILE_RUN), workout("short", WorkoutKind.FOUR_MILE_RUN, 100.0),
            workout("interrupted", WorkoutKind.FOUR_MILE_RUN, interrupted = true), workout("ruck", WorkoutKind.RUCK))
        val data = DataCodec.decode(DataCodec.encode(AppData(rucks = records)))
        assertEquals(4, data.rucks.size)
        assertEquals(listOf("done"), trendPoints(data, table, TrendCategory.RUN, "time").map { it.id })
        assertEquals(listOf("ruck"), trendPoints(data, table, TrendCategory.RUCK, "time").map { it.id })
    }
    @Test fun `ruck pace normalizes different distances and skips negligible movement`() {
        val ruck = workout("ruck", WorkoutKind.RUCK)
        val data = AppData(rucks = listOf(ruck, ruck.copy(session = ruck.session.copy(id = "double", distanceMeters = FOUR_MILE_METERS * 2, elapsedMillis = 4800000)), workout("short", WorkoutKind.RUCK, 5.0)))
        val points = trendPoints(data, table, TrendCategory.RUCK, "pace")
        assertEquals(2, points.size)
        points.forEach { assertEquals(600.0, it.value, .000001) }
        assertEquals(3, trendPoints(data, table, TrendCategory.RUCK, "distance").size)
        assertEquals(372.822715, trendPoints(data.copy(profile = Profile(metric = true)), table, TrendCategory.RUCK, "pace").first().value, .00001)
    }
    @Test fun `chart bounds remain finite for empty flat and single observation histories`() {
        listOf(emptyList(), listOf(TrendPoint("one", 1, .5, "")), listOf(TrendPoint("a", 1, 0.0, ""), TrendPoint("b", 2, 0.0, ""))).forEach {
            val bounds = trendBounds(it)
            assertTrue(bounds.maximum > bounds.minimum)
            assertTrue(bounds.minimum.isFinite() && bounds.maximum.isFinite())
        }
        assertEquals("0:40:00", trendMetrics(TrendCategory.RUN, false).first().format(2400.0))
    }
}
