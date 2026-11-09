package com.daybook.app.stretch.android

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import com.daybook.app.stretch.engine.BeepKind
import com.daybook.app.stretch.engine.BeeperPort

/**
 * Plays synthesized tones on the MEDIA stream (follows media volume, no audio files).
 * Buffers are synthesized lazily once per kind; each beep uses a short-lived static AudioTrack
 * released right after it ends. [release] frees everything; later beeps are ignored.
 */
class ToneBeeper : BeeperPort {
    private val lock = Any()
    private val buffers = HashMap<BeepKind, ShortArray>()
    private val live = LinkedHashSet<AudioTrack>()
    private val main = Handler(Looper.getMainLooper())
    private var released = false

    override fun beep(kind: BeepKind) {
        val spec = Tones.specFor(kind)
        val samples = synchronized(lock) {
            if (released) return
            buffers.getOrPut(kind) { Tones.synthesize(spec) }
        }
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(Tones.SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * 2)
                .build()
        }.getOrNull() ?: return
        val ok = runCatching { track.write(samples, 0, samples.size); track.play() }.isSuccess
        val keep = synchronized(lock) { if (released || !ok) false else live.add(track) }
        if (!keep) { runCatching { track.release() }; return }
        main.postDelayed({ drop(track) }, spec.durationMs + TAIL_MS)
    }

    private fun drop(track: AudioTrack) {
        val had = synchronized(lock) { live.remove(track) }
        if (had) runCatching { track.stop(); track.release() }
    }

    override fun release() {
        val tracks = synchronized(lock) {
            if (released) return
            released = true
            buffers.clear()
            live.toList().also { live.clear() }
        }
        main.removeCallbacksAndMessages(null)
        tracks.forEach { runCatching { it.stop(); it.release() } }
    }

    private companion object { const val TAIL_MS = 150L }
}
