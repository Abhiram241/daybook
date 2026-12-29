package com.daybook.app.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Plan §4.5 — content-aware accent. Keeps [contentHue]'s hue but pulls it 30% toward
 * [themeAccent]'s hue (shortest arc), clamps lightness to the theme's tone range, then verifies
 * >= [MIN_CONTRAST]:1 against [surface]; if it fails the result is [themeAccent]. Pure.
 *
 * Content may tint ONE accent surface (ring / chip / card edge) — never text, signals or nav.
 */
fun harmonize(contentHue: Color, themeAccent: Color, isDark: Boolean, surface: Color): Color {
    val c = toHsl(contentHue)
    val a = toHsl(themeAccent)
    // A grey/near-grey content colour has no meaningful hue: use the theme accent outright.
    if (c[1] < 0.05f) return themeAccent
    var delta = a[0] - c[0]
    if (delta > 180f) delta -= 360f
    if (delta < -180f) delta += 360f
    val hue = ((c[0] + delta * HUE_PULL) % 360f + 360f) % 360f
    val (lo, hi) = if (isDark) 0.58f to 0.78f else 0.26f to 0.42f
    val out = fromHsl(hue, min(max(c[1], 0.35f), 0.85f), c[2].coerceIn(lo, hi))
    return if (contrast(out, surface) >= MIN_CONTRAST) out else themeAccent
}

const val HUE_PULL = 0.30f
const val MIN_CONTRAST = 4.5

/** [h 0..360, s 0..1, l 0..1]. */
internal fun toHsl(c: Color): FloatArray {
    val r = c.red; val g = c.green; val b = c.blue
    val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
    val l = (mx + mn) / 2f
    val d = mx - mn
    if (d == 0f) return floatArrayOf(0f, 0f, l)
    val s = d / (1f - abs(2f * l - 1f))
    val h = when (mx) {
        r -> ((g - b) / d) % 6f
        g -> (b - r) / d + 2f
        else -> (r - g) / d + 4f
    } * 60f
    return floatArrayOf((h + 360f) % 360f, s, l)
}

internal fun fromHsl(h: Float, s: Float, l: Float): Color {
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r, g, b) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color((r + m).coerceIn(0f, 1f), (g + m).coerceIn(0f, 1f), (b + m).coerceIn(0f, 1f))
}
