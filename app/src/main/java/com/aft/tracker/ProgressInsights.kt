package com.aft.tracker

import java.time.LocalDate

internal data class AftWeakPoint(val event: Event, val result: Int, val points: Int, val passingResult: Int?, val goalResult: Int?, val date: String, val source: String)
internal val AppData.planningStandard get() = if (training.course.combatAft) Standard.COMBAT else profile.standard
internal fun aftWeakPoints(data: AppData, table: ScoreTable): List<AftWeakPoint> {
    val standard = if (data.training.course.combatAft) Standard.COMBAT else data.profile.standard
    return Event.entries.mapNotNull { event ->
        // Use the latest observation, but rescore raw performance for the user's current planning context.
        val full = data.fitness.withIndex().maxWithOrNull(compareBy<IndexedValue<FitnessRecord>> { it.value.date }.thenBy { it.index })?.value
        val practice = data.eventPractice.withIndex().filter { it.value.event == event }.maxWithOrNull(compareBy<IndexedValue<EventPractice>> { it.value.date }.thenBy { it.index })?.value
        val fromPractice = practice != null && (full == null || practice.date > full.date)
        val result = if (fromPractice) practice.result else full?.results?.get(event.ordinal) ?: return@mapNotNull null
        AftWeakPoint(event, result, table.points(event, result, data.profile.age, standard),
            table.resultForPoints(event, 60, data.profile.age, standard), table.resultForPoints(event, data.personal.eventGoal, data.profile.age, standard),
            if (fromPractice) practice.date else full!!.date, if (fromPractice) "Individual practice" else "Complete AFT")
    }.sortedWith(compareBy<AftWeakPoint> { it.points >= 60 }.thenBy { it.points }.thenBy { it.event.ordinal })
}
internal fun eventResult(event: Event, value: Int) = if (event.timed) formatTime(value) else "$value ${if (event == Event.HRP && value == 1) "rep" else event.unit}"
internal fun eventChange(event: Event, result: Int, target: Int): String {
    val change = if (event.lowerIsBetter) result - target else target - result
    if (change <= 0) return "Target met"
    return if (event.lowerIsBetter) "Cut ${formatTime(change)}" else "Add ${eventResult(event, change)}"
}

internal enum class MilestoneDirection { HIGHER, LOWER, NEUTRAL }
internal fun milestoneDirection(category: TrendCategory, key: String): MilestoneDirection = when (category) {
    TrendCategory.AFT, TrendCategory.PRACTICE -> if (key.startsWith("raw.") && Event.valueOf(key.substringAfter('.')).lowerIsBetter) MilestoneDirection.LOWER else MilestoneDirection.HIGHER
    TrendCategory.RUN -> MilestoneDirection.LOWER
    TrendCategory.RUCK -> if (key == "pace") MilestoneDirection.LOWER else MilestoneDirection.NEUTRAL
    TrendCategory.BODY -> MilestoneDirection.NEUTRAL
}
internal data class MilestoneComparison(val first: TrendPoint, val latest: TrendPoint, val best: TrendPoint?, val baseline30: TrendPoint?, val baseline90: TrendPoint?)
internal fun milestoneComparison(points: List<TrendPoint>, direction: MilestoneDirection, today: LocalDate = LocalDate.now()): MilestoneComparison? {
    val ordered = points.sortedWith(compareBy<TrendPoint> { it.timestamp }.thenBy { it.id })
    if (ordered.isEmpty()) return null
    fun baseline(days: Long): TrendPoint? = ordered.lastOrNull { !LocalDate.parse(trendDate(it.timestamp)).isAfter(today.minusDays(days)) }
        ?.takeIf { it.id != ordered.last().id }
    return MilestoneComparison(ordered.first(), ordered.last(), when (direction) {
        MilestoneDirection.HIGHER -> ordered.maxByOrNull { it.value }
        MilestoneDirection.LOWER -> ordered.minByOrNull { it.value }
        MilestoneDirection.NEUTRAL -> null
    }, baseline(30), baseline(90))
}
