package com.aft.tracker

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Writes only to the runner's temporary preview profile. */
class FieldManualFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun tap(text: String) {
        rule.mainClock.advanceTimeBy(5_000)
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("app.snackbar").fetchSemanticsNodes().isEmpty() }
        rule.runOnIdle { WindowCompat.getInsetsController(rule.activity.window, rule.activity.window.decorView).hide(WindowInsetsCompat.Type.ime()) }
        android.os.SystemClock.sleep(700)
        rule.onNodeWithText(text).performScrollTo()
        android.os.SystemClock.sleep(350) // Let IME/window movement finish before a coordinate tap.
        rule.onNodeWithText(text).assertIsEnabled().performClick()
    }
    private fun capture(name: String) {
        rule.mainClock.advanceTimeBy(5_000)
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("app.snackbar").fetchSemanticsNodes().isEmpty() }
        rule.waitForIdle()
        android.os.SystemClock.sleep(600)
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(rule.activity.cacheDir, "manual-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun offlineGuidesBookmarksChecklistsNotesAndPaceHandoff() {
        val repo = TrackerRepository.get(rule.activity.application)
        rule.waitUntil(10_000) { !repo.state.value.loading }
        rule.onNodeWithTag("navigation.MANUAL").performClick()
        rule.onNodeWithTag("manual.guide.prep").performScrollTo().performClick()
        rule.onNodeWithText("1. Bend and Reach", substring = true).assertExists()
        tap("Bookmark guide")
        rule.waitUntil(10_000) { "guide.prep" in repo.state.value.data.manual.bookmarks }
        tap("Back to guides")
        rule.onNodeWithTag("manual.savedOnly").performClick()
        rule.onNodeWithTag("manual.guide.recovery").assertDoesNotExist()
        rule.onNodeWithTag("manual.guide.prep").assertExists()
        tap("Clear filters")
        rule.onNodeWithTag("manual.search").performTextReplacement("hamstring")
        rule.onNodeWithTag("manual.guide.recovery").performScrollTo().performClick()
        rule.onNodeWithText("8. Hamstring Stretch", substring = true).assertExists()
        capture("recovery-dark")
        tap("Back to guides")
        rule.onNodeWithTag("manual.search").performTextReplacement("Crossover")
        tap("Military Movement Drill 2 (MMD2)")
        rule.onNodeWithText("1. Power Skip\n2. Crossover\n3. Crouch Run").assertExists()
        rule.onNodeWithText("reviewed 2026-12-12", substring = true).assertExists()
        tap("Bookmark guide")
        rule.waitUntil(10_000) { "guide.mmd2" in repo.state.value.data.manual.bookmarks }
        capture("movement-drill-dark")
        tap("Back to guides")
        rule.onNodeWithTag("manual.search").performTextReplacement("CD3")
        tap("Conditioning Drill 3 (CD3)")
        rule.onNodeWithText("10. Alternate Staggered Squat Jump", substring = true).assertExists()
        capture("conditioning-drill-dark")
        tap("Back to guides")
        tap("Tools")
        tap("Checklists")
        tap("Edit checklist")
        rule.onNodeWithText("New checklist item").performScrollTo().performTextInput("Sample boot check")
        tap("Add item")
        rule.waitUntil(10_000) { repo.state.value.data.manual.checklists.getValue("ruck").any { it.text == "Sample boot check" } }
        rule.onNodeWithContentDescription("Sample boot check").performScrollTo().performClick()
        rule.waitUntil(10_000) { repo.state.value.data.manual.checklists.getValue("ruck").last().checked }
        tap("Done editing")
        capture("checklist-dark")
        tap("Training notes")
        rule.onNodeWithTag("manual.notes").performScrollTo().performTextReplacement("Personal course notes\nCheck the required load with staff.")
        rule.onNodeWithTag("manual.notes").assertTextContains("Personal course notes", substring = true)
        tap("Save notes")
        rule.waitUntil(10_000) { repo.state.value.data.manual.notes.startsWith("Personal course notes") }
        rule.activityRule.scenario.recreate()
        rule.onNodeWithTag("manual.notes").assertTextContains("Personal course notes", substring = true)
        assertTrue(repo.state.value.data.manual.checklists.getValue("ruck").last().checked)
        assertEquals(repo.state.value.data.manual, DataCodec.decode(DataCodec.encode(repo.state.value.data)).manual)
        rule.onNodeWithTag("manual.notes").performTextReplacement("Unsaved draft retained between sections")
        tap("Pace tools")
        tap("Four-mile requirement")
        rule.onNodeWithTag("manual.pace.result").performScrollTo().assertTextContains("10:00 /mi", substring = true)
        capture("pace-dark")
        tap("Training notes")
        rule.onNodeWithTag("manual.notes").assertTextContains("Unsaved draft retained between sections")
        tap("Save notes")
        tap("Pace tools")
        tap("Use plan for a four-mile run")
        rule.onNodeWithText("Start tracked run").performScrollTo().assertExists()
        assertNull(repo.state.value.data.activeRuck)
        rule.onNodeWithTag("navigation.MANUAL").performClick()
        tap("References")
        tap("Guides")
        tap("Clear filters")
        rule.onNodeWithTag("manual.guide.hrp").performScrollTo().performClick()
        tap("Log event practice")
        rule.onNodeWithTag("input.Hand-release push-ups (reps)").assertExists()
        assertTrue(repo.state.value.data.eventPractice.isEmpty())
        rule.onNodeWithContentDescription("Cancel entry").performClick()
        rule.onNodeWithTag("navigation.MANUAL").performClick()
        tap("Back to guides")
        repo.appearance(AppearanceMode.LIGHT)
        rule.waitUntil(10_000) { repo.state.value.data.profile.appearance == AppearanceMode.LIGHT && !repo.state.value.busy }
        rule.onNodeWithTag("manual.guide.recovery").performScrollTo().performClick()
        capture("recovery-light")
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun shell(command: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes().toString(Charsets.UTF_8).trim() }
        val scale = shell("settings get system font_scale")
        try {
            shell("settings put system font_scale 2.0")
            android.os.SystemClock.sleep(700)
            rule.waitUntil(10_000) { rule.onAllNodesWithText("Army Recovery Drill").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("8. Hamstring Stretch", substring = true).performScrollTo().assertIsDisplayed()
            capture("recovery-large-text")
        } finally { shell("settings put system font_scale $scale") }
    }
}
