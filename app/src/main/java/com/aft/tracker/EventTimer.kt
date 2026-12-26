package com.aft.tracker

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.util.Locale

/** Times come from the monotonic clock, so rotation, backgrounding and a sleeping screen lose nothing. */
internal data class EventClock(val startedAt: Long? = null, val banked: Long = 0) {
    val running get() = startedAt != null
    fun elapsed(now: Long) = banked + (startedAt?.let { (now - it).coerceAtLeast(0) } ?: 0)
    fun start(now: Long) = if (running) this else copy(startedAt = now)
    fun stop(now: Long) = EventClock(null, elapsed(now))
}

internal const val PUSH_UP_MILLIS = 120_000L

/** Whole seconds, never in the athlete's favor: round run times up and hold times down. */
internal fun recordedSeconds(event: Event, millis: Long): Int = (if (event.lowerIsBetter) (millis + 999) / 1000 else millis / 1000).toInt()
internal fun stopwatchText(millis: Long): String = String.format(Locale.US, "%d:%02d.%d", millis / 60_000, millis / 1000 % 60, millis / 100 % 10)
internal fun countdownText(millis: Long): String = formatTime(((millis.coerceAtLeast(0) + 999) / 1000).toInt())

@Composable
internal fun rememberTick(running: Boolean): Long {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(running) { do { now = SystemClock.elapsedRealtime(); delay(100) } while (running) }
    return now
}

/** Announce the end of a countdown once, while this screen is open. */
@Composable
internal fun CountdownAlert(finished: Boolean, armed: Boolean) {
    val haptics = LocalHapticFeedback.current
    var pending by remember { mutableStateOf(false) }
    LaunchedEffect(finished, armed) {
        if (armed && !finished) pending = true
        if (finished && pending) {
            pending = false
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 90) }.getOrNull()
            try { tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 500); delay(700) } finally { tone?.release() }
        }
    }
}

/** Where the weight buttons begin when nothing is entered yet. */
internal data class WeightStart(val pounds: Int, val fromHistory: Boolean)
internal fun weightStart(data: AppData, table: ScoreTable, age: Int, standard: Standard): WeightStart? =
    aftWeakPoints(data, table).find { it.event == Event.MDL && it.result > 0 }?.let { WeightStart(it.result, true) }
        ?: table.resultForPoints(Event.MDL, 60, age, standard)?.let { WeightStart(it, false) }

/** The measuring tool for one AFT event. [value] is the same text the result field edits. */
@Composable
internal fun EventInstrument(event: Event, value: String, clock: EventClock, change: (String, EventClock) -> Unit, enabled: Boolean = true, start: WeightStart? = null) {
    when (event) {
        Event.MDL -> if (value.isBlank() && start != null) {
            SecondaryButton(onClick = { change(start.pounds.toString(), clock) }, enabled = enabled, modifier = Modifier.fillMaxWidth().testTag("instrument.start")) {
                Text("Start at ${start.pounds} lb · ${if (start.fromHistory) "last result" else "60 points"}")
            }
        } else {
            val pounds = value.toIntOrNull() ?: 0
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SecondaryButton(onClick = { change((pounds - 10).coerceAtLeast(0).toString(), clock) }, enabled = enabled && pounds > 0, modifier = Modifier.weight(1f)) { Text("− 10 lb") }
                SecondaryButton(onClick = { change((pounds + 10).coerceAtMost(1000).toString(), clock) }, enabled = enabled && pounds < 1000, modifier = Modifier.weight(1f).testTag("instrument.plus")) { Text("+ 10 lb") }
            }
        }
        Event.HRP -> PushUpCounter(value, clock, change, enabled)
        else -> {
            val now = rememberTick(clock.running)
            ClockFace(stopwatchText(clock.elapsed(now)), if (clock.running) "Running" else if (clock.banked > 0) "Stopped" else "Ready")
            PrimaryButton(onClick = {
                val at = SystemClock.elapsedRealtime()
                if (clock.running) clock.stop(at).let { change(formatTime(recordedSeconds(event, it.banked).coerceIn(1, 5999)), it) }
                else change(value, clock.start(at))
            }, enabled = enabled, modifier = Modifier.fillMaxWidth().testTag("instrument.toggle")) { Text(if (clock.running) "Stop" else if (clock.banked > 0) "Resume" else "Start") }
            if (!clock.running && clock.banked > 0) TextButton(onClick = { change("", EventClock()) }, enabled = enabled) { Text("Reset timer") }
        }
    }
}

@Composable
private fun PushUpCounter(value: String, clock: EventClock, change: (String, EventClock) -> Unit, enabled: Boolean) {
    val count = value.toIntOrNull() ?: 0
    val now = rememberTick(clock.running)
    val left = PUSH_UP_MILLIS - clock.elapsed(now)
    // Only taps made here count: an entry opened for editing already has reps and no clock.
    var untimed by rememberSaveable { mutableStateOf(false) }
    val warn = untimed && !clock.running && clock.banked == 0L && count > 0
    val haptics = LocalHapticFeedback.current
    CountdownAlert(finished = left <= 0, armed = clock.running)
    LaunchedEffect(left <= 0, clock.running) { if (left <= 0 && clock.running) change(value, EventClock(null, PUSH_UP_MILLIS)) }
    ClockFace(countdownText(left), when {
        left <= 0 -> "Time. Correct the count if needed."
        clock.running -> "Two-minute limit"
        warn -> "The clock is not running. Tap Start to time this set."
        clock.banked > 0 -> "Clock stopped"
        else -> "Tap Start, then tap once per repetition"
    }, warning = warn)
    // The largest target on screen: it gets tapped without looking.
    Surface(onClick = {
        // A stronger buzz means the rep counted but the clock was never started.
        val notStarted = !clock.running && clock.banked == 0L
        if (notStarted) untimed = true
        haptics.performHapticFeedback(if (notStarted) HapticFeedbackType.LongPress else HapticFeedbackType.VirtualKey)
        change((count + 1).coerceAtMost(1000).toString(), clock)
    }, enabled = enabled, shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp).testTag("instrument.count").semantics { contentDescription = "Count one repetition. $count counted." }) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("$count", style = MaterialTheme.typography.displayLarge, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
            Text("Tap for each rep", style = MaterialTheme.typography.titleMedium)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val toggle = { change(value, if (clock.running) clock.stop(SystemClock.elapsedRealtime()) else clock.start(SystemClock.elapsedRealtime())) }
        val toggleModifier = Modifier.weight(1f).testTag("instrument.toggle")
        if (clock.running || clock.banked > 0) SecondaryButton(onClick = toggle, enabled = enabled && left > 0, modifier = toggleModifier) { Text(if (clock.running) "Stop clock" else "Resume") }
        else PrimaryButton(onClick = toggle, enabled = enabled, modifier = toggleModifier) { Text("Start") }
        SecondaryButton(onClick = { change((count - 1).coerceAtLeast(0).toString(), clock) }, enabled = enabled && count > 0, modifier = Modifier.weight(1f)) { Text("Undo rep") }
    }
}

@Composable
internal fun ClockFace(text: String, caption: String, warning: Boolean = false) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = MaterialTheme.typography.displayLarge, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, maxLines = 1)
        Text(caption, style = if (warning) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            color = if (warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = if (warning) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier)
    }
}
