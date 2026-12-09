package com.aft.tracker

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlin.math.abs
import kotlin.math.roundToLong

fun spokenDuration(seconds: Long): String {
    val total = seconds.coerceAtLeast(0)
    return listOfNotNull((total / 3600).takeIf { it > 0 }?.let { "$it hours" }, (total / 60 % 60).takeIf { it > 0 }?.let { "$it minutes" },
        (total % 60).takeIf { it > 0 || total == 0L }?.let { "$it seconds" }).joinToString(" ")
}
fun splitCue(session: RuckSession, index: Int): String {
    val split = session.splits[index]
    val previous = session.splits.getOrNull(index - 1)?.elapsedMillis ?: 0L
    val difference = session.plan.secondsPerMeter?.let { split.distanceMeters * it - split.elapsedMillis / 1000.0 }
    val ordinal = kotlin.math.round(split.distanceMeters / session.plan.unit.meters).toInt()
    val interval = if (index > 0 || ordinal == 1) "Split ${spokenDuration((split.elapsedMillis - previous) / 1000)}. " else ""
    return "${if (session.plan.unit == DistanceUnit.MILES) "Mile" else "Kilometer"} ${ordinal}. " +
        "${interval}Total ${spokenDuration(split.elapsedMillis / 1000)}. " +
        "Average pace ${spokenDuration((split.elapsedMillis / 1000.0 / ordinal).roundToLong())} per ${if (session.plan.unit == DistanceUnit.MILES) "mile" else "kilometer"}. " +
        (difference?.let { "${if (it >= 0) "Ahead of" else "Behind"} target pace by ${spokenDuration(abs(it).roundToLong())}." } ?: "")
}

/** Offline voices only; unavailable speech never interrupts GPS or record saving. */
class WorkoutAudio(context: Context, private val report: (String) -> Unit, private val readyCallback: (WorkoutAudio) -> Unit = {}, private val spokenCallback: () -> Unit = {}) {
    private val handler = Handler(Looper.getMainLooper())
    private var ready = false
    private var closed = false
    private var finishing = false
    private var pending = 0
    private var warned = false
    private var engine: TextToSpeech? = null
    init {
        runCatching { engine = TextToSpeech(context.applicationContext) { status -> handler.post { initialize(status) } } }
            .onFailure { unavailable() }
    }
    private fun unavailable() {
        if (!warned && !closed) { warned = true; report("Audio cues unavailable. Install an offline English text-to-speech voice in device settings. Tracking still works.") }
    }
    private fun initialize(status: Int) {
        if (closed) { engine?.shutdown(); return }
        if (status != TextToSpeech.SUCCESS) { unavailable(); return }
        val speech = engine ?: return
        val voice = speech.voices?.filter { !it.isNetworkConnectionRequired && it.locale.language == "en" }?.sortedBy { if (it.locale.country == "US") 0 else 1 }?.firstOrNull()
        if (voice == null || speech.setVoice(voice) != TextToSpeech.SUCCESS) { unavailable(); return }
        speech.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        speech.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) { handler.post { pending = (pending - 1).coerceAtLeast(0); spokenCallback(); if (finishing && pending == 0) close() } }
            @Deprecated("Legacy callback")
            override fun onError(id: String?) { handler.post { pending = (pending - 1).coerceAtLeast(0); unavailable(); if (finishing && pending == 0) close() } }
        })
        ready = true
        if (!finishing) readyCallback(this) else close()
    }
    fun say(text: String) {
        if (!ready || closed || finishing) return
        pending++
        if (engine?.speak(text, TextToSpeech.QUEUE_ADD, null, "cue-${System.nanoTime()}") != TextToSpeech.SUCCESS) { pending--; unavailable() }
    }
    fun finishWhenIdle() {
        finishing = true
        if (pending == 0) close() else handler.postDelayed({ close() }, 30000)
    }
    private fun close() { if (!closed) { closed = true; ready = false; engine?.stop(); engine?.shutdown(); handler.removeCallbacksAndMessages(null) } }
}
