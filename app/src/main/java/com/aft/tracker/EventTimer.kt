package com.aft.tracker

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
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

/** The measuring tool for one AFT event. [value] is the same text the result field edits. */
@Composable
internal fun EventInstrument(event: Event, value: String, clock: EventClock, change: (String, EventClock) -> Unit, enabled: Boolean = true) {
    when (event) {
        Event.MDL -> {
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
    CountdownAlert(finished = left <= 0, armed = clock.running)
    LaunchedEffect(left <= 0, clock.running) { if (left <= 0 && clock.running) change(value, EventClock(null, PUSH_UP_MILLIS)) }
    ClockFace(countdownText(left), if (left <= 0) "Time. Correct the count if needed." else if (clock.running) "Two-minute limit" else "Tap Start, then tap once per repetition")
    // The largest target on screen: it gets tapped without looking.
    Surface(onClick = { change((count + 1).coerceAtMost(1000).toString(), clock) }, enabled = enabled, shape = MaterialTheme.shapes.extraLarge,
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
internal fun ClockFace(text: String, caption: String) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = MaterialTheme.typography.displayLarge, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, maxLines = 1)
        Text(caption, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
