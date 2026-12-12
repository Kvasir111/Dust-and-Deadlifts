package com.aft.tracker

import org.junit.Assert.*
import org.junit.Test

class WocsStudyTest {
    @Test fun `definition preserves exact class wording and paragraph order`() {
        val reference = """
            The Army WO is a technical expert, combat leader, trainer, and advisor.

            Through assignment experience, training, and education, the WO administers, manages, maintains, operates, and integrates Army systems and equipment across unified land operations.

            WOs are innovative integrators of emerging technologies, dynamic teachers, confident warfighters, and developers of specialized teams of Soldiers.

            They support a wide range of Army missions throughout their career.

            WOs in the Army are accessed with specific levels of technical ability.

            They refine their technical expertise and develop leadership and management skills through tiered, progressive assignments and education.
        """.trimIndent()
        assertEquals(reference, WocsStudy.definition.joinToString("\n\n"))
        assertEquals(6, WocsStudy.definition.size)
        assertEquals(WocsStudy.definition.size, WocsStudy.cues.size)
    }

    @Test fun `class reference is searchable and bookmarkable without an invented source URL`() {
        val guide = FieldManual.guides.single { it.id == WocsStudy.GUIDE_ID }
        assertEquals("WOCS", guide.category)
        assertFalse(guide.official)
        assertNull(guide.url)
        assertEquals(listOf(guide), FieldManual.matching("unified land operations", emptySet(), false))
        assertEquals(listOf(guide), FieldManual.matching("WOCS", emptySet(), false))
        assertEquals(listOf(guide), FieldManual.matching("", setOf("guide.${WocsStudy.GUIDE_ID}"), true))
        val data = AppData(manual = ManualPreferences(bookmarks = setOf("guide.${WocsStudy.GUIDE_ID}")))
        assertEquals(data, DataCodec.decode(DataCodec.encode(data)))
    }
}
