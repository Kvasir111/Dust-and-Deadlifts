package com.aft.tracker

import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class ProgressInsightsTest {
    private val table = ScoreTable(File("src/main/assets/aft_scores.csv").reader())
    @Test fun `inverse scoring uses actual sparse thresholds for every context and direction`() {
        Standard.entries.forEach { standard -> (17..70).forEach { age -> Event.entries.forEach { event ->
            for (goal in listOf(60, 80, 99, 100)) {
                val result = table.resultForPoints(event, goal, age, standard) ?: continue
                assertTrue(table.points(event, result, age, standard) >= goal)
                val worse = result + if (event.lowerIsBetter) 1 else -1
                if (worse >= 0) assertTrue(table.points(event, worse, age, standard) < goal)
            }
        } } }
    }
    @Test fun `weak points use latest observation without synthesizing qualifying full AFT`() {
        val full = FitnessRecord(id = "full", date = "2026-01-01", age = 20, standard = Standard.GENERAL_MALE, results = listOf(340, 58, 89, 220, 802))
        val data = AppData(fitness = listOf(full), eventPractice = listOf(EventPractice(id = "practice", date = "2026-02-01", age = 20, standard = Standard.GENERAL_MALE, event = Event.HRP, result = 5)))
        val rows = aftWeakPoints(data, table)
        assertEquals(Event.HRP, rows.first().event)
        assertEquals("Individual practice", rows.first().source)
        assertEquals(5, rows.first().result)
        assertEquals(listOf(full), data.fitness)
        val combat = data.copy(training = data.training.copy(course = data.training.course.copy(combatAft = true)))
        assertEquals(table.points(Event.HRP, 5, combat.profile.age, Standard.COMBAT), aftWeakPoints(combat, table).first().points)
        assertEquals(emptyList<AftWeakPoint>(), aftWeakPoints(AppData(), table))
    }
    @Test fun `same day observations prefer saved order rather than random record IDs`() {
        val older = EventPractice(id = "z", date = "2026-01-01", age = 25, standard = Standard.GENERAL_MALE, event = Event.HRP, result = 5)
        val newer = older.copy(id = "a", result = 40)
        val rows = aftWeakPoints(AppData(eventPractice = listOf(older, newer)), table)
        assertEquals(40, rows.single().result)
        val first = FitnessRecord(id = "z", date = "2026-01-01", age = 25, standard = Standard.GENERAL_MALE, results = listOf(250, 20, 120, 150, 1100))
        val last = first.copy(id = "a", results = listOf(250, 35, 120, 150, 1100))
        assertEquals(35, aftWeakPoints(AppData(fitness = listOf(first, last)), table).first { it.event == Event.HRP }.result)
    }
    @Test fun `gaps respect lower better run and longer better plank`() {
        assertEquals("Cut 0:20", eventChange(Event.RUN, 920, 900))
        assertEquals("Add 0:20", eventChange(Event.PLK, 100, 120))
        assertEquals("Add 1 rep", eventChange(Event.HRP, 14, 15))
        assertEquals("Add 10 lb", eventChange(Event.MDL, 250, 260))
        assertEquals("Target met", eventChange(Event.MDL, 250, 200))
    }
    private fun point(id: String, date: String, value: Double) = TrendPoint(id, LocalDate.parse(date).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), value, "Test")
    @Test fun `milestones use date based baselines and metric appropriate direction`() {
        val points = listOf(point("latest", "2026-12-12", 40.0), point("first", "2026-01-01", 50.0), point("best", "2026-10-01", 30.0))
        val comparison = milestoneComparison(points, MilestoneDirection.LOWER, LocalDate.of(2026, 12, 12))!!
        assertEquals("first", comparison.first.id); assertEquals("latest", comparison.latest.id); assertEquals("best", comparison.best!!.id)
        assertEquals("best", comparison.baseline30!!.id); assertEquals("first", comparison.baseline90!!.id)
        assertNull(milestoneComparison(points, MilestoneDirection.NEUTRAL)!!.best)
        assertNull(milestoneComparison(points.take(1), MilestoneDirection.HIGHER)!!.baseline30)
        assertNull(milestoneComparison(emptyList(), MilestoneDirection.HIGHER))
        assertEquals(MilestoneDirection.NEUTRAL, milestoneDirection(TrendCategory.BODY, "weight"))
        assertEquals(MilestoneDirection.NEUTRAL, milestoneDirection(TrendCategory.RUCK, "time"))
    }
}
