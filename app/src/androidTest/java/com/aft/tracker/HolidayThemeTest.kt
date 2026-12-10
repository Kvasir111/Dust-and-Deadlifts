package com.aft.tracker

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Rule
import org.junit.Test

/** Explicit dates preview every theme without changing the device clock or touching records. */
class HolidayThemeTest {
    @get:Rule val rule = createComposeRule()

    @Test fun seasonalGreetingsAndActionsInBothAppearances() {
        var holiday by mutableStateOf(Holiday.HALLOWEEN)
        var dark by mutableStateOf(false)
        var largeText by mutableStateOf(false)
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, if (largeText) 2f else 1f)) {
                TrackerTheme(if (dark) AppearanceMode.DARK else AppearanceMode.LIGHT, holiday.dateIn(2026)) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            MonkeBanner(MonkeSection.OVERVIEW)
                            HolidayGreeting()
                            Panel("SEASONAL ACHIEVEMENT") {
                                Text(holiday.badgeTitle, style = MaterialTheme.typography.titleLarge)
                                Text("Log a workout on ${holiday.dayLabel} to unlock.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                PrimaryButton(onClick = {}, modifier = Modifier.fillMaxWidth()) { Text("Log a workout") }
                            }
                        }
                    }
                }
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (season in Holiday.entries) for (night in listOf(false, true)) {
            rule.runOnIdle { holiday = season; dark = night }
            rule.onAllNodesWithText(season.title).onFirst().performScrollTo().assertIsDisplayed()
            rule.onNodeWithText("Log a workout").performScrollTo().assertIsDisplayed()
            rule.onAllNodesWithText(season.title).onFirst().performScrollTo()
            screenshot(File(context.cacheDir, "seasonal-${season.name.lowercase()}-${if (night) "dark" else "light"}.png"))
        }
        rule.runOnIdle { holiday = Holiday.INDEPENDENCE; largeText = true }
        rule.onAllNodesWithText(Holiday.INDEPENDENCE.title).onFirst().performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Log a workout").performScrollTo().assertIsDisplayed()
        screenshot(File(context.cacheDir, "seasonal-large-text.png"))
    }

    private fun screenshot(file: File) {
        rule.waitForIdle()
        android.os.SystemClock.sleep(600)
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
