package com.aft.tracker

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

internal data class ScoreGain(val event: Event, val from: Int, val to: Int, val points: Int)

private fun pointGain(points: Int) = if (points == 1) "+1 pt" else "+$points pts"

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

@Composable
internal fun ScorePlanner(data: AppData, table: ScoreTable) {
    val standard = if (data.training.course.combatAft) Standard.COMBAT else data.profile.standard
    val age = data.profile.age
    val known = remember(data) { aftWeakPoints(data, table).associate { it.event to it.result } }
    val base = remember(known) { Event.entries.map { known[it] ?: table.resultForPoints(it, 60, age, standard) ?: 1 } }
    var plan by rememberSaveable(base) { mutableStateOf(base) }
    val scores = Event.entries.map { table.points(it, plan[it.ordinal], age, standard) }
    val change = scores.sum() - Event.entries.sumOf { table.points(it, base[it.ordinal], age, standard) }
    val passes = scores.all { it >= 60 } && scores.sum() >= standard.requiredTotal
    val missing = Event.entries.filter { it !in known }
    Text(when {
        missing.isEmpty() -> "Starts from your latest result in each event."
        known.isEmpty() -> "You have no results yet, so every event starts at the 60-point minimum."
        else -> "No result yet for ${missing.joinToString { it.label.lowercase() }}. ${if (missing.size == 1) "It starts" else "They start"} at the 60-point minimum."
    } + " Nothing here is saved.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Panel("IF YOU HIT THESE", featured = true) {
        Metric("${scores.sum()} / 500", if (change == 0) "${if (known.isEmpty()) "Example with minimum scores" else "Your starting point"} · ${standard.label} · age $age" else "${if (change > 0) "+" else "−"}${kotlin.math.abs(change)} points · ${standard.label} · age $age")
        Status(if (passes) "Would meet AFT standard" else "Would be below AFT standard", passes)
        if (plan != base) TextButton(onClick = { plan = base }) { Text("Reset to starting point") }
    }
    val returns = remember(plan, age, standard) { bestReturns(Event.entries.associateWith { plan[it.ordinal] }, age, standard, table) }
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
    Panel("TRY DIFFERENT RESULTS") {
        Event.entries.forEach { event ->
            val value = plan[event.ordinal]
            val step = event.plannerStep
            fun set(next: Int) { if (validPracticeResult(event, next)) plan = plan.toMutableList().also { it[event.ordinal] = next } }
            if (event.ordinal > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(event.label, style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(eventResult(event, value), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                Text("${scores[event.ordinal]} pts", style = MaterialTheme.typography.labelLarge)
                FilledTonalIconButton(onClick = { set(value - step) }, enabled = validPracticeResult(event, value - step), modifier = Modifier.size(48.dp).semantics { contentDescription = "Lower ${event.label}" }) { Text("−", style = MaterialTheme.typography.titleLarge) }
                FilledTonalIconButton(onClick = { set(value + step) }, enabled = validPracticeResult(event, value + step), modifier = Modifier.size(48.dp).testTag("planner.plus.${event.name}").semantics { contentDescription = "Raise ${event.label}" }) { Text("+", style = MaterialTheme.typography.titleLarge) }
            }
            Text(nextGain(event, value, age, standard, table)?.let { "${eventChange(event, value, it.to)} for ${pointGain(it.points)}" } ?: "Maximum points",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
