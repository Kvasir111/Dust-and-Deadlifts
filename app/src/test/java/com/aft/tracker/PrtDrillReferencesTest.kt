package com.aft.tracker

import org.junit.Assert.*
import org.junit.Test

class PrtDrillReferencesTest {
    @Test fun `conditioning and movement guides preserve current Army drill order`() {
        // ATP 7-22.02 (INCL C1), chapter 5 and chapter 8 contents, checked 2026-12-12.
        val expected = mapOf(
            "cd1" to "Power Jump|V-Up|Mountain Climber|Leg-Tuck and Twist|Single-Leg Push-Up",
            "cd1_mod" to "Power Jump (Modified)|V-Up (Modified)|Mountain Climber (Modified)|Leg-Tuck and Twist (Modified)|Single-Leg Push-Up (Modified)",
            "cd2" to "Turn and Lunge|Supine Bicycle|Half Jack|Swimmer|8-Count T Push-Up",
            "cd3" to "Y Squat|Single-Leg Deadlift|Side-To-Side Knee Lifts|Front Kick Alternate Toe Touch|Tuck Jump|Straddle Run Forward and Backward|Half-Squat Laterals|Frog Jumps Forward and Backward|Alternate ¼-Turn Jump|Alternate Staggered Squat Jump",
            "mmd1" to "Vertical|Lateral|Shuttle Sprint",
            "mmd2" to "Power Skip|Crossover|Crouch Run"
        )
        assertEquals(expected.keys, PrtDrillReferences.guides.map { it.id }.toSet())
        expected.forEach { (id, text) ->
            val guide = FieldManual.guides.single { it.id == id }
            assertEquals(text.split('|').mapIndexed { index, name -> "${index + 1}. $name" }.joinToString("\n"), guide.sections.first().second)
            assertEquals("Drills", guide.category)
            assertTrue(guide.official)
            assertEquals("2026-12-12", guide.reviewed)
            assertTrue(guide.url!!.startsWith(FieldManual.DRILLS + "#page="))
            assertTrue(guide.source.contains("INCL C1"))
        }
        // Adding references must not relabel older content as newly reviewed.
        assertEquals("2026-12-10", FieldManual.guides.single { it.id == "prep" }.reviewed)
    }

    @Test fun `new drills are searchable and bookmarks survive a backup`() {
        assertEquals("mmd2", FieldManual.matching("Crossover", emptySet(), false).single().id)
        assertEquals("cd2", FieldManual.matching("8-Count T", emptySet(), false).single().id)
        assertEquals(2, FieldManual.matching("Military Movement", emptySet(), false).size)
        val data = AppData(manual = ManualPreferences(bookmarks = setOf("guide.mmd2", "guide.cd3")))
        val restored = DataCodec.decode(DataCodec.encode(data))
        assertEquals(data, restored)
        assertEquals(setOf("cd3", "mmd2"), FieldManual.matching("", restored.manual.bookmarks, true).map { it.id }.toSet())
    }
}
