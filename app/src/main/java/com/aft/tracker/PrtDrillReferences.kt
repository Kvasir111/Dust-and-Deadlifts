package com.aft.tracker

/** Drill order cross-checked against the APD copy of ATP 7-22.02 (INCL C1). */
internal object PrtDrillReferences {
    private fun drill(id: String, title: String, summary: String, exercises: List<String>, chapter: Int,
        printedPage: String, pdfPage: Int, context: String): ManualGuide = ManualGuide(
        id, title, "Drills", "PRT · $summary",
        listOf(
            "Drill order" to exercises.mapIndexed { index, name -> "${index + 1}. $name" }.joinToString("\n"),
            "Use the reference" to context,
            "Execution" to "Open the original source for starting positions, cadence, counts, repetitions, distances and modifications. Follow your unit's session instructions.",
            "Find it in the manual" to "ATP 7-22.02 (INCL C1), chapter $chapter, starting at printed page $printedPage (PDF page $pdfPage, including front matter)."
        ), "ATP 7-22.02 (INCL C1) · chapter $chapter", "${FieldManual.DRILLS}#page=$pdfPage", official = true, reviewed = "2026-12-12"
    )

    val guides = listOf(
        drill("cd1", "Conditioning Drill 1 (CD1)", "Five-exercise conditioning sequence.",
            listOf("Power Jump", "V-Up", "Mountain Climber", "Leg-Tuck and Twist", "Single-Leg Push-Up"), 5, "5-1", 71,
            "Chapter 5 covers the standard CD1 sequence and its separate modified alternatives."),
        drill("cd1_mod", "Conditioning Drill 1 — Modified (CD1 MOD)", "Modified alternatives to CD1.",
            listOf("Power Jump (Modified)", "V-Up (Modified)", "Mountain Climber (Modified)", "Leg-Tuck and Twist (Modified)", "Single-Leg Push-Up (Modified)"), 5, "5-5", 75,
            "These are the named modified exercises in chapter 5. Use the source's movement limits and your instructor's guidance when selecting an alternative."),
        drill("cd2", "Conditioning Drill 2 (CD2)", "Five-exercise conditioning sequence.",
            listOf("Turn and Lunge", "Supine Bicycle", "Half Jack", "Swimmer", "8-Count T Push-Up"), 5, "5-9", 79,
            "Keep this sequence separate from CD1; chapter 5 provides the execution details for each movement."),
        drill("cd3", "Conditioning Drill 3 (CD3)", "Ten-exercise advanced conditioning sequence.",
            listOf("Y Squat", "Single-Leg Deadlift", "Side-To-Side Knee Lifts", "Front Kick Alternate Toe Touch", "Tuck Jump",
                "Straddle Run Forward and Backward", "Half-Squat Laterals", "Frog Jumps Forward and Backward", "Alternate ¼-Turn Jump", "Alternate Staggered Squat Jump"), 5, "5-13", 83,
            "CD3 adds more demanding jumping, landing and direction changes. Review the progression guidance in chapter 5 before using it in a session."),
        drill("mmd1", "Military Movement Drill 1 (MMD1)", "Three-movement preparation drill.",
            listOf("Vertical", "Lateral", "Shuttle Sprint"), 8, "8-1", 125,
            "Chapter 8 describes preparation for more vigorous endurance and mobility work. Use its formation, spacing and movement instructions."),
        drill("mmd2", "Military Movement Drill 2 (MMD2)", "Three-movement preparation drill.",
            listOf("Power Skip", "Crossover", "Crouch Run"), 8, "8-3", 127,
            "Chapter 8 describes preparation for plyometric and multi-directional activities. Read the execution and progression guidance before conducting the drill.")
    )
}
