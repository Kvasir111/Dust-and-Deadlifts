package com.aft.tracker

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/** Run on a fresh emulator: this test creates and deletes its own records. */
class TrackerFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun fill(label: String, value: String) {
        rule.onNodeWithText(label).performScrollTo().performTextReplacement(value)
    }

    private fun tap(label: String) {
        rule.onNodeWithText(label).performScrollTo().performClick()
    }

    private fun waitFor(label: String) {
        rule.waitUntil(10_000) { rule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun logEditAndDeleteFitnessAndBodyRecords() {
        waitFor("Log an AFT")
        tap("Log an AFT")
        fill("Age on test date", "22")
        fill("3-repetition deadlift (lb)", "350")
        fill("Hand-release push-ups (reps)", "61")
        fill("Sprint-drag-carry (m:ss)", "1:30")
        fill("Plank (m:ss)", "3:35")
        fill("2-mile run (m:ss)", "13:25")
        tap("Save AFT")
        waitFor("500 / 500")
        rule.onNodeWithText("Meets AFT standard").assertExists()

        // Recreate the Activity to verify the list remains usable after rotation.
        rule.activityRule.scenario.recreate()
        waitFor("500 / 500")
        tap("Edit")
        fill("3-repetition deadlift (lb)", "150")
        tap("Save AFT")
        waitFor("460 / 500")
        tap("Delete")
        rule.onNodeWithText("Delete this record?").assertExists()
        rule.onAllNodesWithText("Delete").onLast().performClick()
        waitFor("No tests yet")

        rule.onNodeWithText("Body", useUnmergedTree = true).performClick()
        tap("Log measurements")
        fill("Height (in)", "70")
        fill("Waist (in)", "38.5")
        tap("Save measurements")
        waitFor("0.550")
        rule.onNodeWithText("At or above 0.55 threshold").assertExists()
        tap("Edit")
        fill("Waist (in)", "35")
        tap("Save measurements")
        waitFor("0.500")
        rule.onNodeWithText("Below 0.55 threshold").assertExists()
        tap("Delete")
        rule.onAllNodesWithText("Delete").onLast().performClick()
        waitFor("No measurements yet")
    }
}
