package com.aft.tracker

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Run on an isolated preview profile; this exercises navigation and browser handoff without visiting a site. */
class TrainingLibraryFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun waitFor(text: String) = rule.waitUntil(10_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun clearFeedback() {
        rule.mainClock.advanceTimeBy(5_000)
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("app.snackbar").fetchSemanticsNodes().isEmpty() }
    }
    private fun tap(text: String) { clearFeedback(); rule.onNodeWithText(text).performScrollTo().performClick() }
    private fun capture(name: String) {
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("app.snackbar").fetchSemanticsNodes().isEmpty() }
        rule.waitForIdle()
        android.os.SystemClock.sleep(600)
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(rule.activity.cacheDir, "training-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun navigateFilterRestoreAndOpenOriginalSource() {
        waitFor("Monke Evolution")
        clearFeedback()
        rule.onNodeWithTag("training.open").performScrollTo().performClick()
        waitFor("Monke Field Manual")
        tap("Programs")
        rule.onNodeWithText("7 resources").assertExists()
        capture("all-dark")
        tap("Rucking")
        rule.onNodeWithText("2 resources").assertExists()
        rule.onNodeWithContentDescription("Free resources only").performClick()
        rule.onNodeWithText("1 resource").assertExists()
        rule.onNodeWithText("Rucking Improvement Training Plan").assertDoesNotExist()
        rule.activityRule.scenario.recreate()
        waitFor("Monke Field Manual")
        rule.onNodeWithTag("training.focus.RUCK").assertIsSelected()
        rule.onNodeWithContentDescription("Free resources only").assertIsOn()
        rule.onNodeWithText("1 resource").assertExists()
        tap("Fit & source notes")
        capture("ruck-notes")
        val opened = AtomicReference<Intent?>()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_VIEW) return null
                opened.set(Intent(intent))
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            rule.onNodeWithTag("training.source.hprc_ruck").performScrollTo().performClick()
            rule.waitUntil(5_000) { opened.get() != null }
            assertEquals("https://www.hprc-online.org/physical-fitness/training-performance/load-carriage-strategies-improve-military-fitness", opened.get()!!.dataString)
            assertNull(opened.get()!!.data!!.query)
            assertNull(opened.get()!!.getStringExtra(Intent.EXTRA_TEXT))
        } finally { instrumentation.removeMonitor(monitor) }
        rule.onNodeWithTag("navigation.MANUAL").assertIsSelected()
        rule.onNodeWithTag("navigation.BODY").performClick()
        rule.onNodeWithTag("navigation.MANUAL").performClick()
        rule.onNodeWithTag("training.focus.RUCK").assertIsSelected()
        rule.onNodeWithContentDescription("Free resources only").assertIsOn()
        // System Back from a primary destination returns to Overview.
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("input keyevent KEYCODE_BACK")).use { it.readBytes() }
        waitFor("Monke Evolution")
        rule.onNodeWithTag("settings.open").performClick()
        waitFor("Base Camp")
        tap("Appearance & celebrations")
        tap("Light")
        rule.onNodeWithContentDescription("Back to settings").performClick()
        rule.onNodeWithContentDescription("Close settings").performClick()
        clearFeedback()
        rule.onNodeWithTag("navigation.MANUAL").performClick()
        waitFor("Monke Field Manual")
        rule.onNodeWithContentDescription("Free resources only").assertIsOn().performClick()
        tap("AFT prep")
        rule.onNodeWithText("2 resources").assertExists()
        capture("aft-light")
        val automation = instrumentation.uiAutomation
        fun shell(command: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes().toString(Charsets.UTF_8).trim() }
        val scale = shell("settings get system font_scale")
        try {
            shell("settings put system font_scale 2.0")
            android.os.SystemClock.sleep(700)
            waitFor("Monke Field Manual")
            rule.onNodeWithTag("settings.open").assertIsDisplayed()
            rule.onNodeWithTag("training.focus.AFT").assertIsSelected()
            rule.onNodeWithTag("training.source.army_aft").performScrollTo().assertIsDisplayed()
            capture("large-text")
            rule.onNodeWithContentDescription("Open navigation").performClick()
            rule.onNodeWithTag("navigation.MANUAL").assertIsSelected()
            rule.onNodeWithTag("navigation.OVERVIEW").performClick()
            waitFor("Monke Evolution")
            rule.onNodeWithContentDescription("Open navigation").performClick()
            rule.onNodeWithTag("navigation.MANUAL").performClick()
            waitFor("Monke Field Manual")
            rule.onNodeWithTag("training.focus.AFT").assertIsSelected()
        } finally { shell("settings put system font_scale $scale"); android.os.SystemClock.sleep(700) }
        rule.onNodeWithTag("settings.open").performClick()
        waitFor("Base Camp")
        rule.onNodeWithContentDescription("Close settings").performClick()
        waitFor("Monke Field Manual")
        rule.onNodeWithTag("navigation.MANUAL").assertIsSelected()
        val originalSize = shell("wm size").lineSequence().firstOrNull { it.startsWith("Override size:") }?.substringAfter(":")?.trim()
        try {
            shell("wm size 1800x2400")
            android.os.SystemClock.sleep(700)
            waitFor("Monke Field Manual")
            rule.onNodeWithTag("navigation.MANUAL").assertIsSelected()
            rule.onNodeWithTag("training.focus.AFT").assertIsSelected()
            capture("rail-light")
            rule.onNodeWithTag("settings.open").performClick()
            waitFor("Base Camp")
            rule.onNodeWithContentDescription("Close settings").performClick()
            waitFor("Monke Field Manual")
        } finally { shell(if (originalSize == null) "wm size reset" else "wm size $originalSize") }
    }
}
