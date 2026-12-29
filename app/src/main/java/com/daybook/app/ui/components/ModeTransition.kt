package com.daybook.app.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import com.daybook.app.ui.theme.rememberDaybookHaptics
import com.daybook.app.ui.theme.Style
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import kotlin.math.hypot

/** Destination (and outgoing) theme look the wipe blends into. Built by MainActivity from the real palettes. */
@Stable
class ModeTransitionSpec(
    val bg: Color, val surface: Color, val accent: Color, val accent2: Color, val text: Color,
    val style: Style, val font: FontFamily?,
    val fromBg: Color, val fromAccent: Color,
    val emoji: String, val word: String
)

/** One in-flight wipe: where it starts and the destination theme spec. */
@Stable
class ModeTransitionState {
    var origin by mutableStateOf(Offset.Zero)
    var spec by mutableStateOf<ModeTransitionSpec?>(null)
    var token by mutableStateOf(0)
    var active by mutableStateOf(false)
    /**
     * True from the instant the mode flips until the overlay is gone. MainActivity reads it so the
     * NavHost uses no enter/exit transition for the flip.
     */
    var flipping by mutableStateOf(false)
    internal var onCovered: (() -> Unit)? = null

    fun start(origin: Offset, spec: ModeTransitionSpec, onCovered: () -> Unit) {
        if (active) return
        this.origin = origin; this.spec = spec; this.onCovered = onCovered
        active = true; token++
    }
}

@Composable
fun rememberModeTransitionState() = remember { ModeTransitionState() }

private fun readableInk(on: Color): Color {
    val l = on.luminance()
    return if (l > 0.35f) Color(0xFF101114) else Color.White
}

/**
 * The ONE mode-switch animation (~1.3s), themed to the destination: a disc grows from the switch
 * (accent -> accent2 gradient, 420ms) over a dimmed outgoing canvas while the emoji + word (in the
 * destination display font) spring in; the mode flips once covered; the gradient then settles into
 * the destination BACKGROUND (350ms) so the reveal lands on the new canvas; hold, then fade.
 * Style flourishes: Glass/Aurora glow ring, Neon halo, Terminal cursor. Touches swallowed; re-entry
 * ignored; reduced motion (scale 0) = instant flip.
 */
@Composable
fun ModeTransitionOverlay(state: ModeTransitionState, modifier: Modifier = Modifier) {
    if (!state.active) return
    val spec = state.spec ?: return
    val ctx = LocalContext.current
    val haptics = rememberDaybookHaptics()
    val grow = remember(state.token) { Animatable(0f) }
    val settle = remember(state.token) { Animatable(0f) }
    val fade = remember(state.token) { Animatable(1f) }
    val pop = remember(state.token) { Animatable(0f) }
    LaunchedEffect(state.token) {
        val scale = runCatching {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        state.flipping = true
        try {
            if (scale == 0f) {
                state.onCovered?.invoke()
                delay(80)
                return@LaunchedEffect
            }
            coroutineScope {
                launch {
                    delay(120)
                    pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow))
                }
                grow.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
            }
            state.onCovered?.invoke()
            // Settle: gradient melts into the destination background (new theme is composed under us).
            settle.animateTo(1f, tween(350, easing = FastOutSlowInEasing))
            delay(250)
            fade.animateTo(0f, tween(300, easing = LinearEasing))
        } finally {
            state.active = false
            state.flipping = false
        }
    }
    val gradMid = lerp(spec.accent, spec.accent2, 0.5f)
    val gradInk = readableInk(gradMid)
    Box(
        modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val o = state.origin
            val far = maxOf(
                hypot(o.x, o.y), hypot(size.width - o.x, o.y),
                hypot(o.x, size.height - o.y), hypot(size.width - o.x, size.height - o.y)
            )
            val r = far * grow.value
            val t = settle.value
            // Outgoing canvas dims under the wipe.
            drawRect(spec.fromBg, alpha = 0.55f * grow.value * fade.value)
            val a = lerp(spec.accent, spec.bg, t)
            val b = lerp(spec.accent2, spec.bg, t)
            val brush = Brush.radialGradient(
                colors = listOf(a, b, lerp(spec.accent2, spec.bg, (t * 1.2f).coerceAtMost(1f))),
                center = o, radius = r.coerceAtLeast(1f)
            )
            drawCircle(brush, radius = r, center = o, alpha = fade.value)
            if (spec.style.glassy && pop.value > 0f) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val rr = 130.dp.toPx() * (0.85f + 0.15f * pop.value)
                drawCircle(
                    Brush.radialGradient(listOf(spec.accent.copy(alpha = 0.45f), Color.Transparent), center = c, radius = rr * 1.6f),
                    radius = rr * 1.6f, center = c, alpha = pop.value * fade.value
                )
                drawCircle(spec.accent.copy(alpha = 0.55f), radius = rr, center = c, style = Stroke(2.dp.toPx()), alpha = pop.value * fade.value)
            }
        }
        val ink = lerp(gradInk, spec.text, settle.value)
        val mono = spec.style == Style.Terminal
        val cursor by rememberInfiniteTransition(label = "cur").animateFloat(
            0f, 1f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "curA"
        )
        Column(
            Modifier
                .align(Alignment.Center)
                .graphicsLayer {
                    val sc = 0.5f + 0.5f * pop.value + (1f - fade.value) * 0.1f
                    scaleX = sc; scaleY = sc
                    alpha = pop.value.coerceIn(0f, 1f) * fade.value
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(spec.emoji, fontSize = 88.sp)
            Text(
                if (mono) "> " + spec.word else spec.word,
                color = ink, fontSize = 24.sp,
                fontFamily = spec.font,
                fontWeight = when (spec.style) {
                    Style.Minimal -> FontWeight.Medium
                    Style.Reading, Style.Terminal -> FontWeight.SemiBold
                    else -> FontWeight.Black
                },
                letterSpacing = if (spec.style == Style.Reading) 2.sp else 4.sp,
                maxLines = 1,
                style = if (spec.style == Style.Neon) TextStyle(
                    shadow = Shadow(spec.accent.copy(alpha = 0.9f), Offset.Zero, 28f)
                ) else TextStyle.Default
            )
            if (mono) Text("\u258C", color = ink.copy(alpha = cursor), fontSize = 18.sp, fontFamily = spec.font)
        }
    }
}
