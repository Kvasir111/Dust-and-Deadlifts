package com.aft.tracker

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable
internal fun PracticeHistory(records: List<EventPractice>, table: ScoreTable, busy: Boolean, add: () -> Unit, edit: (String) -> Unit, delete: (String) -> Unit) {
    var event by rememberSaveable { mutableStateOf<Event?>(null) }
    PrimaryButton(onClick = add, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Log event practice") }
    Text("Individual practice stays separate from full tests and readiness.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    EventMenu(event, { event = it }, allowAll = true)
    if (records.isEmpty()) MonkeEmpty("One event. One step forward.", "Log a lift, push-ups, sprint-drag-carry, plank or two-mile run.")
    records.filter { event == null || it.event == event }.sortedWith(compareByDescending<EventPractice> { it.date }.thenBy { it.id }).forEach { r ->
        Panel(r.date) {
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
    }
    if (records.isNotEmpty() && records.none { event == null || it.event == event }) Text("No practice saved for this event yet.")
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
internal fun EventPracticeForm(profile: Profile, existing: EventPractice?, table: ScoreTable, busy: Boolean, save: (EventPractice) -> Unit, initialEvent: Event = Event.MDL, dirtyChanged: (Boolean) -> Unit = {}) {
    var date by rememberSaveable { mutableStateOf(existing?.date ?: LocalDate.now().toString()) }
    var age by rememberSaveable { mutableStateOf((existing?.age ?: profile.age).toString()) }
    var standard by rememberSaveable { mutableStateOf(existing?.standard ?: profile.standard) }
    var event by rememberSaveable { mutableStateOf(existing?.event ?: initialEvent) }
    var value by rememberSaveable { mutableStateOf(existing?.let { if (it.event.timed) formatTime(it.result) else it.result.toString() }.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(existing?.notes.orEmpty()) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    ReportEntryChanges(listOf(date, age, standard.name, event.name, value, notes), dirtyChanged)
    val result = (if (event.timed) parseTime(value) else value.toIntOrNull())?.takeIf { validPracticeResult(event, it) }
    val ageValue = age.toIntOrNull()?.takeIf { it in 17..120 }
    val valid = result != null && ageValue != null && validDate(date)
    Page {
        Text("One practice result. No full-test total or qualifying status.", style = MaterialTheme.typography.bodyMedium)
        EventMenu(event, { next -> if (next != null && next != event) { event = next; value = ""; submitted = false } }, enabled = !busy)
        Input("Practice date", date, { date = it }, if (submitted && !validDate(date)) "Use YYYY-MM-DD, today or earlier" else null, enabled = !busy)
        Input("${event.label} (${event.unit})", value, { value = it }, if (submitted && result == null) if (event.timed) "Use m:ss, from 0:01 to 99:59" else "Enter a whole number from 0 to 1000" else null, keyboard = if (event.timed) KeyboardType.Text else KeyboardType.Number, enabled = !busy)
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
