package com.aft.tracker

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ScoringTest {
    private fun table() = ScoreTable(File("src/main/assets/aft_scores.csv").reader())

    @Test fun `PDF golden values for sex and age columns`() {
        val table = table()
        assertEquals(100, table.points(Event.MDL, 340, 21, Standard.GENERAL_MALE))
        assertEquals(99, table.points(Event.MDL, 340, 22, Standard.GENERAL_MALE))
        assertEquals(100, table.points(Event.MDL, 220, 21, Standard.GENERAL_FEMALE))
        assertEquals(100, table.points(Event.HRP, 61, 22, Standard.GENERAL_MALE))
        assertEquals(100, table.points(Event.HRP, 50, 22, Standard.GENERAL_FEMALE))
        assertEquals(100, table.points(Event.SDC, 89, 21, Standard.GENERAL_MALE))
        assertEquals(100, table.points(Event.RUN, 802, 21, Standard.GENERAL_MALE))
        assertEquals(100, table.points(Event.PLK, 220, 21, Standard.GENERAL_MALE))
    }

    @Test fun `sparse cells award earned points without interpolation`() {
        val table = table()
        assertEquals(98, table.points(Event.MDL, 330, 20, Standard.GENERAL_MALE))
        assertEquals(98, table.points(Event.MDL, 339, 20, Standard.GENERAL_MALE))
        assertEquals(50, table.points(Event.HRP, 10, 20, Standard.GENERAL_MALE))
        assertEquals(50, table.points(Event.MDL, 149, 20, Standard.GENERAL_MALE))
        assertEquals(0, table.points(Event.HRP, 0, 20, Standard.GENERAL_MALE))
        assertEquals(100, table.points(Event.MDL, 500, 20, Standard.GENERAL_MALE))
        assertEquals(0, table.points(Event.RUN, 5999, 20, Standard.GENERAL_MALE))
    }

    @Test fun `age bands include every boundary and 62 plus`() {
        val ages = listOf(17,21,22,26,27,31,32,36,37,41,42,46,47,51,52,56,57,61,62,80)
        assertEquals(listOf(0,0,1,1,2,2,3,3,4,4,5,5,6,6,7,7,8,8,9,9), ages.map(ScoreTable::ageBand))
    }

    @Test fun `each event minimum and total both matter`() {
        val table = table()
        val minimum = FitnessRecord(date = "2025-06-01", age = 20, standard = Standard.GENERAL_MALE, results = listOf(150,15,148,90,1197))
        assertEquals(listOf(60,60,60,60,60), table.scores(minimum))
        assertTrue(table.passes(minimum))
        assertFalse(table.passes(minimum.copy(standard = Standard.COMBAT)))
        val max = minimum.copy(results = listOf(340,58,89,220,802), standard = Standard.COMBAT)
        assertEquals(500, table.scores(max).sum())
        assertTrue(table.passes(max))
        val failingEvent = max.copy(results = listOf(130,58,89,220,802))
        assertTrue(table.scores(failingEvent).sum() >= 350)
        assertFalse(table.passes(failingEvent))
    }

    @Test fun `combat always uses MC column`() {
        val table = table()
        for (age in listOf(17,22,27,32,37,42,47,52,57,62)) {
            Event.entries.forEach { event ->
                assertEquals(table.points(event, 150, age, Standard.GENERAL_MALE), table.points(event, 150, age, Standard.COMBAT))
            }
        }
    }

    @Test fun `time input rejects ambiguous and malformed entries`() {
        assertEquals(125, parseTime("2:05"))
        assertEquals(1205, parseTime("20:05"))
        listOf("2.05", "2:5", "2:60", "-2:05", "0:00", "2", "100:00", "NaN").forEach { assertNull(parseTime(it)) }
    }

    @Test fun `WHtR is strict at the boundary and independent of display rounding`() {
        fun record(waist: Double) = BodyRecord(date = "2025-06-01", heightInches = 70.0, waistInches = waist)
        assertFalse(record(38.5).meetsThreshold)
        assertTrue(record(38.49).meetsThreshold)
        assertFalse(record(38.51).meetsThreshold)
        assertEquals("0.550", record(38.49).ratioText)
        assertEquals("0.500", record(35.0).ratioText)
        assertEquals(0.5, record(35.0).ratio, 0.000001)
        assertFalse(BodyRecord(date = "2025-06-01", heightInches = 162.0 / 2.54, waistInches = 89.1 / 2.54).meetsThreshold)
    }
}
