package com.aft.tracker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate

internal enum class FitnessView(val label: String) { TESTS("Full tests"), PRACTICE("Event practice"), PLANNER("What-if") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FitnessHistory(data: AppData, table: ScoreTable, view: FitnessView, select: (FitnessView) -> Unit, add: () -> Unit, edit: (String) -> Unit, delete: (String) -> Unit, busy: Boolean,
    addPractice: () -> Unit, editPractice: (String) -> Unit, testDay: () -> Unit) {
    var practiceEvent by rememberSaveable { mutableStateOf<Event?>(null) }
    val context = LocalContext.current
    val draft = remember { TestDayStore(context).load() }
    val tests = remember(data.fitness) { data.fitness.latestFirst() }
    val planner = rememberPlanner(data, table)
    val pinTotal = LocalDensity.current.fontScale <= 1.3f && with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } >= 500.dp
    LazyPage(scrollKey = view) {
        section("header") {
            MonkeBanner(MonkeSection.AFT, compact = true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FitnessView.entries.forEach { choice -> FilterChip(selected = view == choice, onClick = { select(choice) }, label = { Text(choice.label) }, modifier = Modifier.testTag("fitness.${choice.name}")) }
            }
        }
        when (view) {
            FitnessView.PRACTICE -> practiceHistory(data.eventPractice, practiceEvent, { practiceEvent = it }, table, busy, addPractice, editPractice, delete)
            FitnessView.PLANNER -> scorePlanner(planner, pinTotal)
            FitnessView.TESTS -> {
                section("actions") {
                    PrimaryButton(onClick = add, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Log an AFT") }
                    SecondaryButton(onClick = testDay, enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("testday.open")) {
                        Text(draft?.let { d -> d.event?.let { "Resume test day · event ${d.step + 1} of 5" } ?: "Resume test day · ready to save" } ?: "Start test day · timers & counter")
                    }
                    if (tests.isEmpty()) MonkeEmpty("Every monke starts somewhere", "Log your first practice or record AFT. Your five-event history starts here.")
                }
                items(tests, key = { it.id }, contentType = { "aft" }) { FitnessCard(it, table, busy, edit, delete) }
                section("about") { Details("About AFT scoring") { Text("Standard five-event tests only. Profile exemptions and alternate aerobic events are not scored in this version.", style = MaterialTheme.typography.bodyMedium) } }
            }
        }
    }
}

@Composable
private fun FitnessCard(r: FitnessRecord, table: ScoreTable, busy: Boolean, edit: (String) -> Unit, delete: (String) -> Unit) = Panel(shownDate(r.date)) {
    val scores = remember(r) { table.scores(r) }
    val passes = remember(r) { table.passes(r) }
    Text("${r.eventType.label} · ${r.standard.label} · age ${r.age}")
    Metric("${scores.sum()} / 500", "Total score")
    Status(if (passes) "Meets AFT standard" else "Below AFT standard", passes)
    Details("Event breakdown", r.id) {
        Event.entries.forEachIndexed { i, event ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(event.label, style = MaterialTheme.typography.bodyMedium)
                    Text(eventResult(event, r.results[i]), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("${scores[i]} pts", style = MaterialTheme.typography.labelLarge)
            }
        }
        Text(r.tableVersion, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (r.notes.isNotBlank()) Text(r.notes)
    }
    RecordActions({ edit(r.id) }, { delete(r.id) }, busy)
}

@Composable
internal fun StandardPicker(standard: Standard, change: (Standard) -> Unit, enabled: Boolean = true) {
    Column {
        Text("Scoring standard", style = MaterialTheme.typography.titleSmall)
        Standard.entries.forEach { s ->
            Surface(onClick = { change(s) }, enabled = enabled, color = Color.Transparent, modifier = Modifier.fillMaxWidth().semantics { selected = standard == s; role = Role.RadioButton }) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                    RadioButton(selected = standard == s, onClick = null, enabled = enabled)
                    Text(s.label, Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp))
                }
            }
        }
    }
}

@Composable
internal fun FitnessForm(profile: Profile, existing: FitnessRecord?, table: ScoreTable, busy: Boolean, save: (FitnessRecord) -> Unit, dirtyChanged: (Boolean) -> Unit, prefill: List<String>? = null) {
    var date by rememberSaveable { mutableStateOf(existing?.date ?: LocalDate.now().toString()) }
    var age by rememberSaveable { mutableStateOf((existing?.age ?: profile.age).toString()) }
    var standard by rememberSaveable { mutableStateOf(existing?.standard ?: profile.standard) }
    var values by rememberSaveable { mutableStateOf(Event.entries.mapIndexed { i, e -> existing?.results?.get(i)?.let { if (e.timed) formatTime(it) else it.toString() } ?: prefill?.getOrNull(i).orEmpty() }) }
    var notes by rememberSaveable { mutableStateOf(existing?.notes.orEmpty()) }
    var eventType by rememberSaveable { mutableStateOf(existing?.eventType ?: EventType.PRACTICE) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    ReportEntryChanges(listOf(date, age, standard.name, eventType.name, notes) + values, dirtyChanged)
    val parsed = Event.entries.mapIndexed { i, e -> if (e.timed) parseTime(values[i]) else values[i].toIntOrNull()?.takeIf { it in 0..1000 } }
    val ageNumber = age.toIntOrNull()?.takeIf { it in 17..120 }
    val valid = validDate(date) && ageNumber != null && parsed.all { it != null }
    val preview = if (valid) FitnessRecord(existing?.id ?: "preview", date, ageNumber, standard, parsed.filterNotNull(), notes) else null
    Page {
        Text("Enter the raw results. Points calculate from your scoring standard and age on the test date.")
        EventTypePicker(eventType, { eventType = it }, !busy)
        DateInput("Test date", date, { date = it }, if (submitted && !validDate(date)) "Choose a date no later than today" else null, enabled = !busy)
        Input("Age on test date", age, { age = it }, if (submitted && ageNumber == null) "Enter an age from 17 to 120" else null, keyboard = KeyboardType.Number, enabled = !busy)
        StandardPicker(standard, { standard = it }, !busy)
        Event.entries.forEachIndexed { i, e ->
            Input("${e.label} (${e.unit})", values[i], { v -> values = values.toMutableList().also { it[i] = v } },
                if (submitted && parsed[i] == null) (if (e.timed) "Enter m:ss, for example 2:05" else "Enter a whole number from 0 to 1000") else null,
                if (e.timed) "Minutes:seconds, for example 2:05" else if (e == Event.MDL) "Total weight including the hex bar" else "Correctly completed repetitions",
                if (e.timed) KeyboardType.Text else KeyboardType.Number, !busy)
        }
        NotesInput(notes, { notes = it }, !busy)
        preview?.let { r -> Panel("LIVE SCORE") {
            Metric("${table.scores(r).sum()} / 500", "${standard.requiredTotal} total required · at least 60 in every event")
            Text(table.scores(r).mapIndexed { i, points -> "${Event.entries[i].name}: $points" }.joinToString(" · "))
            Status(if (table.passes(r)) "Meets AFT standard" else "Below AFT standard", table.passes(r))
        } }
        if (submitted && !valid) Text("Check the highlighted fields above.", color = MaterialTheme.colorScheme.error)
        PrimaryButton(onClick = { submitted = true; if (valid) save(FitnessRecord(id = existing?.id ?: java.util.UUID.randomUUID().toString(), date = date, age = ageNumber, standard = standard, results = parsed.filterNotNull(), notes = notes, eventType = eventType)) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Saving…" else "Save AFT") }
        Text("Scoring tables effective June 1, 2025. This personal tracker does not submit results to Army systems.", style = MaterialTheme.typography.bodySmall)
    }
}
