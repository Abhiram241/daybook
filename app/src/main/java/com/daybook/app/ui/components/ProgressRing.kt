package com.daybook.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.daybook.app.ui.icons.IconFlavor
import com.daybook.app.ui.icons.LocalIconFlavor
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.LocalReduceMotion
import com.daybook.app.ui.theme.Motion

/** Plan §6.2 — logged / goal clamped to 0..1; a non-positive goal reads as an empty ring. Pure. */
fun ringFraction(logged: Int, goal: Int): Float =
    if (goal <= 0 || logged <= 0) 0f else (logged.toFloat() / goal.toFloat()).coerceIn(0f, 1f)

/**
 * Shared Canvas arc ring (plan §6.2): a flat track plus one flat-colour arc, no gradient, no glow.
 * [content] is centred inside (a numeral, a label).
 */
@Composable
fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 168.dp,
    strokeWidth: Dp = 12.dp,
    color: Color,
    trackColor: Color = com.daybook.app.ui.theme.T.surface3,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val target = progress.coerceIn(0f, 1f)
    val reduce = LocalReduceMotion.current
    val bold = LocalIconFlavor.current == IconFlavor.Bold
    val shown by animateFloatAsState(
        target,
        if (reduce) androidx.compose.animation.core.snap() else Motion.lowSpring(),
        label = "progressRing"
    )
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            // Beast (Bold icon flavour) rings run heavier; Daybook rings slightly lighter.
            val px = strokeWidth.toPx() * (if (bold) 1.2f else 0.9f)
            val topLeft = Offset(px / 2f, px / 2f)
            val arc = Size(this.size.width - px, this.size.height - px)
            val stroke = Stroke(width = px, cap = StrokeCap.Round)
            drawArc(trackColor, -90f, 360f, false, topLeft, arc, style = stroke)
            if (shown > 0f) drawArc(color, -90f, 360f * shown, false, topLeft, arc, style = stroke)
        }
        content()
    }
}
