package com.daybook.app.ui.components

import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.daybook.app.ui.theme.LocalReduceMotion
import kotlinx.coroutines.delay

/** Shared spring / tween constants for the motion layer. Named MotionTokens (theme.Motion already exists). */
object MotionTokens {
    const val PressScale = 0.96f
    const val EnterMillis = 320
    const val StaggerStepMillis = 40
    const val StaggerMaxSteps = 8
    const val ShimmerMillis = 1200
    const val CounterMillis = 700
    const val ProgressMillis = 700

    fun <T> pressSpring(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.6f, stiffness = 700f)
    fun <T> bouncySpring(): FiniteAnimationSpec<T> = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
    fun <T> softSpring(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.85f, stiffness = 380f)
    fun <T> enterTween(): FiniteAnimationSpec<T> = tween(EnterMillis)
    fun <T> progressTween(): FiniteAnimationSpec<T> = tween(ProgressMillis)
}

/** True when the user asked for reduced motion (in-app toggle) or the OS animator scale is 0. */
@Composable
fun rememberReducedMotion(): Boolean {
    val ctx = LocalContext.current
    val os = remember(ctx) {
        runCatching {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    return os || LocalReduceMotion.current
}

/**
 * Scales the element down while [interactionSource] is pressed. The caller passes the same source
 * to its clickable. No-op under reduced motion.
 */
fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = MotionTokens.PressScale,
): Modifier = composed {
    val reduce = rememberReducedMotion()
    val pressed by interactionSource.collectIsPressedAsState()
    val s by animateFloatAsState(
        targetValue = if (pressed && !reduce) pressedScale else 1f,
        animationSpec = MotionTokens.pressSpring(),
        label = "pressScale",
    )
    graphicsLayer { scaleX = s; scaleY = s }
}

/** Self-contained variant: owns an interaction source and returns it for the clickable. */
@Composable
fun rememberPressSource(): MutableInteractionSource = remember { MutableInteractionSource() }

/** Sweeping highlight band. Apply to a placeholder (after a background). No-op under reduced motion. */
fun Modifier.shimmer(): Modifier = composed {
    val reduce = rememberReducedMotion()
    if (reduce) return@composed this
    val t = rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(MotionTokens.ShimmerMillis, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmerX",
    )
    val hl = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    drawWithContent {
        drawContent()
        val w = size.width
        val start = x * w
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, hl, Color.Transparent),
                start = Offset(start, 0f),
                end = Offset(start + w * 0.6f, size.height * 0.3f),
            ),
        )
    }
}

@Composable
private fun skeletonColor(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)

/** Rounded grey placeholder block with shimmer. */
@Composable
fun SkeletonBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
) {
    Row(modifier = modifier.clip(shape).background(skeletonColor()).shimmer()) {}
}

/** Placeholder card: title line + [lines] body lines. */
@Composable
fun SkeletonCard(
    modifier: Modifier = Modifier,
    lines: Int = 2,
    height: Dp? = null,
) {
    val base = modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f))
        .padding(16.dp)
    Column(
        modifier = if (height != null) base.height(height) else base,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SkeletonBox(Modifier.fillMaxWidth(0.45f).height(16.dp))
        repeat(lines) { i ->
            SkeletonBox(Modifier.fillMaxWidth(if (i == lines - 1) 0.7f else 1f).height(12.dp))
        }
    }
}

/** Placeholder list row: leading circle + two lines. */
@Composable
fun SkeletonRow(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SkeletonBox(Modifier.size(40.dp), CircleShape)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SkeletonBox(Modifier.fillMaxWidth(0.6f).height(14.dp))
            SkeletonBox(Modifier.fillMaxWidth(0.9f).height(11.dp))
        }
    }
}

/** Counts up/down to [value] (formatted via [format]). Snaps under reduced motion. */
@Composable
fun AnimatedCounter(
    value: Int,
    modifier: Modifier = Modifier,
    style: TextStyle = TextStyle.Default,
    color: Color = Color.Unspecified,
    format: (Int) -> String = { it.toString() },
) {
    val reduce = rememberReducedMotion()
    val v by animateFloatAsState(
        targetValue = value.toFloat(),
        animationSpec = if (reduce) tween(0) else tween(MotionTokens.CounterMillis),
        label = "counter",
    )
    Text(format(v.toInt().let { if (kotlin.math.abs(v - value) < 0.5f) value else it }), modifier = modifier, style = style, color = color)
}

/** Float flavour; [format] receives the interpolated value (e.g. { "%.1f".format(it) }). */
@Composable
fun AnimatedCounter(
    value: Float,
    modifier: Modifier = Modifier,
    style: TextStyle = TextStyle.Default,
    color: Color = Color.Unspecified,
    format: (Float) -> String = { "%.1f".format(it) },
) {
    val reduce = rememberReducedMotion()
    val v by animateFloatAsState(
        targetValue = value,
        animationSpec = if (reduce) tween(0) else tween(MotionTokens.CounterMillis),
        label = "counterF",
    )
    Text(format(v), modifier = modifier, style = style, color = color)
}

/** Fade + small rise enter transition. Empty under reduced motion. */
@Composable
fun fadeInUp(delayMillis: Int = 0, offsetDp: Int = 16): EnterTransition {
    if (rememberReducedMotion()) return EnterTransition.None
    return fadeIn(tween(MotionTokens.EnterMillis, delayMillis)) +
        slideInVertically(tween(MotionTokens.EnterMillis, delayMillis)) { it.coerceAtMost(offsetDp * 3) }
}

/**
 * One-shot staggered entrance: fades and rises in once on first composition, delayed by
 * [index] (capped). Items scrolled in later also play it once; cheap graphicsLayer only.
 */
fun Modifier.staggeredEnter(index: Int, offsetDp: Int = 14): Modifier = composed {
    val reduce = rememberReducedMotion()
    if (reduce) return@composed this
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay((index.coerceIn(0, MotionTokens.StaggerMaxSteps) * MotionTokens.StaggerStepMillis).toLong())
        shown = true
    }
    val p by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = MotionTokens.enterTween(),
        label = "stagger",
    )
    graphicsLayer {
        alpha = p
        translationY = (1f - p) * offsetDp * density
    }
}

/** Animated 0..1 progress for bars/rings; snaps under reduced motion. */
@Composable
fun animatedProgress(target: Float, label: String = "progress"): Float {
    val reduce = rememberReducedMotion()
    val p by animateFloatAsState(
        targetValue = target,
        animationSpec = if (reduce) tween(0) else MotionTokens.progressTween(),
        label = label,
    )
    return p
}
