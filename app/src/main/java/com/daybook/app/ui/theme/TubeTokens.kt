package com.daybook.app.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * Ported 1:1 from tube's `T` (Tokens.kt): the theme in use and its colours (blending while a switch animates),
 * plus motion constants. Screens/components read colours from here (or from MaterialTheme / DaybookColors,
 * which [DaybookTheme] derives from the same palette). Every accessor is readability-safe (see [safe]).
 */
object T {
    /** The theme in use (Settings → Appearance → Theme). */
    var palette by mutableStateOf(THEMES[0])
        private set
    /** The theme being left while [mix] runs 0 → 1: colours blend from one to the other instead of jumping. */
    var prev by mutableStateOf(THEMES[0])
        private set
    var mix by mutableFloatStateOf(1f)

    /** Switch theme; DaybookTheme animates [mix] back to 1. */
    fun use(p: Palette) {
        if (p.id == palette.id) return
        prev = if (mix < 1f) blended() else palette
        palette = p
        mix = 0f
    }

    /** The wallpaper's accent while the Wallpaper theme is on (set by DaybookTheme). */
    var wallAccent by mutableStateOf<Color?>(null)

    private fun Palette.acc(): Color {
        val w = if (dynamic) wallAccent else null
        return if (w != null) ensureContrast(w, listOf(bg), 3f, textPrimary) else accent
    }
    private fun Palette.accTxt(): Color {
        val w = if (dynamic) wallAccent else null
        return if (w != null) ensureContrast(w, listOf(bg, surface1, surface2), 4.5f, textPrimary) else accentAsText
    }
    private inline fun c(f: (Palette) -> Color): Color = if (mix >= 1f) f(palette) else lerp(f(prev), f(palette), mix)
    /** A frozen copy of the colours on screen right now (switching again mid-blend starts from here). */
    private fun blended() = palette.copy(
        bg = bg, surface1 = surface1, surface2 = surface2, surface3 = surface3, divider = divider,
        textPrimary = textPrimary, textSecondary = textSecondary, accent = accent, accent2 = accent2, glow3 = glow3,
        saved = saved, download = download, link = link, accentText = accentText, dynamic = false,
    )

    val style get() = palette.style
    val light get() = palette.light
    val bg get() = c { it.bg }
    val surface1 get() = c { it.surface1 }
    val surface2 get() = c { it.surface2 }
    val surface3 get() = c { it.surface3 }
    val textPrimary get() = c { it.textPrimary }
    /** >= 4.5:1 on the page and cards. */
    val textSecondary get() = c { it.textSecondary }
    /** >= 1.3:1 on the page. */
    val divider get() = c { it.divider }
    /** For fills, icons, progress, rings: >= 3:1 on the page. For accent-coloured TEXT use [accentText]. */
    val accent get() = c { it.acc() }
    /** The accent as text: >= 4.5:1 on the page and cards. */
    val accentText get() = c { it.accTxt() }
    /** Second accent: the far end of gradients, a second glow. */
    val accent2 get() = c { if (it.dynamic) it.acc() else it.accent2 }
    val glow3 get() = c { it.glow3 }
    /** Text/icon colour on an [accent] fill: >= 4.5:1. */
    val onAccent get() = onColor(accent)
    val saved get() = c { it.saved }
    val download get() = c { it.download }
    val link get() = c { it.link }
    val scrim = Color(0x99000000)
    val badge = Color(0xCC000000)

    /** Pressed state: +8% of the text colour over whatever is below. */
    val pressed get() = textPrimary.copy(alpha = 0.08f)
    const val disabledAlpha = 0.38f

    // motion
    const val fast = 120
    const val standard = 200
    const val sheet = 300
    val easing = FastOutSlowInEasing
    val emphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** Selected pill / filled button: the text colour with the background colour on it. */
    val selectedBg get() = textPrimary
    val selectedFg get() = bg
}

/** Tube's quirks, fixed at their default (startsOn) values: Daybook has no per-quirk switches. */
enum class Quirk(val on: Boolean) {
    TerminalTyping(true), TerminalCursor(true), NeonPulse(true), NeonFlicker(false)
}
