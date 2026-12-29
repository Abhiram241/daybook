package com.daybook.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import dev.chrisbanes.haze.haze
import com.daybook.app.ui.theme.glassSurface
import com.daybook.app.ui.theme.active
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.daybook.app.ui.theme.AppShapes
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.IconButtonSize
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.theme.LocalReduceMotion
import com.daybook.app.ui.theme.Motion
import com.daybook.app.ui.theme.Spacing
import com.daybook.app.ui.theme.Style
import com.daybook.app.ui.theme.T
import com.daybook.app.ui.theme.barSurface
import com.daybook.app.ui.theme.neonTube
import com.daybook.app.ui.theme.themedTab
import kotlinx.coroutines.delay

@Immutable
data class NavItemSpec(
    val route: String,
    val icon: ImageVector,
    val label: String,
    /** Optional glyph shown while selected (e.g. the bold flavour of [icon]). */
    val selectedIcon: ImageVector? = null,
)

internal val NavContentHeight = 62.dp

/**
 * A5 (§3.6.2) — the dead-zone-then-ramp arithmetic behind the press-and-hold feedback, extracted
 * so it is testable without Compose. `longPressTimeoutMillis` is the platform's own value (via
 * `LocalViewConfiguration`, itself honouring the user's own Accessibility -> Touch and hold delay
 * setting) — never a hard-coded 500. The ramp must finish exactly when the gesture triggers, so
 * it is the timeout minus the dead zone that already elapsed doing nothing.
 */
internal fun longPressRampMillis(longPressTimeoutMillis: Long, deadZoneMillis: Int = 120): Int =
    (longPressTimeoutMillis - deadZoneMillis).coerceAtLeast(1).toInt()

private const val HOLD_DEAD_ZONE_MILLIS = 120L

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FloatingPillNav(
    items: List<NavItemSpec>,
    currentRoute: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    // A5 (§3.6.1 b) — one implementation, two configurations: Daybook's own nav passes
    // longPressRoute = "home"; Beast Mode's nav passes longPressRoute = WorkoutRoutes.HOME. The
    // gate is a ROUTE check, not an index check (§3.6.1 note 1).
    onLongSelect: ((String) -> Unit)? = null,
    longPressRoute: String? = null,
    longPressLabel: String? = null,
    hintDotRoutes: Set<String> = emptySet()
) {
    val NavShape = AppShapes.nav
    val beastFlavor = com.daybook.app.ui.icons.LocalIconFlavor.current == com.daybook.app.ui.icons.IconFlavor.Bold
    val accent = LocalAccent.current
    // Hoisted: DaybookColors.* are @Composable getters and can't be read inside drawBehind's
    // DrawScope lambda.
    val hairlineColor = T.divider
    val st = T.style
    val floating = st.floatingBar
    val pillShape = AppShapes.navPill
    // Bars: Glass / Aurora / Soft float as a rounded pill off the page; Classic / Minimal / Reading are the page
    // colour set off by a hairline; Terminal / Neon a dark status strip (Neon lit by a fine tube in the middle).
    val flatColor = when (st) {
        Style.Classic, Style.Minimal, Style.Reading -> T.bg
        else -> T.surface1
    }
    val litColor = T.accent
    val glassNav = com.daybook.app.ui.theme.LocalGlass.current.active(com.daybook.app.ui.theme.GlassArea.Nav)
    val glassTint = if (floating) T.surface1 else flatColor

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (floating) Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 10.dp)
                    .then(if (glassNav) Modifier.glassSurface(pillShape, glassTint, com.daybook.app.ui.theme.GlassArea.Nav) else Modifier.barSurface(pillShape))
                    .clip(pillShape)
                else Modifier
                    .then(if (glassNav) Modifier.glassSurface(androidx.compose.ui.graphics.RectangleShape, glassTint, com.daybook.app.ui.theme.GlassArea.Nav) else Modifier.background(flatColor))
                    .drawBehind {
                        drawLine(
                            color = hairlineColor,
                            start = Offset(0f, 0f),
                            end = Offset(size.width, 0f),
                            strokeWidth = (if (st == Style.Classic) 0.5.dp else 1.dp).toPx()
                        )
                        if (st == Style.Neon) {
                            drawRect(
                                Brush.horizontalGradient(
                                    listOf(Color.Transparent, litColor.copy(alpha = 0.55f), T.accent2.copy(alpha = 0.55f), Color.Transparent)
                                ),
                                topLeft = Offset(0f, 0f),
                                size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())
                            )
                        }
                    }
                    .windowInsetsPadding(WindowInsets.navigationBars)
            )
    ) {
        // N2 — one sliding/morphing selection indicator shared by all items (replaces the per-item
        // static background). Position springs with slight overshoot; width stretches while it
        // travels so it reads as a liquid blob. Reduce-motion snaps. Read only in the draw phase.
        val reduceMotion = LocalReduceMotion.current
        val selIdx = items.indexOfFirst { it.route == currentRoute }
        val indPos by animateFloatAsState(
            selIdx.coerceAtLeast(0).toFloat(),
            if (reduceMotion) snap() else spring(dampingRatio = 0.72f, stiffness = 380f),
            label = "navIndPos"
        )
        val indAlpha by animateFloatAsState(
            if (selIdx >= 0) 1f else 0f,
            if (reduceMotion) snap() else tween(160),
            label = "navIndAlpha"
        )
        val indColor = T.accent.copy(alpha = if (beastFlavor) 0.20f else 0.10f)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = NavContentHeight)
                .drawBehind {
                    val n = items.size
                    if (n == 0 || indAlpha <= 0f) return@drawBehind
                    val cell = size.width / n
                    val inset = 6.dp.toPx()
                    val travel = kotlin.math.abs(selIdx.coerceAtLeast(0) - indPos)
                    val extra = (travel * 0.5f).coerceAtMost(0.8f) * cell * 0.5f
                    val left = indPos * cell + inset - extra / 2f
                    val w = cell - inset * 2f + extra
                    val top = 4.dp.toPx()
                    drawRoundRect(
                        color = indColor,
                        topLeft = Offset(left, top),
                        size = androidx.compose.ui.geometry.Size(w, size.height - top * 2f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(22.dp.toPx()),
                        alpha = indAlpha
                    )
                }
        ) {
            Row(
                // B23 hotfix — was `fillMaxSize()`. With the outer Box now `heightIn(min = …)`
                // (B9) instead of a fixed `height(…)`, its max height propagates as the full
                // screen; `fillMaxSize()`'s height-fill made this Row (and the nav bar) expand to
                // consume the whole MainActivity content column, collapsing the pager to 0 and
                // stranding the nav items mid-screen. Width-fill only; the Row wraps its content
                // height and the Box's `heightIn(min = NavContentHeight)` sets the floor.
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val haptics = com.daybook.app.ui.theme.rememberDaybookHaptics()
                val longPressTimeoutMillis = LocalViewConfiguration.current.longPressTimeoutMillis
                val rampMillis = remember(longPressTimeoutMillis) { longPressRampMillis(longPressTimeoutMillis) }

                items.forEach { item ->
                    val selected = item.route == currentRoute
                    val tint by animateColorAsState(
                        // proven pairs: textPrimary / accentText / textSecondary on the bar's surface (see TubeThemeContrastTest)
                        if (selected) (if (st == Style.Classic || st == Style.Minimal || st == Style.Reading) T.textPrimary else T.accentText)
                        else T.textSecondary,
                        Motion.softSpring(),
                        label = "navTint"
                    )
                    val longPressable = onLongSelect != null && longPressRoute != null && item.route == longPressRoute
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()

                    // A5 (§3.6.2) — the dead-zone-then-ramp state. Only the long-pressable item
                    // ever sets this true; every other item's holdActive never leaves false.
                    var holdActive by remember { mutableStateOf(false) }
                    if (longPressable) {
                        LaunchedEffect(pressed) {
                            if (pressed) {
                                delay(HOLD_DEAD_ZONE_MILLIS)
                                holdActive = true
                            } else {
                                holdActive = false
                            }
                        }
                    }

                    // Scale ramps 1.00 -> 1.18 linearly over rampMillis while holding (dropped
                    // entirely under reduce-motion — "no growth"); releasing early springs back
                    // via the same spring CircleIconButton uses. Tint lerps to the accent the same
                    // way, except under reduce-motion it snaps instead — the haptic still fires
                    // either way (a haptic is not motion).
                    val holdScaleTarget = if (!reduceMotion && holdActive) 1.18f else 1f
                    val holdScale by animateFloatAsState(
                        holdScaleTarget,
                        if (holdActive) tween(durationMillis = rampMillis, easing = LinearEasing) else Motion.pressSpring(),
                        label = "navHoldScale"
                    )
                    val holdTint by animateColorAsState(
                        if (holdActive) accent else tint,
                        when {
                            reduceMotion -> snap()
                            holdActive -> tween(durationMillis = rampMillis, easing = LinearEasing)
                            else -> Motion.softSpring()
                        },
                        label = "navHoldTint"
                    )

                    // N2 — icon bounce on select, press squeeze, label fade; all snap under reduce-motion.
                    val selScale by animateFloatAsState(
                        if (selected) 1.12f else 1f,
                        if (reduceMotion) snap() else spring(dampingRatio = 0.4f, stiffness = 500f),
                        label = "navSelScale"
                    )
                    val pressScale by animateFloatAsState(
                        if (pressed && !reduceMotion) 0.88f else 1f,
                        if (reduceMotion) snap() else Motion.pressSpring(),
                        label = "navPressScale"
                    )
                    val iconLift by animateFloatAsState(
                        if (selected) -2f else 0f,
                        if (reduceMotion) snap() else spring(dampingRatio = 0.5f, stiffness = 450f),
                        label = "navIconLift"
                    )
                    val labelAlpha by animateFloatAsState(
                        if (selected) 1f else 0.72f,
                        if (reduceMotion) snap() else tween(200),
                        label = "navLabelAlpha"
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            // B23 hotfix — `fillMaxHeight()` removed. It assumed the fixed-height
                            // parent Box from before B9; with the Box now `heightIn(min = …)` its
                            // bounded max height is the full screen, so this fill would re-inflate
                            // the Row to full-screen height even after the Row itself stopped
                            // filling. The column wraps its content (icon + label + 8.dp vertical
                            // padding); `Arrangement.Center` + the Box's `heightIn(min =
                            // NavContentHeight)` keep the items vertically centred in the bar.
                            .then(
                                if (longPressable) {
                                    Modifier.combinedClickableImpl(
                                        interaction = interaction,
                                        onLongClickLabel = longPressLabel ?: "",
                                        onLongClick = {
                                            // A5 (§3.6.2) — the haptic tick fires first, while the
                                            // finger is still down, before navigation itself.
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onLongSelect!!(item.route)
                                        },
                                        onClick = { onSelect(item.route) }
                                    )
                                } else {
                                    Modifier.clickableImpl(interaction) {
                                        // Polish pass — a subtle tick only on an actual tab switch,
                                        // not on re-tapping the already-selected tab, so it stays
                                        // out of the way of ordinary repeated navigation.
                                        if (item.route != currentRoute) {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                        onSelect(item.route)
                                    }
                                }
                            )
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box {
                            Icon(
                                imageVector = if (selected) (item.selectedIcon ?: item.icon) else item.icon,
                                // v0.5.3 Phase 0 (§3.10) — label Text below is always visible, so
                                // the icon is decorative; null stops TalkBack double-reading
                                // "Today, Today". The gesture reaches TalkBack via onLongClickLabel.
                                contentDescription = null,
                                tint = holdTint,
                                modifier = Modifier
                                    .size(24.dp)
                                    .graphicsLayer {
                                        val sc = holdScale * selScale * pressScale
                                        scaleX = sc; scaleY = sc
                                        translationY = iconLift.dp.toPx()
                                    }
                            )
                            // A5 (§3.6.3 b) — the persistent hint dot, until the gesture is used
                            // once. Decorative; the coach-mark text carries the announcement.
                            if (item.route in hintDotRoutes) {
                                Box(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 6.dp, y = (-2).dp)
                                        .size(4.dp)
                                        .clip(CircleShape)
                                        .background(accent)
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            themedTab(item.label),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = tint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = labelAlpha }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Replaces per-screen Scaffold. Owns the bg, the docked nav and its scrim.
 *
 * v0.5.3 Phase 0 (§2.4 / backlog #2,#18) — the content lambda now receives one [PaddingValues]
 * that already carries `start/end = Spacing.screenH`, `top = Spacing.listTop` and
 * `bottom = navClearance (+ FAB clearance when [fabPresent])`. Phase 4 deletes the four
 * hand-computed bottom clearances scattered across the screens and consumes this instead.
 *
 * NOTE (§3.1): the per-screen `.clipToBounds()` at `HomeScreen.kt:91`, `RoutinesScreen.kt:56`,
 * `FoodMedScreen.kt:56`, `DetailScreen.kt:70`, `SettingsScreen.kt:115` is redundant with the
 * one below and clips pressed-card shadows at the screen edges — removed in Phase 4/5.
 */
@Composable
fun DaybookScaffold(
    showNav: Boolean,
    currentRoute: String?,
    navItems: List<NavItemSpec>,
    onSelectRoute: (String) -> Unit,
    modifier: Modifier = Modifier,
    fabPresent: Boolean = false,
    // A5 (§3.6.1 b) — threaded straight through to FloatingPillNav; DaybookScaffold itself does
    // nothing with them beyond passing them on. Defaulted so every existing call site (there was
    // only ever one, MainActivity.kt) stays source-compatible.
    onLongSelect: ((String) -> Unit)? = null,
    longPressRoute: String? = null,
    longPressLabel: String? = null,
    hintDotRoutes: Set<String> = emptySet(),
    // A5 (§3.6.3 a) — the one-time coach-mark's slot. Rendered ABOVE the nav (so it floats over
    // it, not under), only while `showNav` — there is nothing to anchor it to otherwise.
    coachMark: (@Composable BoxScope.(navClearance: Dp) -> Unit)? = null,
    content: @Composable (contentPadding: PaddingValues) -> Unit
) {
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // The floating pill (Glass / Aurora / Soft) adds its own 6dp top + 10dp bottom margins.
    val pillExtra: Dp = if (T.style.floatingBar) 20.dp else 0.dp
    // N2 — the bar can grow past its nominal height (large font scale, 3-line labels), so the
    // clearance is the larger of the computed value and the bar's actual measured height.
    var measuredNavPx by remember { mutableStateOf(0) }
    val measuredNav = with(LocalDensity.current) { measuredNavPx.toDp() }
    val nominalNav: Dp = NavContentHeight + 12.dp + pillExtra + navBarInset
    val navClearance: Dp = if (showNav) maxOf(nominalNav, measuredNav + 8.dp) else 0.dp
    val fabClearance: Dp = if (fabPresent) IconButtonSize.Fab.dp + 16.dp else 0.dp
    val contentPadding = PaddingValues(
        start = Spacing.screenH,
        end = Spacing.screenH,
        top = Spacing.listTop,
        bottom = navClearance + fabClearance
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DaybookColors.Bg)
            .clipToBounds()
    ) {
        val hazeState = androidx.compose.runtime.remember { dev.chrisbanes.haze.HazeState() }
        // Screen content is the haze source (backed by the page colour so the blur never samples
        // transparency); the nav is its sibling, so it blurs whatever scrolls beneath it.
        Box(Modifier.fillMaxSize().background(DaybookColors.Bg).haze(hazeState)) {
            content(contentPadding)
        }
        androidx.compose.runtime.CompositionLocalProvider(com.daybook.app.ui.theme.LocalHazeState provides hazeState) {
            DaybookScaffoldNav(
                showNav, currentRoute, navItems, onSelectRoute,
                onLongSelect, longPressRoute, longPressLabel, hintDotRoutes,
                onHeight = { measuredNavPx = it }
            )
        }
        if (showNav && coachMark != null) {
            coachMark(navClearance)
        }
    }
}

// v0.5.3 Phase 4 (§4.11) — the deprecated `Dp`-clearance `DaybookScaffold` overload is gone;
// every screen consumes the [PaddingValues] slot now.

@Composable
private fun BoxScope.DaybookScaffoldNav(
    showNav: Boolean,
    currentRoute: String?,
    navItems: List<NavItemSpec>,
    onSelectRoute: (String) -> Unit,
    onLongSelect: ((String) -> Unit)? = null,
    longPressRoute: String? = null,
    longPressLabel: String? = null,
    hintDotRoutes: Set<String> = emptySet(),
    onHeight: (Int) -> Unit = {}
) {
    if (!showNav) return
    val glassNav = com.daybook.app.ui.theme.LocalGlass.current.active(com.daybook.app.ui.theme.GlassArea.Nav)
    if (!glassNav) Box(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(120.dp)
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    1f to DaybookColors.Bg
                )
            )
    )
    FloatingPillNav(
        items = navItems,
        currentRoute = currentRoute,
        onSelect = onSelectRoute,
        modifier = Modifier.align(Alignment.BottomCenter).onSizeChanged { onHeight(it.height) },
        onLongSelect = onLongSelect,
        longPressRoute = longPressRoute,
        longPressLabel = longPressLabel,
        hintDotRoutes = hintDotRoutes
    )
}
