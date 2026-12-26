package com.aft.tracker

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/** Run on a fresh emulator: this test creates and deletes its own records. */
class TrackerFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun fill(label: String, value: String) {
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("input.$label").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("input.$label").performScrollTo().performTextReplacement(value)
        rule.closeKeyboard(rule.activity)
    }

    private fun tap(label: String) {
        // Transient save feedback can overlap the bottom of a scrolled form.
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("app.snackbar").fetchSemanticsNodes().isEmpty() }
        rule.reveal(label)
        rule.onNodeWithText(label).performScrollTo().performClick()
    }

    private fun waitFor(label: String) {
        rule.waitUntil(10_000) { rule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun logEditAndDeleteFitnessAndBodyRecords() {
        waitFor("Monke Evolution")
        rule.onNodeWithTag("settings.open").performClick()
        tap("Appearance & celebrations")
        rule.onNodeWithContentDescription("Achievement celebrations").performClick()
        rule.onNodeWithContentDescription("Back to settings").performClick()
        rule.onNodeWithContentDescription("Close settings").performClick()
        tap("Log an AFT")
        waitFor("New AFT")
        fill("Age on test date", "22")
        fill("3-repetition deadlift (lb)", "350")
        fill("Hand-release push-ups (reps)", "61")
        fill("Sprint-drag-carry (m:ss)", "1:30")
        fill("Plank (m:ss)", "3:35")
        fill("2-mile run (m:ss)", "13:25")
        tap("Save AFT")
        waitFor("500 / 500")
        rule.onNodeWithText("Meets AFT standard").assertExists()

        tap("Event breakdown")
        rule.onNodeWithText("3-repetition deadlift").assertExists()
        tap("Event breakdown")
        rule.onNodeWithText("3-repetition deadlift").assertDoesNotExist()

        // Recreate the Activity to verify the list remains usable after rotation.
        rule.activityRule.scenario.recreate()
        waitFor("500 / 500")
        tap("Edit")
        fill("3-repetition deadlift (lb)", "150")
        rule.onNodeWithContentDescription("Cancel entry").performClick()
        rule.onNodeWithText("Keep editing").performClick()
        rule.onNodeWithTag("input.3-repetition deadlift (lb)").assertTextContains("150")
        tap("Save AFT")
        waitFor("460 / 500")
        tap("Delete")
        rule.onNodeWithText("Delete this record?").assertExists()
        rule.onAllNodesWithText("Delete").onLast().performClick()
        waitFor("Every monke starts somewhere")

        rule.onNodeWithText("Body", useUnmergedTree = true).performClick()
        tap("Log measurements")
        fill("Height (in)", "70")
        fill("Waist (in)", "38.5")
        tap("Save measurements")
        waitFor("0.550")
        rule.onNodeWithText("At or above 0.55 threshold").assertExists()
        tap("Measurements & notes")
        rule.onNodeWithText("Height 70.0 in · Waist 38.5 in").assertExists()
        tap("Measurements & notes")
        tap("Edit")
        fill("Waist (in)", "35")
        tap("Save measurements")
        waitFor("0.500")
        rule.onNodeWithText("Below 0.55 threshold").assertExists()
        tap("Delete")
        rule.onAllNodesWithText("Delete").onLast().performClick()
        waitFor("Meet your baseline")
    }
    @Test fun dirtyEntriesRequireDiscardAndSurviveRecreation() {
        waitFor("Monke Evolution")
        tap("Log an AFT")
        // An untouched form leaves without an unnecessary confirmation.
        rule.onNodeWithContentDescription("Cancel entry").performClick()
        rule.onNodeWithText("Discard unsaved entry?").assertDoesNotExist()
        tap("Log an AFT")
        fill("3-repetition deadlift (lb)", "200")
        rule.onNodeWithContentDescription("Cancel entry").performClick()
        rule.onNodeWithText("Discard unsaved entry?").assertExists()
        rule.onNodeWithText("Keep editing").performClick()
        rule.onNodeWithTag("input.3-repetition deadlift (lb)").assertTextContains("200")
        rule.activityRule.scenario.recreate()
        rule.onNodeWithTag("input.3-repetition deadlift (lb)").assertTextContains("200")
        val instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        rule.runOnIdle { androidx.core.view.WindowCompat.getInsetsController(rule.activity.window, rule.activity.window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime()) }
        android.os.SystemClock.sleep(700)
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("input keyevent KEYCODE_BACK")).use { it.readBytes() }
        waitFor("Discard unsaved entry?")
        rule.onNodeWithText("Discard").performClick()
        tap("Log an AFT")
        rule.onNodeWithTag("input.3-repetition deadlift (lb)").assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.EditableText, androidx.compose.ui.text.AnnotatedString("")))
        rule.onNodeWithContentDescription("Cancel entry").performClick()
        rule.onNodeWithTag("navigation.BODY").performClick()
        tap("Log measurements")
        fill("Height (in)", "70")
        rule.onNodeWithContentDescription("Cancel entry").performClick()
        rule.onNodeWithText("Keep editing").performClick()
        rule.onNodeWithTag("input.Height (in)").assertTextContains("70")
        // Returning every field to its opening value makes the form pristine again.
        fill("Height (in)", "")
        rule.onNodeWithContentDescription("Cancel entry").performClick()
        rule.onNodeWithText("Discard unsaved entry?").assertDoesNotExist()
        rule.onNodeWithTag("navigation.FITNESS").performClick()
        tap("Event practice"); tap("Log event practice")
        fill("3-repetition deadlift (lb)", "200")
        rule.onNodeWithContentDescription("Cancel entry").performClick()
        rule.onNodeWithText("Discard unsaved entry?").assertExists()
        rule.onNodeWithText("Discard").performClick()
    }

}
