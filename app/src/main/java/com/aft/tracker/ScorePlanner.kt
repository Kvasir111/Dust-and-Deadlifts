package com.aft.tracker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

internal data class ScoreGain(val event: Event, val from: Int, val to: Int, val points: Int)

private fun pointGain(points: Int) = "${if (points < 0) "−" else "+"}${kotlin.math.abs(points)} ${if (kotlin.math.abs(points) == 1) "pt" else "pts"}"

internal val Event.plannerStep get() = when (this) { Event.MDL -> 10; Event.HRP, Event.SDC -> 1; Event.PLK, Event.RUN -> 5 }

/** The nearest published result worth more points, or null at the event maximum. */
internal fun nextGain(event: Event, result: Int, age: Int, standard: Standard, table: ScoreTable): ScoreGain? {
    val now = table.points(event, result, age, standard)
    if (now >= 100) return null
    val target = table.resultForPoints(event, now + 1, age, standard) ?: return null
    return ScoreGain(event, result, target, table.points(event, target, age, standard) - now)
}

/** Events use different units, so compare what the same relative improvement buys in each. */
internal fun bestReturns(results: Map<Event, Int>, age: Int, standard: Standard, table: ScoreTable, percent: Int = 5): List<ScoreGain> =
    results.mapNotNull { (event, result) ->
        val change = ceil(result * percent / 100.0).toInt().coerceAtLeast(1).let { if (event == Event.MDL) ceil(it / 10.0).toInt() * 10 else it }
        val target = (if (event.lowerIsBetter) result - change else result + change).takeIf { validPracticeResult(event, it) } ?: return@mapNotNull null
        val gain = table.points(event, target, age, standard) - table.points(event, result, age, standard)
        if (gain > 0) ScoreGain(event, result, target, gain) else null
    }.sortedWith(compareByDescending<ScoreGain> { it.points }.thenBy { it.event.ordinal })

internal class PlannerState(val data: AppData, val table: ScoreTable, val known: Map<Event, Int>, val base: List<Int>, private val stored: MutableState<List<Int>>) {
    val standard = data.planningStandard
    val age = data.profile.age
    var plan by stored
    val scores get() = Event.entries.map { table.points(it, plan[it.ordinal], age, standard) }
    val change get() = scores.sum() - Event.entries.sumOf { table.points(it, base[it.ordinal], age, standard) }
    val passes get() = scores.let { all -> all.all { it >= 60 } && all.sum() >= standard.requiredTotal }
}

@Composable
internal fun rememberPlanner(data: AppData, table: ScoreTable): PlannerState {
    val known = remember(data) { aftWeakPoints(data, table).associate { it.event to it.result } }
    val base = remember(known, data) { Event.entries.map { known[it] ?: table.resultForPoints(it, 60, data.profile.age, data.planningStandard) ?: 1 } }
    val plan = rememberSaveable(base) { mutableStateOf(base) }
    return remember(data, known, base, plan) { PlannerState(data, table, known, base, plan) }
}

/** The total stays in view while results change; with enlarged text it scrolls away so the controls keep their room. */
internal fun LazyListScope.scorePlanner(state: PlannerState, pinTotal: Boolean) {
    section("planner-note") { PlannerNote(state) }
    if (pinTotal) stickyHeader(key = "planner-total", contentType = "planner-total") { PlannerTotal(state) }
    else item(key = "planner-total", contentType = "planner-total") { PlannerTotal(state) }
    section("planner-controls") { PlannerControls(state) }
    section("planner-returns") { PlannerReturns(state) }
}

@Composable
private fun PlannerNote(state: PlannerState) {
    val missing = Event.entries.filter { it !in state.known }
    Text(when {
        missing.isEmpty() -> "Starts from your latest result in each event."
        state.known.isEmpty() -> "You have no results yet, so every event starts at the 60-point minimum."
        else -> "No result yet for ${missing.joinToString { it.label.lowercase() }}. ${if (missing.size == 1) "It starts" else "They start"} at the 60-point minimum."
    } + " Nothing here is saved.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PlannerTotal(state: PlannerState) {
    // The page color behind the card hides rows scrolling underneath its rounded corners.
    Surface(Modifier.fillMaxWidth().testTag("planner.total"), color = MaterialTheme.colorScheme.background) {
        Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text("${state.scores.sum()} / 500", style = MaterialTheme.typography.headlineMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
                    if (state.change != 0) Text(pointGain(state.change), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                }
                Text(if (state.passes) "Would meet AFT standard" else "Would be below AFT standard", style = MaterialTheme.typography.labelLarge)
                Text("${if (state.change == 0 && state.known.isEmpty()) "Example · " else ""}${state.standard.label} · age ${state.age}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PlannerControls(state: PlannerState) = Panel("TRY DIFFERENT RESULTS") {
    val scores = state.scores
    Event.entries.forEach { event ->
        val value = state.plan[event.ordinal]
        val step = event.plannerStep
        fun set(next: Int) { if (validPracticeResult(event, next)) state.plan = state.plan.toMutableList().also { it[event.ordinal] = next } }
        if (event.ordinal > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(event.label, style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(eventResult(event, value), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            Text("${scores[event.ordinal]} pts", style = MaterialTheme.typography.labelLarge)
            FilledTonalIconButton(onClick = { set(value - step) }, enabled = validPracticeResult(event, value - step), modifier = Modifier.size(48.dp).semantics { contentDescription = "Lower ${event.label}" }) { Text("−", style = MaterialTheme.typography.titleLarge) }
            FilledTonalIconButton(onClick = { set(value + step) }, enabled = validPracticeResult(event, value + step), modifier = Modifier.size(48.dp).testTag("planner.plus.${event.name}").semantics { contentDescription = "Raise ${event.label}" }) { Text("+", style = MaterialTheme.typography.titleLarge) }
        }
        Text(nextGain(event, value, state.age, state.standard, state.table)?.let { "${eventChange(event, value, it.to)} for ${pointGain(it.points)}" } ?: "Maximum points",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    TextButton(onClick = { state.plan = state.base }, enabled = state.plan != state.base) { Text("Reset to starting point") }
}

@Composable
private fun PlannerReturns(state: PlannerState) {
    val returns = remember(state.plan, state.age, state.standard) { bestReturns(Event.entries.associateWith { state.plan[it.ordinal] }, state.age, state.standard, state.table) }
    if (returns.isNotEmpty()) Panel("BEST RETURN") {
        returns.take(3).forEachIndexed { index, gain ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(gain.event.label, style = MaterialTheme.typography.bodyLarge, fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Normal)
                    Text("${eventResult(gain.event, gain.from)} → ${eventResult(gain.event, gain.to)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(pointGain(gain.points), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        Text("Points from improving each event by about 5%. Your body may find some of these harder than others.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
