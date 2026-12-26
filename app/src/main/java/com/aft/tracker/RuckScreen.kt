package com.aft.tracker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

private enum class GoalMode(val label: String) { DISTANCE("Distance only"), PACE("Target pace"), TIME("Target finish time") }

@Composable
internal fun TrainingScreen(data: AppData, activeWorkout: RuckSession?, busy: Boolean, delete: (String) -> Unit, saveWorkout: (RuckRecord) -> Unit, report: (String) -> Unit, focusRequest: Int = 0, initialKind: WorkoutKind? = null, initialMeters: Double? = null, initialSeconds: Int? = null, twoMileGoal: Int? = null) {
    val context = LocalContext.current
    var unit by rememberSaveable { mutableStateOf(if (data.profile.metric) DistanceUnit.KILOMETERS else DistanceUnit.MILES) }
    var goalMode by rememberSaveable { mutableStateOf(GoalMode.TIME) }
    var distance by rememberSaveable { mutableStateOf(((initialMeters ?: data.training.course.ruckMeters) / (if (data.profile.metric) 1000.0 else DistanceUnit.MILES.meters)).toString()) }
    var pace by rememberSaveable { mutableStateOf(if (data.profile.metric) "9:20" else "15:00") }
    var finishTime by rememberSaveable { mutableStateOf(formatDuration((initialSeconds ?: data.training.goals.ruckSeconds).toLong())) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var pendingSession by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingAction by rememberSaveable { mutableStateOf(RuckService.START) }
    var permissionDenied by rememberSaveable { mutableStateOf(false) }
    var locationOff by rememberSaveable { mutableStateOf(false) }
    var confirmation by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var kind by rememberSaveable { mutableStateOf(activeWorkout?.kind ?: initialKind ?: WorkoutKind.RUCK) }
    LaunchedEffect(focusRequest, activeWorkout?.id) { activeWorkout?.let { kind = it.kind } }
    val isRun = kind.isRun
    val twoMile = kind == WorkoutKind.TWO_MILE_RUN
    val noun = if (isRun) "run" else "ruck"
    val active = activeWorkout?.takeIf { it.kind == kind }
    LaunchedEffect(active?.id) { if (active == null) confirmation = null }
    val history = remember(data.rucks, kind) { data.rucks.filter { it.session.kind == kind }.sortedByDescending { it.finishedAt } }
    var fourMileTarget by rememberSaveable { mutableStateOf(formatTime(initialSeconds ?: data.training.goals.runSeconds)) }
    var twoMileTarget by rememberSaveable { mutableStateOf(formatTime(twoMileGoal ?: 1200)) }
    val runTarget = if (twoMile) twoMileTarget else fourMileTarget
    val setRunTarget: (String) -> Unit = { if (twoMile) twoMileTarget = it else fourMileTarget = it }
    var entryId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingRecord by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(focusRequest) { if (focusRequest > 0 && activeWorkout != null) { entryId = null; pendingRecord = null } }
    var eventType by rememberSaveable { mutableStateOf(EventType.PRACTICE) }
    var audio by rememberSaveable { mutableStateOf(data.training.audioCues) }
    var load by rememberSaveable { mutableStateOf((data.training.course.ruckLoadPounds * if (data.profile.metric) .45359237 else 1.0).toString()) }
    var terrain by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    val loadValue = load.toDoubleOrNull()?.div(if (data.profile.metric) .45359237 else 1.0)?.takeIf { it.isFinite() && it in 0.0..300.0 }
    LaunchedEffect(data.rucks, pendingRecord) {
        if (pendingRecord != null && data.rucks.any { RuckCodec.encode(it.session).toString() == pendingRecord }) { entryId = null; pendingRecord = null }
    }
    if (entryId != null) {
        key(entryId) {
            val existing = data.rucks.find { it.session.id == entryId }
            WorkoutEntryForm(data, existing?.session?.kind ?: kind, existing, busy,
                { record -> pendingRecord = RuckCodec.encode(record.session).toString(); saveWorkout(record) }, { entryId = null; pendingRecord = null }, goalSeconds = if (isRun) parseRunTime(runTarget) else parseRuckTime(finishTime))
        }
        return
    }
    var runSubmitted by rememberSaveable { mutableStateOf(false) }
    val target = parseRunTime(runTarget)

    fun command(action: String, session: String? = null) {
        try {
            val intent = Intent(context, RuckService::class.java).setAction(action)
            session?.let { intent.putExtra(RuckService.SESSION, it) }
            if (action == RuckService.START || action == RuckService.RESUME) ContextCompat.startForegroundService(context, intent)
            else context.startService(intent)
        } catch (_: Exception) { report("Could not start tracking. Keep the app open and check location permissions.") }
    }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            permissionDenied = false
            command(pendingAction, pendingSession)
            pendingSession = null
        } else {
            permissionDenied = true
            report("Precise location is needed to measure workout distance. You can enable it in app settings.")
        }
    }

    fun startOrResume(action: String, session: String? = null) {
        val locations = context.getSystemService(LocationManager::class.java)
        if (!locations.allProviders.contains(LocationManager.GPS_PROVIDER)) {
            report("GPS tracking is unavailable on this device."); return
        }
        if (!locations.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            locationOff = true; report("Turn on device location, then start or resume your workout."); return
        }
        locationOff = false; pendingAction = action; pendingSession = session
        val requests = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requests += Manifest.permission.ACCESS_FINE_LOCATION; requests += Manifest.permission.ACCESS_COARSE_LOCATION
        }
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) requests += Manifest.permission.POST_NOTIFICATIONS
        if (requests.isEmpty()) { command(action, session); pendingSession = null } else permissions.launch(requests.toTypedArray())
    }

    val goalDistance = distance.toDoubleOrNull()?.times(unit.meters)?.takeIf { it.isFinite() && it in 100.0..500_000.0 }
    val goalPace = parseTime(pace)?.takeIf { it >= 60 }
    val goalTime = parseRuckTime(finishTime)
    val valid = (load.isBlank() || loadValue != null) && (distance.isBlank() && goalMode != GoalMode.TIME || goalDistance != null) &&
        (goalMode != GoalMode.PACE || goalPace != null) && (goalMode != GoalMode.TIME || goalTime != null)

    var ruckSetupExpanded by rememberSaveable { mutableStateOf(false) }
    val startRuck = {
        submitted = true
        if (valid && (eventType != EventType.RECORD || goalDistance != null)) {
            val plan = RuckPlan(unit, goalDistance, if (goalMode == GoalMode.PACE) goalPace else null, if (goalMode == GoalMode.TIME) goalTime else null)
            startOrResume(RuckService.START, RuckCodec.encode(RuckSession(plan = plan, eventType = eventType, loadPounds = loadValue, terrain = terrain.trim(), notes = notes.trim(), audioCues = audio, requirements = data.training.course)).toString())
        } else ruckSetupExpanded = true
    }

    LazyPage(scrollKey = Triple(active?.id, focusRequest, kind)) {
        section("setup") {
        if (isRun) MonkeBanner(MonkeSection.RUN, compact = true, label = kind.label.uppercase(java.util.Locale.US)) else MonkeBanner(MonkeSection.RUCK, compact = true)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WorkoutKind.entries.forEach { choice -> FilterChip(selected = kind == choice, onClick = { kind = choice }, label = { Text(choice.label) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer)) }
        }
        if (activeWorkout != null && active == null) Panel("WORKOUT ALREADY ACTIVE") {
            Text("Finish or discard your active workout before starting another.")
            SecondaryButton(onClick = { kind = activeWorkout.kind }) { Text("Open active workout") }
        }
        if (active == null && isRun) {
            Panel(if (twoMile) "TWO MILES · 3.22 KM" else "FOUR MILES · 6.44 KM", featured = true) {
                if (!twoMile) EventTypePicker(eventType, { eventType = it }, !busy)
                Input("Target time (m:ss)", runTarget, setRunTarget, if (runSubmitted && target == null) "Use m:ss, from 1:00 to 999:59" else null)
                if (!twoMile) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = { setRunTarget("40:00") }) { Text("40:00 target") }
                    TextButton(onClick = { setRunTarget("36:00") }) { Text("36:00 target") }
                }
                target?.let { Text("Target pace: ${formatPace(it / (kind.runMeters!! / DistanceUnit.MILES.meters))} /mi · ${formatPace(it / (kind.runMeters!! / 1000))} /km", fontWeight = FontWeight.SemiBold) }
                Details("Workout options", "run-options") {
                LabeledSwitch("Audio split cues", "Announce each completed ${if (unit == DistanceUnit.MILES) "mile" else "kilometer"}", audio, { audio = it }, !busy)
                }
                PrimaryButton(onClick = {
                    runSubmitted = true
                    if (target != null) startOrResume(RuckService.START, RuckCodec.encode(RuckSession(plan = RuckPlan(unit, kind.runMeters, timeGoalSeconds = target), kind = kind, eventType = if (twoMile) EventType.PRACTICE else eventType, audioCues = audio, requirements = if (twoMile) null else data.training.course)).toString())
                }, modifier = Modifier.fillMaxWidth(), enabled = !busy && activeWorkout == null) { Text("Start tracked run") }
                Text("Continuous clock · saves automatically at ${if (twoMile) "2" else "4"} miles. An early stop saves an incomplete run.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (twoMile) "A finished run is also saved as a two-mile result in AFT event practice." else "Course limit ${formatTime(data.training.course.runSeconds)} · target is personal.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SecondaryButton(onClick = { entryId = "new.run" }, modifier = Modifier.fillMaxWidth(), enabled = !busy) { Text("Log completed run") }

        } else if (active == null) {
            Panel("Ruck setup", featured = true) {
                Text(eventType.label, style = MaterialTheme.typography.titleMedium)
                val distanceSummary = goalDistance?.let { "${String.format(Locale.US, "%.2f", it / unit.meters)} ${unit.label}" } ?: if (distance.isBlank()) "No distance goal" else "$distance ${unit.label}"
                val loadSummary = if (load.isBlank()) "Load not set" else "$load ${if (data.profile.metric) "kg" else "lb"}"
                Text("$distanceSummary · $loadSummary")
                Text(if (eventType == EventType.RECORD) "Continuous clock · saves at the planned distance" else "Paused time is excluded", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(when (goalMode) {
                    GoalMode.TIME -> "Finish time: $finishTime"
                    GoalMode.PACE -> "Target pace: $pace /${unit.label}"
                    GoalMode.DISTANCE -> "Distance goal only"
                }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                PrimaryButton(onClick = startRuck, modifier = Modifier.fillMaxWidth(), enabled = !busy && activeWorkout == null) { Text("Start ruck") }
                if (submitted && !valid) Text("Check the highlighted setup fields below.", color = MaterialTheme.colorScheme.error)
                if (submitted && eventType == EventType.RECORD && goalDistance == null) Text("A record ruck needs a distance goal.", color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { ruckSetupExpanded = !ruckSetupExpanded }, modifier = Modifier.fillMaxWidth().semantics { stateDescription = if (ruckSetupExpanded) "Expanded" else "Collapsed" }) {
                    Text(if (ruckSetupExpanded) "Close ruck setup" else "Edit ruck setup", modifier = Modifier.weight(1f))
                    AppIcon(if (ruckSetupExpanded) AppIcons.ExpandLess else AppIcons.ExpandMore, null)
                }
                if (ruckSetupExpanded) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    EventTypePicker(eventType, { eventType = it }, !busy)
                    Text(if (eventType == EventType.RECORD) "Record clock is continuous. GPS saves automatically at the planned distance." else "Practice rucks can be paused; paused time is excluded.", style = MaterialTheme.typography.bodySmall)
                    Input("Ruck load (${if (data.profile.metric) "kg" else "lb"}, optional)", load, { load = it }, if (submitted && load.isNotBlank() && loadValue == null) "Enter 0–300 lb or equivalent kg" else null, "Course minimum: ${String.format(Locale.US, "%.1f", data.training.course.ruckLoadPounds * if (data.profile.metric) .45359237 else 1.0)} ${if (data.profile.metric) "kg" else "lb"}", KeyboardType.Decimal)
                    Text("Distance & pace units", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DistanceUnit.entries.forEach { choice -> FilterChip(selected = unit == choice, onClick = { unit = choice }, label = { Text(if (choice == DistanceUnit.MILES) "Miles" else "Kilometers") },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer)) }
                    }
                    Input("Distance goal (${unit.label})", distance, { distance = it },
                        if (submitted && goalDistance == null && (distance.isNotBlank() || goalMode == GoalMode.TIME)) "Enter a distance from ${if (unit == DistanceUnit.MILES) "0.07 to 310" else "0.1 to 500"} ${unit.label}" else null,
                        "Optional unless setting a finish time", KeyboardType.Decimal, !busy)
                    Column(Modifier.selectableGroup()) {
                        GoalMode.entries.forEach { mode ->
                            Surface(onClick = { goalMode = mode }, enabled = !busy, color = Color.Transparent,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { selected = goalMode == mode; role = Role.RadioButton }) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    RadioButton(selected = goalMode == mode, onClick = null, enabled = !busy)
                                    Text(mode.label)
                                }
                            }
                        }
                    }
                    when (goalMode) {
                        GoalMode.PACE -> Input("Target pace (min/${unit.label})", pace, { pace = it }, if (submitted && goalPace == null) "Use m:ss, at least 1:00" else null, "For example 15:00 per mile or 9:20 per km", enabled = !busy)
                        GoalMode.TIME -> Input("Target finish time", finishTime, { finishTime = it }, if (submitted && goalTime == null) "Use h:mm:ss, from 0:01:00 to 168:00:00" else null, "Hours:minutes:seconds, for example 1:30:00", enabled = !busy)
                        GoalMode.DISTANCE -> Unit
                    }
                    if (valid && goalMode == GoalMode.TIME) Text("Goal pace: ${formatPace(goalTime!! / (goalDistance!! / unit.meters))} /${unit.label}", fontWeight = FontWeight.SemiBold)
                    Details("Workout options", "ruck-options") {
                        LabeledSwitch("Audio split cues", "Announce time and pace at each completed mile/km", audio, { audio = it }, !busy)
                        Input("Terrain (optional)", terrain, { if (it.length <= 200) terrain = it }, hint = "Track, paved, trails, hills…", enabled = !busy)
                        NotesInput(notes, { notes = it }, !busy)
                    }
                }
            }
            SecondaryButton(onClick = { entryId = "new.ruck" }, modifier = Modifier.fillMaxWidth(), enabled = !busy) { Text("Log untracked ruck") }
        } else {
            Panel(if (isRun) (if (active.running) "RUN IN PROGRESS" else "RUN INTERRUPTED") else if (active.running) "RUCK IN PROGRESS" else if (active.canPause()) "RUCK PAUSED" else "RECORD RUCK INTERRUPTED", featured = true) {
                if (!active.canPause()) PrimaryButton(onClick = { confirmation = RuckService.FINISH }, modifier = Modifier.fillMaxWidth(), enabled = !busy) { Text(if (isRun) "Stop & save run" else "Stop & save ruck") }
                if (active.canPause()) PrimaryButton(onClick = { if (active.running) command(RuckService.PAUSE) else startOrResume(RuckService.RESUME) }, modifier = Modifier.fillMaxWidth(), enabled = !busy) { Text(if (active.running) "Pause ruck" else "Resume ruck") }
                Metric(String.format(Locale.US, "%.2f %s", active.distanceMeters / active.plan.unit.meters, active.plan.unit.label), "GPS distance")
                Metric(formatDuration(active.elapsedMillis / 1000), if (!active.canPause()) "Elapsed time · continuous clock" else "Elapsed time · excludes pauses")
                Metric(formatPace(ruckPaceSeconds(active.distanceMeters, active.elapsedMillis, active.plan.unit)), "Average pace · min/${active.plan.unit.label}")
                if (active.distanceMeters < 20) Text("Average pace appears after 20 m of recorded movement.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Status(active.gpsStatus, active.running && active.gpsStatus.startsWith("GPS tracking"))
                Text(active.eventType.label, style = MaterialTheme.typography.labelMedium)
                RuckGoalSummary(active)
                SplitSummary(active)
                if (active.canPause()) SecondaryButton(onClick = { confirmation = RuckService.FINISH }, modifier = Modifier.fillMaxWidth(), enabled = !busy) { Text(if (isRun) "Stop & save run" else "Finish & save") }
                TextButton(onClick = { confirmation = RuckService.DISCARD }, enabled = !busy) { Text("Discard $noun", color = MaterialTheme.colorScheme.error) }
            }
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) Text("Notifications are off. Tracking still runs; use this screen to pause or finish.")
        }
        if (permissionDenied) SecondaryButton(onClick = { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())) }) { Text("Open app permissions") }
        if (locationOff) SecondaryButton(onClick = { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }) { Text("Open location settings") }
        Details("GPS & tracking information", kind) {
            Text("Tracks with the screen off. Practice rucks can pause; record events and runs use a continuous clock.")
            Text("GPS needs a clear view of the sky. Weak fixes, small drift and location jumps are filtered. Time continues through signal loss; missing distance is not estimated. Coordinates and routes are not saved.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(if (isRun) "RUN HISTORY" else "RUCK HISTORY", style = MaterialTheme.typography.labelSmall)
        if (history.isEmpty()) MonkeEmpty(if (twoMile) "Your first two awaits" else if (isRun) "Your first four awaits" else "The trail starts here", "Save your first $noun to start your monke mileage: time, pace and target in one place.")
        }
        items(history, key = { it.session.id }, contentType = { "workout" }) { record ->
            WorkoutCard(record, data.profile.metric, busy, { entryId = it }, { deleteId = it })
        }
    }
    if (confirmation != null && active != null) AlertDialog(onDismissRequest = { confirmation = null }, title = { Text(if (confirmation == RuckService.FINISH) "Finish this $noun?" else "Discard this $noun?") },
        text = { Text(if (confirmation == RuckService.FINISH) if (!active.canPause()) "Stopping before the required distance saves an incomplete event. The clock cannot be resumed." else "Tracking stops and this ruck is saved in your history." else "Tracking stops and this $noun is removed without saving.") },
        confirmButton = { TextButton(onClick = { command(confirmation!!); confirmation = null }) { Text(if (confirmation == RuckService.FINISH) "Finish & save" else "Discard") } },
        dismissButton = { TextButton(onClick = { confirmation = null }) { Text("Cancel") } })
    if (deleteId != null) AlertDialog(onDismissRequest = { deleteId = null }, title = { Text("Delete this $noun?") }, text = { Text(if (twoMile) "This removes the run and its linked AFT event practice result. You can undo it from the confirmation message." else "This removes the saved $noun from your history. You can undo it from the confirmation message.") },
        confirmButton = { TextButton(onClick = { delete(deleteId!!); deleteId = null }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Cancel") } })
}

@Composable
private fun RuckGoalSummary(session: RuckSession) {
    val plan = session.plan
    val goalDistance = plan.distanceGoalMeters
    if (goalDistance != null) {
        Text("Distance goal: ${String.format(Locale.US, "%.2f", goalDistance / plan.unit.meters)} ${plan.unit.label}")
        LinearProgressIndicator(progress = { (session.distanceMeters / goalDistance).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), trackColor = MaterialTheme.colorScheme.outlineVariant)
        if (session.distanceMeters >= goalDistance) Text("Distance goal reached", fontWeight = FontWeight.SemiBold)
    }
    plan.paceGoalSeconds?.let { Text("Pace goal: ${formatPace(it.toDouble())} /${plan.unit.label}") }
    plan.timeGoalSeconds?.let { Text("Finish goal: ${formatDuration(it.toLong())}") }
    if (session.distanceMeters >= 20 && plan.secondsPerMeter != null) {
        val difference = session.distanceMeters * plan.secondsPerMeter!! - session.elapsedMillis / 1000.0
        Status("${formatDuration(abs(difference).roundToLong())} ${if (difference >= 0) "ahead of" else "behind"} target pace", difference >= 0)
        if (goalDistance != null && session.distanceMeters < goalDistance) Text("Projected finish: ${formatDuration((session.elapsedMillis / 1000.0 / session.distanceMeters * goalDistance).roundToLong())}")
    }
}

/** Receives one saved record, so live GPS updates never recompose history. */
@Composable
private fun WorkoutCard(record: RuckRecord, metric: Boolean, busy: Boolean, edit: (String) -> Unit, delete: (String) -> Unit) {
    val ruck = record.session
    val isRun = ruck.kind.isRun
    val noun = if (isRun) "run" else "ruck"
    Panel(shownDateTime(ruck.startedAt)) {
        Metric(String.format(Locale.US, "%.2f %s", ruck.distanceMeters / ruck.plan.unit.meters, ruck.plan.unit.label), "${formatDuration(ruck.elapsedMillis / 1000)} elapsed · ${formatPace(ruckPaceSeconds(ruck.distanceMeters, ruck.elapsedMillis, ruck.plan.unit))} /${ruck.plan.unit.label} average")
        if (isRun) Status(if (!ruck.runComplete()) "Incomplete run" else if (ruck.runMetTarget()) "Target met" else "Over target", ruck.runMetTarget())
        else if (ruck.interrupted) Status("Interrupted ruck · incomplete", false)
        else if (ruck.eventType == EventType.RECORD && ruck.plan.distanceGoalMeters?.let { ruck.distanceMeters < it } == true) Status("Incomplete record ruck", false)
        Text("${ruck.eventType.label} · ${ruck.source.label()}", style = MaterialTheme.typography.labelMedium)
        ruck.loadPounds?.let { Text("Load: ${String.format(Locale.US, "%.1f", it * if (metric) .45359237 else 1.0)} ${if (metric) "kg" else "lb"}") }
        ruck.requirements?.let { requirements -> Status(if (ruck.meetsCourse(requirements)) "Meets saved course requirements" else "Saved course requirements not met", ruck.meetsCourse(requirements)) }
        Details("Goals, splits & notes", ruck.id) {
            if (ruck.terrain.isNotBlank()) Text("Terrain: ${ruck.terrain}")
            if (ruck.notes.isNotBlank()) Text(ruck.notes)
            RuckGoalSummary(ruck)
            SplitSummary(ruck)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SecondaryButton(onClick = { edit(ruck.id) }, enabled = !busy) { Text("Edit $noun") }
            TextButton(onClick = { delete(ruck.id) }, enabled = !busy) { Text("Delete $noun", color = MaterialTheme.colorScheme.error) }
        }
    }
}
