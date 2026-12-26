package com.aft.tracker

import org.junit.Assert.*
import org.junit.Test

class DataCodecTest {
    private val data = AppData(
        Profile(31, Standard.GENERAL_FEMALE, true),
        listOf(FitnessRecord(id = "test", date = "2025-06-01", age = 27, standard = Standard.COMBAT, results = listOf(340,58,89,220,802), notes = "Practice\nTest")),
        listOf(BodyRecord(id = "body", date = "2025-06-02", heightInches = 70.0, waistInches = 35.0, bodyFatPercent = 18.5))
    )

    @Test fun `backup restores notes units null values and historical standard`() {
        assertEquals(data, DataCodec.decode(DataCodec.encode(data)))
        assertEquals(AppData(), DataCodec.decode(DataCodec.encode(AppData())))
    }

    @Test fun `appearance round trips and older backups default to automatic`() {
        AppearanceMode.entries.forEach { mode ->
            val saved = data.copy(profile = data.profile.copy(appearance = mode))
            assertEquals(saved, DataCodec.decode(DataCodec.encode(saved)))
        }
        val legacy = org.json.JSONObject(DataCodec.encode(data)).apply { getJSONObject("profile").remove("appearance") }.toString()
        assertEquals(AppearanceMode.AUTOMATIC, DataCodec.decode(legacy).profile.appearance)
    }

    @Test fun `explicit appearance overrides both device modes`() {
        listOf(false, true).forEach { deviceDark ->
            assertFalse(AppearanceMode.LIGHT.isDark(deviceDark))
            assertTrue(AppearanceMode.DARK.isDark(deviceDark))
            assertEquals(deviceDark, AppearanceMode.AUTOMATIC.isDark(deviceDark))
        }
    }

    @Test fun `invalid backups fail validation before replacement`() {
        val good = DataCodec.encode(data)
        listOf("{}", "not json", org.json.JSONObject(good).put("schemaVersion", DataCodec.SCHEMA + 1).toString(),
            good.replace("2025-06-02", "2999-06-02"), good.replace("\"heightInches\": 70", "\"heightInches\": 0"),
            good.replace("AFT 2025-06-01", "unknown table"), good.replace("\"body\"", "\"test\""))
            .forEach { text -> assertTrue("Rejected invalid backup", runCatching { DataCodec.decode(text) }.isFailure) }
    }
}
