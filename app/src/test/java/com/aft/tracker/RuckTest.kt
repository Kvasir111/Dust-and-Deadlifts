package com.aft.tracker

import org.junit.Assert.*
import org.junit.Test

class RuckTest {
    @Test fun `pace conversions and finish goals use the chosen unit`() {
        assertEquals(900.0, ruckPaceSeconds(1609.344, 900_000, DistanceUnit.MILES)!!, .00001)
        assertEquals(559.234, ruckPaceSeconds(1609.344, 900_000, DistanceUnit.KILOMETERS)!!, .001)
        val pace = RuckPlan(DistanceUnit.MILES, 6 * 1609.344, paceGoalSeconds = 900)
        val time = RuckPlan(DistanceUnit.KILOMETERS, 10_000.0, timeGoalSeconds = 5400)
        assertEquals(5400.0, pace.plannedFinishSeconds!!, .00001)
        assertEquals(540.0, time.secondsPerMeter!! * 1000, .00001)
        assertNull(ruckPaceSeconds(0.0, 900_000, DistanceUnit.MILES))
        assertNull(ruckPaceSeconds(15.0, 900_000, DistanceUnit.MILES))
        assertEquals("15:00", formatPace(900.0))
        assertEquals("1:30:00", formatDuration(5400))
    }

    @Test fun `finish time and plan validation reject invalid or contradictory goals`() {
        assertEquals(5400, parseRuckTime("1:30:00"))
        listOf("90:00", "1:60:00", "-1:00:00", "0:00:00", "169:00:00").forEach { assertNull(parseRuckTime(it)) }
        listOf(RuckPlan(distanceGoalMeters = Double.NaN), RuckPlan(timeGoalSeconds = 900),
            RuckPlan(paceGoalSeconds = 0), RuckPlan(distanceGoalMeters = 1000.0, paceGoalSeconds = 900, timeGoalSeconds = 900))
            .forEach { assertTrue(runCatching { it.validate() }.isFailure) }
    }

    private fun point(metersNorth: Double, seconds: Long, accuracy: Float = 3f) = GpsPoint(metersNorth / 111_194.9266, 0.0, accuracy, seconds * 1_000_000_000)

    @Test fun `GPS distance accepts movement but rejects drift weak old and jumping fixes`() {
        val filter = RuckDistanceFilter()
        assertEquals(0.0, filter.accept(point(0.0, 10), 10_000_000_000)!!, .0001)
        assertEquals(0.0, filter.accept(point(1.0, 11), 11_000_000_000)!!, .0001)
        assertNull(filter.accept(point(15.0, 12, 100f), 12_000_000_000))
        assertNull(filter.accept(point(1000.0, 12), 12_000_000_000))
        assertEquals(12.0, filter.accept(point(12.0, 13), 13_000_000_000)!!, .05)
        assertNull(filter.accept(point(13.0, 12), 13_000_000_000))
        assertNull(filter.accept(point(20.0, 14), 35_000_000_000))
    }

    @Test fun `signal gaps and pause resets never bridge untracked distance`() {
        val filter = RuckDistanceFilter()
        filter.accept(point(0.0, 10), 10_000_000_000)
        assertEquals(0.0, filter.accept(point(500.0, 50), 50_000_000_000)!!, .0001)
        assertEquals(10.0, filter.accept(point(510.0, 55), 55_000_000_000)!!, .05)
        filter.reset()
        assertEquals(0.0, filter.accept(point(1000.0, 60), 60_000_000_000)!!, .0001)
    }

    @Test fun `rucks and paused session round trip and old backups remain compatible`() {
        val session = RuckSession(id = "active", startedAt = 1_700_000_000_000, plan = RuckPlan(DistanceUnit.KILOMETERS, 10_000.0, timeGoalSeconds = 5400), elapsedMillis = 100_000, distanceMeters = 150.0)
        val data = AppData(activeRuck = session, rucks = listOf(RuckRecord(session.copy(id = "done"), 1_700_000_100_000)))
        assertEquals(data, DataCodec.decode(DataCodec.encode(data)))
        val old = org.json.JSONObject(DataCodec.encode(AppData())).apply { put("schemaVersion", 1); remove("rucks"); remove("activeRuck") }
        assertEquals(AppData(), DataCodec.decode(old.toString()))
        val bad = org.json.JSONObject(DataCodec.encode(data)).apply { getJSONObject("activeRuck").put("distanceMeters", -5) }
        assertTrue(runCatching { DataCodec.decode(bad.toString()) }.isFailure)
        val incomplete = org.json.JSONObject(DataCodec.encode(data)).apply { remove("rucks") }
        assertTrue(runCatching { DataCodec.decode(incomplete.toString()) }.isFailure)
    }
}
