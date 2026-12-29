package com.daybook.app.ui.workout.beast

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/** WCAG contrast ratio between two opaque colours. */
fun contrastRatio(a: Color, b: Color): Float = BeastColors.contrast(a, b)

/** [this] (possibly translucent) painted over [bg]. */
fun Color.over(bg: Color): Color = this.compositeOver(bg)

/**
 * Luminance-based readable ink for text/icons on [bg]: the first of [prefer] reaching [min]:1,
 * else whichever of near-black / white reads better. Use for any glyph on a vibrant or
 * hue-washed fill instead of a fixed colour or an alpha-faded one.
 */
fun readableOn(bg: Color, p1: Color = Color.Unspecified, p2: Color = Color.Unspecified, p3: Color = Color.Unspecified, min: Float = 4.5f): Color {
    listOf(p1, p2, p3).filter { it != Color.Unspecified }.firstOrNull { contrastRatio(it, bg) >= min }?.let { return it }
    val dark = Color(0xFF14110D)
    return if (contrastRatio(dark, bg) >= contrastRatio(Color.White, bg)) dark else Color.White
}

/**
 * The active accent when it reads as TEXT (>= [min]:1) on both the Beast ground and the card
 * surface, otherwise the palette's own text colour. Use for accent-coloured labels/numerals
 * instead of raw `LocalAccent.current` (a volt/amber accent on a light card is unreadable).
 */
@androidx.compose.runtime.Composable
fun beastAccentInk(min: Float = 4.5f): Color {
    val s = LocalBeastSurface.current
    val a = com.daybook.app.ui.theme.LocalAccent.current
    return if (contrastRatio(a, s.ground) >= min && contrastRatio(a, s.cardBottom) >= min) a else s.text
}
