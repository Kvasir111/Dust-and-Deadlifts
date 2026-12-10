package com.aft.tracker

/** Curated links and original summaries only; publishers retain their full training programs. */
internal enum class TrainingFocus(val label: String) {
    STRENGTH("Strength"), RUCK("Rucking"), RUN("Running"), AFT("AFT prep")
}

internal enum class ResourceAccess(val label: String, val hasFreeContent: Boolean) {
    FREE("Free", true), PAID("Paid", false), FREE_SCHEDULE("Free schedule · paid extras", true)
}

internal data class TrainingResource(
    val id: String, val title: String, val provider: String, val kind: String,
    val access: ResourceAccess, val focus: Set<TrainingFocus>, val summary: String,
    val fit: String, val selection: String, val url: String
)

internal object TrainingResources {
    const val REVIEWED = "2026-12-09"
    val all = listOf(
        TrainingResource("army_aft", "Army AFT event preparation", "U.S. Army", "Official guide",
            ResourceAccess.FREE, setOf(TrainingFocus.AFT),
            "Event technique, training videos and current test guidance from the Army.",
            "Start here for the five-event AFT. This is an event reference, not a week-by-week training plan. Older ACFT plans include a standing power throw and different scoring; use current AFT guidance for test requirements.",
            "Primary Army source for event execution and test requirements.", "https://www.army.mil/aft/"),
        TrainingResource("tactical_barbell", "Tactical Barbell", "Tactical Barbell · K. Black", "Book-based system",
            ResourceAccess.PAID, setOf(TrainingFocus.STRENGTH, TrainingFocus.RUN),
            "Strength and conditioning templates for athletes balancing lifting with operational fitness.",
            "For a structured strength-and-conditioning approach with gym access. The publisher explains the strength and conditioning books separately; check which books and equipment your chosen template needs. This is not an AFT-specific plan.",
            "The author's own description explains how the strength and conditioning components fit together.", "https://www.tacticalbarbell.com/about/"),
        TrainingResource("hprc_ruck", "Build your rucking foundation", "HPRC · CHAMP / Uniformed Services University", "Evidence-informed guide",
            ResourceAccess.FREE, setOf(TrainingFocus.RUCK, TrainingFocus.STRENGTH),
            "Load carriage guidance covering strength, conditioning, recovery and pack setup.",
            "A starting reference before choosing a ruck block. It explains how the demands of loaded movement fit with other training; it is not a timed-ruck schedule.",
            "Military human-performance guidance with linked supporting references.", "https://www.hprc-online.org/physical-fitness/training-performance/load-carriage-strategies-improve-military-fitness"),
        TrainingResource("mti_ruck", "Rucking Improvement Training Plan", "Mountain Tactical Institute", "Structured program",
            ResourceAccess.PAID, setOf(TrainingFocus.RUCK, TrainingFocus.STRENGTH),
            "Assessment-based training blocks for short, moderate and longer ruck performance.",
            "For a dedicated ruck improvement block. Review the publisher's entry assessments, schedule, equipment and load before buying. Its training loads and distances are not your WOCS course requirements.",
            "A specialist coaching provider publishes explicit ruck goals and assessment-based progressions.", "https://mtntactical.com/shop/ruck-improvement-program/"),
        TrainingResource("mti_aft", "Army Fitness Test Training Plan", "Mountain Tactical Institute", "Structured program",
            ResourceAccess.PAID, setOf(TrainingFocus.AFT, TrainingFocus.STRENGTH, TrainingFocus.RUN),
            "Event-focused programming for the five-event AFT, with assessment-based strength and running work.",
            "For a focused test-preparation block with access to AFT equipment. Check the publisher's current prerequisites, schedule and sample sessions. Use the Army source for test rules and your current scoring standard.",
            "The publisher explicitly identifies the five AFT events and provides sample training sessions.", "https://mtntactical.com/shop/army-fitness-test-aft-training-plan/"),
        TrainingResource("higdon_novice", "8K Novice", "Hal Higdon", "8-week program",
            ResourceAccess.FREE_SCHEDULE, setOf(TrainingFocus.RUN),
            "A gradual running plan for building endurance toward a distance just beyond four miles.",
            "For runners with some jogging or walking experience. Read the starting requirements first. An 8K plan builds distance; it does not guarantee a 40-minute four-mile result. The web schedule is free; interactive options cost extra.",
            "The running author's original schedule, with an explicit starting level and recovery days.", "https://www.halhigdon.com/training-programs/8k-training/novice-8k/"),
        TrainingResource("higdon_intermediate", "8K Intermediate", "Hal Higdon", "8-week program",
            ResourceAccess.FREE_SCHEDULE, setOf(TrainingFocus.RUN),
            "A performance-focused running block for runners with an established mileage base.",
            "For experienced runners already training regularly. The author describes a starting base of about 15–25 miles per week. Review the full workload before adding it to unit PT, rucking or lifting. Interactive options cost extra.",
            "The author's original plan includes a defined training base; it is a progression option rather than a beginner default.", "https://www.halhigdon.com/training-programs/8k-training/intermediate-8k/")
    )

    fun matching(focus: TrainingFocus?, freeOnly: Boolean) = all.filter {
        (focus == null || focus in it.focus) && (!freeOnly || it.access.hasFreeContent)
    }
}
