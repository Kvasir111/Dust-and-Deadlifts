package com.aft.tracker

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class WocsStudyFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun tap(text: String) {
        rule.mainClock.advanceTimeBy(5_000)
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("app.snackbar").fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText(text).performScrollTo().performClick()
    }
    private fun capture(name: String) {
        rule.mainClock.advanceTimeBy(5_000)
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("app.snackbar").fetchSemanticsNodes().isEmpty() }
        rule.waitForIdle()
        android.os.SystemClock.sleep(600)
        val image = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(rule.activity.cacheDir, "wocs-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        image.recycle()
    }

    @Test fun personalSopImportValidationReaderAndRecreation() {
        val context = rule.activity.applicationContext
        val sop = WocsSop.BARRACKS
        val file = sop.file(context)
        val before = if (file.exists()) file.readBytes() else null
        try {
            val pdf = android.graphics.pdf.PdfDocument()
            repeat(3) { index ->
                val page = pdf.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(400, 600, index + 1).create())
                page.canvas.drawText("Test SOP page ${index + 1}", 30f, 40f, android.graphics.Paint())
                pdf.finishPage(page)
            }
            val bytes = java.io.ByteArrayOutputStream().use { output -> try { pdf.writeTo(output) } finally { pdf.close() }; output.toByteArray() }
            WocsSopFiles.import(context, sop, bytes.inputStream())
            assertEquals(3, WocsSopFiles.pages(file))
            try {
                WocsSopFiles.import(context, sop, "not a PDF".byteInputStream())
                fail("Invalid PDF must be rejected")
            } catch (_: java.io.IOException) { }
            assertArrayEquals(bytes, file.readBytes())
            assertFalse(file.parentFile!!.listFiles()!!.any { it.name.startsWith("import-") })
            val repo = TrackerRepository.get(rule.activity.application)
            rule.waitUntil(10_000) { !repo.state.value.loading }
            repo.appearance(AppearanceMode.DARK)
            rule.waitUntil(10_000) { repo.state.value.data.profile.appearance == AppearanceMode.DARK && !repo.state.value.busy }
            rule.onNodeWithTag("navigation.MANUAL").performClick()
            rule.onNodeWithTag("manual.section.WOCS").performScrollTo().performClick()
            rule.onNodeWithTag("wocs.sops").performScrollTo().performClick()
            capture("sop-shelf-dark")
            rule.onNodeWithTag("sop.read.BARRACKS").performScrollTo().performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("sop.image").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("sop.page").assertTextEquals("PDF page 1 of 3")
            rule.onNodeWithTag("sop.previous").assertIsNotEnabled()
            rule.onNodeWithTag("sop.next").performScrollTo().performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("sop.image").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("sop.page").assertTextEquals("PDF page 2 of 3")
            rule.onNodeWithTag("sop.bookmark").performScrollTo().performClick()
            rule.onNodeWithTag("sop.bookmark.label").performTextReplacement("Locker layout")
            rule.onNodeWithTag("sop.bookmark.save").performClick()
            rule.waitUntil(10_000) { repo.state.value.data.manual.wocs.documents[sop.name]?.bookmarks == listOf(SopBookmark(1, "Locker layout")) }
            rule.onNodeWithTag("sop.bookmark").performScrollTo().performClick()
            rule.onNodeWithTag("sop.bookmark.label").performTextReplacement("Inspection layout")
            rule.onNodeWithTag("sop.bookmark.save").performClick()
            rule.waitUntil(10_000) { repo.state.value.data.manual.wocs.documents[sop.name]?.bookmarks == listOf(SopBookmark(1, "Inspection layout")) }
            rule.activityRule.scenario.recreate()
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("sop.image").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("sop.page").assertTextEquals("PDF page 2 of 3")
            rule.onNodeWithTag("sop.zoom").performScrollTo().performClick()
            capture("sop-reader-dark")
            rule.onNodeWithTag("sop.tools").performScrollTo().performClick()
            rule.onNodeWithTag("sop.jump").performScrollTo().performTextReplacement("3")
            rule.onNodeWithTag("sop.go").performScrollTo().performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("sop.image").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("sop.page").assertTextEquals("PDF page 3 of 3")
            rule.onNodeWithTag("sop.next").assertIsNotEnabled()
            rule.onNodeWithTag("sop.close").performScrollTo().performClick()
            rule.onNodeWithTag("sop.read.BARRACKS").assertExists()
            repo.appearance(AppearanceMode.LIGHT)
            rule.waitUntil(10_000) { repo.state.value.data.profile.appearance == AppearanceMode.LIGHT && !repo.state.value.busy }
            tap("Read Barracks SOP")
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("sop.image").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("sop.page").assertTextEquals("PDF page 3 of 3")
            rule.onNodeWithTag("sop.bookmarks").performScrollTo().performClick()
            capture("sop-saved-pages")
            rule.onNodeWithTag("sop.saved.1").performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("sop.image").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("sop.page").assertTextEquals("PDF page 2 of 3")
            capture("sop-reader-light")
            rule.onNodeWithTag("sop.bookmark").performScrollTo().performClick()
            rule.onNodeWithTag("sop.bookmark.remove").performClick()
            rule.waitUntil(10_000) { repo.state.value.data.manual.wocs.documents[sop.name]?.bookmarks?.isEmpty() == true }
            rule.onNodeWithTag("sop.close").performScrollTo().performClick()
            rule.onNodeWithTag("wocs.read").performScrollTo().performClick()
            rule.onNodeWithTag("wocs.paragraph.0").assertTextEquals(WocsStudy.definition[0])
        } finally {
            if (before == null) file.delete() else file.writeBytes(before)
        }
    }

    @Test fun spacedRecallSchedulesDueCardsAndPersistsWithoutChangingRecords() {
        val repo = TrackerRepository.get(rule.activity.application)
        rule.waitUntil(10_000) { !repo.state.value.loading && !repo.state.value.busy }
        val original = repo.state.value.data
        repo.wocs { it.copy(recall = emptyMap()) }
        rule.waitUntil(10_000) { repo.state.value.data.manual.wocs.recall.isEmpty() }
        rule.onNodeWithTag("navigation.MANUAL").performClick()
        rule.onNodeWithTag("manual.section.WOCS").performScrollTo().performClick()
        rule.onNodeWithTag("wocs.spaced").performScrollTo().performClick()
        rule.onNodeWithTag("wocs.due").assertTextEquals("6 of 6 sentences due")
        rule.onNodeWithTag("wocs.answer").assertDoesNotExist()
        rule.onNodeWithTag("wocs.grade.NAILED").assertDoesNotExist()
        val grades = listOf(RecallGrade.MISSED, RecallGrade.HESITANT) + List(4) { RecallGrade.NAILED }
        grades.forEachIndexed { index, grade ->
            tap("Reveal sentence")
            if (index == 0) capture("spaced-recall")
            rule.onNodeWithTag("wocs.grade.${grade.name}").performScrollTo().performClick()
            rule.waitUntil(10_000) { repo.state.value.data.manual.wocs.recall.size == index + 1 }
            assertEquals(grade, repo.state.value.data.manual.wocs.recall.getValue(index).grade)
            rule.onNodeWithTag("wocs.due").assertTextEquals("${5 - index} of 6 sentences due")
            if (index == 0) {
                rule.activityRule.scenario.recreate()
                rule.onNodeWithTag("wocs.progress").assertTextEquals("Sentence 2 of 6")
                rule.onNodeWithTag("wocs.answer").assertDoesNotExist()
            }
        }
        rule.onNodeWithText("All caught up").assertExists()
        rule.onNodeWithTag("wocs.nextReview").assertExists()
        capture("spaced-complete")
        val saved = repo.state.value.data.manual.wocs
        assertEquals(saved, DataCodec.decode(File(rule.activity.filesDir, "tracker.json").readText()).manual.wocs)
        rule.onNodeWithTag("navigation.BODY").performClick()
        rule.onNodeWithTag("navigation.MANUAL").performClick()
        rule.onNodeWithTag("wocs.due").assertTextEquals("0 of 6 sentences due")
        rule.onNodeWithTag("wocs.practice").performScrollTo().performClick()
        tap("Reveal sentence")
        assertEquals(saved, repo.state.value.data.manual.wocs)
        assertEquals(original.fitness, repo.state.value.data.fitness)
        assertEquals(original.eventPractice, repo.state.value.data.eventPractice)
        assertEquals(original.rucks, repo.state.value.data.rucks)
        assertEquals(original.body, repo.state.value.data.body)
        repo.wocs { original.manual.wocs }
        rule.waitUntil(10_000) { repo.state.value.data.manual.wocs == original.manual.wocs }
    }

    @Test fun readRecallHideHintsNavigationAndRecreation() {
        val repo = TrackerRepository.get(rule.activity.application)
        rule.waitUntil(10_000) { !repo.state.value.loading }
        val original = repo.state.value.data
        rule.onNodeWithTag("navigation.MANUAL").performClick()
        rule.onNodeWithTag("manual.section.WOCS").performScrollTo().performClick()
        WocsStudy.definition.forEachIndexed { index, text -> rule.onNodeWithTag("wocs.paragraph.$index").assertTextEquals(text) }
        capture("read-dark")
        tap("Bookmark definition")
        rule.waitUntil(10_000) { "guide.${WocsStudy.GUIDE_ID}" in repo.state.value.data.manual.bookmarks }
        tap("Practice recall")
        rule.onNodeWithTag("wocs.progress").assertTextEquals("Sentence 1 of 6")
        rule.onNodeWithTag("wocs.previous").assertIsNotEnabled()
        rule.onNodeWithTag("wocs.answer").assertDoesNotExist()
        rule.onNodeWithText(WocsStudy.definition[0]).assertDoesNotExist()
        tap("Show opening words")
        rule.onNodeWithTag("wocs.hint").assertTextEquals("The Army WO is…")
        tap("Reveal sentence")
        rule.onNodeWithTag("wocs.answer").assertTextEquals(WocsStudy.definition[0])
        tap("Hide sentence")
        rule.onNodeWithTag("wocs.answer").assertDoesNotExist()
        tap("Next")
        rule.onNodeWithTag("wocs.hint").assertDoesNotExist()
        rule.onNodeWithTag("wocs.progress").assertTextEquals("Sentence 2 of 6")
        tap("Reveal sentence")
        rule.activityRule.scenario.recreate()
        rule.onNodeWithTag("wocs.answer").assertTextEquals(WocsStudy.definition[1])
        rule.onNodeWithTag("navigation.BODY").performClick()
        rule.onNodeWithTag("navigation.MANUAL").performClick()
        rule.onNodeWithTag("wocs.answer").assertTextEquals(WocsStudy.definition[1])
        capture("practice-dark")
        for (index in 2..WocsStudy.definition.lastIndex) {
            tap("Next")
            rule.onNodeWithTag("wocs.answer").assertDoesNotExist()
            tap("Reveal sentence")
            rule.onNodeWithTag("wocs.answer").assertTextEquals(WocsStudy.definition[index])
        }
        rule.onNodeWithTag("wocs.next").assertIsNotEnabled()
        tap("Start over")
        rule.onNodeWithTag("wocs.progress").assertTextEquals("Sentence 1 of 6")
        rule.onNodeWithTag("wocs.answer").assertDoesNotExist()
        tap("Guides")
        rule.onNodeWithTag("manual.search").performTextReplacement("unified land operations")
        rule.runOnUiThread {
            androidx.core.view.WindowCompat.getInsetsController(rule.activity.window, rule.activity.window.decorView)
                .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        }
        android.os.SystemClock.sleep(700)
        rule.onNodeWithTag("manual.guide.${WocsStudy.GUIDE_ID}").performScrollTo()
        rule.waitForIdle()
        android.os.SystemClock.sleep(350)
        rule.onNodeWithTag("manual.guide.${WocsStudy.GUIDE_ID}").performClick()
        rule.onNodeWithTag("wocs.paragraph.0").assertTextEquals(WocsStudy.definition[0])
        tap("Back to guides")
        rule.onNodeWithTag("manual.section.WOCS").performScrollTo().performClick()
        repo.appearance(AppearanceMode.LIGHT)
        rule.waitUntil(10_000) { repo.state.value.data.profile.appearance == AppearanceMode.LIGHT && !repo.state.value.busy }
        tap("Read definition")
        rule.onNodeWithTag("wocs.paragraph.0").performScrollTo()
        capture("read-light")
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun shell(command: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes().toString(Charsets.UTF_8).trim() }
        val scale = shell("settings get system font_scale")
        try {
            shell("settings put system font_scale 2.0")
            android.os.SystemClock.sleep(700)
            tap("Practice recall")
            tap("Reveal sentence")
            rule.onNodeWithTag("wocs.answer").performScrollTo().assertTextEquals(WocsStudy.definition[0])
            capture("practice-large-text")
            tap("Next")
            rule.onNodeWithTag("wocs.progress").assertTextEquals("Sentence 2 of 6")
        } finally { shell("settings put system font_scale $scale") }
        assertEquals(original.fitness, repo.state.value.data.fitness)
        assertEquals(original.eventPractice, repo.state.value.data.eventPractice)
        assertEquals(original.rucks, repo.state.value.data.rucks)
        assertEquals(original.body, repo.state.value.data.body)
    }
}
