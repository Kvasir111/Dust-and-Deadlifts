package com.aft.tracker

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Taps aimed while the on-screen keyboard is still sliding in land on the wrong thing. */
internal fun androidx.compose.ui.test.junit4.ComposeTestRule.closeKeyboard(activity: MainActivity) {
    val view = activity.window.decorView
    val ime = androidx.core.view.WindowInsetsCompat.Type.ime()
    waitForIdle()
    runOnUiThread { androidx.core.view.WindowCompat.getInsetsController(activity.window, view).hide(ime) }
    waitUntil(5_000) { androidx.core.view.ViewCompat.getRootWindowInsets(view)?.isVisible(ime) != true }
    android.os.SystemClock.sleep(350) // The slide-out animation runs on the system's clock.
    waitForIdle()
}

/** Off-screen history cards are not composed, so bring them into the lazy list first. */
internal fun androidx.compose.ui.test.junit4.ComposeTestRule.reveal(text: String) {
    if (onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() && onAllNodesWithTag("page.list").fetchSemanticsNodes().isNotEmpty())
        onNodeWithTag("page.list").performScrollToNode(hasText(text))
}

/** Run on the isolated profile from scripts/test_device.py. */
class TestDayFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val repo get() = TrackerRepository.get(rule.activity.application)
    private fun tag(tag: String) = rule.onNodeWithTag(tag)
    private fun fill(label: String, value: String) { tag("input.$label").performScrollTo().performTextReplacement(value); rule.closeKeyboard(rule.activity) }
    private fun tap(text: String) {
        rule.mainClock.advanceTimeBy(5_000)
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("app.snackbar").fetchSemanticsNodes().isEmpty() }
        rule.reveal(text)
        val node = rule.onNodeWithText(text)
        if (!node.isDisplayed()) node.performScrollTo()
        node.performClick()
    }
    private fun ready(data: AppData = AppData(profile = Profile(appearance = AppearanceMode.LIGHT))) {
        TestDayStore(rule.activity).clear()
        rule.waitUntil(10_000) { !repo.state.value.loading }
        runBlocking { repo.ruck { data.copy(achievementPreferences = AchievementPreferences(celebrations = false, initialized = true)) } }
        rule.waitForIdle()
    }
    private fun capture(name: String) {
        rule.waitForIdle(); android.os.SystemClock.sleep(400)
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(rule.activity.cacheDir, "nine-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
    }

    @Test fun guidedTestResumesAfterRecreationAndSavesOneAft() {
        ready()
        tag("navigation.FITNESS").performClick(); capture("aft-empty")
        tag("testday.open").performClick()
        // No history yet: the first tap offers the 60-point weight instead of counting up from zero.
        tag("instrument.start").performClick(); tag("instrument.start").assertDoesNotExist(); tag("instrument.plus").assertExists()
        fill("3-repetition deadlift (lb)", "250"); tag("instrument.plus").performClick()
        capture("testday-deadlift")
        tag("testday.done").performScrollTo().performClick()
        capture("testday-rest"); tag("testday.next").performClick()
        tag("instrument.count").performClick()
        val warning = "The clock is not running. Tap Start to time this set."
        rule.onNodeWithText(warning).assertExists(); capture("testday-no-clock")
        tag("instrument.toggle").performScrollTo().performClick()
        rule.onNodeWithText(warning).assertDoesNotExist()
        repeat(11) { tag("instrument.count").performClick() }
        capture("testday-pushups")
        rule.activityRule.scenario.recreate()
        rule.onNodeWithContentDescription("Count one repetition. 12 counted.").assertExists()
        tag("instrument.toggle").performScrollTo().performClick()
        tag("testday.done").performScrollTo().performClick(); tag("testday.next").performClick()
        // Leave and come back: the draft continues from the same event.
        rule.onNodeWithContentDescription("Cancel entry").performClick()
        tap("Resume test day · event 3 of 5")
        tag("instrument.toggle").performClick(); android.os.SystemClock.sleep(1500); capture("testday-stopwatch"); tag("instrument.toggle").performClick()
        rule.onNodeWithText("Reset timer").assertExists()
        fill("Sprint-drag-carry (m:ss)", "1:45"); tag("testday.done").performScrollTo().performClick(); tag("testday.next").performClick()
        fill("Plank (m:ss)", "2:30"); tag("testday.done").performScrollTo().performClick(); tag("testday.next").performClick()
        fill("2-mile run (m:ss)", "16:30"); tag("testday.done").performScrollTo().performClick()
        capture("testday-review"); tag("testday.review").performClick()
        tap("Save AFT")
        rule.waitUntil(10_000) { repo.state.value.data.fitness.size == 1 }
        assertEquals(listOf(260, 12, 105, 150, 990), repo.state.value.data.fitness.single().results)
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("testday.open").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Start test day · timers & counter").assertExists()
        assertNull(TestDayStore(rule.activity).load())
    }

    @Test fun plannerChangesNothingAndDateFormatAppliesEverywhere() {
        val test = FitnessRecord(id = "one", date = "2026-02-03", age = 25, standard = Standard.GENERAL_MALE, results = listOf(250, 40, 115, 150, 1000), eventType = EventType.RECORD)
        ready(AppData(fitness = listOf(test)))
        val before = repo.state.value.data
        tag("navigation.FITNESS").performClick(); tag("fitness.PLANNER").performClick()
        capture("planner-top")
        tag("page.list").performScrollToNode(hasTestTag("planner.plus.MDL")); tag("planner.plus.MDL").performClick()
        rule.onNodeWithText("260 lb").assertExists()
        // The total stays on screen while the last event is adjusted.
        tag("planner.plus.RUN").performScrollTo().performClick(); tag("planner.total").assertIsDisplayed(); capture("planner-steppers")
        tag("page.list").performScrollToNode(hasText("BEST RETURN")); capture("planner-returns")
        assertEquals(before, repo.state.value.data)
        tag("settings.open").performClick(); tap("Profile & units")
        tag("profile.dateStyle").performScrollTo().performClick()
        rule.onNodeWithText("· DD/MM/YY", substring = true).let { rule.onAllNodesWithText("· DD/MM/YY", substring = true).onLast().performClick() }
        capture("date-style"); tap("Save profile")
        rule.waitUntil(10_000) { repo.state.value.data.profile.dateStyle != DateStyle.ISO }
        rule.onNodeWithContentDescription("Back to settings").performClick(); rule.onNodeWithContentDescription("Close settings").performClick()
        tag("fitness.TESTS").performClick()
        rule.onNodeWithText(repo.state.value.data.profile.dateStyle.format("2026-02-03")).assertExists()
        assertEquals("2026-02-03", repo.state.value.data.fitness.single().date)
        capture("aft-history")
    }

    @Test fun backupsHaveOneMainActionAndDeadliftStartsFromHistory() {
        ready(AppData(eventPractice = listOf(EventPractice(id = "lift", date = "2026-02-03", age = 25, standard = Standard.GENERAL_MALE, event = Event.MDL, result = 315, notes = ""))))
        tag("navigation.FITNESS").performClick(); tag("testday.open").performClick()
        rule.onNodeWithText("Start at 315 lb · last result").performClick(); tag("instrument.plus").performClick()
        rule.onNodeWithText("325").assertExists(); capture("testday-weight")
        rule.onNodeWithContentDescription("Cancel entry").performClick()
        tag("settings.open").performClick(); tap("Data & backups"); capture("backup-off")
        tag("backup.export").assertDoesNotExist()
        tag("autobackup.choose").performClick(); tag("autobackup.file").assertIsDisplayed(); tag("autobackup.folder").assertIsDisplayed(); capture("backup-choose")
        rule.onNodeWithText("Cancel").performClick()
        tap("More backup options"); tag("backup.share").performScrollTo().assertIsDisplayed(); tag("backup.export").performScrollTo().assertIsDisplayed(); capture("backup-more")
    }

    @Test fun runsCanBeEditedAndTwoMileResultsStayLinked() {
        ready()
        tag("navigation.RUCK").performClick(); tap("2-mile run"); capture("two-mile")
        tap("Log completed run")
        fill("Completed time (h:mm:ss or m:ss)", "16:40"); tap("Save completed workout")
        rule.waitUntil(10_000) { repo.state.value.data.rucks.size == 1 }
        assertEquals(1000, repo.state.value.data.eventPractice.single().result)
        tap("Edit run"); fill("Completed time (h:mm:ss or m:ss)", "16:00"); tap("Save changes")
        rule.waitUntil(10_000) { repo.state.value.data.eventPractice.single().result == 960 }
        tap("Delete run"); rule.onNodeWithText("Delete").performClick()
        rule.waitUntil(10_000) { repo.state.value.data.rucks.isEmpty() }
        assertTrue(repo.state.value.data.eventPractice.isEmpty())
        rule.onNodeWithText("Undo").performClick()
        rule.waitUntil(10_000) { repo.state.value.data.rucks.size == 1 && repo.state.value.data.eventPractice.size == 1 }
        tap("4-mile run"); tap("Log completed run")
        fill("Completed time (h:mm:ss or m:ss)", "39:00"); tap("Save completed workout")
        rule.waitUntil(10_000) { repo.state.value.data.rucks.size == 2 }
        tap("Edit run"); fill("Completed time (h:mm:ss or m:ss)", "38:00"); tap("Save changes")
        rule.waitUntil(10_000) { repo.state.value.data.rucks.any { it.session.elapsedMillis == 2_280_000L && it.session.runComplete() } }
    }

    @Test fun activeWorkoutUsesItsOwnFileAndLeavesHistoryAlone() {
        ready(AppData(body = listOf(BodyRecord(id = "b", date = LocalDate.now().toString(), heightInches = 70.0, waistInches = 34.0))))
        val records = File(rule.activity.filesDir, "tracker.json"); val checkpoint = File(rule.activity.filesDir, "active-workout.json")
        val session = RuckSession(id = "live", plan = RuckPlan())
        val saved = records.readText(); records.setLastModified(1_000_000_000_000)
        runBlocking { repo.ruck { it.copy(activeRuck = session) }; repo.ruck { it.copy(activeRuck = session.copy(elapsedMillis = 5000)) } }
        assertEquals(1_000_000_000_000, records.lastModified()); assertEquals(saved, records.readText())
        assertEquals(5000, RuckCodec.decode(org.json.JSONObject(checkpoint.readText())).elapsedMillis)
        // A normal save during a workout must not copy it into history.
        runBlocking { repo.ruck { it.copy(body = emptyList()) } }
        assertNull(DataCodec.decode(records.readText()).activeRuck)
        runBlocking { repo.ruck { it.copy(activeRuck = null) } }
        assertFalse(checkpoint.exists())
    }
}
