package com.daybook.app.ui.stretch.meditate

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import com.daybook.app.data.meditate.MeditateSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext

/**
 * Plays the end tone (and the small start / interval bells). Every sound starts at zero gain and
 * ramps with [MeditateLogic.fadeGain], so nothing ever begins at full volume. Cancel the calling
 * coroutine to stop: tracks, focus and vibration are released in `finally`.
 */
class MeditateTonePlayer(context: Context) {
    private val app = context.applicationContext
    private val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun attrs(inSilent: Boolean): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(if (inSilent) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

    /** The full end tone per [s]: fade-in, repeats with gap, optional vibration, auto-stop. */
    suspend fun playEnd(s: MeditateSettings, previewFadeCapSec: Int? = null) {
        val at = attrs(s.playInSilent)
        val focus = requestFocus(at)
        val fadeSec = (previewFadeCapSec?.let { minOf(it, s.fadeSeconds) } ?: s.fadeSeconds)
            .coerceIn(MeditateLogic.MIN_FADE_SEC, MeditateLogic.MAX_FADE_SEC)
        val target = s.volumePercent / 100f
        try {
            withTimeoutOrNull(s.autoStopSeconds * 1000L) {
                coroutineScope {
                    if (s.vibrate) launch { vibrateSwell(fadeSec * 1000L, target) }
                    repeat(s.repeatCount) { i ->
                        ensureActive()
                        val fade = if (i == 0) fadeSec else MeditateLogic.MIN_FADE_SEC
                        playSource(s.toneSource, fade, target, at)
                        if (i < s.repeatCount - 1) delay(s.repeatGapSeconds * 1000L)
                    }
                    coroutineContext[kotlinx.coroutines.Job]?.children?.forEach { it.cancel() }
                }
            }
        } finally {
            runCatching { vibrator()?.cancel() }
            abandon(focus)
        }
    }

    /** A brief single bell for session start / interval marks. Gentle: soft chime, quick swell, capped level. */
    suspend fun playBell(s: MeditateSettings) {
        val at = attrs(s.playInSilent)
        val focus = requestFocus(at)
        try {
            val pcm = withContext(Dispatchers.Default) { MeditateTones.synthesize(MeditateTones.byId("bowl"), 0.0) }
            playPcm(pcm, 600L, (s.volumePercent / 100f) * 0.7f, at, maxMs = 5_000L)
        } finally { abandon(focus) }
    }

    private suspend fun playSource(source: String, fadeSec: Int, target: Float, at: AudioAttributes) {
        val uri = when {
            source.startsWith("ringtone:") -> Uri.parse(source.removePrefix("ringtone:"))
            source.startsWith("file:") -> Uri.parse(source.removePrefix("file:"))
            else -> null
        }
        if (uri != null && playUri(uri, fadeSec * 1000L, target, at)) return
        val id = if (source.startsWith("builtin:")) source.removePrefix("builtin:") else "bowl"
        val def = MeditateTones.byId(id)
        val pcm = withContext(Dispatchers.Default) { MeditateTones.synthesize(def, fadeSec.toDouble()) }
        playPcm(pcm, fadeSec * 1000L, target, at, maxMs = (pcm.size * 1000L / MeditateTones.SAMPLE_RATE) + 500L)
    }

    private suspend fun playPcm(pcm: ShortArray, fadeMs: Long, target: Float, at: AudioAttributes, maxMs: Long) {
        val bytes = pcm.size * 2
        val track = AudioTrack.Builder()
            .setAudioAttributes(at)
            .setAudioFormat(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(MeditateTones.SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
            )
            .setBufferSizeInBytes(bytes)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        try {
            track.write(pcm, 0, pcm.size)
            track.setVolume(0f)
            track.play()
            val t0 = SystemClock.elapsedRealtime()
            while (true) {
                coroutineContext.ensureActive()
                val el = SystemClock.elapsedRealtime() - t0
                track.setVolume(MeditateLogic.fadeGain(el, fadeMs, target))
                if (track.playbackHeadPosition >= pcm.size - 1 || el > maxMs) break
                delay(50)
            }
        } finally {
            runCatching { track.stop() }
            track.release()
        }
    }

    /** Returns false when the URI could not be opened (caller falls back to the built-in tone). */
    private suspend fun playUri(uri: Uri, fadeMs: Long, target: Float, at: AudioAttributes): Boolean {
        val mp = MediaPlayer()
        try {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    mp.setAudioAttributes(at)
                    mp.setDataSource(app, uri)
                    mp.prepare()
                }.isSuccess
            }
            if (!ok) return false
            mp.setVolume(0f, 0f)
            mp.start()
            val t0 = SystemClock.elapsedRealtime()
            while (true) {
                coroutineContext.ensureActive()
                if (!mp.isPlaying) break
                val g = MeditateLogic.fadeGain(SystemClock.elapsedRealtime() - t0, fadeMs, target)
                mp.setVolume(g, g)
                delay(50)
            }
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (t: Exception) {
            return false
        } finally {
            runCatching { mp.stop() }
            mp.release()
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrator(): Vibrator? = app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

    private suspend fun vibrateSwell(fadeMs: Long, target: Float) {
        val v = vibrator() ?: return
        if (!v.hasVibrator()) return
        val t0 = SystemClock.elapsedRealtime()
        while (true) {
            coroutineContext.ensureActive()
            val g = MeditateLogic.fadeGain(SystemClock.elapsedRealtime() - t0, fadeMs, target)
            val amp = (30 + g * 110).toInt().coerceIn(1, 255)
            runCatching {
                v.vibrate(
                    if (v.hasAmplitudeControl()) VibrationEffect.createOneShot(70, amp)
                    else VibrationEffect.createOneShot(50, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            }
            delay(1400)
        }
    }

    private fun requestFocus(at: AudioAttributes): AudioFocusRequest? {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(at)
            .setOnAudioFocusChangeListener { }
            .build()
        return if (runCatching { audio.requestAudioFocus(req) }.getOrNull() != null) req else null
    }

    private fun abandon(req: AudioFocusRequest?) {
        if (req != null) runCatching { audio.abandonAudioFocusRequest(req) }
    }
}
