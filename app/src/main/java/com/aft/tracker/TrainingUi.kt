package com.aft.tracker

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EventTypePicker(value: EventType, change: (EventType) -> Unit, enabled: Boolean = true) {
    Text("Session type", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (if (value == EventType.UNSPECIFIED) EventType.entries else listOf(EventType.PRACTICE, EventType.RECORD)).forEach { type ->
            FilterChip(selected = value == type, onClick = { change(type) }, enabled = enabled, label = { Text(type.label) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer))
        }
    }
}

@Composable
internal fun LabeledSwitch(title: String, description: String, value: Boolean, change: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.SemiBold); Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Switch(checked = value, onCheckedChange = change, enabled = enabled, modifier = Modifier.semantics { contentDescription = title })
    }
}

@Composable
internal fun TrainingSettings(training: TrainingPreferences, metric: Boolean, busy: Boolean, save: (TrainingPreferences) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val course = training.course
    val unit = if (metric) DistanceUnit.KILOMETERS else DistanceUnit.MILES
    val weightFactor = if (metric) .45359237 else 1.0
    var name by rememberSaveable(course) { mutableStateOf(course.name) }
    var run by rememberSaveable(course) { mutableStateOf(formatTime(course.runSeconds)) }
    var distance by rememberSaveable(course, metric) { mutableStateOf((course.ruckMeters / unit.meters).toString()) }
    var ruckTime by rememberSaveable(course) { mutableStateOf(formatDuration(course.ruckSeconds.toLong())) }
    var load by rememberSaveable(course, metric) { mutableStateOf((course.ruckLoadPounds * weightFactor).toString()) }
    var combat by rememberSaveable(course) { mutableStateOf(course.combatAft) }
    var runGoal by rememberSaveable(training.goals) { mutableStateOf(formatTime(training.goals.runSeconds)) }
    var ruckGoal by rememberSaveable(training.goals) { mutableStateOf(formatDuration(training.goals.ruckSeconds.toLong())) }
    var aftGoal by rememberSaveable(training.goals) { mutableStateOf(training.goals.aftPoints?.toString().orEmpty()) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    val runValue = parseRunTime(run)
    val ruckValue = parseRuckTime(ruckTime)
    val distanceValue = distance.toDoubleOrNull()?.times(unit.meters)?.takeIf { it.isFinite() && it in 100.0..500000.0 }
    val loadValue = load.toDoubleOrNull()?.div(weightFactor)?.takeIf { it.isFinite() && it in 0.0..300.0 }
    val runGoalValue = parseRunTime(runGoal)
    val ruckGoalValue = parseRuckTime(ruckGoal)
    val aftValue = aftGoal.toIntOrNull()?.takeIf { it in 0..500 }
    Panel("COURSE REQUIREMENTS & GOALS") {
        Text("${course.name} · 4 miles ≤ ${formatTime(course.runSeconds)}")
        Text("Ruck: ${String.format(Locale.US, "%.2f", course.ruckMeters / unit.meters)} ${unit.label} · under ${formatDuration(course.ruckSeconds.toLong())} · at least ${String.format(Locale.US, "%.1f", course.ruckLoadPounds * weightFactor)} ${if (metric) "kg" else "lb"}")
        Text(if (course.combatAft) "Passing combat AFT required" else "Passing AFT using your applicable standard")
        SecondaryButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) { Text(if (expanded) "Close requirements editor" else "Edit requirements & personal goals") }
        if (expanded) {
            Text("Your course requirements", style = MaterialTheme.typography.titleMedium)
            Input("Course name", name, { if (it.length <= 80) name = it }, if (submitted && name.isBlank()) "Enter a course name" else null)
            Input("Four-mile time limit (m:ss)", run, { run = it }, if (submitted && runValue == null) "Use m:ss, from 1:00 to 999:59" else null, "At or below this time")
            Input("Required ruck distance (${unit.label})", distance, { distance = it }, if (submitted && distanceValue == null) "Enter 100 m to 500 km in your selected units" else null, keyboard = KeyboardType.Decimal)
            Input("Ruck time limit (h:mm:ss)", ruckTime, { ruckTime = it }, if (submitted && ruckValue == null) "Use h:mm:ss, from 0:01:00 to 168:00:00" else null, "Must finish strictly under this time")
            Input("Minimum ruck load (${if (metric) "kg" else "lb"})", load, { load = it }, if (submitted && loadValue == null) "Enter 0–300 lb or the equivalent in kg" else null, keyboard = KeyboardType.Decimal)
            LabeledSwitch("Combat job", "Require a passing combat-standard AFT", combat, { combat = it })
            Text("Personal training goals", style = MaterialTheme.typography.titleMedium)
            Input("Personal four-mile goal (m:ss)", runGoal, { runGoal = it }, if (submitted && runGoalValue == null) "Use m:ss, at least 1:00" else null)
            Input("Personal ruck finish goal (h:mm:ss)", ruckGoal, { ruckGoal = it }, if (submitted && ruckGoalValue == null) "Use h:mm:ss, at least 0:01:00" else null)
            Input("Personal AFT goal (optional)", aftGoal, { aftGoal = it }, if (submitted && aftGoal.isNotBlank() && aftValue == null) "Enter 0 to 500 points or leave blank" else null, keyboard = KeyboardType.Number)
            PrimaryButton(onClick = {
                submitted = true
                if (name.isNotBlank() && runValue != null && distanceValue != null && ruckValue != null && loadValue != null && runGoalValue != null && ruckGoalValue != null && (aftGoal.isBlank() || aftValue != null))
                    save(training.copy(course = CourseRequirements(name.trim(), runValue, distanceValue, ruckValue, loadValue, combat), goals = PersonalGoals(runGoalValue, ruckGoalValue, aftValue)))
            }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Saving…" else "Save requirements & goals") }
            Text("Requirements are your own course settings. New workouts keep a snapshot; changing these settings does not rewrite older results.", style = MaterialTheme.typography.bodySmall)
        }
    }
    Panel("TRACKING & BACKUPS") {
        LabeledSwitch("Audio split cues", "Default for new GPS workouts. Uses an installed offline English voice and your media volume.", training.audioCues, { save(training.copy(audioCues = it)) }, !busy)
        AudioTestButton()
        LabeledSwitch("Weekly backup reminder", "Shown in Overview when no JSON backup exists or the last backup is at least seven days old.", training.backupReminders, { save(training.copy(backupReminders = it)) }, !busy)
        Text(training.lastBackupAt?.let { "Last JSON backup: ${trendDate(it)}" } ?: "No JSON backup exported yet", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun CourseOverview(data: AppData, table: ScoreTable, export: () -> Unit) {
    if (backupDue(data)) Panel("KEEP YOUR HISTORY") {
        Text(if (data.training.lastBackupAt == null) "Your history has no exported backup yet." else "It has been at least seven days since your last backup.")
        SecondaryButton(onClick = export, modifier = Modifier.fillMaxWidth()) { Text("Export JSON backup") }
    }
    Panel("YOUR COURSE TARGETS") {
        val c = data.training.course
        Text("${c.name} · 4 miles ≤ ${formatTime(c.runSeconds)}")
        Text("Ruck ${String.format(Locale.US, "%.2f", c.ruckMeters / DistanceUnit.MILES.meters)} mi · ${String.format(Locale.US, "%.1f", c.ruckLoadPounds)} lb minimum · under ${formatDuration(c.ruckSeconds.toLong())}")
        Text(if (c.combatAft) "Passing combat AFT required" else "Passing AFT using your applicable standard")
        data.training.goals.aftPoints?.let { goal ->
            val latest = data.fitness.maxByOrNull { it.date }
            Text("Personal AFT goal: $goal points${latest?.let { " · latest ${table.scores(it).sum()}" }.orEmpty()}")
        }
        data.fitness.filter { it.eventType == EventType.RECORD }.maxByOrNull { it.date }?.let { r ->
            val met = table.passes(r) && (!c.combatAft || r.standard == Standard.COMBAT)
            Status("Latest record AFT: ${if (met) "meets current course requirement" else "below current course requirement"}", met)
        }
        Text("Change requirements and personal goals in Settings. Each result remains in your own history.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun SplitSummary(session: RuckSession) {
    if (session.splits.isEmpty()) return
    Text("${if (session.plan.unit == DistanceUnit.MILES) "MILE" else "KILOMETER"} SPLITS", style = MaterialTheme.typography.labelSmall)
    var previous = 0L
    session.splits.forEachIndexed { index, split ->
        val ordinal = kotlin.math.round(split.distanceMeters / session.plan.unit.meters).toInt()
        val hasPrevious = index > 0 || ordinal == 1
        Text("$ordinal ${session.plan.unit.label} · ${if (hasPrevious) "${formatDuration((split.elapsedMillis - previous) / 1000)} split · " else "Earlier splits unavailable · "}${formatDuration(split.elapsedMillis / 1000)} total")
        previous = split.elapsedMillis
    }
    val remaining = session.distanceMeters - session.splits.last().distanceMeters
    if (remaining > 1) Text("Partial: ${String.format(Locale.US, "%.2f", remaining / session.plan.unit.meters)} ${session.plan.unit.label} · ${formatDuration((session.elapsedMillis - previous) / 1000)}")
    Text("Split crossing times are estimated between accepted GPS fixes.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}


@Composable
private fun AudioTestButton() {
    val context = LocalContext.current
    var status by remember { mutableStateOf("") }
    var player by remember { mutableStateOf<WorkoutAudio?>(null) }
    DisposableEffect(Unit) { onDispose { player?.finishWhenIdle() } }
    SecondaryButton(onClick = {
        player?.finishWhenIdle()
        status = "Preparing offline voice…"
        player = WorkoutAudio(context, { status = it }, { audio -> status = "Playing audio test…"; audio.say("Audio cues are ready. Mile one. Split fifteen minutes. Ahead of target pace by ten seconds."); audio.finishWhenIdle() }, { status = "Audio test completed" })
    }, enabled = status != "Preparing offline voice…" && status != "Playing audio test…") { Text("Test audio cues") }
    if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
}
