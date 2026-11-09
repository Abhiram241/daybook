package com.daybook.app.stretch.android

import com.daybook.app.stretch.engine.BeepKind
import kotlin.math.PI
import kotlin.math.sin

/** Pure description of a generated beep. No audio files anywhere. */
data class ToneSpec(val freqHz: Int, val durationMs: Int, val amplitude: Float = 0.7f)

object Tones {
    const val SAMPLE_RATE = 22_050
    private const val FADE_MS = 6

    /** START and COUNT are short; the beep at 1 s remaining (LAST) is clearly the longest. */
    fun specFor(kind: BeepKind): ToneSpec = when (kind) {
        BeepKind.START -> ToneSpec(freqHz = 660, durationMs = 180)
        BeepKind.COUNT -> ToneSpec(freqHz = 880, durationMs = 120)
        BeepKind.LAST -> ToneSpec(freqHz = 1175, durationMs = 500)
    }

    /** 16-bit mono PCM sine with a short fade in/out so there is no click. */
    fun synthesize(spec: ToneSpec, sampleRate: Int = SAMPLE_RATE): ShortArray {
        val n = sampleRate * spec.durationMs / 1000
        val fade = (sampleRate * FADE_MS / 1000).coerceAtLeast(1)
        val out = ShortArray(n)
        for (i in 0 until n) {
            val env = minOf(1f, i / fade.toFloat(), (n - 1 - i) / fade.toFloat()).coerceAtLeast(0f)
            val v = sin(2.0 * PI * spec.freqHz * i / sampleRate).toFloat() * spec.amplitude * env
            out[i] = (v * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }
}
