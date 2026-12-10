package com.aft.tracker

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

enum class TrendCategory(val label: String) { AFT("AFT"), PRACTICE("AFT practice"), BODY("Body comp"), RUCK("Rucks"), RUN("4-mile runs") }
data class TrendPoint(val id: String, val timestamp: Long, val value: Double, val detail: String)
data class TrendMetric(val key: String, val label: String, val unit: String, val timed: Boolean = false, val decimals: Int = 1) {
    fun format(value: Double): String = if (timed) formatDuration(kotlin.math.round(value).toLong())
        else String.format(Locale.US, "%.${decimals}f", value)
}

fun trendMetrics(category: TrendCategory, metric: Boolean): List<TrendMetric> = when (category) {
    TrendCategory.AFT -> listOf(TrendMetric("total", "Total score", "points", decimals = 0)) + Event.entries.flatMap { event ->
        listOf(TrendMetric("points.${event.name}", "${event.label} · points", "points", decimals = 0),
            TrendMetric("raw.${event.name}", "${event.label} · result", if (event.timed) "h:mm:ss" else event.unit, timed = event.timed, decimals = 0))
    }
    TrendCategory.PRACTICE -> Event.entries.flatMap { event -> listOf(
        TrendMetric("raw.${event.name}", "${event.label} · result", if (event.timed) "h:mm:ss" else event.unit, timed = event.timed, decimals = 0),
        TrendMetric("points.${event.name}", "${event.label} · points", "points", decimals = 0)) }
    TrendCategory.BODY -> listOf(TrendMetric("ratio", "Waist-to-height ratio", "ratio", decimals = 3),
        TrendMetric("waist", "Waist", if (metric) "cm" else "in"), TrendMetric("weight", "Weight", if (metric) "kg" else "lb"),
        TrendMetric("fat", "Measured body fat", "%"), TrendMetric("height", "Height", if (metric) "cm" else "in"))
    TrendCategory.RUCK -> listOf(TrendMetric("pace", "Average pace", if (metric) "h:mm:ss /km" else "h:mm:ss /mi", timed = true),
        TrendMetric("distance", "Distance", if (metric) "km" else "mi", decimals = 2), TrendMetric("time", "Elapsed time", "h:mm:ss", timed = true), TrendMetric("load", "Ruck load", if (metric) "kg" else "lb"))
    TrendCategory.RUN -> listOf(TrendMetric("time", "Four-mile time", "h:mm:ss", timed = true),
        TrendMetric("pace", "Average pace", if (metric) "h:mm:ss /km" else "h:mm:ss /mi", timed = true))
}

/** All saved observations, ordered by their actual dates; missing measurements are never zeroes. */
fun trendPoints(data: AppData, table: ScoreTable, category: TrendCategory, key: String, eventType: EventType? = null): List<TrendPoint> {
    fun date(value: String) = LocalDate.parse(value).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val points = when (category) {
        TrendCategory.AFT -> data.fitness.filter { eventType == null || it.eventType == eventType }.map { record ->
            val scores = table.scores(record)
            val value = when {
                key == "total" -> scores.sum().toDouble()
                key.startsWith("points.") -> scores[Event.valueOf(key.substringAfter('.')).ordinal].toDouble()
                else -> record.results[Event.valueOf(key.substringAfter('.')).ordinal].toDouble()
            }
            TrendPoint(record.id, date(record.date), value, "${record.eventType.label} · ${record.standard.label} · age ${record.age}")
        }
        TrendCategory.PRACTICE -> data.eventPractice.filter { (eventType == null || eventType == EventType.PRACTICE) && it.event.name == key.substringAfter('.') }.map { record ->
            val value = if (key.startsWith("points.")) table.points(record.event, record.result, record.age, record.standard).toDouble() else record.result.toDouble()
            TrendPoint(record.id, date(record.date), value, "Event practice · ${record.standard.label} · age ${record.age}")
        }
        TrendCategory.BODY -> data.body.filter { eventType == null || it.eventType == eventType }.mapNotNull { record ->
            val length = if (data.profile.metric) 2.54 else 1.0
            val value = when (key) {
                "ratio" -> record.ratio
                "waist" -> record.waistInches * length
                "height" -> record.heightInches * length
                "weight" -> record.weightPounds?.times(if (data.profile.metric) .45359237 else 1.0)
                "fat" -> record.bodyFatPercent
                else -> null
            }
            value?.let { TrendPoint(record.id, date(record.date), it, "${record.eventType.label} · recorded measurement") }
        }
        TrendCategory.RUCK, TrendCategory.RUN -> data.rucks.filter { eventType == null || it.session.eventType == eventType }.mapNotNull { record ->
            val session = record.session
            val run = category == TrendCategory.RUN
            if (session.kind != (if (run) WorkoutKind.FOUR_MILE_RUN else WorkoutKind.RUCK) || run && !session.runComplete()) return@mapNotNull null
            val unit = if (data.profile.metric) DistanceUnit.KILOMETERS else DistanceUnit.MILES
            val value = when (key) {
                "distance" -> session.distanceMeters / unit.meters
                "time" -> session.elapsedMillis / 1000.0
                "load" -> session.loadPounds?.times(if (data.profile.metric) .45359237 else 1.0)
                "pace" -> ruckPaceSeconds(session.distanceMeters, session.elapsedMillis, unit)
                else -> null
            }
            value?.let { TrendPoint(session.id, session.startedAt, it,
                if (run) "${session.eventType.label} · ${session.source.label()} · target ${formatDuration((session.plan.timeGoalSeconds ?: 2400).toLong())}"
                else "${session.eventType.label} · ${String.format(Locale.US, "%.2f", session.distanceMeters / unit.meters)} ${unit.label} · ${formatDuration(session.elapsedMillis / 1000)}") }
        }
    }
    return points.sortedWith(compareBy<TrendPoint> { it.timestamp }.thenBy { it.id })
}

fun trendDate(timestamp: Long): String = Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDate().toString()

data class TrendBounds(val minimum: Double, val maximum: Double)
fun trendBounds(points: List<TrendPoint>): TrendBounds {
    if (points.isEmpty()) return TrendBounds(0.0, 1.0)
    val low = points.minOf { it.value }
    val high = points.maxOf { it.value }
    val padding = if (high > low) (high - low) * .15 else kotlin.math.max(kotlin.math.abs(low) * .05, .01)
    return TrendBounds((low - padding).coerceAtLeast(0.0), high + padding)
}
