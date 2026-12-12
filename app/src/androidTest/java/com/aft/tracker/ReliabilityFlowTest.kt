package com.aft.tracker

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Only the isolated preview profile created by scripts/test_device.py is supported. */
class ReliabilityFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun largeBackupExportsImportsAndRecoveryRetainRecords() {
        val repo = TrackerRepository.get(rule.activity.application)
        rule.waitUntil(10_000) { !repo.state.value.loading && !repo.state.value.busy }
        val original = repo.state.value.data
        val history = List(2500) { BodyRecord(id = "large-backup-$it", date = "2026-12-12", heightInches = 70.0, waistInches = 34.0, notes = "x".repeat(2000)) }
        val destination = File(rule.activity.cacheDir, "large-history-backup.json")
        try {
            runBlocking { repo.ruck { original.copy(body = history) } }
            repo.export(Uri.fromFile(destination))
            rule.waitUntil(30_000) { repo.state.value.data.training.lastBackupAt != original.training.lastBackupAt && destination.length() > 5_000_000 }
            rule.waitUntil(10_000) { !repo.state.value.busy }
            rule.runOnUiThread { repo.previewImport(Uri.fromFile(destination)) }
            rule.waitUntil(30_000) { repo.state.value.importPreview != null && !repo.state.value.busy }
            assertEquals(history, repo.state.value.importPreview!!.data.body)
            assertEquals(original.fitness, repo.state.value.importPreview!!.data.fitness)
            rule.runOnUiThread { repo.confirmImport(ImportMode.REPLACE) }
            rule.waitUntil(30_000) { repo.state.value.importPreview == null && !repo.state.value.busy }
            assertEquals(history, repo.state.value.data.body)
            rule.runOnUiThread { repo.previewRecovery() }
            rule.waitUntil(30_000) { repo.state.value.importPreview != null && !repo.state.value.busy }
            assertEquals(history, repo.state.value.importPreview!!.data.body)
        } finally {
            repo.cancelImport()
            runBlocking { repo.ruck { original } }
            destination.delete()
        }
    }

    private fun isolatedUpdatePreferences(block: () -> Unit) {
        val prefs = rule.activity.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
        val original = prefs.all.toMap()
        prefs.edit().clear().putBoolean("automatic", false).apply()
        try { block() } finally {
            val editor = prefs.edit().clear()
            original.forEach { (key, value) -> when (value) {
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
            } }
            editor.apply()
        }
    }

    @Test fun failedChecksRetryThenSuccessRestoresDailyCadenceWithoutNetwork() = isolatedUpdatePreferences {
        var now = 1_800_000_000_000L
        var calls = 0
        val updates = Updates(rule.activity.application, fetchRelease = {
            calls++
            if (calls == 1) throw IOException("Simulated offline connection")
            null // Successful GitHub 404: no published release.
        }, clock = { now })
        assertFalse(runBlocking { updates.check() })
        assertEquals(1, calls)
        now += UPDATE_RETRY_BASE_MILLIS - 1
        assertTrue(runBlocking { updates.check() })
        assertEquals(1, calls)
        now++
        assertTrue(runBlocking { updates.check() })
        assertEquals(2, calls)
        val prefs = rule.activity.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
        assertEquals(0, prefs.getInt("failures", -1))
        now += 1000
        assertTrue(runBlocking { updates.check() })
        assertEquals(2, calls)
        assertTrue(runBlocking { updates.check(force = true) })
        assertEquals(3, calls)
    }

    @Test fun oldFailedAttemptMigratesAndServerRateLimitAlsoBlocksManualRequests() = isolatedUpdatePreferences {
        val prefs = rule.activity.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
        val attempt = 1_800_000_000_000L
        var now = attempt + UPDATE_RETRY_BASE_MILLIS
        var calls = 0
        prefs.edit().putLong("attempt", attempt).putLong("checked", attempt - UPDATE_INTERVAL_MILLIS)
            .putLong("retryNotBefore", attempt + 7200_000).putBoolean("automatic", true).putBoolean("alerts", true).apply()
        val updates = Updates(rule.activity.application, fetchRelease = { calls++; null }, clock = { now })
        assertTrue(runBlocking { updates.check(force = true) })
        assertEquals(0, calls)
        assertFalse(runBlocking { updates.check(background = true) })
        // Removing the server deadline exposes the migrated 15-minute failure backoff.
        prefs.edit().remove("retryNotBefore").apply()
        assertTrue(runBlocking { updates.check() })
        assertEquals(1, calls)
    }
}
