package com.aft.tracker

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

private val Event.testCue get() = when (this) {
    Event.MDL -> "Enter the heaviest weight you complete for three reps."
    Event.HRP -> "Two minutes. Count only correctly completed repetitions."
    Event.SDC -> "Start on \"go\". Stop when you cross the line."
    Event.PLK -> "Start when you are in position. Stop when form breaks."
    Event.RUN -> "Start on \"go\". Stop as you finish two miles."
}

@Composable
internal fun TestDayScreen(age: Int, standard: Standard, table: ScoreTable, weight: WeightStart?, review: (List<String>) -> Unit, end: () -> Unit) {
    val context = LocalContext.current
    val store = remember { TestDayStore(context) }
    var day by remember { mutableStateOf(store.load() ?: TestDay()) }
    var confirmEnd by rememberSaveable { mutableStateOf(false) }
    fun change(next: TestDay) { day = next; store.save(next) }
    val view = LocalView.current
    DisposableEffect(view) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    val event = day.event
    Page(scrollKey = day.step to (day.restEndsAt != null)) {
        LinearProgressIndicator(progress = { day.step / Event.entries.size.toFloat() }, modifier = Modifier.fillMaxWidth())
        when {
            event == null -> {
                Heading("All events done", "Check the results, then save them as an AFT.")
                PrimaryButton(onClick = { review(day.values) }, modifier = Modifier.fillMaxWidth().testTag("testday.review")) { Text("Review & save AFT") }
            }
            day.restEndsAt != null -> {
                val now = rememberTick(true)
                val left = day.restEndsAt!! - now
                CountdownAlert(finished = left <= 0, armed = true)
                Heading("Rest", "Next: ${event.label}")
                ClockFace(countdownText(left), if (left > 0) "Rest remaining" else "Ready when you are")
                PrimaryButton(onClick = { change(day.copy(restEndsAt = null)) }, modifier = Modifier.fillMaxWidth().testTag("testday.next")) { Text("Go to ${event.label.lowercase()}") }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SecondaryButton(onClick = { change(day.copy(restEndsAt = day.restEndsAt!! - 60_000)) }, enabled = left > 60_000, modifier = Modifier.weight(1f)) { Text("− 1 min") }
                    SecondaryButton(onClick = { change(day.copy(restEndsAt = maxOf(day.restEndsAt!!, now) + 60_000)) }, modifier = Modifier.weight(1f)) { Text("+ 1 min") }
                }
            }
            else -> {
                Heading(event.label, event.testCue)
                val value = day.values[day.step]
                EventInstrument(event, value, day.clock, { text, clock -> change(day.edit(text, clock)) }, start = weight)
                if (event != Event.HRP && !day.clock.running) Input("${event.label} (${event.unit})", value, { change(day.edit(it, day.clock)) },
                    if (value.isNotEmpty() && eventValue(event, value) == null) (if (event.timed) "Use m:ss, for example 2:05" else "Enter a whole number from 0 to 1000") else null,
                    keyboard = if (event.timed) KeyboardType.Text else KeyboardType.Number)
                val result = eventValue(event, value)
                if (result != null && !day.clock.running) Text("${table.points(event, result, age, standard)} / 100 points", style = MaterialTheme.typography.titleMedium)
                PrimaryButton(onClick = { change(day.advance(SystemClock.elapsedRealtime())) }, enabled = result != null && !day.clock.running,
                    modifier = Modifier.fillMaxWidth().testTag("testday.done")) { Text(if (event == Event.RUN) "Finish events" else "Save & rest") }
                if (result == null && !day.clock.running) TextButton(onClick = { change(day.advance(SystemClock.elapsedRealtime())) }) { Text("Skip for now") }
            }
        }
        val done = Event.entries.filter { it.ordinal < day.step }
        if (done.isNotEmpty()) Panel("So far · ${done.sumOf { e -> day.result(e)?.let { table.points(e, it, age, standard) } ?: 0 }} points") {
            done.forEach { e ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(e.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(day.result(e)?.let { "${eventResult(e, it)} · ${table.points(e, it, age, standard)} pts" } ?: "Skipped", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        if (day.step > 0) TextButton(onClick = { change(day.back()) }) { Text("Back to ${Event.entries[day.step - 1].label.lowercase()}") }
        Text("Progress is kept if you leave this screen. Rest times are training defaults; follow your grader on a real test.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { confirmEnd = true }) { Text("Discard test day", color = MaterialTheme.colorScheme.error) }
    }
    if (confirmEnd) AlertDialog(onDismissRequest = { confirmEnd = false }, title = { Text("Discard this test day?") }, text = { Text("The results entered so far are deleted. Saved AFTs are not affected.") },
        confirmButton = { TextButton(onClick = { store.clear(); confirmEnd = false; end() }) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { confirmEnd = false }) { Text("Keep going") } })
}
