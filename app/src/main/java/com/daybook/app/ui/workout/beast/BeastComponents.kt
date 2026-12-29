package com.daybook.app.ui.workout.beast

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import com.daybook.app.ui.components.MotionTokens
import com.daybook.app.ui.components.pressScale
import com.daybook.app.ui.components.rememberReducedMotion
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.daybook.app.ui.components.IconTile
import com.daybook.app.ui.components.clickableImpl
import com.daybook.app.ui.theme.AppShapes
import com.daybook.app.ui.theme.CardTint
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.theme.Motion
import com.daybook.app.ui.theme.Spacing
import com.daybook.app.ui.theme.LocalThemeId
import com.daybook.app.ui.components.ProgressRing
import com.daybook.app.ui.components.ringFraction

/**
 * Beast-only components (BEAST_MODE_REDESIGN_PLAN.md §3). Pure Compose/UI layer — nothing here
 * touches a ViewModel, repository, or the DB.
 */

/**
 * A stroke-based circular progress gauge (§3.2), à la Apple's activity rings. [progress] is
 * clamped to 0..1 — callers that want an "ever-filling" ring past a nominal baseline (e.g. the
 * live session's elapsed-time ring) should pre-fold their own value into that range (a lap past
 * 1.0 simply reads as a full ring, which is the deliberately simple resolution to the plan's open
 * question 3 — no separate "lap" animation).
 */
@Composable
fun RingStat(
    progress: Float,
    ringColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 112.dp,
    strokeWidth: Dp = 10.dp,
    trackColor: Color = DaybookColors.SurfaceElevated,
    animate: Boolean = true,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val clamped = progress.coerceIn(0f, 1f)
    val entered = rememberEntered()
    val animatedProgress by if (animate) {
        animateFloatAsState(if (entered) clamped else 0f, Motion.lowSpring(), label = "ringProgress")
    } else remember(clamped) { androidx.compose.runtime.mutableStateOf(clamped) }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            val topLeft = Offset(inset, inset)
            drawArc(
                color = trackColor, startAngle = -90f, sweepAngle = 360f, useCenter = false,
                topLeft = topLeft, size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (animatedProgress > 0f) {
                drawArc(
                    color = ringColor, startAngle = -90f, sweepAngle = 360f * animatedProgress, useCenter = false,
                    topLeft = topLeft, size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        content()
    }
}

/** A 2-column tinted grid tile (§3.3) — icon + big number + label, built on the existing
 *  [CardTint] system so it can pick up any pastel tint, not just Neutral. */
@Composable
fun StatGridTile(
    icon: ImageVector,
    value: String,
    label: String,
    tint: CardTint,
    modifier: Modifier = Modifier
) {
    BeastCard(tint = tint, modifier = modifier.fillMaxWidth(), contentPadding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon = icon, tint = tint, size = 36.dp)
            Spacer(Modifier.width(10.dp))
            Column {
                CountUpText(value, style = BeastText.TileNumber, color = tint.onFill)
                Text(label, style = DaybookText.Caption, color = tint.onFillMuted, maxLines = 1)
            }
        }
    }
}

data class StatGridItem(val icon: ImageVector, val value: String, val label: String, val tint: CardTint)

/** Lays [items] out 2-per-row (§3.3). An odd final item spans alone rather than stretching to fill
 *  the row — matches how the rest of the app leaves a trailing odd tile un-stretched. */
@Composable
fun StatGrid(items: List<StatGridItem>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { item ->
                    StatGridTile(
                        icon = item.icon, value = item.value, label = item.label, tint = item.tint,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/**
 * Reference-style raised CTA: vertical accent gradient, a darker bottom "lip" for depth, soft
 * accent glow, dark label (contrast-picked). Same click behaviour as PrimaryButton — a skin only.
 */
@Composable
fun BeastPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    pill: Boolean = false,
    minHeight: Dp = 52.dp
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.97f else 1f, Motion.pressSpring(), label = "beastBtnScale")
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(if (pill) 28.dp else 18.dp)
    val face = remember(accent) { BeastColors.buttonFace(accent) }
    val hi = face.hi
    val lo = face.lo
    val label = face.label
    val lip = if (pressed) 1.dp else 4.dp
    Box(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (!pill) Modifier.fillMaxWidth() else Modifier)
            .heightIn(min = minHeight)
            .then(
                if (enabled) Modifier.shadow(
                    14.dp, shape, clip = false,
                    ambientColor = accent.copy(alpha = 0.45f), spotColor = accent.copy(alpha = 0.55f)
                ) else Modifier
            )
            .clip(shape)
            .background(if (enabled) lo else DaybookColors.SurfaceElevated)
            .clickableImpl(interaction) { if (enabled) onClick() }
            .padding(bottom = lip),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .then(if (!pill) Modifier.fillMaxWidth() else Modifier)
                .heightIn(min = minHeight - 4.dp)
                .clip(shape)
                .background(if (enabled) Brush.verticalGradient(listOf(hi, face.mid)) else Brush.verticalGradient(listOf(DaybookColors.SurfaceElevated, DaybookColors.SurfaceElevated)))
                .padding(horizontal = if (minHeight < 48.dp) 16.dp else 24.dp, vertical = if (minHeight < 48.dp) 6.dp else 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = if (enabled) label else DaybookColors.TextFaint,
                maxLines = 2,
                textAlign = TextAlign.Center
            )
        }
    }
}

private fun lerpColor(a: Color, b: Color) = androidx.compose.ui.graphics.lerp(a, b, 0.5f)

/** Warm-brown gradient card with a thin accent edge and optional glow — the reference card. */
@Composable
fun BeastCard(
    tint: CardTint,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: Dp = 18.dp,
    @Suppress("UNUSED_PARAMETER") elevation: Dp = 1.dp,
    borderColor: Color? = null,
    glow: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val surf = LocalBeastSurface.current
    val dark = surf.dark
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(24.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.98f else 1f, Motion.pressSpring(), label = "beastCardScale")
    val top = if (pressed) surf.cardRaised else surf.cardTop
    val bottom = if (pressed) surf.cardRaised else surf.cardBottom
    val edge = borderColor ?: accent.copy(alpha = if (dark) 0.30f else 0.34f)
    Column(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(
                if (glow) Modifier.shadow(
                    18.dp, shape, clip = false,
                    ambientColor = accent.copy(alpha = if (dark) 0.35f else 0.18f),
                    spotColor = accent.copy(alpha = if (dark) 0.45f else 0.22f)
                ) else Modifier
            )
            .clip(shape)
            .background(Brush.linearGradient(listOf(top, bottom)))
            .border(1.dp, edge, shape)
            .then(if (onClick != null) Modifier.clickableImpl(interaction) { onClick() } else Modifier)
            .padding(contentPadding)
    ) {
        // Any Text without an explicit colour inside a Beast card reads the card's own text colour
        // (was the Material default = dark on dark in the stretch review / edit cards).
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides surf.text
        ) { content() }
    }
}

/** Card title + muted caption (+ optional trailing note), as the reference's "Through the day". */
@Composable
fun BeastCardTitle(title: String, caption: String? = null, trailing: String? = null) {
    val surf = LocalBeastSurface.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = surf.text)
        if (trailing != null) Text(trailing, style = DaybookText.Caption, color = surf.muted)
    }
    if (caption != null) Text(caption, style = DaybookText.Caption, color = surf.muted)
}

/** Gradient-stroke ring (reference: deep red-orange sweep), round caps, content centred. */
@Composable
fun BeastRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 176.dp,
    strokeWidth: Dp = 16.dp,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val accent = LocalAccent.current
    val dark = LocalBeastSurface.current.dark
    val target = progress.coerceIn(0f, 1f)
    val entered = rememberEntered()
    val shown by animateFloatAsState(if (entered) target else 0f, Motion.lowSpring(), label = "beastRing")
    val track = if (dark) Color.White.copy(alpha = 0.08f) else accent.copy(alpha = 0.14f)
    val lo = BeastColors.accentLo(accent)
    val hi = BeastColors.accentHi(accent)
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val px = strokeWidth.toPx()
            val topLeft = Offset(px / 2f, px / 2f)
            val arc = Size(this.size.width - px, this.size.height - px)
            drawArc(track, -90f, 360f, false, topLeft, arc, style = Stroke(width = px))
            if (shown > 0f) {
                val brush = Brush.sweepGradient(
                    0f to lo, 0.5f to accent, 1f to hi, center = center
                )
                rotate(-90f) {
                    drawArc(brush, 0f, 360f * shown, false, topLeft, arc, style = Stroke(width = px, cap = StrokeCap.Round))
                }
            }
        }
        content()
    }
}

/** Solid rounded-top bars (reference "Through the day"); [labels] shown muted under chosen indices. */
@Composable
fun BeastBarChart(
    values: List<Float>,
    modifier: Modifier = Modifier,
    labels: Map<Int, String> = emptyMap(),
    height: Dp = 120.dp,
    highlight: Int? = null
) {
    val accent = LocalAccent.current
    val surf = LocalBeastSurface.current
    val dark = surf.dark
    val max = (values.maxOrNull() ?: 0f).coerceAtLeast(0.0001f)
    val trackBar = if (dark) Color.White.copy(alpha = 0.10f) else accent.copy(alpha = 0.16f)
    val grow by animateFloatAsState(
        if (rememberEntered()) 1f else 0f,
        if (rememberReducedMotion()) tween(0) else tween(650), label = "barGrow"
    )
    Column(modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(height)) {
            if (values.isEmpty()) return@Canvas
            val gap = 6.dp.toPx()
            val bw = ((size.width - gap * (values.size - 1)) / values.size).coerceAtLeast(2f)
            values.forEachIndexed { i, v ->
                val h = if (v <= 0f) 3.dp.toPx() else (v / max * size.height * grow).coerceAtLeast(4.dp.toPx())
                val x = i * (bw + gap)
                val c = if (v <= 0f || (highlight != null && i != highlight)) trackBar else accent
                drawRoundRect(
                    c, Offset(x, size.height - h), Size(bw, h),
                    androidx.compose.ui.geometry.CornerRadius(minOf(bw / 2f, 6.dp.toPx()))
                )
            }
        }
        if (labels.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth()) {
                labels.forEach { (i, l) ->
                    val frac = if (values.size <= 1) 0f else i.toFloat() / (values.size - 1)
                    Text(
                        l, style = DaybookText.Caption, color = surf.faint,
                        modifier = Modifier.align(androidx.compose.ui.BiasAlignment(frac * 2f - 1f, 0f))
                    )
                }
            }
        }
    }
}

/** A small gold-tinted "PR" chip (§3.5), replacing the plain colour-swap-only star. */
@Composable
fun PrBadge(modifier: Modifier = Modifier) {
    // Solid gold plate + luminance-picked ink (was warning-on-faint-warning = low contrast).
    val plate = DaybookColors.Warning
    // Celebration: bouncy pop-in plus a soft one-shot gold shimmer sweep across the plate.
    val entered = rememberEntered()
    val pop by animateFloatAsState(if (entered) 1f else 0.3f, MotionTokens.bouncySpring(), label = "prPop")
    val sweep = remember { Animatable(-0.5f) }
    val reduce = rememberReducedMotion()
    LaunchedEffect(Unit) { if (!reduce) { kotlinx.coroutines.delay(250); sweep.animateTo(1.5f, tween(700)) } }
    Box(
        modifier = modifier
            .graphicsLayer { scaleX = pop; scaleY = pop }
            .clip(AppShapes.pill)
            .drawWithContent {
                drawContent()
                val x = sweep.value * size.width
                drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent), Offset(x - size.width * 0.3f, 0f), Offset(x + size.width * 0.3f, size.height)))
            }
            .background(plate)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            "PR", style = DaybookText.Caption.copy(fontWeight = FontWeight.Bold),
            color = readableOn(plate)
        )
    }
}

/** A one-shot scale/glow pulse (§3.5), played once each time [trigger] flips from false to true —
 *  the moment a set is marked a PR. Reuses [Motion.pressSpring] rather than a new animation
 *  system. Wrap the row content in this modifier. */
@Composable
fun Modifier.prCelebration(trigger: Boolean): Modifier {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(trigger) {
        if (trigger) {
            scale.animateTo(1.06f, Motion.pressSpring())
            scale.animateTo(1f, Motion.pressSpring())
        }
    }
    return this.graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}

/**
 * Bug fix — the session screen's docked Discard/Finish bar floated with no backing of its own, so
 * scrolled list content (an exercise name, a card's edge) showed straight through/behind it,
 * reading as a layout bug rather than a footer. Mirrors
 * [com.daybook.app.ui.components.StickySaveBar]'s scrim-gradient/inset/trailing-space recipe, but
 * fades to [BeastPalette.ground] instead of the shared [DaybookColors.Bg] so the seam matches this
 * screen's own (darker) ground instead of the app-wide one.
 *
 * §2.16 fix — this used to also call `.imePadding()` here, doubling up with the root `Box`'s own
 * `.imePadding()` at this component's only call site (`WorkoutSessionScreen`), which floated the
 * bar a whole keyboard-height above the keyboard instead of resting on top of it.
 * `StickySaveBar` — the shared component this mirrors — leaves `imePadding()` to its caller; this
 * now does the same, for the same reason.
 */
@Composable
fun BeastStickyBar(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val ground = BeastPalette.ground()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.5f to ground))
            .padding(start = Spacing.screenH, end = Spacing.screenH, top = 24.dp)
            .navigationBarsPadding()
    ) {
        content()
        Spacer(Modifier.height(12.dp))
    }
}

/**
 * Reference hero: big gradient ring, large bold number with a small "of N" under it, one caption
 * and a raised action. [valueText]/[unitText] are formatted by the caller (user's unit).
 */
@Composable
fun BeastHeroCard(
    title: String,
    progress: Float,
    valueText: String,
    unitText: String,
    caption: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    ringColor: Color = LocalAccent.current
) {
    val tint = BeastTints.Neutral
    BeastCard(tint = tint, glow = true, modifier = modifier.fillMaxWidth(), contentPadding = 20.dp) {
        Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = tint.onFill)
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            BeastRing(progress = progress, size = 190.dp, strokeWidth = 18.dp) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(valueText, style = BeastText.HeroNumber, color = tint.onFill, maxLines = 1)
                    Text(unitText, style = DaybookText.Caption, color = tint.onFillMuted, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(caption, style = DaybookText.Caption, color = tint.onFillMuted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(14.dp))
        BeastPrimaryButton(text = actionLabel, onClick = onAction, modifier = Modifier.fillMaxWidth(), pill = true)
        if (secondaryLabel != null && onSecondary != null) {
            Spacer(Modifier.height(6.dp))
            com.daybook.app.ui.components.GhostButton(text = secondaryLabel, onClick = onSecondary, modifier = Modifier.fillMaxWidth())
        }
    }
}

/**
 * COMPACT hydration: one slim card — mini ring, "x / goal" and a small "Log water" button, with a
 * quiet "Other day" link. Replaces the old hero (user: hydration must not take much space).
 */
@Composable
fun BeastHydrationRow(
    progress: Float,
    valueText: String,
    goalText: String,
    unitText: String,
    onLog: () -> Unit,
    onOtherDay: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = BeastTints.Neutral
    BeastCard(tint = tint, modifier = modifier.fillMaxWidth(), contentPadding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BeastRing(progress = progress, size = 44.dp, strokeWidth = 6.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Hydration", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = tint.onFill)
                Text(
                    "$valueText / $goalText $unitText",
                    style = DaybookText.Caption, color = tint.onFillMuted, maxLines = 1
                )
                Text(
                    "Other day",
                    style = DaybookText.Caption.copy(fontWeight = FontWeight.Bold),
                    color = tint.accent,
                    modifier = Modifier
                        .clickableImpl(remember { MutableInteractionSource() }) { onOtherDay() }
                        .padding(top = 2.dp, bottom = 2.dp, end = 8.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
            BeastPrimaryButton(text = "Log water", onClick = onLog, pill = true, minHeight = 40.dp)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Beast design system v3 (D1) — bold, vibrant, accent-gradient language. Everything below reads
// the active accent / palette through LocalAccent + LocalBeastSurface, so it adapts to any theme,
// light or dark. Pure UI; no ViewModel/repository access.
// ---------------------------------------------------------------------------------------------

/** Translucent round icon button for use ON the accent-gradient hero (label colour = [onHero]). */
@Composable
fun BeastHeroIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    onHero: Color,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(44.dp)
            .pressScale(interaction)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(onHero.copy(alpha = 0.16f))
            .clickableImpl(interaction) { onClick() }
            .androidx_semantics(contentDescription),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.material3.Icon(icon, contentDescription = null, tint = onHero, modifier = Modifier.size(22.dp))
    }
}

/**
 * The ONE Beast settings tile. Always the LAST (rightmost) item in a root-tab hero's actions
 * slot (Home, History, Health). Pushed screens show nothing extra.
 */
@Composable
fun BeastSettingsButton(onClick: () -> Unit, onHero: Color, modifier: Modifier = Modifier) {
    BeastHeroIconButton(
        icon = com.daybook.app.ui.icons.ModeIcons.Tune.bold,
        contentDescription = "Beast Mode settings",
        onClick = onClick,
        onHero = onHero,
        modifier = modifier
    )
}

private fun Modifier.androidx_semantics(desc: String): Modifier =
    this.then(Modifier.semantics { contentDescription = desc })

/**
 * Energetic screen hero: full-bleed accent gradient (extends under the status bar), diagonal
 * slashes + soft discs for motion, rounded bottom edge, big heavy title and an optional content
 * slot (stats, ring, buttons). Text on it is contrast-picked via [BeastColors.buttonFace].
 * [content] receives the on-hero text colour as its scope-less argument.
 */
@Composable
fun BeastHeroHeader(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    subtitle: String? = null,
    leading: (@Composable (onHero: Color) -> Unit)? = null,
    actions: (@Composable RowScope.(onHero: Color) -> Unit)? = null,
    content: (@Composable ColumnScope.(onHero: Color) -> Unit)? = null
) {
    val accent = LocalAccent.current
    val face = remember(accent) { BeastColors.buttonFace(accent) }
    val on = face.label
    val shape = RoundedCornerShape(bottomStart = 34.dp, bottomEnd = 34.dp)
    // Slow ambient drift (parallax-like) of the decorative layers; static under reduced motion.
    val reduceMotion = rememberReducedMotion()
    val drift = if (reduceMotion) 0.5f else {
        val t = rememberInfiniteTransition(label = "heroDrift")
        val d by t.animateFloat(
            0f, 1f,
            infiniteRepeatable(tween(7000, easing = androidx.compose.animation.core.FastOutSlowInEasing), RepeatMode.Reverse),
            label = "heroDriftV"
        )
        d
    }
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(face.hi, face.mid, face.lo)))
            .drawBehind {
                // Decorative energy: two translucent diagonal bars and a large soft disc.
                val w = size.width; val h = size.height
                val dx = (drift - 0.5f) * w * 0.06f
                drawCircle(Color.White.copy(alpha = 0.10f), radius = h * 0.55f, center = Offset(w * 0.92f - dx * 1.6f, h * 0.05f + dx * 0.4f))
                rotate(-18f, pivot = Offset(w * 0.7f, h * 0.5f)) {
                    drawRect(Color.White.copy(alpha = 0.07f), topLeft = Offset(w * 0.55f + dx, -h * 0.2f), size = Size(w * 0.10f, h * 1.6f))
                    drawRect(Color.White.copy(alpha = 0.05f), topLeft = Offset(w * 0.70f - dx * 0.6f, -h * 0.2f), size = Size(w * 0.05f, h * 1.6f))
                }
            }
            .statusBarsPadding()
            .padding(start = Spacing.screenH, end = Spacing.screenH, top = 10.dp, bottom = 22.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) { leading(on); Spacer(Modifier.width(8.dp)) }
            Column(Modifier.weight(1f)) {
                if (eyebrow != null) Text(eyebrow.uppercase(), style = BeastText.MicroLabel, color = on, maxLines = 1)
                Text(
                    title,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
                    color = on, maxLines = 2
                )
                if (subtitle != null) Text(subtitle, style = DaybookText.CardSubtitle, color = on, maxLines = 1)
            }
            if (actions != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { actions(on) }
        }
        if (content != null) {
            Spacer(Modifier.height(16.dp))
            content(on)
        }
    }
}

/** A stat chip that lives ON the hero: translucent plate, big numeral, micro label. */
@Composable
fun BeastHeroStat(value: String, label: String, onHero: Color, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(onHero.copy(alpha = 0.14f))
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        CountUpText(value, style = BeastText.TileNumber.copy(fontSize = 24.sp), color = onHero)
        Text(label.uppercase(), style = BeastText.MicroLabel, color = onHero, maxLines = 1)
    }
}

/**
 * Vibrant stat tile: hue-gradient plate over the card surface, icon in a hue disc, HUGE numeral
 * and an uppercase micro label. [hue] comes from [BeastTints]/`muscleTint(..).accent`.
 */
@Composable
fun BeastStatTile(
    value: String,
    label: String,
    hue: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val surf = LocalBeastSurface.current
    val shape = RoundedCornerShape(22.dp)
    // Text/icon ink picked against the strongest point of the hue wash, not the bare card.
    val wash = hue.copy(alpha = if (surf.dark) 0.34f else 0.26f).over(surf.cardBottom)
    val disc = hue.copy(alpha = 0.26f).over(wash)
    val valueInk = readableOn(wash, surf.text)
    val labelInk = readableOn(wash, surf.muted, surf.text)
    val iconInk = readableOn(disc, hue, surf.text)
    Column(
        modifier
            .clip(shape)
            .background(surf.cardBottom)
            .background(Brush.linearGradient(listOf(hue.copy(alpha = if (surf.dark) 0.34f else 0.26f), hue.copy(alpha = 0.06f))))
            .border(1.dp, hue.copy(alpha = 0.38f), shape)
            .padding(14.dp)
    ) {
        if (icon != null) {
            Box(
                Modifier.size(30.dp).clip(androidx.compose.foundation.shape.CircleShape).background(hue.copy(alpha = 0.26f)),
                contentAlignment = Alignment.Center
            ) { androidx.compose.material3.Icon(icon, null, tint = iconInk, modifier = Modifier.size(17.dp)) }
            Spacer(Modifier.height(8.dp))
        }
        CountUpText(value, style = BeastText.BigNumber.copy(fontSize = 30.sp, fontWeight = FontWeight.ExtraBold), color = valueInk)
        Text(label.uppercase(), style = BeastText.MicroLabel, color = labelInk, maxLines = 1)
    }
}

/**
 * Tinted action card: hue gradient wash, thick hue stripe on the leading edge, hue-tinted border.
 * Used for exercises, routines and sessions so each reads as its own colour at a glance.
 */
@Composable
fun BeastAccentCard(
    hue: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val surf = LocalBeastSurface.current
    val shape = RoundedCornerShape(24.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.98f else 1f, Motion.pressSpring(), label = "beastAccentCardScale")
    Row(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(surf.cardBottom)
            .background(Brush.linearGradient(listOf(hue.copy(alpha = if (surf.dark) 0.26f else 0.20f), hue.copy(alpha = 0.04f))))
            .border(1.dp, hue.copy(alpha = 0.34f), shape)
            .then(if (onClick != null) Modifier.clickableImpl(interaction) { onClick() } else Modifier)
            .height(androidx.compose.foundation.layout.IntrinsicSize.Min)
    ) {
        Box(Modifier.width(6.dp).fillMaxHeight().background(Brush.verticalGradient(listOf(hue, hue.copy(alpha = 0.55f)))))
        Column(Modifier.weight(1f).padding(contentPadding)) {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides
                    readableOn(hue.copy(alpha = if (surf.dark) 0.26f else 0.20f).over(surf.cardBottom), surf.text)
            ) { content() }
        }
    }
}

/** Uppercase micro section label with an accent tick, e.g. "MY ROUTINES". */
@Composable
fun BeastSectionLabel(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    val surf = LocalBeastSurface.current
    Row(modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 14.dp, height = 4.dp).clip(AppShapes.pill).background(LocalAccent.current))
        Spacer(Modifier.width(8.dp))
        Text(text.uppercase(), style = BeastText.MicroLabel.copy(letterSpacing = 1.6.sp), color = surf.muted, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = DaybookText.Caption, color = surf.faint)
    }
}

/** Single chip: selected = accent gradient + contrast label, idle = outlined card. */
@Composable
fun BeastChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val surf = LocalBeastSurface.current
    val accent = LocalAccent.current
    val face = remember(accent) { BeastColors.buttonFace(accent) }
    val interaction = remember { MutableInteractionSource() }
    val sel by animateFloatAsState(if (selected) 1f else 0f, MotionTokens.softSpring(), label = "chipSel")
    val idleFill = surf.cardBottom
    Box(
        modifier
            .pressScale(interaction)
            .heightIn(min = 40.dp)
            .clip(AppShapes.pill)
            .background(idleFill)
            .border(1.dp, accent.copy(alpha = 0.30f * (1f - sel)), AppShapes.pill)
            .drawBehind { if (sel > 0f) drawRect(Brush.verticalGradient(listOf(face.hi.copy(alpha = sel), face.lo.copy(alpha = sel)))) }
            .clickableImpl(interaction) { onClick() }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = androidx.compose.ui.graphics.lerp(surf.text, face.label, sel), maxLines = 1
        )
    }
}

/** Horizontally-scrolling chip row. [options] are (key, label); [selectedKey] null = none selected. */
@Composable
fun <K> BeastChipBar(
    options: List<Pair<K, String>>,
    selectedKey: K?,
    onSelect: (K) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (k, l) -> BeastChip(label = l, selected = k == selectedKey, onClick = { onSelect(k) }) }
    }
}

/** Slim gradient progress bar (0..1), animated. */
@Composable
fun BeastProgressBar(progress: Float, modifier: Modifier = Modifier, color: Color = LocalAccent.current, height: Dp = 8.dp) {
    val surf = LocalBeastSurface.current
    val entered = rememberEntered()
    val p by animateFloatAsState(if (entered) progress.coerceIn(0f, 1f) else 0f, Motion.lowSpring(), label = "beastBar")
    Box(modifier.fillMaxWidth().height(height).clip(AppShapes.pill).background(if (surf.dark) Color.White.copy(alpha = 0.10f) else color.copy(alpha = 0.16f))) {
        if (p > 0f) Box(
            Modifier.fillMaxWidth(p).fillMaxHeight().clip(AppShapes.pill)
                .background(Brush.horizontalGradient(listOf(BeastColors.accentLo(color), color, BeastColors.accentHi(color))))
        )
    }
}

/**
 * Set-row background: when [completed], a success-hue gradient sweep fades in and a bold stripe
 * marks the leading edge, so a finished set reads "done" from across the room. Apply to the row.
 */
@Composable
fun Modifier.beastSetRow(completed: Boolean): Modifier {
    val surf = LocalBeastSurface.current
    val glow by animateFloatAsState(if (completed) 1f else 0f, Motion.softSpring(), label = "beastSetGlow")
    val c = surf.success
    return this
        .clip(RoundedCornerShape(14.dp))
        .drawBehind {
            if (glow > 0f) {
                drawRect(Brush.horizontalGradient(listOf(c.copy(alpha = 0.30f * glow), c.copy(alpha = 0.06f * glow))))
                drawRect(c.copy(alpha = glow), size = Size(4.dp.toPx(), size.height))
            }
        }
}

/**
 * Big set-complete toggle. Done = solid success gradient with a bold tick that pops in; idle =
 * outlined plate. Behaviour (haptics, enabling) is owned by the caller via [onClick]/[enabled].
 */
@Composable
fun BeastSetCheck(
    completed: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    description: String = "Complete set"
) {
    val surf = LocalBeastSurface.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, Motion.pressSpring(), label = "beastCheckScale")
    val pop by animateFloatAsState(if (completed) 1f else 0.4f, MotionTokens.bouncySpring(), label = "beastCheckPop")
    val face = remember(surf.success) { BeastColors.buttonFace(surf.success) }
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.4f }
            .size(size)
            .clip(shape)
            .then(
                if (completed) Modifier.background(Brush.verticalGradient(listOf(face.hi, face.lo)))
                else Modifier.background(surf.cardRaised).border(1.5.dp, LocalAccent.current.copy(alpha = 0.45f), shape)
            )
            .then(if (enabled) Modifier.clickableImpl(interaction) { onClick() } else Modifier)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.material3.Icon(
            com.daybook.app.ui.icons.ModeIcons.Check.bold, contentDescription = null,
            tint = if (completed) face.label else surf.muted,
            modifier = Modifier.size(size * 0.58f).graphicsLayer { scaleX = pop; scaleY = pop }
        )
    }
}


/** True after first composition; lets progress visuals animate from 0 on enter. Snaps (true) under reduced motion. */
@Composable
internal fun rememberEntered(): Boolean {
    val reduce = rememberReducedMotion()
    var entered by remember { mutableStateOf(reduce) }
    LaunchedEffect(Unit) { entered = true }
    return entered
}

private val LeadingNumber = Regex("""^(\D*?)(\d[\d,]*)(\.\d+)?(.*)$""")

/**
 * Text that counts up its first number (e.g. "12,450 kg", "3.5 h", "42") on enter and on change.
 * Non-numeric strings render as-is. Snaps under reduced motion.
 */
@Composable
fun CountUpText(
    value: String,
    style: androidx.compose.ui.text.TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = 1
) {
    val m = remember(value) { LeadingNumber.matchEntire(value) }
    if (m == null) {
        Text(value, style = style, color = color, maxLines = maxLines, modifier = modifier)
        return
    }
    val reduce = rememberReducedMotion()
    val (pre, whole, frac, post) = m.destructured
    val target = (whole.replace(",", "") + frac).toFloatOrNull() ?: 0f
    val decimals = if (frac.isEmpty()) 0 else frac.length - 1
    val grouped = whole.contains(',')
    var started by remember { mutableStateOf(reduce) }
    LaunchedEffect(Unit) { started = true }
    val v by animateFloatAsState(
        if (started) target else 0f,
        if (reduce) tween(0) else tween(MotionTokens.CounterMillis),
        label = "countUp"
    )
    val shown = if (decimals > 0) "%.${decimals}f".format(v)
    else if (grouped) "%,d".format(v.toLong()) else v.toLong().toString()
    Text(pre + shown + post, style = style, color = color, maxLines = maxLines, modifier = modifier)
}

/**
 * Loading gate for lists whose source flow has no explicit "loaded" flag: true while [isEmpty]
 * holds AND the screen is younger than [windowMillis]. Real data flips it off immediately, so the
 * empty state is only shown once the source has had a fair chance to emit.
 */
@Composable
fun rememberFirstLoad(isEmpty: Boolean, windowMillis: Long = 600L): Boolean {
    var waiting by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(windowMillis); waiting = false }
    return isEmpty && waiting
}

/** Beast-skinned placeholder: [rows] shimmering cards (optionally a 2-up tile row first). */
@Composable
fun BeastSkeletonList(modifier: Modifier = Modifier, rows: Int = 4, tiles: Boolean = false) {
    val surf = LocalBeastSurface.current
    Column(
        modifier.fillMaxWidth().padding(horizontal = Spacing.screenH, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (tiles) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(2) {
                    com.daybook.app.ui.components.SkeletonBox(
                        Modifier.weight(1f).height(96.dp), RoundedCornerShape(22.dp)
                    )
                }
            }
        }
        repeat(rows) {
            com.daybook.app.ui.components.SkeletonBox(
                Modifier.fillMaxWidth().height(76.dp), RoundedCornerShape(24.dp)
            )
        }
    }
}
