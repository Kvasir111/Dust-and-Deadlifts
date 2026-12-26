package com.aft.tracker

import android.net.Uri
import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Run with an isolated preview profile; the external runner restores the original files. */
class RecordManagementFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun waitFor(label: String) = rule.waitUntil(10_000) { rule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    private fun tap(label: String) {
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("app.snackbar").fetchSemanticsNodes().isEmpty() }
        rule.reveal(label)
        val node = rule.onNodeWithText(label)
        if (!node.isDisplayed()) node.performScrollTo()
        node.performClick()
    }
    private fun fill(label: String, value: String) { rule.onNodeWithTag("input.$label").performScrollTo().performTextReplacement(value); rule.closeKeyboard(rule.activity) }

    private fun screenshot(name: String) {
        rule.waitForIdle()
        android.os.SystemClock.sleep(600) // Allow the Android dialog window transition to finish.
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(rule.activity.cacheDir, "screen-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun practiceUndoAndPreviewMergeReplaceRecovery() {
        waitFor("Monke Evolution")
        rule.onNodeWithTag("navigation.FITNESS").performClick()
        tap("Event practice"); tap("Log event practice")
        fill("3-repetition deadlift (lb)", "250"); screenshot("practice-form"); tap("Save event practice")
        waitFor("250 lb"); screenshot("practice-history")
        val repo = TrackerRepository.get(rule.activity.application)
        rule.waitUntil { !repo.state.value.busy }
        assertTrue(repo.state.value.data.fitness.isEmpty())
        assertEquals(1, repo.state.value.data.eventPractice.size)
        tap("Delete practice"); rule.onNodeWithText("Delete").performClick()
        waitFor("Undo"); rule.onNodeWithText("Undo").performClick(); waitFor("250 lb")
        rule.waitUntil { !repo.state.value.busy }
        tap("Edit practice"); fill("3-repetition deadlift (lb)", "275"); tap("Save event practice"); waitFor("275 lb")
        rule.waitUntil { !repo.state.value.busy }
        val before = repo.state.value.data
        val saved = before.eventPractice.single()
        val imported = saved.copy(id = "incoming-hrp", event = Event.HRP, result = 40)
        val file = File(rule.activity.cacheDir, "record-management-test.json")
        fun preview(data: AppData) {
            file.writeText(DataCodec.encode(data))
            rule.runOnUiThread { repo.previewImport(Uri.fromFile(file)) }
            waitFor("Preview backup")
        }
        try {
            file.writeText("not a JSON backup")
            rule.runOnUiThread { repo.previewImport(Uri.fromFile(file)) }
            rule.waitUntil(10_000) { !repo.state.value.busy }
            assertNull(repo.state.value.importPreview)
            assertEquals(before, repo.state.value.data)
            val backup = AppData(eventPractice = listOf(saved, imported))
            preview(backup)
            rule.onNodeWithText("1 new · 1 duplicates skipped · 0 conflicts skipped").assertExists(); screenshot("import-preview")
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            fun shell(command: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes().toString(Charsets.UTF_8).trim() }
            val originalScale = shell("settings get system font_scale")
            try {
                shell("settings put system font_scale 2.0")
                android.os.SystemClock.sleep(700)
                waitFor("Preview backup"); screenshot("import-large-text")
            } finally {
                shell("settings put system font_scale $originalScale")
                android.os.SystemClock.sleep(700)
            }
            rule.onNodeWithText("Cancel").performClick()
            assertEquals(before, repo.state.value.data)
            preview(backup); tap("Confirm merge")
            rule.waitUntil(10_000) { !repo.state.value.busy && repo.state.value.data.eventPractice.size == 2 }
            assertEquals(before.profile, repo.state.value.data.profile)
            assertTrue(repo.state.value.recoveryAvailable)
            val merged = repo.state.value.data
            preview(AppData(body = listOf(BodyRecord(id = "imported-body", date = saved.date, heightInches = 70.0, waistInches = 35.0))))
            tap("Replace everything"); tap("Confirm replacement")
            rule.waitUntil(10_000) { !repo.state.value.busy && repo.state.value.data.body.size == 1 }
            assertTrue(repo.state.value.data.eventPractice.isEmpty())
            rule.onNodeWithTag("settings.open").performClick(); tap("Data & backups")
            rule.onNodeWithTag("backup.recovery").performScrollTo(); screenshot("recovery-copy")
            rule.onNodeWithTag("backup.recovery").performClick(); waitFor("Preview backup")
            tap("Replace everything"); tap("Confirm replacement")
            rule.waitUntil(10_000) { !repo.state.value.busy && repo.state.value.data.eventPractice.size == 2 }
            assertEquals(merged, repo.state.value.data)
        } finally { file.delete() }
    }
}
