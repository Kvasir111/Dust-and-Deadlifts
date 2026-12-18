package com.aft.tracker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TargetCountdown(personal: PersonalTools, busy: Boolean, change: (PersonalChange) -> Unit) {
    if (personal.targets.isEmpty()) return
    var today by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(Unit) { while (true) { today = LocalDate.now(); delay(60_000) } }
    val ordered = personal.targets.sortedWith(compareBy<TargetDate> { it.date }.thenBy { it.id })
    val next = ordered.firstOrNull { it.daysRemaining(today) >= 0 } ?: ordered.last()
    Panel("ON THE HORIZON", featured = true) {
        val days = next.daysRemaining(today)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(when { days > 0 -> "$days days"; days == 0L -> "Today"; else -> "${-days} days ago" },
                style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Monospace)
            Column {
                Text(next.name, style = MaterialTheme.typography.titleMedium)
                Text(next.date, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (ordered.size > 1) Details("Other targets · ${ordered.size - 1}") {
            ordered.filterNot { it.id == next.id }.forEach { target ->
                val remaining = target.daysRemaining(today)
                Text("${target.name} · ${target.date} · ${if (remaining > 0) "$remaining days" else if (remaining == 0L) "today" else "${-remaining} days ago"}")
            }
        }
        TargetDatesSettings(personal, busy, change)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TargetDatesSettings(personal: PersonalTools, busy: Boolean, change: (PersonalChange) -> Unit) {
    var managing by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var id by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf("") }
    var delete by rememberSaveable { mutableStateOf<String?>(null) }
    TextButton(onClick = { managing = true }, enabled = !busy, modifier = Modifier.testTag("targets.manage")) {
        Text(if (personal.targets.isEmpty()) "Set target dates" else "Manage targets · ${personal.targets.size}")
    }
    if (managing) ToolDialog("Target dates", { managing = false }) {
        Text("Optional milestones for any course, test or personal goal. Only saved targets appear on Overview.")
        personal.targets.sortedBy { it.date }.forEach { target ->
            Text(target.name, style = MaterialTheme.typography.titleMedium)
            Text(target.date)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { id = target.id; name = target.name; date = target.date; editing = true },
                    modifier = Modifier.testTag("target.edit.${target.id}").semantics { contentDescription = "Edit target ${target.name}" }) { Text("Edit") }
                TextButton(onClick = { delete = target.id }) { Text("Remove") }
            }
        }
        PrimaryButton(onClick = { id = null; name = ""; date = ""; editing = true }, enabled = personal.targets.size < 20, modifier = Modifier.testTag("target.add")) { Text("Add target") }
        if (personal.targets.size == 20) Text("Up to 20 targets can be saved.")
    }
    if (editing) ToolDialog(if (id == null) "New target" else "Edit target", { editing = false }) {
        OutlinedTextField(name, { if (it.length <= 80) name = it }, label = { Text("Target name") }, modifier = Modifier.fillMaxWidth().testTag("target.name"))
        OutlinedTextField(date, { if (it.length <= 10) date = it }, label = { Text("Date (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("target.date"))
        val valid = name.isNotBlank() && runCatching { LocalDate.parse(date).year in 1900..9999 }.getOrDefault(false)
        PrimaryButton(onClick = {
            val target = TargetDate(name.trim(), date, id ?: java.util.UUID.randomUUID().toString())
            change { it.copy(targets = it.targets.filterNot { t -> t.id == target.id } + target) }; editing = false
        }, enabled = valid && !busy, modifier = Modifier.testTag("target.save")) { Text("Save target") }
    }
    delete?.let { key -> AlertDialog(onDismissRequest = { delete = null }, title = { Text("Remove this target?") },
        confirmButton = { TextButton(onClick = { change { it.copy(targets = it.targets.filterNot { t -> t.id == key }) }; delete = null }, modifier = Modifier.testTag("target.delete.confirm")) { Text("Remove") } },
        dismissButton = { TextButton(onClick = { delete = null }) { Text("Cancel") } }) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AftFocusPanel(data: AppData, table: ScoreTable, change: (PersonalChange) -> Unit, practice: (Event) -> Unit, guide: (String) -> Unit) {
    val points = remember(data, table) { aftWeakPoints(data, table) }
    val standard = if (data.training.course.combatAft) Standard.COMBAT else data.profile.standard
    Panel("MONKE FOCUS") {
        Text(points.firstOrNull()?.let { "${it.event.label} · ${it.points} / 100" } ?: "Log an AFT or event practice to find your next focus.", style = MaterialTheme.typography.titleMedium)
        points.firstOrNull()?.let { focus ->
            val threshold = if (focus.points < 60) focus.passingResult else focus.goalResult
            threshold?.let { Text(eventChange(focus.event, focus.result, it), style = MaterialTheme.typography.bodyLarge) }
            TextButton(onClick = { practice(focus.event) }, modifier = Modifier.testTag("focus.practice.next")) { Text("Practice ${focus.event.label}") }
        }
        Details("AFT weak points & goals") {
            Text("${standard.label} · age ${data.profile.age}", style = MaterialTheme.typography.labelLarge)
            Details("Event goal · ${data.personal.eventGoal} points") {
                var goal by rememberSaveable(data.personal.eventGoal) { mutableStateOf(data.personal.eventGoal.toString()) }
                val focus = LocalFocusManager.current
                val keyboard = LocalSoftwareKeyboardController.current
                OutlinedTextField(goal, { if (it.length <= 3 && it.all(Char::isDigit)) goal = it }, label = { Text("Personal goal per event (60–100)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth().testTag("focus.goal"))
                TextButton(onClick = { val target = goal.toInt(); change { it.copy(eventGoal = target) }; focus.clearFocus(); keyboard?.hide() },
                    enabled = goal.toIntOrNull() in 60..100 && goal.toIntOrNull() != data.personal.eventGoal, modifier = Modifier.testTag("focus.goal.save")) { Text("Save event goal") }
            }
            Details("How focus works") {
                Text("Raw results are rescored for your current profile and course Combat setting. Saved scores and readiness evidence stay separate.")
                Text("Passing needs at least 60 in every event and ${standard.requiredTotal} total. Individual observations below are not a combined test.")
            }
            if (points.isEmpty()) TextButton(onClick = { practice(Event.MDL) }) { Text("Log event practice") }
            points.forEach { row ->
                HorizontalDivider()
                Text("${row.event.label} · ${row.points} / 100", style = MaterialTheme.typography.titleMedium)
                Text("${eventResult(row.event, row.result)} · ${row.date} · ${row.source}")
                val ageDays = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(row.date), LocalDate.now())
                if (ageDays > data.training.readinessDays) Text("Older than your ${data.training.readinessDays}-day readiness window", color = MaterialTheme.colorScheme.onSurfaceVariant)
                row.passingResult?.let { Text("Pass: ${eventResult(row.event, it)} · ${eventChange(row.event, row.result, it)}") }
                row.goalResult?.let { Text("${data.personal.eventGoal}-point goal: ${eventResult(row.event, it)} · ${eventChange(row.event, row.result, it)}") }
                    ?: Text("No published threshold for this goal and scoring context.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { practice(row.event) }, modifier = Modifier.testTag("focus.practice.${row.event.name}")) { Text("Practice event") }
                    TextButton(onClick = { guide(when (row.event) { Event.MDL -> "mdl"; Event.HRP -> "hrp"; Event.SDC -> "sdc"; Event.PLK -> "plank"; Event.RUN -> "2mr" }) }, modifier = Modifier.testTag("focus.guide.${row.event.name}")) { Text("Training reference") }
                }
            }
            val missing = Event.entries.filter { event -> points.none { it.event == event } }
            if (missing.isNotEmpty()) Text("No observation: ${missing.joinToString { it.label }}")
        }
    }
}

@Composable
internal fun MilestoneSummary(points: List<TrendPoint>, category: TrendCategory, metric: TrendMetric) {
    val direction = milestoneDirection(category, metric.key)
    val comparison = milestoneComparison(points, direction) ?: return
    Details("Milestone comparisons", "${category.name}.${metric.key}") {
        listOf("First" to comparison.first, "Latest" to comparison.latest, "Best" to comparison.best).forEach { (label, point) ->
            point?.let { Text("$label: ${metric.format(it.value)} ${metric.unit} · ${trendDate(it.timestamp)}") }
        }
        if (direction == MilestoneDirection.NEUTRAL) Text("Range: ${metric.format(points.minOf { it.value })}–${metric.format(points.maxOf { it.value })} ${metric.unit}. These measurements are not ranked as better or worse.")
        listOf(30 to comparison.baseline30, 90 to comparison.baseline90).forEach { (days, base) ->
            if (base == null) Text("$days-day change: no earlier comparison available")
            else {
                val difference = comparison.latest.value - base.value
                Text("$days-day change: ${if (difference > 0) "+" else if (difference < 0) "−" else ""}${metric.format(kotlin.math.abs(difference))} ${metric.unit} · baseline ${trendDate(base.timestamp)}")
            }
        }
        Text("Uses the selected metric and session filter. 30/90-day baselines use the last entry on or before that date; dates and scoring context remain visible in recorded values.", style = MaterialTheme.typography.bodySmall)
        if (category == TrendCategory.RUCK) Text("Pace comparisons may involve different distances, loads and terrain.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun ToolDialog(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().fillMaxHeight().imePadding().testTag("tool.content")) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(vertical = 16.dp))
                        TextButton(onClick = close) { Text("Close") }
                    }
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
                }
            }
        }
    }
}
