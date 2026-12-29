package com.daybook.app.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Shape

/**
 * Phase 3A screen chrome: the page background every full screen sits on. Glass / Aurora paint their
 * light / sky (so frosted panels have something to frost); every other style is the flat page colour.
 * Reads [T] at draw time, so a theme switch blends without recomposing the screen.
 */
fun Modifier.themedScreenBg(): Modifier = this.drawBehind {
    when (T.style) {
        Style.Glass -> glassLight(T.bg, T.accent, T.accent2, T.glow3, T.light)
        Style.Aurora -> auroraSky(T.bg, T.accent, T.accent2, T.glow3, T.light)
        else -> drawRect(T.bg)
    }
}

/** Full-screen themed page: [themedScreenBg] + content. */
@Composable
fun ThemedPage(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize().themedScreenBg()) { content() }
}

/**
 * A small floating control surface (pill input, round icon button, banner): the style's panel
 * instead of a flat SurfaceElevated + border, so it frosts on Glass, glows on Neon, hairlines on
 * Minimal/Terminal.
 */
fun Modifier.controlSurface(shape: Shape, level: Int = 1): Modifier = this.panel(shape, level)
