package com.aft.tracker

import org.json.JSONObject

enum class EventType(val label: String) { PRACTICE("Practice"), RECORD("Record event"), UNSPECIFIED("Unspecified") }
data class CourseRequirements(
    val name: String = "WOCS",
    val runSeconds: Int = 2400,
    val ruckMeters: Double = 6.2 * 1609.344,
    val ruckSeconds: Int = 6300,
    val ruckLoadPounds: Double = 48.0,
    val combatAft: Boolean = false
) {
    fun validate() {
        require(name.isNotBlank() && name.length <= 80)
        require(runSeconds in 60..59999 && ruckSeconds in 60..604800)
        require(ruckMeters.isFinite() && ruckMeters in 100.0..500000.0)
        require(ruckLoadPounds.isFinite() && ruckLoadPounds in 0.0..300.0)
    }
}
data class PersonalGoals(val runSeconds: Int = 2400, val ruckSeconds: Int = 6300, val aftPoints: Int? = null) {
    fun validate() { require(runSeconds in 60..59999 && ruckSeconds in 60..604800); require(aftPoints == null || aftPoints in 0..500) }
}
data class TrainingPreferences(
    val course: CourseRequirements = CourseRequirements(),
    val goals: PersonalGoals = PersonalGoals(),
    val audioCues: Boolean = false,
    val backupReminders: Boolean = true,
    val lastBackupAt: Long? = null,
    val readinessDays: Int = 90,
    val readinessIncludePractice: Boolean = false,
    val lastBackupFingerprint: String? = null
)

object TrainingCodec {
    fun course(value: CourseRequirements) = JSONObject().apply {
        put("name", value.name); put("runSeconds", value.runSeconds); put("ruckMeters", value.ruckMeters)
        put("ruckSeconds", value.ruckSeconds); put("ruckLoadPounds", value.ruckLoadPounds); put("combatAft", value.combatAft)
    }
    fun course(json: JSONObject) = CourseRequirements(json.getString("name"), json.getInt("runSeconds"), json.getDouble("ruckMeters"), json.getInt("ruckSeconds"), json.getDouble("ruckLoadPounds"), json.getBoolean("combatAft")).also { it.validate() }
    fun encode(value: TrainingPreferences) = JSONObject().apply {
        put("lastBackupFingerprint", value.lastBackupFingerprint ?: JSONObject.NULL)
        put("course", course(value.course)); put("goals", JSONObject().apply {
            put("runSeconds", value.goals.runSeconds); put("ruckSeconds", value.goals.ruckSeconds); put("aftPoints", value.goals.aftPoints ?: JSONObject.NULL)
        }); put("audioCues", value.audioCues); put("backupReminders", value.backupReminders); put("lastBackupAt", value.lastBackupAt ?: JSONObject.NULL); put("readinessDays", value.readinessDays); put("readinessIncludePractice", value.readinessIncludePractice)
    }
    fun decode(json: JSONObject): TrainingPreferences {
        val goals = json.getJSONObject("goals")
        return TrainingPreferences(course(json.getJSONObject("course")), PersonalGoals(goals.getInt("runSeconds"), goals.getInt("ruckSeconds"), if (goals.isNull("aftPoints")) null else goals.getInt("aftPoints")), json.getBoolean("audioCues"), json.getBoolean("backupReminders"), if (json.isNull("lastBackupAt")) null else json.getLong("lastBackupAt"), if (json.has("readinessDays")) json.getInt("readinessDays") else 90, if (json.has("readinessIncludePractice")) json.getBoolean("readinessIncludePractice") else false, if (json.isNull("lastBackupFingerprint")) null else json.getString("lastBackupFingerprint")).also {
            require(it.lastBackupFingerprint == null || it.lastBackupFingerprint.matches(Regex("[a-f0-9]{64}")))
            it.goals.validate(); require(it.readinessDays in listOf(30, 60, 90, 180)); require(it.lastBackupAt == null || it.lastBackupAt > 0)
        }
    }
}

fun backupDue(data: AppData, now: Long = System.currentTimeMillis()): Boolean = data.training.backupReminders &&
    (data.recordCount() > 0 || data.personal != PersonalTools() || data.manual != ManualPreferences()) &&
    (data.training.lastBackupAt == null || now - data.training.lastBackupAt >= 7 * 86400000L)

fun RuckSession.canPause() = kind == WorkoutKind.RUCK && eventType != EventType.RECORD
fun RuckSession.finishDistance(): Double? = kind.runMeters ?: if (eventType == EventType.RECORD) plan.distanceGoalMeters else null
// Tiny tolerances absorb unit-conversion noise; the time deadline remains exact.
fun RuckSession.meetsCourse(course: CourseRequirements): Boolean = !interrupted && elapsedMillis > 0 && kind != WorkoutKind.TWO_MILE_RUN && if (kind == WorkoutKind.FOUR_MILE_RUN)
    runComplete() && elapsedMillis <= course.runSeconds * 1000L
else distanceMeters + 0.000001 >= course.ruckMeters && elapsedMillis < course.ruckSeconds * 1000L && loadPounds != null && loadPounds + 0.00000001 >= course.ruckLoadPounds && (source == RunSource.MANUAL || eventType != EventType.UNSPECIFIED && pauseCount == 0)

/** Cumulative split times at each completed mile/km, interpolated between accepted movement fixes. */
data class WorkoutSplit(val distanceMeters: Double, val elapsedMillis: Long)
fun appendSplits(session: RuckSession, nextDistance: Double, nextElapsed: Long): List<WorkoutSplit> {
    if (nextDistance <= session.distanceMeters) return session.splits
    val result = session.splits.toMutableList()
    val unit = session.plan.unit.meters
    var boundary = (kotlin.math.floor(session.distanceMeters / unit).toInt() + 1) * unit
    while (boundary <= nextDistance) {
        val fraction = (boundary - session.distanceMeters) / (nextDistance - session.distanceMeters)
        val elapsed = session.distanceElapsedMillis + ((nextElapsed - session.distanceElapsedMillis) * fraction).toLong()
        result += WorkoutSplit(boundary, elapsed.coerceIn(session.distanceElapsedMillis, nextElapsed))
        boundary += unit
    }
    return result
}
fun RunSource.label() = when (this) { RunSource.GPS -> "GPS tracked"; RunSource.MANUAL -> "Manual entry"; RunSource.EDITED_GPS -> "Edited GPS result" }

fun AppData.withWorkout(record: RuckRecord): AppData {
    check(record.session.id != activeRuck?.id && !record.session.running)
    val isNew = rucks.none { it.session.id == record.session.id }
    return copy(rucks = rucks.filterNot { it.session.id == record.session.id } + record,
        eventPractice = linkedPractice(record.session, isNew))
}

/** A finished two-mile run is also an AFT event result. The shared ID keeps edits and deletion in step. */
internal fun RuckSession.practiceId() = "$id.2mr"
private fun AppData.linkedPractice(session: RuckSession, isNew: Boolean): List<EventPractice> {
    val existing = eventPractice.find { it.id == session.practiceId() }
    // Deleting only the practice entry is respected when the run is edited later.
    if (session.kind != WorkoutKind.TWO_MILE_RUN || !session.runComplete() || (existing == null && !isNew)) return eventPractice
    val seconds = ((session.elapsedMillis + 999) / 1000).toInt()
    if (!validPracticeResult(Event.RUN, seconds) || session.practiceId().length > 100) return eventPractice
    val entry = (existing ?: EventPractice(id = session.practiceId(), date = "", age = profile.age, standard = profile.standard, event = Event.RUN, result = seconds,
        notes = "From your ${if (session.source == RunSource.MANUAL) "logged" else "GPS-tracked"} two-mile run")).copy(date = trendDate(session.startedAt), result = seconds)
    return eventPractice.filterNot { it.id == entry.id } + entry
}
fun AppData.withoutWorkout(id: String): AppData {
    val session = rucks.find { it.session.id == id }?.session ?: return this
    return copy(rucks = rucks.filterNot { it.session.id == id }, eventPractice = eventPractice.filterNot { it.id == session.practiceId() })
}

fun AppData.withoutActive() = if (activeRuck == null) this else copy(activeRuck = null)
/** Prefer the separate checkpoint; ignore one whose workout already reached saved history. */
internal fun withCheckpoint(stored: AppData, checkpoint: RuckSession?): AppData = when {
    checkpoint == null -> stored
    stored.rucks.any { it.session.id == checkpoint.id } -> stored.withoutActive()
    else -> stored.copy(activeRuck = checkpoint)
}

/** Newest saved test; the later entry wins when dates match, everywhere in the app. */
internal fun List<FitnessRecord>.latestFirst() = withIndex().sortedWith(compareByDescending<IndexedValue<FitnessRecord>> { it.value.date }.thenByDescending { it.index }).map { it.value }
internal fun List<BodyRecord>.latestBodyFirst() = withIndex().sortedWith(compareByDescending<IndexedValue<BodyRecord>> { it.value.date }.thenByDescending { it.index }).map { it.value }

fun RuckSession.corrected(start: Long, distance: Double, elapsed: Long, type: EventType, load: Double?, surface: String, text: String, editTimestamp: Long?): RuckSession {
    val changed = start != startedAt || distance != distanceMeters || elapsed != elapsedMillis
    val correctedSource = if (source == RunSource.MANUAL) source else if (changed) RunSource.EDITED_GPS else source
    return copy(startedAt = start, distanceMeters = distance, elapsedMillis = elapsed, running = false,
        gpsStatus = if (correctedSource == RunSource.MANUAL) "Manual entry" else "Edited saved result", source = correctedSource,
        eventType = type, loadPounds = load, terrain = surface.trim(), notes = text.trim(),
        splits = if (changed) emptyList() else splits,
        distanceElapsedMillis = if (changed) elapsed else distanceElapsedMillis, editedAt = editTimestamp)
}
