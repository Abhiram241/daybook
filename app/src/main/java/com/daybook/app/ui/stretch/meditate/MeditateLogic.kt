package com.daybook.app.ui.stretch.meditate

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/** Pure helpers for the Meditate timer: formatting, the gentle fade-in curve, history counts. */
object MeditateLogic {
    const val MIN_MINUTES = 1
    const val MAX_MINUTES = 180
    val QUICK_MINUTES = listOf(5, 10, 15, 20, 30)
    const val MIN_FADE_SEC = 2
    const val MAX_FADE_SEC = 30

    fun clampMinutes(m: Int): Int = m.coerceIn(MIN_MINUTES, MAX_MINUTES)

    /** "7:05" or "1:05:09" for the big countdown. Rounds a partial second UP so 0 only shows at the end. */
    fun clock(remainingMs: Long): String {
        val totalSec = max(0L, (remainingMs + 999L) / 1000L)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    /** "5 min", "1 h", "1 h 30 min". */
    fun durationLabel(minutes: Int): String {
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h == 0 -> "$m min"
            m == 0 -> "$h h"
            else -> "$h h $m min"
        }
    }

    /**
     * Fade-in gain in [0, target]: exponential ease-in, 0 at t=0, exactly [target] at/after
     * [fadeMs]. Monotonic non-decreasing. Perceived loudness is roughly logarithmic, so an
     * exponential gain rise sounds like a smooth swell.
     */
    fun fadeGain(elapsedMs: Long, fadeMs: Long, target: Float): Float {
        val t = target.coerceIn(0f, 1f)
        if (fadeMs <= 0L) return t
        val x = (elapsedMs.toFloat() / fadeMs.toFloat()).coerceIn(0f, 1f)
        if (x >= 1f) return t
        val k = 3.5f
        val shaped = (exp(k * x) - 1f) / (exp(k) - 1f)
        return min(t, t * shaped)
    }

    /** Fraction of the session still left, 0..1 (1 = just started). */
    fun remainingFraction(remainingMs: Long, totalMs: Long): Float =
        if (totalMs <= 0L) 0f else (remainingMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)

    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** Completed-session counts for "today" and the trailing 7 days (inclusive of today). */
    fun counts(completedAt: List<Long>, now: Long, zoneOffsetMs: Long): Pair<Int, Int> {
        fun day(t: Long) = Math.floorDiv(t + zoneOffsetMs, DAY_MS)
        val today = day(now)
        val d = completedAt.map(::day)
        return d.count { it == today } to d.count { it in (today - 6)..today }
    }

    /** Whether an interval bell is due: elapsed crossed a multiple of [everyMin], not at the very end. */
    fun intervalBellsDue(prevElapsedSec: Long, elapsedSec: Long, totalSec: Long, everyMin: Int): Int {
        if (everyMin <= 0) return 0
        val step = everyMin * 60L
        val hi = min(elapsedSec, totalSec - 1)
        if (hi <= prevElapsedSec) return 0
        return ((hi / step) - (prevElapsedSec / step)).toInt().coerceAtLeast(0)
    }
}
