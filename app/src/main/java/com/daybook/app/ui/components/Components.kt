package com.daybook.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.daybook.app.ui.theme.AppShapes
import com.daybook.app.ui.theme.CardTint
import com.daybook.app.ui.theme.CardTints
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.theme.LocalReduceMotion
import com.daybook.app.ui.theme.Motion
import com.daybook.app.ui.theme.active
import com.daybook.app.ui.theme.tintAlpha
import com.daybook.app.ui.theme.Spacing
import com.daybook.app.ui.theme.StateTokens
import com.daybook.app.ui.theme.Style
import com.daybook.app.ui.theme.T
import com.daybook.app.ui.theme.SectionTitle
import com.daybook.app.ui.theme.neonTube
import com.daybook.app.ui.theme.paneRim
import com.daybook.app.ui.theme.panel
import com.daybook.app.ui.theme.pressFx

/** The one card primitive. */
@Composable
fun SoftCard(
    tint: CardTint,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: Dp = Spacing.cardInner,
    elevation: Dp = 1.dp,
    // v0.5.3 Phase 0 (§2.6 / backlog #32) — default is the Hairline alias, so unchanged.
    // The Account "Danger zone" box folds into SoftCard(..., borderColor = Danger.copy(0.4f)).
    borderColor: Color = DaybookColors.Border,
    content: @Composable ColumnScope.() -> Unit
) {
    val CardShape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // rec 4 — swap the spec feeding the scale for snap() (the graphicsLayer itself is untouched;
    // the yellow-blob GPU-leak fix from v0.5.1 §9 depends on it staying).
    val rm = LocalReduceMotion.current
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, if (rm) snap() else Motion.pressSpring(), label = "cardScale")
    val fill by animateColorAsState(
        if (pressed) tint.fillRaised else tint.fill,
        animationSpec = if (rm) snap() else spring(),
        label = "cardFill"
    )

    val clickMod = if (onClick != null) {
        Modifier.clickableImpl(interaction, onClick)
    } else Modifier

    // The lambda-taking graphicsLayer defers its reads to the draw phase and doesn't
    // recompose; applying it unconditionally keeps the modifier chain a constant length
    // (a conditional swap rebuilt the coordinator chain twice per tap — REV-29).
    val themed = T.style != Style.Classic
    val scaleMod = if (themed) Modifier.pressFx(pressed && onClick != null, CardShape)
    else Modifier.graphicsLayer { scaleX = scale; scaleY = scale }

    // Plan Phase 3 — elevation is tonal now (fill + hairline), not a drop shadow: shadows render
    // as a flat black halo on API 26-27 and muddy stacked cards. `elevation` is kept for source
    // compatibility; a positive value only steps the border one notch toward the text colour.
    val focused by interaction.collectIsFocusedAsState()
    val customBorder = borderColor != DaybookColors.Border
    // Glass: Classic cards turn translucent (readability-floored); the themed glassy panels already are, so no double treatment.
    val glass = com.daybook.app.ui.theme.LocalGlass.current
    val glassCardAlpha = if (glass.active(com.daybook.app.ui.theme.GlassArea.Cards)) maxOf(glass.tintAlpha(false), 0.7f) else 1f
    val edge = if (focused && onClick != null) T.accent else borderColor
    val edgeWidth = if (focused && onClick != null) StateTokens.focusRing else 1.dp
    // Tube's categories each draw a card their own way (frosted glass, paper, soft tonal, lit tube, hairline).
    // Classic stays a flat tonal card; everything else is the theme's panel with only a whisper of the tint.
    val surfaceMod = if (themed) {
        Modifier.panel(CardShape).drawBehind { drawRect(tint.accent.copy(alpha = 0.04f)) }
    } else Modifier.clip(CardShape).drawBehind { drawRect(fill.copy(alpha = fill.alpha * glassCardAlpha)) }

    Column(
        modifier = modifier
            .then(scaleMod)
            .then(surfaceMod)
            .clip(CardShape)
            // Classic gets a hairline edge too (soft card + hairline, matching the Settings kit).
            .then(if (focused && onClick != null || customBorder || !themed) Modifier.border(edgeWidth, edge, CardShape) else Modifier)
            .then(clickMod)
            .padding(contentPadding),
        content = content
    )
}

internal fun Modifier.clickableImpl(
    interaction: MutableInteractionSource,
    onClick: () -> Unit
): Modifier = this.clickable(
    interactionSource = interaction,
    indication = null,
    onClick = onClick
)

/** [clickableImpl] with an accessibility [role] (Button, RadioButton, ...). */
internal fun Modifier.clickableRole(
    interaction: MutableInteractionSource,
    role: Role,
    onClick: () -> Unit
): Modifier = this.clickable(
    interactionSource = interaction,
    indication = null,
    role = role,
    onClick = onClick
)

/**
 * Plan Phase 3 — visible keyboard / D-pad focus. The app draws its own press feedback instead of
 * ripples, so focus needs its own cue: an accent ring in the control's own [shape].
 */
@Composable
internal fun Modifier.focusRing(
    interaction: MutableInteractionSource,
    shape: androidx.compose.ui.graphics.Shape
): Modifier {
    val focused by interaction.collectIsFocusedAsState()
    return if (focused) this.border(StateTokens.focusRing, LocalAccent.current, shape) else this
}

// A5 (§3.6.1 a) — the long-press-capable twin of clickableImpl. Same "no indication" rule: the
// app draws its own press feedback (scale/tint), it never uses the Material ripple.
// `onLongClickLabel` is NOT cosmetic — TalkBack reads it as "double tap and hold to <label>", and
// it is what puts the gesture in switch-access's actions menu. Never pass null here.
@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.combinedClickableImpl(
    interaction: MutableInteractionSource,
    onLongClickLabel: String,
    onLongClick: () -> Unit,
    onClick: () -> Unit
): Modifier = this.combinedClickable(
    interactionSource = interaction,
    indication = null,
    onLongClickLabel = onLongClickLabel,
    onLongClick = onLongClick,
    onClick = onClick
)

enum class CircleStyle { Ghost, Solid, Tonal, Success, Warn, Danger }

@Composable
fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: CircleStyle = CircleStyle.Ghost,
    size: Dp = 44.dp,
    enabled: Boolean = true
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val rmBtn = LocalReduceMotion.current
    val scale by animateFloatAsState(if (pressed && enabled) 0.92f else 1f, if (rmBtn) snap() else Motion.pressSpring(), label = "btnScale")
    val accent = LocalAccent.current

    val (bg, fg, border) = when (style) {
        CircleStyle.Ghost -> Triple(DaybookColors.SurfaceElevated, DaybookColors.TextPrimary, DaybookColors.Hairline)
        // v0.5.5 — Solid stays a full-saturation fill for FABs, which are meant to read as bold/
        // prominent. Everything else that used to reach for Solid (reply/send/write-entry
        // buttons on a card) reads as a glaring, "neon" full-accent circle at that smaller size —
        // Tonal gives the same accent identity as a soft accent-tinted fill instead, matching the
        // Success/Warn/Danger pattern already used everywhere else in this file.
        CircleStyle.Solid -> Triple(accent, DaybookColors.OnAccent, Color.Transparent)
        CircleStyle.Tonal -> Triple(accent.copy(alpha = 0.16f), T.accentText, Color.Transparent)
        CircleStyle.Success -> Triple(DaybookColors.Success.copy(alpha = 0.16f), DaybookColors.Success, Color.Transparent)
        CircleStyle.Warn -> Triple(DaybookColors.Warning.copy(alpha = 0.16f), DaybookColors.Warning, Color.Transparent)
        CircleStyle.Danger -> Triple(DaybookColors.Danger.copy(alpha = 0.16f), DaybookColors.Danger, Color.Transparent)
    }

    // Plan Phase 3 — >= 40dp buttons get a 48dp touch target (the visible circle keeps `size`);
    // the clickable sits on the outer box so the whole target responds. Smaller sizes stay dense.
    val target = if (size >= 40.dp) maxOf(size, StateTokens.minTouch) else size
    Box(
        modifier = modifier
            .size(target)
            .clickableRole(interaction, Role.Button) { if (enabled) onClick() },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .size(size)
                .clip(CircleShape)
                // finding 5 — disabled bg used to be forced to the same SurfaceElevated fill as the
                // enabled Ghost style; only the icon tint distinguished "off" from "ghost". A dimmer
                // fill + an Outline border (>=3:1, a non-text control) makes "off" read as off.
                .background(if (enabled) bg else DaybookColors.SurfaceElevated.copy(alpha = 0.5f))
                .border(1.dp, if (enabled) border else DaybookColors.Outline, CircleShape)
                .focusRing(interaction, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) fg else DaybookColors.TextFaint,
                modifier = Modifier.size(size * 0.45f)
            )
        }
    }
}

@Composable
fun IconTile(
    icon: ImageVector,
    tint: CardTint,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    // rec 4 (X5) — supply the owning item's title so TalkBack announces the reminder icon.
    contentDescription: String? = null
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(size * 0.3f))
            .background(tint.fillRaised),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint.accent,
            modifier = Modifier.size(size * 0.46f)
        )
    }
}

enum class ChipSize { Medium, Small }

@Composable
fun DaybookChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int? = null,
    size: ChipSize = ChipSize.Medium,
    leadingIcon: ImageVector? = null
) {
    val height = if (size == ChipSize.Medium) 40.dp else 26.dp
    val st = T.style
    // Selected states: Classic / Reading / Minimal / Glass / Aurora an ink pill (text colour with the page colour
    // on it); Soft the accent; Terminal / Neon stay dark with the accent as an outline and as text.
    val lit = st == Style.Neon || st == Style.Terminal
    val chipShape = CircleShape
    val bg by animateColorAsState(
        when {
            !selected -> T.surface2
            lit -> T.surface2
            st == Style.Soft -> T.accent
            else -> T.selectedBg
        }, label = "chipBg"
    )
    // Every pair is proven in TubeThemeContrastTest: textPrimary / accentText on surface2, onAccent on accent, bg on textPrimary.
    val fg = when {
        !selected -> T.textPrimary
        lit -> T.accentText
        st == Style.Soft -> T.onAccent
        else -> T.selectedFg
    }
    val chipSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .pressScale(chipSource, 0.94f)
            .heightIn(min = height)
            .clip(chipShape)
            .background(bg)
            .then(
                when {
                    selected && st == Style.Neon -> Modifier.border(1.dp, neonTube(0.9f), chipShape)
                    selected && st == Style.Terminal -> Modifier.border(1.dp, T.accent, chipShape)
                    selected -> Modifier
                    st.glassy -> Modifier.border(0.8.dp, paneRim(), chipShape)
                    else -> Modifier.border(1.dp, T.divider, chipShape)
                }
            )
            // v0.5.3 Phase 4 (§4.7) — choice affordance: RadioButton role + selected state; when a
            // count badge follows the label, merge the two into one spoken string.
            .selectable(
                selected = selected,
                interactionSource = chipSource,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick
            )
            .then(
                if (count != null) Modifier.semantics(mergeDescendants = true) {
                    contentDescription = "$label, $count"
                } else Modifier
            )
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
        }
        // Bug fix (owner report, 2026-09-20) — `weight(1f, fill = false)` here relied on the
        // *outer* Row having a bounded max width (true when a caller applies its own
        // `fillMaxWidth()`/`weight()` to this whole chip, e.g. `PickerDockedBar`). But this chip
        // is also placed bare inside a `horizontalScroll` Row (WorkoutDetailScreen's muscle
        // filter, WorkoutHistoryScreen's `HistoryFilterBar`) — a scrollable Row measures its
        // children with an *infinite* max width, and Compose's Row/Column weight distribution
        // resolves an infinite main axis to a zero weight-unit space, so the weighted Text was
        // measured at width 0 and rendered no visible glyphs (the chip's background/border still
        // showed, which is exactly the reported "no text labels" blank-pill symptom). Dropping the
        // weight lets Text size to its own intrinsic width in both contexts: in a scrollable Row
        // that's the correct "size to content" behavior already documented at
        // `WorkoutHistoryScreen.HistoryFilterBar`; in a bounded Row (whole chip has its own
        // `weight`/`fillMaxWidth`), Text still receives that bounded max width from its parent so
        // `maxLines = 1` + ellipsis keeps truncating long labels correctly.
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (count != null) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(fg.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Text("$count", style = MaterialTheme.typography.labelSmall, color = fg)
            }
        }
    }
}

/**
 * v0.5.3 Phase 0 (§1.9 / §3.2 / backlog #6) — the one section header. Merges the old
 * `SectionHeader` with `SettingsSectionHeader` (now a thin alias, removed in Phase 4). Title →
 * [DaybookText.SectionTitle], subtitle → [DaybookText.CardSubtitle], action → [TextLink] (44dp).
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(title, modifier = Modifier.weight(1f), color = DaybookColors.TextPrimary)
            trailing?.invoke(this)
            if (actionLabel != null && onAction != null) {
                TextLink(actionLabel, onClick = onAction)
            }
        }
        if (subtitle != null) {
            Text(
                subtitle,
                style = DaybookText.CardSubtitle,
                color = DaybookColors.TextMuted,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

@Composable
fun BigHeadline(
    text: String,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle? = null,
    accentWord: String? = null
) {
    val accent = LocalAccent.current
    val resolved = style ?: MaterialTheme.typography.displayMedium
    // v0.5.3 Phase 7 (#39) — guard the accent span: require a non-empty accentWord that actually
    // occurs in `text` (an empty string used to slip past `contains` and emit a zero-width styled
    // span). Only the FIRST occurrence is highlighted — a repeated word leaves later matches
    // unstyled by design. `resolved` is in the remember key so a style swap rebuilds the string.
    if (!accentWord.isNullOrEmpty() && text.contains(accentWord)) {
        val annotated = remember(text, accentWord, accent, resolved) {
            buildAnnotatedString {
                val i = text.indexOf(accentWord)
                append(text.substring(0, i))
                withStyle(SpanStyle(color = accent)) { append(accentWord) }
                append(text.substring(i + accentWord.length))
            }
        }
        Text(
            text = annotated,
            style = resolved,
            color = DaybookColors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier.padding(top = 8.dp, bottom = 16.dp)
        )
    } else {
        Text(
            text = text,
            style = resolved,
            color = DaybookColors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier.padding(top = 8.dp, bottom = 16.dp)
        )
    }
}

@Composable
fun PastelProgressBar(
    progress: Float,
    tint: CardTint,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
    color: Color? = null
) {
    val rm = LocalReduceMotion.current
    val p by animateFloatAsState(
        progress.coerceIn(0f, 1f),
        if (rm) snap() else Motion.lowSpring(),
        label = "progress"
    )
    val track = T.textPrimary.copy(alpha = 0.12f)
    val fillColor = color ?: T.accent
    val fill2 = if (color == null && (T.style == Style.Soft || T.style == Style.Aurora || T.style == Style.Neon)) T.accent2 else fillColor
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .drawBehind {
                val r = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(color = track, cornerRadius = r)
                if (p > 0f) {
                    drawRoundRect(
                        brush = androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(fillColor, fill2)),
                        size = size.copy(width = size.width * p),
                        cornerRadius = r
                    )
                }
            }
    )
}

@Composable
fun StatPill(
    icon: ImageVector,
    value: String,
    tint: CardTint,
    modifier: Modifier = Modifier,
    label: String? = null,
    // rec 4 (X5) — a single spoken phrase for the whole pill (e.g. "5 day streak").
    contentDescription: String? = null
) {
    Row(
        modifier = modifier
            .clip(AppShapes.pill)
            .background(tint.fillRaised)
            .border(1.dp, DaybookColors.Hairline, AppShapes.pill)
            .then(
                if (contentDescription != null)
                    Modifier.semantics(mergeDescendants = true) { this.contentDescription = contentDescription }
                else Modifier
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint.accent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            color = tint.onFill,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (label != null) {
            Spacer(Modifier.width(4.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = tint.onFillMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * v0.5.3 Phase 0 (§4.4 / backlog #4) — a non-interactive time/label pill. Replaces
 * `DaybookChip(selected = false, onClick = {})` on the Habit/Intake cards, which advertised a
 * fake tap target. No `clickable`, inert semantics. Phase 4 adopts it on the cards.
 */
@Composable
fun TimeTag(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(AppShapes.pill)
            .background(T.surface2)
            .border(1.dp, T.divider, AppShapes.pill)
            .semantics { }
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(text, style = DaybookText.Caption, color = DaybookColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * v0.5.3 Phase 5 (§5.13 / backlog #24) — the one colour-swatch primitive shared by the Appearance
 * accent picker and the [TintPicker]. Rounded-square ([AppShapes.tile]), a 44dp touch target
 * around a 40dp visual dot, a selected accent ring, and a [Check] when selected (no inner dot on
 * the unselected state). [label] is for the "A" auto swatch; [checkColor] flips for dark vs light
 * swatch fills.
 */
@Composable
fun Swatch(
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    checkColor: Color = DaybookColors.OnAccent,
    // rec 4 (X5) — the colour's name, so TalkBack doesn't announce an unlabeled square.
    contentDescription: String? = null
) {
    val swatchInteraction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(AppShapes.tile)
            .then(
                if (contentDescription != null)
                    Modifier.semantics(mergeDescendants = true) { this.contentDescription = contentDescription }
                else Modifier
            )
            .clickableRole(swatchInteraction, Role.RadioButton, onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .focusRing(swatchInteraction, AppShapes.tile)
                .size(40.dp)
                .clip(AppShapes.tile)
                .background(color)
                .border(
                    if (selected) 2.dp else 1.dp,
                    if (selected) DaybookColors.TextPrimary else DaybookColors.Border,
                    AppShapes.tile
                ),
            contentAlignment = Alignment.Center
        ) {
            when {
                selected -> Icon(Icons.Filled.Check, contentDescription = "Selected", tint = checkColor, modifier = Modifier.size(18.dp))
                label != null -> Text(label, style = MaterialTheme.typography.labelLarge, color = DaybookColors.TextMuted)
            }
        }
    }
}

/**
 * v0.5.3 Phase 5 (§5.5) — a tiny inline badge (the Habit card "B" batch marker). Reuses the
 * [TimeTag] shell language (pill, hairline) at a smaller footprint; the caller supplies the
 * `contentDescription`.
 */
@Composable
fun MiniBadge(
    text: String,
    tint: CardTint,
    modifier: Modifier = Modifier,
    contentDescription: String? = null
) {
    Box(
        modifier = modifier
            .clip(AppShapes.pill)
            .background(tint.accent.copy(alpha = 0.16f))
            .border(1.dp, DaybookColors.Border, AppShapes.pill)
            .then(
                if (contentDescription != null)
                    Modifier.semantics { this.contentDescription = contentDescription }
                else Modifier
            )
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(text, style = DaybookText.Caption, color = T.accentText, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    /**
     * v0.5.3 Phase 5 (§5.2) — optional leading slot, laid out before the label. Pass an [Image]
     * (not [Icon]) for a multicolour brand mark so it keeps its own colours (the Google "G" on the
     * sign-in gate).
     */
    leadingIcon: (@Composable () -> Unit)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val rmPb = LocalReduceMotion.current
    val scale by animateFloatAsState(if (pressed && enabled) 0.97f else 1f, if (rmPb) snap() else Motion.pressSpring(), label = "pbScale")
    val accent = LocalAccent.current
    val btnShape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
    // Polish pass — PrimaryButton is the app's one "main confirm" control (Save / Add / Log /
    // Complete / Continue / Fix / Export), so a light tap-confirm haptic lives here once instead
    // of at each of the ~20 call sites. HapticFeedbackType.LongPress is the only generic "tick"
    // this Compose version exposes (Confirm/Reject land in a later compose-ui release) — the
    // platform still renders it as a short, single click, not an actual long-press gesture.
    val haptics = com.daybook.app.ui.theme.rememberDaybookHaptics()
    Box(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clip(btnShape)
            .background(
                when {
                    !enabled -> DaybookColors.SurfaceElevated
                    T.style == Style.Neon -> T.surface2
                    else -> T.accent
                }
            )
            .then(
                when {
                    !enabled -> Modifier.border(1.dp, DaybookColors.Outline, btnShape)
                    T.style == Style.Neon -> Modifier.border(1.25.dp, neonTube(1f), btnShape)
                    else -> Modifier
                }
            )
            .focusRing(interaction, btnShape)
            .clickableRole(interaction, Role.Button) {
                if (enabled && !loading) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            CircularProgressIndicator(strokeWidth = 2.dp, color = if (T.style == Style.Neon) T.accentText else T.onAccent, modifier = Modifier.size(18.dp))
        } else {
            Row(
                modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (leadingIcon != null) {
                    leadingIcon()
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                    color = when {
                        !enabled -> DaybookColors.TextFaint
                        T.style == Style.Neon -> T.accentText
                        else -> T.onAccent
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    /**
     * Bug fix — an outline-only Ghost button sitting directly against a near-black background
     * (e.g. the session screen's bottom bar, right above the on-screen keyboard) reads as
     * invisible/"no fill" even though its Hairline border IS there. Pass `true` for call sites
     * that need to stay legible in that kind of low-contrast spot; every existing caller keeps
     * the original outline-only look by default.
     */
    filled: Boolean = false,
    /**
     * Optional leading slot, laid out before the label. Pass an [Image] (not [Icon]) for a
     * multicolour brand mark so it is not flattened to the content colour — v0.5.1 §E.
     */
    leadingIcon: (@Composable () -> Unit)? = null
) {
    val btnShape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val rmGb = LocalReduceMotion.current
    val scale by animateFloatAsState(if (pressed && enabled) 0.97f else 1f, if (rmGb) snap() else Motion.pressSpring(), label = "gbScale")
    // v0.5.3 Phase 0 (§3.5 / backlog #33) — no baked `.fillMaxWidth()`. Inside a Row next to a
    // weighted sibling the button now sizes to content; full-width callers pass
    // `Modifier.fillMaxWidth()` themselves.
    Box(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .heightIn(min = 54.dp)
            .clip(btnShape)
            // finding 4 — disabled used to keep the invisible white-8% Hairline border with no
            // fill, so a disabled Ghost button was nearly undetectable (e.g. QuietTimeRow in
            // Settings). Disabled now gets a visible Outline border plus a faint fill so the
            // shape still reads as a control.
            .then(
                if (!enabled) Modifier.background(DaybookColors.SurfaceElevated.copy(alpha = 0.4f))
                else if (filled) Modifier.background(DaybookColors.SurfaceElevated)
                else Modifier
            )
            .then(
                when {
                    !enabled -> Modifier.border(BorderStroke(1.5.dp, DaybookColors.Outline), btnShape)
                    T.style == Style.Neon -> Modifier.border(1.dp, neonTube(0.7f), btnShape)
                    T.style.glassy -> Modifier.border(1.dp, paneRim(strong = true), btnShape)
                    else -> Modifier.border(BorderStroke(1.5.dp, T.divider), btnShape)
                }
            )
            .focusRing(interaction, btnShape)
            .clickableRole(interaction, Role.Button) { if (enabled && !loading) onClick() },
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (loading) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = DaybookColors.TextPrimary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(8.dp))
            } else if (leadingIcon != null) {
                leadingIcon()
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                color = if (enabled) DaybookColors.TextPrimary else DaybookColors.TextFaint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Polish pass — a small "typing"/"thinking" indicator: three dots pulsing in sequence, replacing
 * a static "…" text bubble for an in-flight AI chat reply. Purely decorative (no dependency on
 * caller state beyond "is the AI still responding"); respects reduce-motion by freezing the dots
 * at a fixed mid-pulse alpha instead of animating.
 */
@Composable
fun TypingDots(modifier: Modifier = Modifier, dotColor: Color = DaybookColors.TextMuted) {
    val reduceMotion = LocalReduceMotion.current
    val transition = rememberInfiniteTransition(label = "typingDots")
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { index ->
            val alphaState: State<Float>? = if (reduceMotion) {
                null
            } else {
                val delayMillis = index * 160
                transition.animateFloat(
                    initialValue = 0.3f,
                    targetValue = 0.3f,
                    animationSpec = infiniteRepeatable(
                        animation = keyframes {
                            durationMillis = 900
                            0.3f at 0
                            1f at 300 + delayMillis using LinearEasing
                            0.3f at 700 + delayMillis using LinearEasing
                        },
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "typingDot$index"
                )
            }
            Box(
                Modifier
                    .padding(horizontal = 2.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    // F-094: alpha read in the draw phase via graphicsLayer.
                    .graphicsLayer { alpha = alphaState?.value ?: 0.6f }
                    .background(dotColor)
            )
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    // v0.5.3 Phase 0 (§3.7 / backlog #35) — the icon tile was hard-wired to Mint. Default kept
    // at Mint so Phase 0 is a no-op visually; Phase 4 passes per-domain curated tints.
    tint: CardTint = CardTints.Mint
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        IconTile(icon = icon, tint = tint, size = 72.dp)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.headlineMedium, color = DaybookColors.TextPrimary, textAlign = TextAlign.Center)
        if (body != null) {
            Spacer(Modifier.height(8.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = DaybookColors.TextMuted, textAlign = TextAlign.Center)
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            PrimaryButton(text = actionLabel, onClick = onAction, modifier = Modifier.fillMaxWidth(0.7f))
        }
    }
}

/**
 * [CardTint.accent] nudged toward [CardTint.onFill] until it reads as TEXT (>= 4.5:1) on this
 * tint's fill. Use for text; the raw `accent` stays fine for icons / bars (3:1).
 */
fun CardTint.accentAsText(): Color =
    com.daybook.app.ui.theme.ensureContrast(accent, listOf(fill, fillRaised), 4.5f, onFill)
