package com.aft.tracker

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.ceil

internal enum class ReadinessStatus(val label: String) {
    MET("Target met"), BELOW("Needs work"), STALE("Result too old"), MISSING("No result")
}

internal data class ReadinessItem(
    val title: String,
    val target: String,
    val status: ReadinessStatus,
    val date: LocalDate? = null,
    val result: String = "",
    val feedback: List<String> = emptyList(),
    val source: String = ""
)

/** Latest attempts, not best results. Current course requirements are applied to saved history. */
internal fun readiness(data: AppData, table: ScoreTable, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<ReadinessItem> {
    val course = data.training.course
    val days = data.training.readinessDays
    fun allowed(type: EventType) = type == EventType.RECORD || data.training.readinessIncludePractice && type == EventType.PRACTICE
    fun date(timestamp: Long) = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate()
    fun status(day: LocalDate, passes: Boolean) = when {
        day < today.minusDays(days.toLong()) -> ReadinessStatus.STALE
        passes -> ReadinessStatus.MET
        else -> ReadinessStatus.BELOW
    }
    fun aged(day: LocalDate) = if (day < today.minusDays(days.toLong())) listOf("${ChronoUnit.DAYS.between(day, today)} days old; save a result within $days days.") else emptyList()
    val unit = if (data.profile.metric) DistanceUnit.KILOMETERS else DistanceUnit.MILES
    val weightFactor = if (data.profile.metric) .45359237 else 1.0
    val weightUnit = if (data.profile.metric) "kg" else "lb"
    fun number(value: Double, places: Int = 2) = String.format(Locale.US, "%.${places}f", value)
    fun distance(value: Double) = "${number(value / unit.meters)} ${unit.label}"
    fun load(value: Double) = "${number(value * weightFactor, 1)} $weightUnit"
    fun time(millis: Long) = formatDuration((millis + 999) / 1000)
    fun gap(millis: Long) = formatTime(((millis + 999) / 1000).toInt())
    val aftTarget = if (course.combatAft) "Passing Combat AFT · 350 total · 60 per event" else "Passing AFT in the saved standard · 60 per event"
    val aft = data.fitness.withIndex().filter { allowed(it.value.eventType) && LocalDate.parse(it.value.date) <= today }
        .maxWithOrNull(compareBy<IndexedValue<FitnessRecord>> { it.value.date }.thenBy { it.index })?.value
    val aftItem = if (aft == null) ReadinessItem("AFT", aftTarget, ReadinessStatus.MISSING, feedback = listOf("Log an AFT with the selected session type.")) else {
        val day = LocalDate.parse(aft.date)
        val scores = table.scores(aft)
        val issues = buildList {
            if (course.combatAft && aft.standard != Standard.COMBAT) add("A Combat-standard AFT is required; a General result cannot establish this.")
            val short = aft.standard.requiredTotal - scores.sum()
            if (short > 0) add("$short more total points needed for ${aft.standard.label}.")
            scores.forEachIndexed { index, points -> if (points < 60) add("${Event.entries[index].label}: ${60 - points} more points needed.") }
        }
        ReadinessItem("AFT", aftTarget, status(day, issues.isEmpty()), day, "${scores.sum()} / 500 · ${aft.standard.label} · age ${aft.age}",
            aged(day) + issues, aft.eventType.label)
    }
    fun latest(kind: WorkoutKind) = data.rucks.withIndex().filter { it.value.session.kind == kind && allowed(it.value.session.eventType) && date(it.value.session.startedAt) <= today }
        .maxWithOrNull(compareBy<IndexedValue<RuckRecord>> { it.value.session.startedAt }.thenBy { it.index })?.value?.session
    fun workout(kind: WorkoutKind): ReadinessItem {
        val run = kind == WorkoutKind.FOUR_MILE_RUN
        val title = if (run) "Four-mile run" else "Ruck"
        val target = if (run) "4 miles in ${formatTime(course.runSeconds)} or less" else "${distance(course.ruckMeters)} · ${load(course.ruckLoadPounds)} minimum · under ${formatDuration(course.ruckSeconds.toLong())}"
        val s = latest(kind) ?: return ReadinessItem(title, target, ReadinessStatus.MISSING, feedback = listOf("Log a ${if (run) "four-mile run" else "ruck"} with the selected session type."))
        val day = date(s.startedAt)
        val issues = buildList {
            if (s.running) add("Workout has not finished.")
            if (s.interrupted) add("Interrupted session; a complete event is needed.")
            if (s.pauseCount > 0) add("Paused session; a continuous clock is required.")
            if (s.elapsedMillis <= 0) add("A valid finish time is needed.")
            val requiredDistance = if (run) FOUR_MILE_METERS else course.ruckMeters
            val tolerance = if (run) 0.0 else .000001
            if (s.distanceMeters + tolerance < requiredDistance) {
                val remaining = ceil((requiredDistance - s.distanceMeters) / unit.meters * 100) / 100
                add("${number(remaining)} ${unit.label} short of the required distance.")
            }
            val limit = (if (run) course.runSeconds else course.ruckSeconds) * 1000L
            if (s.elapsedMillis > limit) add("${gap(s.elapsedMillis - limit)} over the time limit${if (run) "." else "; finish strictly under it."}")
            if (!run && s.elapsedMillis == limit) add("Exactly at the time limit; finish strictly under it.")
            if (!run) {
                if (s.loadPounds == null) add("Ruck load is missing.")
                else if (s.loadPounds + .00000001 < course.ruckLoadPounds) {
                    val missing = ceil((course.ruckLoadPounds - s.loadPounds) * weightFactor * 10) / 10
                    add("${number(missing, 1)} $weightUnit below the minimum load.")
                }
            }
        }
        return ReadinessItem(title, target, status(day, issues.isEmpty()), day,
            "${time(s.elapsedMillis)} · ${distance(s.distanceMeters)}" + if (!run) " · ${s.loadPounds?.let(::load) ?: "load not recorded"}" else "",
            aged(day) + issues, "${s.eventType.label} · ${s.source.label()}")
    }
    return listOf(aftItem, workout(WorkoutKind.FOUR_MILE_RUN), workout(WorkoutKind.RUCK))
}
