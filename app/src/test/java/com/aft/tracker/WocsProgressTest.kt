package com.aft.tracker

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WocsProgressTest {
    private val now = 1_800_000_000_000L
    private val hash = "a".repeat(64)
    private val other = "b".repeat(64)

    @Test fun `missed and hesitant cards return sooner with exact due boundaries`() {
        val initial = WocsProgress()
        assertEquals((0..5).toList(), initial.due(now))
        val missed = initial.rate(0, RecallGrade.MISSED, now, 0)
        assertEquals(now + 600_000, missed.recall.getValue(0).dueAt)
        assertFalse(0 in missed.due(now + 599_999))
        assertTrue(0 in missed.due(now + 600_000))
        val hesitant = initial.rate(1, RecallGrade.HESITANT, now, 0)
        assertEquals(now + WocsProgress.DAY, hesitant.recall.getValue(1).dueAt)
        assertEquals(0, hesitant.recall.getValue(1).confidentStreak)
    }

    @Test fun `confident intervals grow and weak ratings reset their streak`() {
        var progress = WocsProgress()
        var time = now
        listOf(3, 7, 14, 30, 60, 90, 90).forEachIndexed { index, days ->
            progress = progress.rate(0, RecallGrade.NAILED, time, index)
            assertEquals(time + days * WocsProgress.DAY, progress.recall.getValue(0).dueAt)
            time = progress.recall.getValue(0).dueAt
        }
        progress = progress.rate(0, RecallGrade.HESITANT, time, 7)
        assertEquals(0, progress.recall.getValue(0).confidentStreak)
        time = progress.recall.getValue(0).dueAt
        progress = progress.rate(0, RecallGrade.NAILED, time, 8)
        assertEquals(1, progress.recall.getValue(0).confidentStreak)
        assertEquals(time + 3 * WocsProgress.DAY, progress.recall.getValue(0).dueAt)
    }

    @Test fun `duplicate stale and early ratings do not advance a schedule`() {
        val rated = WocsProgress().rate(0, RecallGrade.NAILED, now, 0)
        assertEquals(rated, rated.rate(0, RecallGrade.NAILED, now, 0))
        assertEquals(rated, rated.rate(0, RecallGrade.MISSED, now + 1, 1))
        assertEquals(listOf(1, 2, 3, 4, 5), rated.due(now))
    }

    @Test fun `page labels can be edited and removed without losing reading position`() {
        val saved = WocsProgress().page(WocsSop.WOC, hash, 54).bookmark(WocsSop.WOC, hash, 12, " Locker layout ")
        assertEquals(listOf(SopBookmark(12, "Locker layout")), saved.document(WocsSop.WOC, hash).bookmarks)
        val edited = saved.bookmark(WocsSop.WOC, hash, 12, "Morning setup")
        assertEquals(54, edited.document(WocsSop.WOC, hash).page)
        assertEquals(listOf(SopBookmark(12, "Morning setup")), edited.document(WocsSop.WOC, hash).bookmarks)
        assertTrue(edited.bookmark(WocsSop.WOC, hash, 12, null).document(WocsSop.WOC, hash).bookmarks.isEmpty())
        assertEquals(SopReading(other), saved.document(WocsSop.WOC, other))
        val replaced = saved.page(WocsSop.WOC, other, 0)
        assertTrue(replaced.document(WocsSop.WOC, other).bookmarks.isEmpty())
    }

    @Test fun `current schema backs up study state with records and preserves local state on merge`() {
        val progress = WocsProgress().rate(2, RecallGrade.MISSED, now, 0)
            .page(WocsSop.BARRACKS, hash, 6).bookmark(WocsSop.BARRACKS, hash, 4, "Inspection")
        val original = AppData(manual = ManualPreferences(notes = "Keep my notes", wocs = progress),
            body = listOf(BodyRecord(id = "body", date = "2026-01-01", heightInches = 70.0, waistInches = 34.0)))
        assertEquals(10, JSONObject(DataCodec.encode(original)).getInt("schemaVersion"))
        assertEquals(original, DataCodec.decode(DataCodec.encode(original)))
        assertEquals(progress, mergeRecords(original, AppData()).data.manual.wocs)
        val old = JSONObject(DataCodec.encode(original)).put("schemaVersion", 7)
        old.getJSONObject("manual").remove("wocs")
        assertEquals(original.copy(manual = original.manual.copy(wocs = WocsProgress())), DataCodec.decode(old.toString()))
    }

    @Test fun `incomplete and malformed study backups are rejected`() {
        val valid = JSONObject(DataCodec.encode(AppData(manual = ManualPreferences(wocs = WocsProgress()
            .rate(0, RecallGrade.NAILED, now, 0).page(WocsSop.WOC, hash, 1).bookmark(WocsSop.WOC, hash, 0, "Cover")))))
        val cases: List<(JSONObject) -> Unit> = listOf(
            { it.getJSONObject("manual").remove("wocs") },
            { it.getJSONObject("manual").getJSONObject("wocs").remove("recall") },
            { it.getJSONObject("manual").getJSONObject("wocs").getJSONObject("recall").getJSONObject("0").put("dueAt", now - 1) },
            { it.getJSONObject("manual").getJSONObject("wocs").getJSONObject("recall").getJSONObject("0").put("confidentStreak", 0) },
            { it.getJSONObject("manual").getJSONObject("wocs").getJSONObject("documents").getJSONObject("WOC").put("fingerprint", "fake") },
            { it.getJSONObject("manual").getJSONObject("wocs").getJSONObject("documents").getJSONObject("WOC").put("page", -1) },
            { it.getJSONObject("manual").getJSONObject("wocs").getJSONObject("documents").getJSONObject("WOC").getJSONArray("bookmarks").put(JSONObject().put("page", 0).put("label", "duplicate")) }
        )
        cases.forEachIndexed { index, mutate ->
            val changed = JSONObject(valid.toString()).also(mutate)
            try { DataCodec.decode(changed.toString()); fail("Accepted malformed study case $index") } catch (_: Exception) { }
        }
    }
}
