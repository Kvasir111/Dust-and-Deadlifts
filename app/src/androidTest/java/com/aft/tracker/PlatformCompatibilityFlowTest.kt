package com.aft.tracker

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Run with a temporary preview profile and device location enabled. */
class PlatformCompatibilityFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun tap(text: String) {
        rule.mainClock.advanceTimeBy(5_000)
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("app.snackbar").fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText(text).performScrollTo().performClick()
    }

    @Test fun bundledIconsForegroundTrackingNotificationsAndBack() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = rule.activity.applicationContext
        val repo = TrackerRepository.get(rule.activity.application)
        val permissions = listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION) +
            if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()
        val manager = context.getSystemService(NotificationManager::class.java)
        try {
            permissions.forEach { assertEquals("Grant test permission before launching instrumentation: $it", PackageManager.PERMISSION_GRANTED, ContextCompat.checkSelfPermission(context, it)) }
            rule.waitUntil(10_000) { !repo.state.value.loading }
            assertNull(repo.state.value.data.activeRuck)
            // WorkManager must initialize successfully with the upgraded runtime.
            WorkManager.getInstance(context).getWorkInfosForUniqueWork("github-release-check").get(5, TimeUnit.SECONDS)
            rule.onNodeWithTag("training.open").performScrollTo().performClick()
            rule.onNodeWithText("Monke Field Manual").assertExists()
            android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("input keyevent KEYCODE_BACK")).use { it.readBytes() }
            rule.waitUntil(5_000) { rule.onAllNodesWithTag("navigation.RUCK").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("navigation.RUCK").performClick()
            tap("Start ruck")
            rule.waitUntil(10_000) { repo.state.value.data.activeRuck?.running == true }
            rule.waitUntil(5_000) { manager.activeNotifications.any { it.id == 700 && it.notification.actions?.any { action -> action.title.toString() == "Pause" } == true } }
            val notification = manager.activeNotifications.first { it.id == 700 }.notification
            assertEquals("ruck_tracking", notification.channelId)
            assertNotNull(notification.contentIntent)
            // Exercise the real notification's service PendingIntent with the new target enabled.
            notification.actions.first { it.title.toString() == "Pause" }.actionIntent.send()
            rule.waitUntil(10_000) { repo.state.value.data.activeRuck?.running == false }
            tap("Resume ruck")
            rule.waitUntil(10_000) { repo.state.value.data.activeRuck?.running == true }
            rule.waitUntil(5_000) { (repo.state.value.data.activeRuck?.elapsedMillis ?: 0) > 0 }
            tap("Finish & save")
            rule.onNodeWithText("Finish this ruck?").assertExists()
            rule.onAllNodesWithText("Finish & save").onLast().performClick()
            rule.waitUntil(10_000) { repo.state.value.data.activeRuck == null && repo.state.value.data.rucks.isNotEmpty() }
            assertEquals(WorkoutKind.RUCK, repo.state.value.data.rucks.last().session.kind)
            rule.waitUntil(5_000) { manager.activeNotifications.none { it.id == 700 } }
            tap("4-mile run")
            tap("Start tracked run")
            rule.waitUntil(10_000) { repo.state.value.data.activeRuck?.running == true }
            assertFalse(repo.state.value.data.activeRuck!!.canPause())
            tap("Stop & save run")
            rule.onAllNodesWithText("Finish & save").onLast().performClick()
            rule.waitUntil(10_000) { repo.state.value.data.activeRuck == null && repo.state.value.data.rucks.size == 2 }
            assertFalse(repo.state.value.data.rucks.last().session.runComplete())
            renderAndCheckIcons()
        } finally {
            context.stopService(Intent(context, RuckService::class.java))
        }
    }

    private fun renderAndCheckIcons() {
        val fields = R.drawable::class.java.fields.filter { it.name.startsWith("symbol_") }
        assertEquals(35, fields.size)
        fun render(id: Int, rtl: Boolean = false): Bitmap {
            val drawable = requireNotNull(ContextCompat.getDrawable(rule.activity, id)).mutate()
            DrawableCompat.setLayoutDirection(drawable, if (rtl) 1 else 0)
            val bitmap = Bitmap.createBitmap(108, 108, Bitmap.Config.ARGB_8888)
            drawable.setBounds(0, 0, 108, 108)
            drawable.draw(Canvas(bitmap))
            return bitmap
        }
        fields.forEach { field ->
            val bitmap = render(field.getInt(null))
            val pixels = IntArray(108 * 108)
            bitmap.getPixels(pixels, 0, 108, 0, 0, 108, 108)
            assertTrue("Empty icon: ${field.name}", pixels.count { Color.alpha(it) > 0 } > 50)
            bitmap.recycle()
        }
        val ltr = render(AppIcons.ArrowBack)
        val rtl = render(AppIcons.ArrowBack, rtl = true)
        assertFalse("Back arrow must mirror in RTL", ltr.sameAs(rtl))
        ltr.recycle(); rtl.recycle()
        val monochrome = render(R.drawable.ic_launcher_monochrome)
        File(rule.activity.cacheDir, "modern-monochrome.png").outputStream().use { monochrome.compress(Bitmap.CompressFormat.PNG, 100, it) }
        monochrome.recycle()
    }
}
