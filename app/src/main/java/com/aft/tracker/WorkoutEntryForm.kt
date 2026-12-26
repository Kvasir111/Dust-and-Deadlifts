package com.aft.tracker

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

@Composable
internal fun WorkoutEntryForm(data: AppData, kind: WorkoutKind, existing: RuckRecord?, busy: Boolean, save: (RuckRecord) -> Unit, cancel: () -> Unit, goalSeconds: Int? = null) {
    val old = existing?.session
    val isRun = kind.isRun
    val runMeters = kind.runMeters
    val twoMile = kind == WorkoutKind.TWO_MILE_RUN
    val unit = old?.plan?.unit ?: if (data.profile.metric) DistanceUnit.KILOMETERS else DistanceUnit.MILES
    val weightFactor = if (data.profile.metric) .45359237 else 1.0
    var date by rememberSaveable { mutableStateOf(old?.let { trendDate(it.startedAt) } ?: LocalDate.now().toString()) }
    val initialDistance = old?.let { (it.distanceMeters / unit.meters).toString() } ?: (data.training.course.ruckMeters / unit.meters).toString()
    var distance by rememberSaveable { mutableStateOf(initialDistance) }
    val initialTime = old?.let { formatDuration(it.elapsedMillis / 1000) }.orEmpty()
    var time by rememberSaveable { mutableStateOf(initialTime) }
    val initialLoad = old?.loadPounds?.let { (it * weightFactor).toString() } ?: if (old == null && !isRun) (data.training.course.ruckLoadPounds * weightFactor).toString() else ""
    var load by rememberSaveable { mutableStateOf(initialLoad) }
    var terrain by rememberSaveable { mutableStateOf(old?.terrain.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(old?.notes.orEmpty()) }
    var type by rememberSaveable { mutableStateOf(old?.eventType ?: EventType.PRACTICE) }
    val defaultGoal = when (kind) { WorkoutKind.RUCK -> data.training.goals.ruckSeconds; WorkoutKind.FOUR_MILE_RUN -> data.training.goals.runSeconds; WorkoutKind.TWO_MILE_RUN -> 1200 }
    var submitted by rememberSaveable { mutableStateOf(false) }
    // An early-stopped GPS run keeps its distance: correcting details must not complete it.
    val distanceValue = if (runMeters != null) old?.distanceMeters ?: runMeters else if (old != null && distance == initialDistance) old.distanceMeters else distance.toDoubleOrNull()?.times(unit.meters)?.takeIf { it.isFinite() && it in 1.0..500000.0 }
    val timeValue = if (old != null && time == initialTime) (old.elapsedMillis / 1000).toInt() else parseRuckTime(time) ?: parseRunTime(time)
    val loadValue = if (old != null && load == initialLoad) old.loadPounds else load.toDoubleOrNull()?.div(weightFactor)?.takeIf { it.isFinite() && it in 0.0..300.0 }
    val valid = validRunDate(date) && distanceValue != null && timeValue != null && (isRun || load.isBlank() || loadValue != null)
    BackHandler(!busy) { cancel() }
    Page(scrollKey = old?.id) {
        Heading(if (old != null) "Edit ${kind.label.lowercase()}" else if (isRun) "Log ${kind.label.lowercase()}" else "Log untracked ruck", "Your own completed result. No location permission needed.")
        SecondaryButton(onClick = cancel, enabled = !busy) { Text("Cancel entry") }
        if (!twoMile) EventTypePicker(type, { type = it }, !busy)
        Text("Saved personal finish target: ${formatDuration((old?.plan?.timeGoalSeconds ?: goalSeconds ?: defaultGoal).toLong())}", style = MaterialTheme.typography.bodySmall)
        if (old != null && isRun && !old.runComplete()) Text("This run stopped before the full distance. It stays incomplete; log a completed run if you finished it another way.", style = MaterialTheme.typography.bodyMedium)
        if (twoMile) Text("Also saved as a two-mile result in AFT event practice.", style = MaterialTheme.typography.bodyMedium)
        DateInput("Workout date", date, { date = it }, if (submitted && !validRunDate(date)) "Choose a date no later than today" else null)
        if (!isRun) Input("Completed distance (${unit.label})", distance, { distance = it }, if (submitted && distanceValue == null) "Enter a distance from 1 m to 500 km in the displayed units" else null, keyboard = KeyboardType.Decimal)
        Input("Completed time (h:mm:ss or m:ss)", time, { time = it }, if (submitted && timeValue == null) "Use h:mm:ss or m:ss, at least one minute" else null, "Enter the full clock time, including breaks for a record event")
        if (!isRun) {
            Input("Ruck load (${if (data.profile.metric) "kg" else "lb"}, optional)", load, { load = it }, if (submitted && load.isNotBlank() && loadValue == null) "Enter 0–300 lb or equivalent kg" else null, "Unknown load cannot meet a load requirement", KeyboardType.Decimal)
            Input("Terrain (optional)", terrain, { if (it.length <= 200) terrain = it }, hint = "Track, paved, trails, hills…")
        }
        NotesInput(notes, { notes = it }, !busy)
        if (old?.source != null && old.source != RunSource.MANUAL) Text("Changing distance, time, or date labels this as an edited GPS result and clears recorded splits. Metadata-only edits keep GPS splits.", style = MaterialTheme.typography.bodySmall)
        PrimaryButton(onClick = {
            submitted = true
            if (valid) {
                val started = if (old != null && date == trendDate(old.startedAt)) old.startedAt else LocalDate.parse(date).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                val elapsed = if (old != null && time == formatDuration(old.elapsedMillis / 1000)) old.elapsedMillis else timeValue * 1000L
                val measurementChanged = old != null && (distanceValue != old.distanceMeters || elapsed != old.elapsedMillis || started != old.startedAt)
                val base = old ?: RuckSession(id = UUID.randomUUID().toString(), startedAt = started,
                    plan = RuckPlan(unit, runMeters ?: data.training.course.ruckMeters, timeGoalSeconds = goalSeconds ?: defaultGoal),
                    kind = kind, source = RunSource.MANUAL, requirements = if (twoMile) null else data.training.course)
                val session = base.corrected(started, distanceValue, elapsed, type, if (isRun) null else loadValue, terrain, notes, if (old != null) System.currentTimeMillis() else null)

                save(RuckRecord(session, if (existing != null && !measurementChanged) existing.finishedAt else (started + elapsed).coerceAtLeast(started)))
            }
        }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Saving…" else if (old != null) "Save changes" else "Save completed workout") }
        if (submitted && !valid) Text("Check the highlighted fields above.", color = MaterialTheme.colorScheme.error)
    }
}
