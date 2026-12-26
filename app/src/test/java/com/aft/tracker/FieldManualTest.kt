package com.aft.tracker

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FieldManualTest {
    private val saved = ManualPreferences(bookmarks = setOf("guide.prep", "program.army_aft"), notes = "Course notes\n48 lb as directed", checklists = defaultManualChecklists().toMutableMap().apply {
        put("ruck", listOf(ManualCheckItem("custom", "My packing list", true)))
    })

    @Test fun `manual data round trips with fitness history and recovery backups`() {
        val original = AppData(manual = saved, body = listOf(BodyRecord(id = "body", date = "2026-01-01", heightInches = 70.0, waistInches = 34.0)))
        assertEquals(original, DataCodec.decode(DataCodec.encode(original)))
        assertEquals(10, JSONObject(DataCodec.encode(original)).getInt("schemaVersion"))
    }

    @Test fun `schemas one through six migrate without changing records`() {
        for (version in 1..6) {
            val json = JSONObject(DataCodec.encode(AppData())).put("schemaVersion", version).apply { remove("manual") }
            assertEquals(AppData(), DataCodec.decode(json.toString()))
        }
    }

    @Test fun `invalid manual data is rejected before import`() {
        val valid = JSONObject(DataCodec.encode(AppData(manual = saved)))
        val invalid = listOf(
            JSONObject(valid.toString()).apply { remove("manual") },
            JSONObject(valid.toString()).apply { getJSONObject("manual").put("notes", "x".repeat(20001)) },
            JSONObject(valid.toString()).apply { getJSONObject("manual").getJSONArray("bookmarks").put("guide.prep") },
            JSONObject(valid.toString()).apply { getJSONObject("manual").getJSONObject("checklists").remove("ruck") },
            JSONObject(valid.toString()).apply { getJSONObject("manual").getJSONObject("checklists").getJSONArray("ruck").put(JSONObject().put("id", "custom").put("text", "Duplicate").put("checked", false)) }
        )
        invalid.forEach { assertTrue(runCatching { DataCodec.decode(it.toString()) }.isFailure) }
    }

    @Test fun `merge preserves local manual while replacement restores imported manual`() {
        val current = AppData(manual = saved)
        val imported = AppData(manual = ManualPreferences(notes = "Imported"))
        assertEquals(saved, mergeRecords(current, imported).data.manual)
        assertEquals("Imported", DataCodec.decode(DataCodec.encode(imported)).manual.notes)
        assertEquals(saved, restoreDeleted(current, RecordBatch()).manual)
    }

    @Test fun `four mile forty minute plan converts both units and finishes exact splits`() {
        val result = requireNotNull(calculatePace(4.0, DistanceUnit.MILES, 2400.0))
        assertEquals(600.0, result.pace(DistanceUnit.MILES), 0.000001)
        assertEquals(372.822715, result.pace(DistanceUnit.KILOMETERS), 0.00001)
        assertEquals(listOf(600L, 1200L, 1800L, 2400L), result.splits(DistanceUnit.MILES).map { it.seconds })
        val km = result.splits(DistanceUnit.KILOMETERS)
        assertEquals(7, km.size)
        assertEquals(2400L, km.last().seconds)
        assertEquals(6.437376, km.last().distance, 0.000001)
    }

    @Test fun `ruck pace solver includes fractional finish without duplicate final split`() {
        val ruck = requireNotNull(calculatePace(6.2, DistanceUnit.MILES, 6300.0))
        assertEquals(7, ruck.splits(DistanceUnit.MILES).size)
        assertEquals(6300L, ruck.splits(DistanceUnit.MILES).last().seconds)
        val pace = requireNotNull(calculatePace(4.0, DistanceUnit.MILES, 600.0, true))
        assertEquals(2400.0, pace.seconds, 0.0)
        assertEquals(4, pace.splits(DistanceUnit.MILES).size)
    }

    @Test fun `pace parser and solver reject invalid nonfinite and oversized inputs`() {
        listOf("0:00", "1:60", "-1:00", "text", "169:00:00").forEach { assertNull(parseManualTime(it)) }
        assertEquals(6300L, parseManualTime("1:45:00"))
        assertEquals(2400L, parseManualTime("40:00"))
        listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY, 101.0).forEach { assertNull(calculatePace(it, DistanceUnit.MILES, 2400.0)) }
        assertNull(calculatePace(4.0, DistanceUnit.MILES, Double.NaN))
        assertNull(calculatePace(100.0, DistanceUnit.MILES, 604800.0, true))
    }

    @Test fun `offline guide search finds exercises and respects bookmarks`() {
        assertEquals(listOf("recovery"), FieldManual.matching("hamstring", emptySet(), false).map { it.id })
        assertEquals(listOf("prep"), FieldManual.matching("", setOf("guide.prep"), true).map { it.id })
        assertTrue(FieldManual.matching("unmatched", emptySet(), false).isEmpty())
        assertEquals(10, FieldManual.preparation.size)
        assertEquals(8, FieldManual.recovery.size)
        assertEquals("Hamstring Stretch", FieldManual.recovery.last())
    }
}
