package com.aft.tracker

import java.util.Locale
import java.util.UUID
import kotlin.math.*

enum class DistanceUnit(val label: String, val meters: Double) { MILES("mi", 1609.344), KILOMETERS("km", 1000.0) }

data class RuckPlan(
    val unit: DistanceUnit = DistanceUnit.MILES,
    val distanceGoalMeters: Double? = null,
    val paceGoalSeconds: Int? = null,
    val timeGoalSeconds: Int? = null
) {
    val secondsPerMeter: Double? get() = paceGoalSeconds?.div(unit.meters)
        ?: timeGoalSeconds?.let { seconds -> distanceGoalMeters?.let { seconds / it } }
    val plannedFinishSeconds: Double? get() = distanceGoalMeters?.let { distance -> secondsPerMeter?.times(distance) }

    fun validate() {
        require(distanceGoalMeters == null || distanceGoalMeters.isFinite() && distanceGoalMeters in 100.0..500_000.0)
        require(paceGoalSeconds == null || paceGoalSeconds in 60..7200)
        require(timeGoalSeconds == null || timeGoalSeconds in 60..604800)
        require(paceGoalSeconds == null || timeGoalSeconds == null)
        require(timeGoalSeconds == null || distanceGoalMeters != null)
    }
}

const val FOUR_MILE_METERS = 4 * 1609.344
const val TWO_MILE_METERS = 2 * 1609.344
/** Runs are fixed-distance continuous events; rucks set their own distance. Names are stored in backups. */
enum class WorkoutKind(val label: String, val runMeters: Double? = null) {
    RUCK("Ruck"), FOUR_MILE_RUN("4-mile run", FOUR_MILE_METERS), TWO_MILE_RUN("2-mile run", TWO_MILE_METERS);
    val isRun get() = runMeters != null
}
enum class RunSource { GPS, MANUAL, EDITED_GPS }
fun parseRunTime(value: String): Int? {
    if (!Regex("\\d{1,3}:[0-5]\\d").matches(value)) return null
    val parts = value.split(':').map(String::toInt)
    return (parts[0] * 60 + parts[1]).takeIf { it in 60..59999 }
}
fun validRunDate(value: String) = validDate(value) && runCatching { java.time.LocalDate.parse(value).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() > 0 }.getOrDefault(false)
fun RuckSession.reachesRunFinish(additionalMeters: Double) = kind.runMeters?.let { distanceMeters + additionalMeters >= it } == true
fun RuckSession.runComplete() = kind.runMeters?.let { distanceMeters >= it } == true && !interrupted
fun RuckSession.runMetTarget() = runComplete() && elapsedMillis <= (plan.timeGoalSeconds ?: 2400) * 1000L

data class RuckSession(
    val id: String = UUID.randomUUID().toString(),
    val startedAt: Long = System.currentTimeMillis(),
    val plan: RuckPlan,
    val distanceMeters: Double = 0.0,
    val elapsedMillis: Long = 0,
    val running: Boolean = false,
    val gpsStatus: String = "Paused",
    val kind: WorkoutKind = WorkoutKind.RUCK,
    val source: RunSource = RunSource.GPS,
    val interrupted: Boolean = false,
    val eventType: EventType = EventType.UNSPECIFIED,
    val loadPounds: Double? = null,
    val terrain: String = "",
    val notes: String = "",
    val audioCues: Boolean = false,
    val requirements: CourseRequirements? = null,
    val splits: List<WorkoutSplit> = emptyList(),
    val distanceElapsedMillis: Long = 0,
    val editedAt: Long? = null,
    val pauseCount: Int = 0
)

data class RuckRecord(val session: RuckSession, val finishedAt: Long = System.currentTimeMillis())

fun ruckPaceSeconds(distanceMeters: Double, elapsedMillis: Long, unit: DistanceUnit): Double? =
    if (distanceMeters < 20.0 || elapsedMillis <= 0) null else elapsedMillis / 1000.0 / (distanceMeters / unit.meters)

fun formatDuration(seconds: Long): String {
    val value = seconds.coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d:%02d", value / 3600, value / 60 % 60, value % 60)
}

fun formatPace(seconds: Double?): String = if (seconds == null || !seconds.isFinite()) "—" else {
    val value = seconds.roundToLong().coerceAtLeast(0)
    String.format(Locale.US, "%d:%02d", value / 60, value % 60)
}

fun parseRuckTime(value: String): Int? {
    if (!Regex("\\d{1,3}:[0-5]\\d:[0-5]\\d").matches(value)) return null
    val (hours, minutes, seconds) = value.split(':').map(String::toInt)
    return (hours * 3600 + minutes * 60 + seconds).takeIf { it in 60..604800 }
}

data class GpsPoint(val latitude: Double, val longitude: Double, val accuracyMeters: Float, val elapsedNanos: Long)

/** Reject old/inaccurate fixes, small drift, jumps and missing-signal bridges. No route is stored. */
class RuckDistanceFilter {
    private var anchor: GpsPoint? = null
    fun reset() { anchor = null }

    fun accept(point: GpsPoint, nowNanos: Long): Double? {
        if (!point.latitude.isFinite() || !point.longitude.isFinite() || point.latitude !in -90.0..90.0 || point.longitude !in -180.0..180.0 ||
            !point.accuracyMeters.isFinite() || point.accuracyMeters !in 0f..25f || point.elapsedNanos > nowNanos || nowNanos - point.elapsedNanos > 15_000_000_000L) return null
        val previous = anchor
        if (previous == null) { anchor = point; return 0.0 }
        val seconds = (point.elapsedNanos - previous.elapsedNanos) / 1e9
        if (seconds <= 0) return null
        if (seconds > 30) { anchor = point; return 0.0 }
        val distance = haversine(previous, point)
        if (distance / seconds > 8.0) return null
        if (distance < max(3.0, (previous.accuracyMeters + point.accuracyMeters) * 0.35)) return 0.0
        anchor = point
        return distance
    }

    private fun haversine(a: GpsPoint, b: GpsPoint): Double {
        val latitude = Math.toRadians(b.latitude - a.latitude)
        val longitude = Math.toRadians(b.longitude - a.longitude)
        val term = sin(latitude / 2).pow(2) + cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * sin(longitude / 2).pow(2)
        return 6_371_000.0 * 2 * asin(sqrt(term.coerceIn(0.0, 1.0)))
    }
}
