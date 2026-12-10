package com.salva.ivy.alert

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import java.util.Locale
import java.util.UUID

/**
 * Thin wrapper over android.speech.tts.TextToSpeech. Speaks only the short,
 * derived spoken_summary that IVY built — never the raw SMS body.
 */
class TextToSpeechEngine(context: Context) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private val appContext = context.applicationContext

    init {
        tts = TextToSpeech(appContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                tts?.language = Locale.US
                // Speak on the alarm stream so the alert is heard even with the ringer on silent.
                tts?.setAudioAttributes(android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
            }
        }
    }

    /** Speaks [text] and suspends-via-flow-collection until playback finishes (or fails). */
    fun speakBlocking(text: String, volume: Float) = callbackFlow<Unit> {
        val engine = tts
        if (engine == null || !ready) {
            trySend(Unit); close(); return@callbackFlow
        }
        val utteranceId = UUID.randomUUID().toString()
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { trySend(Unit); close() }
            override fun onError(id: String?) { trySend(Unit); close() }
        })
        val params = android.os.Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume.coerceIn(0f, 1f))
        }
        engine.speak(text, TextToSpeech.QUEUE_ADD, params, utteranceId)
        awaitClose { }
    }

    /** Cuts off anything being spoken right now. */
    fun stopNow() { try { tts?.stop() } catch (_: Exception) { } }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
