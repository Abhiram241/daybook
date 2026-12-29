package com.daybook.app.ui.stretch.meditate

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** One decaying sine partial: frequency ratio to the base, relative amplitude, decay time constant (s). */
class Partial(val ratio: Double, val amp: Double, val tauSec: Double)

/**
 * A synthesized tone. [strikeEverySec] = 0 means a single sustained strike with a slow [attackSec]
 * (bowl, gong); otherwise the tone re-strikes at that interval for the whole fade (chime, bell,
 * rain-drop, wood block), so the swell reads as a gentle crescendo of strikes.
 */
class ToneDef(
    val id: String,
    val label: String,
    val blurb: String,
    val baseHz: Double,
    val partials: List<Partial>,
    val attackSec: Double,
    val strikeEverySec: Double,
    val tailSec: Double,
    val pitchJitter: List<Double> = listOf(1.0),
)

object MeditateTones {
    const val SAMPLE_RATE = 44_100

    val ALL: List<ToneDef> = listOf(
        ToneDef("bowl", "Singing bowl", "Warm, long, swelling", 220.0,
            listOf(Partial(1.0, 1.0, 16.0), Partial(2.71, 0.5, 10.0), Partial(5.4, 0.2, 6.0), Partial(1.003, 0.6, 14.0)),
            attackSec = 1.4, strikeEverySec = 0.0, tailSec = 7.0),
        ToneDef("chime", "Soft chime", "Bright, airy repeats", 880.0,
            listOf(Partial(1.0, 1.0, 3.2), Partial(2.76, 0.4, 1.8), Partial(5.4, 0.2, 1.0), Partial(8.9, 0.08, 0.6)),
            attackSec = 0.012, strikeEverySec = 3.0, tailSec = 4.0),
        ToneDef("temple", "Temple bell", "Deep and resonant", 165.0,
            listOf(Partial(1.0, 1.0, 11.0), Partial(2.0, 0.6, 8.0), Partial(3.0, 0.4, 5.0), Partial(4.2, 0.25, 3.0), Partial(5.4, 0.12, 2.0)),
            attackSec = 0.03, strikeEverySec = 5.5, tailSec = 8.0),
        ToneDef("gong", "Gong", "Slow, rolling wash", 110.0,
            listOf(Partial(1.0, 1.0, 13.0), Partial(1.47, 0.7, 11.0), Partial(2.09, 0.55, 8.0), Partial(2.56, 0.4, 6.0), Partial(3.8, 0.2, 4.0)),
            attackSec = 0.9, strikeEverySec = 0.0, tailSec = 9.0),
        ToneDef("drop", "Rain-drop", "Soft water drips", 740.0,
            listOf(Partial(1.0, 1.0, 0.28), Partial(2.0, 0.3, 0.16)),
            attackSec = 0.006, strikeEverySec = 1.4, tailSec = 2.0,
            pitchJitter = listOf(1.0, 1.19, 0.89, 1.33, 1.06, 0.8)),
        ToneDef("wood", "Wood block", "Dry, gentle tap", 520.0,
            listOf(Partial(1.0, 1.0, 0.09), Partial(2.4, 0.5, 0.05), Partial(4.1, 0.25, 0.03)),
            attackSec = 0.002, strikeEverySec = 1.6, tailSec = 1.5),
    )

    fun byId(id: String): ToneDef = ALL.firstOrNull { it.id == id } ?: ALL.first()

    /** Total length in seconds for a given fade. */
    fun lengthSec(def: ToneDef, fadeSec: Double): Double = max(0.0, fadeSec) + def.tailSec

    /** 16-bit mono PCM at 44.1 kHz, peak-normalised to 0.9. Pure and deterministic. */
    fun synthesize(def: ToneDef, fadeSec: Double, sampleRate: Int = SAMPLE_RATE): ShortArray {
        val n = (lengthSec(def, fadeSec) * sampleRate).toInt().coerceAtLeast(1)
        val buf = FloatArray(n)
        val strikeTimes = ArrayList<Double>()
        if (def.strikeEverySec <= 0.0) strikeTimes.add(0.0)
        else {
            var t = 0.0
            do { strikeTimes.add(t); t += def.strikeEverySec } while (t <= fadeSec + 1e-9)
        }
        strikeTimes.forEachIndexed { k, t0 ->
            val start = (t0 * sampleRate).toInt()
            val jitter = def.pitchJitter[k % def.pitchJitter.size]
            for (p in def.partials) {
                val w = 2.0 * PI * def.baseHz * p.ratio * jitter / sampleRate
                val len = min(n - start, (p.tauSec * 7 * sampleRate).toInt())
                for (i in 0 until len) {
                    val t = i.toDouble() / sampleRate
                    val atk = if (def.attackSec > 0.0) min(1.0, t / def.attackSec) else 1.0
                    buf[start + i] += (sin(w * i) * p.amp * atk * exp(-t / p.tauSec)).toFloat()
                }
            }
        }
        var peak = 0f
        for (v in buf) peak = max(peak, abs(v))
        val scale = if (peak > 0f) 0.9f / peak else 1f
        // short end fade so the buffer never clicks
        val endFade = (0.05 * sampleRate).toInt().coerceAtLeast(1)
        return ShortArray(n) { i ->
            val e = min(1f, (n - 1 - i) / endFade.toFloat())
            (buf[i] * scale * e * Short.MAX_VALUE).toInt().toShort()
        }
    }
}
