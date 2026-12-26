package com.aft.tracker

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Requires the isolated, recoverable preview profile from scripts/test_device.py. */
class PersonalToolsFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val repo get() = TrackerRepository.get(rule.activity.application)
    private fun seed(data: AppData = AppData()) {
        rule.waitUntil(10_000) { !repo.state.value.loading && !repo.state.value.busy }
        runBlocking { repo.ruck { data.copy(achievementPreferences = data.achievementPreferences.copy(initialized = true, celebrations = false)) } }
        rule.waitForIdle()
    }
    private fun tap(text: String) {
        rule.mainClock.advanceTimeBy(5_000)
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("app.snackbar").fetchSemanticsNodes().isEmpty() }
        val node = rule.onNodeWithText(text)
        if (!node.isDisplayed()) node.performScrollTo()
        node.performClick()
    }
    private fun tag(tag: String) = rule.onNodeWithTag(tag)
    private fun pickDate(date: LocalDate) {
        tag("target.date").performClick()
        rule.onNodeWithContentDescription("Switch to text input mode").performClick()
        rule.onNode(hasSetTextAction() and hasText("Date", substring = true)).performTextReplacement(date.format(java.time.format.DateTimeFormatter.ofPattern("MMddyyyy")))
        rule.onNodeWithText("Use date").performClick()
    }
    private fun capture(name: String) {
        rule.mainClock.advanceTimeBy(5_000); rule.waitForIdle()
        android.os.SystemClock.sleep(600)
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(rule.activity.cacheDir, "personal-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
    }
    private fun study() { tag("navigation.MANUAL").performClick(); tag("manual.group.STUDY").performScrollTo().performClick(); tag("manual.section.STUDY").performScrollTo().performClick() }

    @Test fun multipleOptionalTargetsCanBeAddedEditedRemovedAndRestored() {
        seed()
        rule.onNodeWithText("ON THE HORIZON").assertDoesNotExist()
        tag("settings.open").performClick(); tap("Requirements & goals")
        tag("targets.manage").performScrollTo().performClick(); tag("target.add").performScrollTo().performClick()
        tag("target.name").performTextReplacement("Next AFT")
        pickDate(LocalDate.now().plusDays(10))
        tag("target.save").performScrollTo().performClick()
        rule.waitUntil(10_000) { repo.state.value.data.personal.targets.size == 1 }
        tag("target.add").performScrollTo().performClick()
        tag("target.name").performTextReplacement("Course start")
        pickDate(LocalDate.now().plusDays(20))
        tag("target.save").performScrollTo().performClick()
        rule.waitUntil(10_000) { repo.state.value.data.personal.targets.size == 2 }
        val first = repo.state.value.data.personal.targets.first()
        tag("target.edit.${first.id}").performScrollTo().performClick()
        tag("target.name").performTextReplacement("Record AFT")
        tag("target.save").performScrollTo().performClick()
        rule.waitUntil(10_000) { repo.state.value.data.personal.targets.first { it.id == first.id }.name == "Record AFT" }
        tap("Close")
        rule.onNodeWithContentDescription("Back to settings").performClick(); rule.onNodeWithContentDescription("Close settings").performClick()
        rule.onNodeWithText("10 days").assertExists(); rule.onNodeWithText("Record AFT").assertExists()
        tap("Other targets · 1"); rule.onNodeWithText("Course start", substring = true).assertExists()
        capture("targets-light")
        rule.activityRule.scenario.recreate()
        rule.onNodeWithText("Record AFT").assertExists()
        tag("targets.manage").performScrollTo().performClick()
        // Delete through the explicit confirmation; other targets must survive.
        rule.onAllNodesWithText("Remove")[0].performScrollTo().performClick()
        tag("target.delete.confirm").performClick()
        rule.waitUntil(10_000) { repo.state.value.data.personal.targets.size == 1 }
        tap("Close")
        assertEquals("Course start", repo.state.value.data.personal.targets.single().name)
        runBlocking { repo.ruck { it.copy(personal = it.personal.copy(targets = emptyList())) } }
        rule.onNodeWithText("ON THE HORIZON").assertDoesNotExist()
    }

    @Test fun customDeckCardReviewEditingAndDeletionPersist() {
        seed(); study(); tag("study.add").performScrollTo().performClick()
        tag("study.card.deckName").performTextReplacement("Course questions")
        tag("study.card.question").performTextReplacement("What should I review?")
        tag("study.card.answer").performTextReplacement("The exact source wording.")
        tag("study.card.save").performScrollTo().performClick()
        rule.waitUntil(10_000) { repo.state.value.data.personal.cards.size == 1 }
        tag("study.review").performScrollTo().performClick()
        tag("study.answer").assertDoesNotExist()
        tag("study.reveal").performScrollTo().performClick()
        tag("study.answer").assertTextEquals("The exact source wording.")
        capture("recall-light")
        tag("study.grade.NAILED").performScrollTo().performClick()
        rule.waitUntil(10_000) { repo.state.value.data.personal.cards.single().progress?.reviews == 1 }
        tag("study.caughtUp").assertExists()
        rule.activityRule.scenario.recreate(); tag("study.caughtUp").assertExists()
        tag("study.browse").performScrollTo().performClick()
        val id = repo.state.value.data.personal.cards.single().id
        tag("study.card.actions.$id").performScrollTo().performClick(); tag("study.card.edit.$id").performClick()
        tag("study.card.answer").performTextReplacement("Updated exact wording.")
        tag("study.card.save").performScrollTo().performClick()
        rule.waitUntil(10_000) { repo.state.value.data.personal.cards.single().answer == "Updated exact wording." }
        assertNull(repo.state.value.data.personal.cards.single().progress)
        assertEquals(repo.state.value.data.personal, DataCodec.decode(File(rule.activity.filesDir, "tracker.json").readText()).personal)
        rule.closeKeyboard(rule.activity)
        tag("study.decks").performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Course questions") and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasText("Course questions") and hasClickAction()).performClick()
        tag("study.deck.actions").performScrollTo().performClick(); tag("study.deck.edit").performClick()
        tag("study.deck.name").performTextReplacement("After WOCS")
        tag("study.deck.save").performClick()
        rule.waitUntil(10_000) { repo.state.value.data.personal.decks.single().name == "After WOCS" }
        capture("deck-light")
        tag("study.card.actions.$id").performScrollTo().performClick(); tag("study.card.delete.$id").performClick(); tag("study.delete.confirm").performClick()
        rule.waitUntil(10_000) { repo.state.value.data.personal.cards.isEmpty() }
        tag("study.deck.actions").performScrollTo().performClick(); tap("Delete deck"); tag("study.delete.confirm").performClick()
        rule.waitUntil(10_000) { repo.state.value.data.personal.decks.isEmpty() }
    }

    @Test fun focusMilestonesAndBackupHealthUseRealSavedData() {
        val today = LocalDate.now()
        val full = FitnessRecord(id = "full", date = today.minusDays(100).toString(), age = 25, standard = Standard.GENERAL_MALE, results = listOf(250, 35, 120, 180, 1000))
        seed(AppData(profile = Profile(appearance = AppearanceMode.DARK), fitness = listOf(full, full.copy(id = "latest", date = today.toString(), results = listOf(280, 40, 110, 200, 950))),
            eventPractice = listOf(EventPractice(id = "hrp", date = today.plusDays(0).toString(), age = 25, standard = Standard.GENERAL_MALE, event = Event.HRP, result = 5))))
        tap("AFT weak points & goals"); tap("Event goal · 80 points")
        tag("focus.goal").performScrollTo().performTextReplacement("85")
        // Wait for the native IME resize before tapping the save button's coordinates.
        rule.runOnIdle { androidx.core.view.WindowCompat.getInsetsController(rule.activity.window, rule.activity.window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime()) }
        android.os.SystemClock.sleep(700)
        rule.waitForIdle()
        tag("focus.goal.save").performScrollTo().performClick()
        rule.waitUntil(10_000) { repo.state.value.data.personal.eventGoal == 85 }
        tap("Event goal · 85 points")
        rule.onNodeWithTag("focus.guide.HRP").performScrollTo()
        capture("focus-dark")
        tag("focus.guide.HRP").performScrollTo().performClick(); rule.onNodeWithText("Push-up playbook").assertExists()
        tag("navigation.OVERVIEW").performClick()
        tap("Milestone comparisons")
        rule.onNodeWithText("First:", substring = true).assertExists(); rule.onNodeWithText("Best:", substring = true).assertExists()
        capture("milestones-dark")
        val file = File(rule.activity.cacheDir, "personal-backup.json")
        try {
            repo.export(Uri.fromFile(file))
            rule.waitUntil(15_000) { repo.state.value.data.training.lastBackupFingerprint != null }
            tag("backup.health").performScrollTo()
            rule.waitUntil(15_000) { rule.onAllNodesWithText("Backed up · nothing new to save").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(repo.state.value.data, DataCodec.decode(file.readText()))
            repo.personal { it.copy(targets = listOf(TargetDate("Next test", today.plusDays(30).toString(), "target"))) }
            rule.waitUntil(15_000) { rule.onAllNodesWithText("Changes since your last backup").fetchSemanticsNodes().isNotEmpty() }
            capture("backup-health-dark")
        } finally { file.delete() }
    }

    @Test fun sopCardsAndNotesReconnectOnlyToExactSourcePdf() {
        seed()
        val sop = WocsSop.WOC
        fun pdf(text: String) {
            val document = android.graphics.pdf.PdfDocument()
            val bytes = java.io.ByteArrayOutputStream()
            try {
                repeat(3) { i -> val p = document.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(400, 600, i + 1).create()); p.canvas.drawText("$text ${i + 1}", 20f, 40f, android.graphics.Paint()); document.finishPage(p) }
                document.writeTo(bytes)
            } finally { document.close() }
            WocsSopFiles.import(rule.activity, sop, bytes.toByteArray().inputStream())
        }
        pdf("Source")
        tag("navigation.MANUAL").performClick(); tag("manual.group.STUDY").performScrollTo().performClick(); tag("manual.section.WOCS").performScrollTo().performClick(); tag("wocs.sops").performScrollTo().performClick()
        tag("sop.read.WOC").performScrollTo().performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("sop.image").fetchSemanticsNodes().isNotEmpty() }
        tag("sop.next").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("sop.image").fetchSemanticsNodes().isNotEmpty() }
        tag("sop.tools").performClick(); tag("sop.card.add").performClick()
        tag("study.card.question").performTextReplacement("Source question")
        tag("study.card.answer").performTextReplacement("Source answer")
        tag("study.card.save").performScrollTo().performClick()
        rule.waitUntil(10_000) { repo.state.value.data.personal.cards.size == 1 }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("study.card.save").fetchSemanticsNodes().isEmpty() }
        rule.waitForIdle(); android.os.SystemClock.sleep(700) // Let the editor window and IME finish closing.
        tag("sop.tools").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("sop.note.add").fetchSemanticsNodes().isNotEmpty() }
        tag("sop.note.add").performClick()
        tag("study.note.text").performTextReplacement("My page-two study note")
        tag("study.note.save").performScrollTo().performClick()
        rule.waitUntil(10_000) { repo.state.value.data.personal.pdfNotes.size == 1 }
        rule.waitForIdle(); android.os.SystemClock.sleep(700)
        val card = repo.state.value.data.personal.cards.single()
        assertEquals(1, card.source!!.page)
        assertEquals(card.source, repo.state.value.data.personal.pdfNotes.single().source)
        tag("sop.close").performClick()
        tag("manual.section.STUDY").performScrollTo().performClick()
        tag("study.card.source.${card.id}").performScrollTo().performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("sop.image").fetchSemanticsNodes().isNotEmpty() }
        tag("sop.page").assertTextEquals("PDF page 2 of 3"); capture("linked-page-light")
        tag("sop.close").performClick()
        pdf("Replacement")
        tag("study.card.source.${card.id}").performScrollTo().performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("study.source.missing").fetchSemanticsNodes().isNotEmpty() }; tap("Close")
        assertEquals(repo.state.value.data, DataCodec.decode(DataCodec.encode(repo.state.value.data)))
        // Inspect the same study tools at enlarged text in dark appearance.
        repo.appearance(AppearanceMode.DARK)
        rule.waitUntil(10_000) { repo.state.value.data.profile.appearance == AppearanceMode.DARK && !repo.state.value.busy }
        rule.mainClock.advanceTimeBy(5_000)
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("app.snackbar").fetchSemanticsNodes().isEmpty() }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun shell(command: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes().toString(Charsets.UTF_8).trim() }
        val scale = shell("settings get system font_scale")
        try {
            shell("settings put system font_scale 2.0"); android.os.SystemClock.sleep(700)
            tag("study.card.actions.${card.id}").performScrollTo().performClick(); tag("study.card.edit.${card.id}").performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("study.card.save").fetchSemanticsNodes().isNotEmpty() }
            tag("study.card.save").performScrollTo().assertIsDisplayed(); capture("card-editor-large-dark")
            tag("study.card.save").performClick()
        } finally { shell("settings put system font_scale $scale") }
    }
    @Test fun overviewSummariesAndEditorsAdaptToWideAndLargeTextLayouts() {
        seed(AppData(personal = PersonalTools(targets = listOf(TargetDate("Next record event", LocalDate.now().plusDays(10).toString(), "layout-target")))))
        rule.onNodeWithText("AM I READY?").assertIsDisplayed()
        capture("overview-compact-light")
        tag("backup.health").performScrollTo().assertIsDisplayed()
        tag("backup.export").assertDoesNotExist()
        tap("Backup details"); tag("backup.export").performScrollTo().assertIsDisplayed()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun shell(command: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes().toString(Charsets.UTF_8).trim() }
        val size = shell("wm size").lineSequence().firstOrNull { it.startsWith("Override size:") }?.substringAfter(":")?.trim()
        val font = shell("settings get system font_scale")
        try {
            shell("wm size 2400x1600"); android.os.SystemClock.sleep(900)
            tag("targets.manage").performScrollTo().performClick()
            val bounds = tag("tool.content").fetchSemanticsNode().boundsInRoot
            val density = rule.activity.resources.displayMetrics.density
            assertTrue("Editor should keep a readable width on a wide screen", bounds.width <= 680 * density + 2)
            capture("targets-wide-light")
            tap("Close")
            repo.appearance(AppearanceMode.DARK)
            rule.waitUntil(10_000) { !repo.state.value.busy && repo.state.value.data.profile.appearance == AppearanceMode.DARK }
            rule.mainClock.advanceTimeBy(5_000)
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("app.snackbar").fetchSemanticsNodes().isEmpty() }
            shell("wm size " + (size ?: "reset")); shell("settings put system font_scale 2.0"); android.os.SystemClock.sleep(900)
            tag("targets.manage").performScrollTo().assertIsDisplayed()
            capture("overview-large-dark")
        } finally {
            shell("wm size " + (size ?: "reset")); shell("settings put system font_scale $font")
        }
    }

    @Test fun manualGroupsAndRuckSummaryKeepPrimaryTasksReachable() {
        seed(AppData(personal = PersonalTools(
            decks = listOf(StudyDeck("review-deck", "Course notes")),
            cards = listOf(StudyCard("review-card", "review-deck", "What should I review?", "The source definition."))
        )))
        tag("navigation.MANUAL").performClick()
        tag("manual.group.REFERENCES").assertIsSelected()
        tag("manual.section.WOCS").assertDoesNotExist()
        tag("manual.continueStudy").performScrollTo().performClick()
        tag("manual.group.STUDY").assertIsSelected()
        tag("manual.section.STUDY").assertIsSelected()
        tag("study.review").assertIsSelected()
        rule.onNodeWithText("1 card due").assertExists()
        tag("study.browse").performScrollTo().performClick()
        tag("study.deck.actions").assertTextContains("Manage deck")
        tag("study.review").performScrollTo().performClick()
        capture("refined-study-light")
        tag("manual.group.TOOLS").performScrollTo().performClick()
        tag("manual.section.NOTES").performScrollTo().performClick()
        rule.onNodeWithText("General training notes. Notes linked to SOP pages are in Study cards.").assertExists()
        tag("navigation.RUCK").performClick()
        rule.onNodeWithText("Start ruck").assertIsDisplayed()
        rule.onNodeWithTag("input.Distance goal (mi)").assertDoesNotExist()
        capture("refined-ruck-light")
        tap("Edit ruck setup")
        rule.onNodeWithTag("input.Distance goal (mi)").performScrollTo().performTextReplacement("")
        rule.closeKeyboard(rule.activity)
        // Invalid setup must reveal actionable validation and never launch a workout.
        tap("Start ruck")
        rule.onNodeWithTag("input.Distance goal (mi)").assertExists()
        assertNull(repo.state.value.data.activeRuck)
        rule.onNodeWithText("Check the highlighted setup fields below.").assertExists()
        rule.onNodeWithTag("input.Distance goal (mi)").performScrollTo().performTextReplacement("6.2")
        rule.closeKeyboard(rule.activity)
        tap("Close ruck setup")
        rule.onNodeWithTag("input.Distance goal (mi)").assertDoesNotExist()
        repo.appearance(AppearanceMode.DARK)
        rule.waitUntil(10_000) { !repo.state.value.busy && repo.state.value.data.profile.appearance == AppearanceMode.DARK }
        capture("refined-ruck-dark")
    }

}
