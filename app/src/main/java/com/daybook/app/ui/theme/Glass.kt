package com.daybook.app.ui.theme

import android.os.Build
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeChild

/**
 * User-tunable "Blur & transparency" (Settings > Appearance). [blur] and [transparency] are 0..1.
 * Backdrop blur needs API 31+; below that every surface falls back to translucency only. The in-app
 * [enabled] switch is the reduce-transparency control: off = fully opaque surfaces, no blur.
 */
@Immutable
data class GlassSettings(
    val enabled: Boolean = true,
    val blur: Float = 0.5f,
    val transparency: Float = 0.5f,
    val applyToNav: Boolean = true,
    val applyToCards: Boolean = true,
    val applyToSheets: Boolean = true,
    val applyToHeaders: Boolean = true
)

enum class GlassArea { Nav, Cards, Sheets, Headers }

val LocalGlass = staticCompositionLocalOf { GlassSettings() }

/** The shared haze source for the screen content; null where no screen content is being drawn behind. */
val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }

/** True when the platform can blur (RenderEffect / window blur-behind). */
val GlassBlurSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** Blur radius cap (dp): 0 -> 6dp, 1 -> 24dp. */
private fun GlassSettings.radiusDp(): Float = 6f + 18f * blur

fun GlassSettings.active(area: GlassArea): Boolean = enabled && when (area) {
    GlassArea.Nav -> applyToNav
    GlassArea.Cards -> applyToCards
    GlassArea.Sheets -> applyToSheets
    GlassArea.Headers -> applyToHeaders
}

/**
 * Tint opacity for a glass surface. Transparency 0 -> nearly solid, 1 -> most see-through, but never
 * below a readability floor (higher when nothing is blurred behind the text, so busy content stays legible).
 */
fun GlassSettings.tintAlpha(blurred: Boolean): Float {
    val floor = if (blurred) 0.42f else 0.62f
    val top = if (blurred) 0.92f else 0.97f
    return (top - (top - floor) * transparency).coerceIn(floor, 1f)
}

/** [base] made translucent per the settings for [area], or [base] unchanged when glass is off for it. */
@Composable
fun glassFill(base: Color, area: GlassArea, blurred: Boolean = false): Color {
    val g = LocalGlass.current
    if (!g.active(area)) return base
    return base.copy(alpha = base.alpha * g.tintAlpha(blurred))
}

/**
 * A glass surface: real backdrop blur of the screen content behind it (haze, API 31+) with a tint and a
 * hairline edge; translucency + hairline where blur is unavailable. No-op when glass is off for [area].
 * Must not be applied to a node inside the haze source subtree (use [glassFill] there).
 */
@Composable
fun Modifier.glassSurface(shape: Shape, tint: Color, area: GlassArea = GlassArea.Nav): Modifier {
    val g = LocalGlass.current
    if (!g.active(area)) return this.background(tint, shape)
    val haze = LocalHazeState.current
    val edge = T.divider.copy(alpha = if (T.light) 0.9f else 0.7f)
    return if (haze != null && GlassBlurSupported && g.blur > 0f) {
        val radius = g.radiusDp().dp
        val tinted = tint.copy(alpha = g.tintAlpha(blurred = true))
        this.clip(shape)
            .hazeChild(state = haze, style = HazeStyle(backgroundColor = tint.copy(alpha = 1f), tint = HazeTint(tinted), blurRadius = radius, noiseFactor = 0.03f))
            .border(0.75.dp, edge, shape)
    } else {
        this.background(tint.copy(alpha = g.tintAlpha(blurred = false)), shape).border(0.75.dp, edge, shape)
    }
}

/**
 * Call inside a ModalBottomSheet / dialog content: asks the compositor to blur whatever is behind that window
 * (API 31+, when the device allows cross-window blur). Cleared when disposed with the window.
 */
@Composable
fun GlassWindowBlur() {
    val g = LocalGlass.current
    if (!g.active(GlassArea.Sheets) || g.blur <= 0f || !GlassBlurSupported) return
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val radiusPx = (g.radiusDp() * LocalView.current.resources.displayMetrics.density).toInt()
    SideEffect { applyWindowBlur(window, radiusPx) }
}

@RequiresApi(Build.VERSION_CODES.S)
private fun applyWindowBlurS(window: android.view.Window, radiusPx: Int) {
    window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
    val lp = window.attributes
    lp.blurBehindRadius = radiusPx
    window.attributes = lp
}

private fun applyWindowBlur(window: android.view.Window, radiusPx: Int) {
    runCatching { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) applyWindowBlurS(window, radiusPx) }
}
