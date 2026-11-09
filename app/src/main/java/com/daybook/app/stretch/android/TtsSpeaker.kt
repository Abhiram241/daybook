package com.daybook.app.stretch.android

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.daybook.app.stretch.engine.SpeechPort
import com.daybook.app.stretch.engine.StretchEvent
import java.util.Locale

/** Utterance id <-> engine token. The token is echoed back on SpeechDone/SpeechFailed. */
object UtteranceIds {
    fun forToken(token: Int): String = "stretch-$token"
    fun tokenOf(utteranceId: String?): Int? = utteranceId?.removePrefix("stretch-")?.toIntOrNull()
}

/**
 * TextToSpeech adapter. Created only while a routine runs; [release] shuts the engine down.
 * No voice / language data -> sends TtsUnavailable once (routine continues with beeps).
 */
class TtsSpeaker(
    context: Context,
    private val settings: StretchSettings,
    private val send: (StretchEvent) -> Unit,
) : SpeechPort {
    private val lock = Any()
    private var tts: TextToSpeech? = null
    private var ready = false
    private var unavailable = false
    private var released = false
    private var pending: Pair<String, Int>? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status -> onInit(status) }
    }

    private fun onInit(status: Int) {
        var toSpeak: Pair<String, Int>? = null
        var failed = false
        synchronized(lock) {
            val engine = tts
            if (released || engine == null) { engine?.shutdown(); return }
            if (status != TextToSpeech.SUCCESS || !configure(engine)) {
                unavailable = true
                failed = true
            } else {
                ready = true
                engine.setOnUtteranceProgressListener(listener)
                toSpeak = pending
            }
            pending = null
        }
        if (failed) send(StretchEvent.TtsUnavailable)
        toSpeak?.let { speak(it.first, it.second) }
    }

    /** false = no usable voice/language data. */
    private fun configure(engine: TextToSpeech): Boolean {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        runCatching { engine.setAudioAttributes(attrs) }
        runCatching { engine.setSpeechRate(settings.speechRate) }
        val locale = settings.languageTag?.let { Locale.forLanguageTag(it) } ?: Locale.getDefault()
        val lang = runCatching { engine.setLanguage(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) return false
        settings.voiceName?.let { name ->
            runCatching { engine.voices?.firstOrNull { it.name == name }?.let { engine.voice = it } }
        }
        return true
    }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit
        override fun onDone(utteranceId: String?) {
            UtteranceIds.tokenOf(utteranceId)?.let { send(StretchEvent.SpeechDone(it)) }
        }
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            UtteranceIds.tokenOf(utteranceId)?.let { send(StretchEvent.SpeechFailed(it)) }
        }
        override fun onError(utteranceId: String?, errorCode: Int) = onError(utteranceId)
    }

    override fun speak(text: String, token: Int) {
        val engine: TextToSpeech
        synchronized(lock) {
            if (released) return
            if (unavailable) { send(StretchEvent.SpeechFailed(token)); return }
            if (!ready) { pending = text to token; return }
            engine = tts ?: return
        }
        val r = runCatching {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), UtteranceIds.forToken(token))
        }.getOrDefault(TextToSpeech.ERROR)
        if (r != TextToSpeech.SUCCESS) send(StretchEvent.SpeechFailed(token))
    }

    override fun cancel() {
        val engine = synchronized(lock) { pending = null; if (ready) tts else null }
        runCatching { engine?.stop() }
    }

    fun release() {
        val engine = synchronized(lock) {
            if (released) return
            released = true; ready = false; pending = null
            tts.also { tts = null }
        }
        runCatching { engine?.stop() }
        runCatching { engine?.shutdown() }
    }
}
