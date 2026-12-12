package com.aft.tracker

import org.junit.Assert.*
import org.junit.Test

class UpdateRetryTest {
    private val now = 1_800_000_000_000L

    @Test fun `failed checks retry after fifteen minutes instead of twenty four hours`() {
        assertFalse(updateCheckDue(now, now + UPDATE_RETRY_BASE_MILLIS - 1, 0, 1))
        assertTrue(updateCheckDue(now, now + UPDATE_RETRY_BASE_MILLIS, 0, 1))
        // Migrate a failed attempt from an installation without an explicit failure counter.
        assertTrue(updateCheckDue(now, now + UPDATE_RETRY_BASE_MILLIS, now - 1000))
    }
    @Test fun `failure backoff grows and caps at six hours`() {
        assertEquals(listOf(15, 30, 60, 120, 240, 360, 360), (1..7).map { (updateRetryDelay(it) / 60_000).toInt() })
        assertEquals(360 * 60_000L, updateRetryDelay(Int.MAX_VALUE))
    }
    @Test fun `successful check resets daily schedule and clock rollback recovers`() {
        assertFalse(updateCheckDue(now, now + UPDATE_INTERVAL_MILLIS - 1, now, 0))
        assertTrue(updateCheckDue(now, now + UPDATE_INTERVAL_MILLIS, now, 0))
        assertTrue(updateCheckDue(now, now - 1, now - 1000, 2))
    }
    @Test fun `GitHub retry headers delay checks beyond normal backoff`() {
        val reset = (now / 1000 + 7200).toString()
        val until = githubRetryNotBefore(now, null, reset)
        assertEquals(now + 7200_000, until)
        assertFalse(updateCheckDue(now, until - 1, 0, 1, until))
        assertTrue(updateCheckDue(now, until, 0, 1, until))
        assertEquals(now + 120_000, githubRetryNotBefore(now, "120", reset))
        assertEquals(now + 3600_000, githubRetryNotBefore(now, "bad", "bad"))
        assertEquals(now + 60_000, githubRetryNotBefore(now, "-1", null))
    }
}
