package com.aft.tracker

import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PersonalToolsTest {
    private val link = PdfStudyLink(WocsSop.WOC, "a".repeat(64), 123)
    private val card = StudyCard("card", "deck", "What is the answer?", "The answer", link)
    private val tools = PersonalTools(listOf(TargetDate("Next AFT", "2027-01-01", "target")), decks = listOf(StudyDeck("deck", "Course")), cards = listOf(card), pdfNotes = listOf(PdfStudyNote("note", link, "Check this page")))
    private val now = 1_800_000_000_000L
    @Test fun `multiple named targets survive backup with exact SOP source and study schedules`() {
        val personal = tools.copy(targets = tools.targets + TargetDate("Course", "2027-02-01", "course")).rateCard(card, RecallGrade.NAILED, now)
        val data = AppData(personal = personal)
        assertEquals(data, DataCodec.decode(DataCodec.encode(data)))
        assertEquals(10, JSONObject(DataCodec.encode(data)).getInt("schemaVersion"))
        assertEquals(3 * WocsProgress.DAY, personal.cards.single().progress!!.dueAt - now)
    }
    @Test fun `schemas one through eight default personal tools and retain original records`() {
        val data = AppData(body = listOf(BodyRecord(id = "body", date = "2026-01-01", heightInches = 70.0, waistInches = 34.0)))
        for (version in 1..8) {
            val old = JSONObject(DataCodec.encode(data)).put("schemaVersion", version).apply { remove("personal"); getJSONObject("training").remove("lastBackupFingerprint") }
            assertEquals(data, DataCodec.decode(old.toString()))
        }
    }
    @Test fun `invalid incomplete and dangling study imports are rejected`() {
        val json = JSONObject(DataCodec.encode(AppData(personal = tools)))
        val mutations: List<(JSONObject) -> Unit> = listOf(
            { it.remove("personal") },
            { it.getJSONObject("personal").remove("cards") },
            { it.getJSONObject("personal").getJSONArray("cards").getJSONObject(0).put("deckId", "missing") },
            { it.getJSONObject("personal").getJSONArray("cards").getJSONObject(0).put("answer", "") },
            { it.getJSONObject("personal").getJSONArray("pdfNotes").getJSONObject(0).getJSONObject("source").put("fingerprint", "bad") },
            { it.getJSONObject("personal").getJSONArray("targets").getJSONObject(0).put("date", "2027-02-30") },
            { it.getJSONObject("personal").put("eventGoal", 101) },
            { it.getJSONObject("personal").getJSONArray("decks").put(JSONObject().put("id", "deck").put("name", "Duplicate")) }
        )
        mutations.forEach { change -> val broken = JSONObject(json.toString()); change(broken); assertTrue(runCatching { DataCodec.decode(broken.toString()) }.isFailure) }
    }
    @Test fun `card edits preserve IDs but reset schedule only for changed content`() {
        val rated = tools.rateCard(card, RecallGrade.HESITANT, now)
        val original = rated.cards.single()
        assertEquals(original.progress, rated.saveCard(original.copy(source = null)).cards.single().progress)
        assertNull(rated.saveCard(original.copy(answer = "Changed")).cards.single().progress)
        assertEquals("card", rated.saveCard(original.copy(question = "New question")).cards.single().id)
        assertEquals(0, rated.deleteDeck("deck").cards.size)
        assertEquals(tools.pdfNotes, rated.deleteDeck("deck").pdfNotes)
    }
    @Test fun `duplicate and stale ratings cannot overwrite a newer schedule or edit`() {
        val rated = tools.rateCard(card, RecallGrade.MISSED, now)
        assertEquals(rated, rated.rateCard(card, RecallGrade.NAILED, now))
        assertTrue(rated.dueCards(now).isEmpty())
        assertEquals(1, rated.dueCards(now + 10 * 60_000).size)
        val edited = tools.saveCard(card.copy(answer = "Different"))
        assertEquals(edited, edited.rateCard(card, RecallGrade.NAILED, now))
    }
    @Test fun `target day boundaries use calendar dates including leap days and past targets`() {
        val target = TargetDate("Leap", "2028-02-29")
        assertEquals(1, target.daysRemaining(LocalDate.of(2028, 2, 28)))
        assertEquals(0, target.daysRemaining(LocalDate.of(2028, 2, 29)))
        assertEquals(-1, target.daysRemaining(LocalDate.of(2028, 3, 1)))
    }
    @Test fun `record merge preserves local personal tools and replacement restores incoming tools`() {
        val local = AppData(personal = tools)
        assertEquals(tools, mergeRecords(local, AppData()).data.personal)
        assertEquals(tools, DataCodec.decode(DataCodec.encode(local)).personal)
        assertEquals(tools, restoreDeleted(local, RecordBatch()).personal)
    }
}
