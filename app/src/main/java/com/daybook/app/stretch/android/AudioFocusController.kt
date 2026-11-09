package com.daybook.app.stretch.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.daybook.app.stretch.engine.AudioFocusPort
import com.daybook.app.stretch.engine.StretchEvent

/**
 * May-duck transient focus per cue (the engine abandons it 1.5 s after the last cue). Loss events
 * and "a call is active" are reported to the engine; this class never pauses anything itself.
 */
class AudioFocusController(
    context: Context,
    private val send: (StretchEvent) -> Unit,
) : AudioFocusPort {
    private val lock = Any()
    private val audio = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var request: AudioFocusRequest? = null
    private var released = false
    private val handler = Handler(Looper.getMainLooper())

    private val listener = AudioManager.OnAudioFocusChangeListener { change ->
        AudioEventMapping.forFocusChange(change)?.let(send)
    }

    override fun request() {
        if (AudioEventMapping.isCallMode(audio.mode)) {
            send(AudioEventMapping.forCall())
            return
        }
        val req = synchronized(lock) {
            if (released || request != null) return
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener(listener, handler)
                .build()
                .also { request = it }
        }
        val result = runCatching { audio.requestAudioFocus(req) }.getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            synchronized(lock) { if (request === req) request = null }
            send(AudioEventMapping.forFocusRequestFailed())
        }
    }

    override fun abandon() {
        val req = synchronized(lock) { request.also { request = null } } ?: return
        runCatching { audio.abandonAudioFocusRequest(req) }
    }

    fun release() {
        synchronized(lock) { released = true }
        abandon()
    }
}

/**
 * Detects a call / ringing / VoIP as soon as AudioManager.mode changes (API 31+ listener, no
 * permission), so the routine pauses mid-stretch instead of at the next cue. Below API 31 the
 * check still happens at each cue (AudioFocusController.request) and via focus loss.
 */
class CallModeWatcher(
    context: Context,
    private val send: (StretchEvent) -> Unit,
) {
    private val audio = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var listener: Any? = null

    fun register() {
        if (android.os.Build.VERSION.SDK_INT < 31 || listener != null) return
        listener = Api31.register(audio, send)
        // A call may already be ringing at start.
        if (AudioEventMapping.isCallMode(audio.mode)) send(AudioEventMapping.forCall())
    }

    fun unregister() {
        val l = listener ?: return
        listener = null
        if (android.os.Build.VERSION.SDK_INT >= 31) Api31.unregister(audio, l)
    }

    /** API 31+ listener kept in its own object so older devices never load these classes. */
    @androidx.annotation.RequiresApi(31)
    private object Api31 {
        fun register(audio: AudioManager, send: (StretchEvent) -> Unit): Any {
            val l = AudioManager.OnModeChangedListener { mode ->
                if (AudioEventMapping.isCallMode(mode)) send(AudioEventMapping.forCall())
            }
            runCatching { audio.addOnModeChangedListener(java.util.concurrent.Executor { it.run() }, l) }
            return l
        }

        fun unregister(audio: AudioManager, l: Any) {
            (l as? AudioManager.OnModeChangedListener)?.let { runCatching { audio.removeOnModeChangedListener(it) } }
        }
    }
}

/** Registered only while a routine runs; unplugged headphones / BT drop -> pause. */
class BecomingNoisyWatcher(
    private val context: Context,
    private val send: (StretchEvent) -> Unit,
) {
    private var receiver: BroadcastReceiver? = null

    fun register() {
        if (receiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) send(AudioEventMapping.forBecomingNoisy())
            }
        }
        receiver = r
        ContextCompat.registerReceiver(
            context.applicationContext, r, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    fun unregister() {
        val r = receiver ?: return
        receiver = null
        runCatching { context.applicationContext.unregisterReceiver(r) }
    }
}
