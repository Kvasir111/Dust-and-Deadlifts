package com.aft.tracker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate

internal fun LazyListScope.practiceHistory(records: List<EventPractice>, event: Event?, select: (Event?) -> Unit, table: ScoreTable, busy: Boolean, add: () -> Unit, edit: (String) -> Unit, delete: (String) -> Unit) {
    section("practice-actions") {
        PrimaryButton(onClick = add, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Log event practice") }
        Text("Individual practice stays separate from full tests and readiness.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        EventMenu(event, select, allowAll = true)
        if (records.isEmpty()) MonkeEmpty("One event. One step forward.", "Log a lift, push-ups, sprint-drag-carry, plank or two-mile run.")
        else if (event != null && records.none { it.event == event }) Text("No practice saved for this event yet.")
    }
    items(records.filter { event == null || it.event == event }.sortedWith(compareByDescending<EventPractice> { it.date }.thenBy { it.id }), key = { it.id }, contentType = { "practice" }) { r ->
        PracticeCard(r, table, busy, edit, delete)
    }
}

@Composable
private fun PracticeCard(r: EventPractice, table: ScoreTable, busy: Boolean, edit: (String) -> Unit, delete: (String) -> Unit) = Panel(shownDate(r.date)) {
    Text(r.event.label, style = MaterialTheme.typography.titleMedium)
    Metric(if (r.event.timed) formatTime(r.result) else "${r.result} ${r.event.unit}", "${table.points(r.event, r.result, r.age, r.standard)} / 100 event points")
    Details("Scoring context & notes", r.id) {
        Text("${r.standard.label} · age ${r.age}")
        Text(r.tableVersion, style = MaterialTheme.typography.bodySmall)
        if (r.notes.isNotBlank()) Text(r.notes)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SecondaryButton(onClick = { edit(r.id) }, enabled = !busy) { Text("Edit practice") }
        TextButton(onClick = { delete(r.id) }, enabled = !busy) { Text("Delete practice", color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun EventMenu(event: Event?, change: (Event?) -> Unit, allowAll: Boolean = false, enabled: Boolean = true) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        SecondaryButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(event?.label ?: "All events") }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            if (allowAll) DropdownMenuItem(text = { Text("All events") }, onClick = { change(null); expanded = false })
            Event.entries.forEach { e -> DropdownMenuItem(text = { Text(e.label) }, onClick = { change(e); expanded = false }) }
        }
    }
}

@Composable
internal fun EventPracticeForm(profile: Profile, existing: EventPractice?, table: ScoreTable, busy: Boolean, save: (EventPractice) -> Unit, initialEvent: Event = Event.MDL, dirtyChanged: (Boolean) -> Unit = {}, weight: WeightStart? = null) {
    var date by rememberSaveable { mutableStateOf(existing?.date ?: LocalDate.now().toString()) }
    var age by rememberSaveable { mutableStateOf((existing?.age ?: profile.age).toString()) }
    var standard by rememberSaveable { mutableStateOf(existing?.standard ?: profile.standard) }
    var event by rememberSaveable { mutableStateOf(existing?.event ?: initialEvent) }
    var value by rememberSaveable { mutableStateOf(existing?.let { if (it.event.timed) formatTime(it.result) else it.result.toString() }.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(existing?.notes.orEmpty()) }
    var clockStart by rememberSaveable { mutableStateOf<Long?>(null) }
    var clockBanked by rememberSaveable { mutableLongStateOf(0L) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    ReportEntryChanges(listOf(date, age, standard.name, event.name, value, notes), dirtyChanged)
    val result = (if (event.timed) parseTime(value) else value.toIntOrNull())?.takeIf { validPracticeResult(event, it) }
    val ageValue = age.toIntOrNull()?.takeIf { it in 17..120 }
    val valid = result != null && ageValue != null && validDate(date)
    Page {
        Text("One practice result. No full-test total or qualifying status.", style = MaterialTheme.typography.bodyMedium)
        EventMenu(event, { next -> if (next != null && next != event) { event = next; value = ""; clockStart = null; clockBanked = 0; submitted = false } }, enabled = !busy)
        DateInput("Practice date", date, { date = it }, if (submitted && !validDate(date)) "Choose a date no later than today" else null, enabled = !busy)
        Input("${event.label} (${event.unit})", value, { value = it }, if (submitted && result == null) if (event.timed) "Use m:ss, from 0:01 to 99:59" else "Enter a whole number from 0 to 1000" else null, keyboard = if (event.timed) KeyboardType.Text else KeyboardType.Number, enabled = !busy)
        Details(when (event) { Event.MDL -> "Adjust weight"; Event.HRP -> "Count reps for me"; else -> "Use the stopwatch" }, "practice-tool") {
            EventInstrument(event, value, EventClock(clockStart, clockBanked), { text, clock -> value = text; clockStart = clock.startedAt; clockBanked = clock.banked }, !busy, weight)
            if (event == Event.RUN) Text("Want GPS distance? Start a 2-mile run in Track. It saves here too.", style = MaterialTheme.typography.bodySmall)
        }
        Details("Scoring context") {
            Input("Age on practice date", age, { age = it }, if (submitted && ageValue == null) "Enter an age from 17 to 120" else null, keyboard = KeyboardType.Number, enabled = !busy)
            StandardPicker(standard, { standard = it }, !busy)
        }
        Text("${standard.label} · age $age", style = MaterialTheme.typography.bodySmall)
        NotesInput(notes, { notes = it }, !busy)
        if (result != null && ageValue != null) Metric("${table.points(event, result, ageValue, standard)} / 100", "Event points · practice only")
        if (submitted && !valid) Text("Check the result, date and scoring context.", color = MaterialTheme.colorScheme.error)
        PrimaryButton(onClick = { submitted = true; if (valid) save(EventPractice(id = existing?.id ?: java.util.UUID.randomUUID().toString(), date = date, age = ageValue, standard = standard, event = event, result = result, notes = notes)) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Saving…" else "Save event practice") }
    }
}
