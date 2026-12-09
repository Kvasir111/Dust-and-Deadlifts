package com.aft.tracker

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class FourMileRunTest {
    private val run = RuckSession(id = "run", startedAt = 1700000000000,
        plan = RuckPlan(DistanceUnit.MILES, FOUR_MILE_METERS, timeGoalSeconds = 2400),
        kind = WorkoutKind.FOUR_MILE_RUN, distanceMeters = FOUR_MILE_METERS, elapsedMillis = 2400000)

    @Test fun `manual time parser handles minute boundaries and rejects invalid input`() {
        assertEquals(2400, parseRunTime("40:00"))
        assertEquals(2160, parseRunTime("36:00"))
        assertEquals(3661, parseRunTime("61:01"))
        listOf("40:60", "0:00", "-1:00", "1:2", "1:00:00", "1000:00").forEach { assertNull(parseRunTime(it)) }
    }
    @Test fun `four miles at forty minutes requires ten minute miles`() {
        assertEquals(600.0, run.plan.secondsPerMeter!! * DistanceUnit.MILES.meters, .000001)
        assertEquals(6437.376, FOUR_MILE_METERS, .000001)
    }
    @Test fun `only a complete uninterrupted run within its target meets target`() {
        assertTrue(run.runMetTarget())
        assertFalse(run.copy(elapsedMillis = 2400001).runMetTarget())
        assertFalse(run.copy(distanceMeters = FOUR_MILE_METERS - .01).runComplete())
        assertFalse(run.copy(distanceMeters = FOUR_MILE_METERS - 10).reachesRunFinish(9.9))
        assertTrue(run.copy(distanceMeters = FOUR_MILE_METERS - 10).reachesRunFinish(10.0))
        assertFalse(run.copy(kind = WorkoutKind.RUCK).reachesRunFinish(10.0))
        assertTrue(run.copy(distanceMeters = FOUR_MILE_METERS + .01).runComplete())
        assertFalse(run.copy(interrupted = true).runMetTarget())
        assertFalse(run.copy(kind = WorkoutKind.RUCK).runMetTarget())
    }
    @Test fun `manual and GPS runs round trip alongside existing rucks`() {
        val manual = run.copy(id = "manual", source = RunSource.MANUAL)
        val ruck = RuckSession(id = "ruck", startedAt = run.startedAt, plan = RuckPlan())
        val data = AppData(rucks = listOf(RuckRecord(manual, run.startedAt + 2400000), RuckRecord(ruck, run.startedAt)), activeRuck = run.copy(distanceMeters = 100.0, running = true))
        assertEquals(data, DataCodec.decode(DataCodec.encode(data)))
        val invalid = JSONObject(DataCodec.encode(data)).apply { getJSONArray("rucks").getJSONObject(0).getJSONObject("session").put("distanceMeters", 100) }
        assertTrue(runCatching { DataCodec.decode(invalid.toString()) }.isFailure)
    }
    @Test fun `version two backups without run metadata remain rucks`() {
        val ruck = run.copy(kind = WorkoutKind.RUCK)
        val json = JSONObject(DataCodec.encode(AppData(rucks = listOf(RuckRecord(ruck, run.startedAt)))))
        json.put("schemaVersion", 2)
        json.getJSONArray("rucks").getJSONObject(0).getJSONObject("session").apply { remove("kind"); remove("source"); remove("interrupted") }
        assertEquals(WorkoutKind.RUCK, DataCodec.decode(json.toString()).rucks.single().session.kind)
    }
}
