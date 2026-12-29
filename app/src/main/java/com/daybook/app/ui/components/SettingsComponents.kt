package com.daybook.app.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import com.daybook.app.ui.theme.panel
import com.daybook.app.ui.theme.Style
import com.daybook.app.ui.theme.T
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.daybook.app.ui.theme.Spacing
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.sheetColor
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.theme.AppShapes
import com.daybook.app.ui.theme.CardTints
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.LocalAccent

/**
 * Settings design-language primitives (borrowed structure from the reference boards,
 * rendered with [DaybookColors] + [LocalAccent] for the dark-only theme).
 */

// v0.5.3 Phase 4 (§4.4 / §4.11) — the `SettingsSectionHeader` forwarding alias is gone; all
// callers now use the merged `SectionHeader` directly.

/** Rounded neutral card that wraps a vertical stack of [SettingsRow]s with hairline dividers. */
@Composable
fun SettingsGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    SoftCard(
        tint = CardTints.Neutral,
        modifier = modifier.fillMaxWidth().animateContentSize(MotionTokens.softSpring()),
        elevation = 0.dp,
        contentPadding = 0.dp,
        content = content
    )
}

/** Kit name for [SettingsGroup]: a grouped rounded card holding rows. */
@Composable
fun SettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) = SettingsGroup(modifier, content)

/**
 * Small UPPERCASE section label that sits above a [SettingsCard] (reference look). The optional
 * [subtitle] is a short sentence in sentence case under the label.
 */
@Composable
fun SettingsSectionLabel(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    Column(modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = Spacing.xs, bottom = Spacing.sm)) {
        Text(
            title.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.2.sp, fontWeight = FontWeight.SemiBold),
            color = DaybookColors.TextMuted
        )
        if (subtitle != null) {
            Text(
                subtitle,
                style = DaybookText.Caption,
                color = DaybookColors.TextMuted,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

/** A labelled section: [SettingsSectionLabel] + a [SettingsCard] + the standard gap below. */
@Composable
fun SettingsSection(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier.fillMaxWidth().padding(bottom = Spacing.xl)) {
        SettingsSectionLabel(title, subtitle = subtitle)
        SettingsCard(content = content)
    }
}

/** Thin divider between rows inside a [SettingsGroup]. */
@Composable
fun SettingsRowDivider(indented: Boolean = true) {
    HorizontalDivider(
        color = T.divider,
        thickness = if (T.style.lined) 0.5.dp else 1.dp,
        modifier = Modifier.padding(start = if (indented) 66.dp else 16.dp, end = 0.dp)
    )
}

/**
 * Body of every settings page: scrolls fully, shrinks above the keyboard and clears the
 * navigation bar. ONE scroll container per page; never nest another vertical scroller inside.
 * Use directly (e.g. under a custom header) or via `SettingsSubScreen`.
 */
@Composable
fun SettingsScrollBody(
    modifier: Modifier = Modifier,
    state: androidx.compose.foundation.ScrollState = androidx.compose.foundation.rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier
            .fillMaxWidth()
            // Insets BEFORE the scroll so the viewport itself shrinks when the keyboard opens
            // (focused fields then scroll into view) and the last row can clear the nav bar.
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            .verticalScroll(state)
            .padding(
                start = Spacing.screenH, end = Spacing.screenH,
                top = Spacing.listTop, bottom = Spacing.screenBottomInset
            ),
        content = content
    )
}

@Composable
private fun ChevronIcon() {
    Icon(
        DaybookIcons.ChevronRight,
        contentDescription = null,
        tint = DaybookColors.TextMuted,
        modifier = Modifier.size(20.dp)
    )
}

/** Leading rounded icon tile used by every kit row. */
@Composable
fun SettingsIconTile(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = T.accent) {
    val plain = T.style.lined || T.style == Style.Reading
    // Glyph ink picked against the actual tile (tint wash over the card), not the bare accent.
    val glyph = if (plain) T.textPrimary
    else com.daybook.app.ui.workout.beast.readableOn(
        tint.copy(alpha = 0.14f).compositeOver(T.surface1), tint, T.textPrimary, min = 3f
    )
    Box(
        modifier
            .size(36.dp)
            .clip(if (T.style == Style.Soft) CircleShape else RoundedCornerShape(11.dp))
            .then(if (plain) Modifier else Modifier.background(tint.copy(alpha = 0.14f))),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = glyph,
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * Base settings row: icon tile + title + optional subtitle + a trailing slot (chevron by default).
 * Every other row variant is built on this.
 */
@Composable
fun SettingsRow(
    icon: ImageVector?,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    titleColor: Color = Color.Unspecified,
    trailing: @Composable () -> Unit = { ChevronIcon() }
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val pressAlpha by animateFloatAsState(
        if (pressed && onClick != null && enabled) 0.07f else 0f, tween(120), label = "rowPress"
    )
    val pressTint = MaterialTheme.colorScheme.onSurface
    val clickMod = if (onClick != null && enabled) {
        Modifier.clickableImpl(source, onClick)
    } else Modifier
    Row(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind { if (pressAlpha > 0f) drawRect(pressTint.copy(alpha = pressAlpha)) }
            .then(clickMod)
            .heightIn(min = 56.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            SettingsIconTile(icon)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (!enabled) DaybookColors.TextFaint
                else if (titleColor != Color.Unspecified) titleColor else DaybookColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = DaybookColors.TextMuted,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        trailing()
    }
}

/** Navigation row: optional [value] text then a chevron. */
@Composable
fun SettingsNavRow(
    icon: ImageVector?,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    enabled: Boolean = true
) = SettingsRow(icon, title, modifier, subtitle, onClick, enabled) {
    if (value != null) {
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = DaybookColors.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 150.dp)
        )
        Spacer(Modifier.width(4.dp))
    }
    ChevronIcon()
}

/** Read-only or tappable value row (e.g. a time that opens a picker). No chevron unless [onClick]. */
@Composable
fun SettingsValueRow(
    icon: ImageVector?,
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    valueColor: Color = Color.Unspecified
) = SettingsRow(icon, title, modifier, subtitle, onClick, enabled) {
    Text(
        value,
        style = MaterialTheme.typography.bodyMedium,
        color = when {
            !enabled -> DaybookColors.TextFaint
            valueColor != Color.Unspecified -> valueColor
            else -> DaybookColors.TextMuted
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = 160.dp)
    )
    if (onClick != null) {
        Spacer(Modifier.width(4.dp))
        ChevronIcon()
    }
}

/** Switch row; the whole row toggles. */
@Composable
fun SettingsSwitchRow(
    icon: ImageVector?,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true
) {
    val haptics = com.daybook.app.ui.theme.rememberDaybookHaptics()
    val toggle: (Boolean) -> Unit = { next ->
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        onCheckedChange(next)
    }
    SettingsRow(
        icon, title, modifier, subtitle,
        onClick = { toggle(!checked) },
        enabled = enabled
    ) {
        Switch(
            checked = checked,
            onCheckedChange = if (enabled) toggle else null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedTrackColor = T.accent,
                checkedThumbColor = T.onAccent,
                checkedBorderColor = T.accent,
                uncheckedTrackColor = T.surface3,
                uncheckedBorderColor = T.textSecondary,
                uncheckedThumbColor = T.textSecondary
            )
        )
    }
}

/** Dropdown row: the current value sits at the end with a down arrow; tapping opens a menu. */
@Composable
fun SettingsDropdownRow(
    icon: ImageVector?,
    title: String,
    options: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true
) {
    var expanded by remember { mutableStateOf(false) }
    val arrowRot by animateFloatAsState(if (expanded) 180f else 0f, MotionTokens.softSpring(), label = "ddArrow")
    val label = options.firstOrNull { it.first == selectedKey }?.second ?: selectedKey
    SettingsRow(icon, title, modifier, subtitle, onClick = { expanded = true }, enabled = enabled) {
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (enabled) DaybookColors.TextMuted else DaybookColors.TextFaint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 150.dp)
                )
                Icon(
                    Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Choose $title",
                    tint = if (enabled) DaybookColors.TextMuted else DaybookColors.TextFaint,
                    modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = arrowRot }
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = T.sheetColor
            ) {
                options.forEach { (key, text) ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text,
                                color = if (key == selectedKey) T.accent else DaybookColors.TextPrimary
                            )
                        },
                        onClick = { expanded = false; onSelect(key) }
                    )
                }
            }
        }
    }
}

/** Segmented row: title (+ subtitle) on top, a full-width [SegmentedControl] below. */
@Composable
fun SettingsSegmentedRow(
    icon: ImageVector?,
    title: String,
    options: List<SegmentSpec>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                SettingsIconTile(icon)
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = DaybookColors.TextPrimary)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = DaybookColors.TextMuted)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        SegmentedControl(options = options, selectedKey = selectedKey, onSelect = onSelect)
    }
}

/**
 * Slider row: title with the live [valueLabel] at the end, slider below. [onValueChangeFinished]
 * fires once when the thumb is released (use it to persist).
 */
@Composable
fun SettingsSliderRow(
    icon: ImageVector?,
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    steps: Int = 0,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                SettingsIconTile(icon)
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (enabled) DaybookColors.TextPrimary else DaybookColors.TextFaint
                )
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = DaybookColors.TextMuted)
                }
            }
            Text(
                valueLabel,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) T.accentText else DaybookColors.TextFaint
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            onValueChangeFinished = onValueChangeFinished,
            colors = SliderDefaults.colors(
                thumbColor = T.accent,
                activeTrackColor = T.accent,
                inactiveTrackColor = T.surface3
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Free-form row content (text fields, buttons, previews) with the card's standard padding. */
@Composable
fun SettingsContentRow(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), content = content)
}

/** Full-width accent action row (the dark-green "Log out" row of the reference). */
@Composable
fun SettingsPrimaryRow(
    icon: ImageVector?,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
    enabled: Boolean = true
) {
    val bg = if (destructive) DaybookColors.Danger else T.accent
    val primarySource = remember { MutableInteractionSource() }
    val fg = com.daybook.app.ui.workout.beast.readableOn(bg, if (destructive) Color.White else T.onAccent)
    Row(
        modifier
            .fillMaxWidth()
            .pressScale(primarySource)
            .clip(AppShapes.card)
            .background(bg.copy(alpha = if (enabled) 1f else 0.4f))
            .then(if (enabled) Modifier.clickableImpl(primarySource, onClick) else Modifier)
            .heightIn(min = 56.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(fg.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) { Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(14.dp))
        }
        Text(title, style = MaterialTheme.typography.titleSmall, color = fg, modifier = Modifier.weight(1f))
        Icon(DaybookIcons.ChevronRight, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
    }
}

/** Small status/result line under a card (success / warning / error text). */
@Composable
fun SettingsNote(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    Text(
        text,
        style = DaybookText.Caption,
        color = if (color != Color.Unspecified) color else DaybookColors.TextMuted,
        modifier = modifier.padding(horizontal = 6.dp, vertical = 6.dp)
    )
}

/** Centered "Version x (Build n)" footer. */
@Composable
fun SettingsVersionFooter(versionName: String, versionCode: Int, modifier: Modifier = Modifier) {
    Text(
        "Version $versionName (Build $versionCode)",
        style = DaybookText.Metadata,
        color = DaybookColors.TextMuted,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = modifier.fillMaxWidth().padding(vertical = Spacing.lg)
    )
}

/**
 * Profile block for the Settings hub (v0.5.1 §L, mockup screenshot 3): a gradient rounded card,
 * a centred circular [Avatar] with a dark ring (Google photo when present, else accent monogram),
 * a large name, a "Your Daybook" subtitle and an outlined **Edit Profile** pill.
 *
 * SD-1: the `‹ ›` chevrons that flanked the name in the mockup are **gone** — the user decided
 * against them, not "decorative". [onPickPhoto] is the avatar tap; [onEditName] is the pill.
 */
@Composable
fun ProfileHeader(
    name: String,
    subtitle: String,
    photoPath: String?,
    onEditName: () -> Unit,
    onPickPhoto: () -> Unit,
    modifier: Modifier = Modifier,
    onRemovePhoto: (() -> Unit)? = null
) {
    val trimmed = name.trim()
    val accent = LocalAccent.current
    // v0.5.3 Phase 5 (§5.12) — the shared pill token + 1dp Border edge role, not RoundedCornerShape(50) + Outline.
    val pill = AppShapes.pill
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(AppShapes.card)
            .panel(AppShapes.card)
            .clip(AppShapes.card)
            .background(Brush.verticalGradient(listOf(T.accent.copy(alpha = 0.10f), Color.Transparent)))
            .padding(vertical = 28.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .border(3.dp, T.surface1, CircleShape)
                .padding(3.dp)
        ) {
            Avatar(
                photoPath = photoPath,
                name = name,
                size = 96.dp,
                ring = false,
                onClick = onPickPhoto
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            if (trimmed.isEmpty()) "Add your name" else trimmed,
            style = MaterialTheme.typography.headlineMedium,
            color = DaybookColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = DaybookColors.TextMuted
        )
        Spacer(Modifier.height(20.dp))
        Box(
            Modifier
                .wrapContentWidth()
                .clip(pill)
                .border(1.dp, DaybookColors.Border, pill) // v0.5.3 Phase 4 (§4.7) — 1dp edge role
                .clickableImpl(remember { MutableInteractionSource() }, onEditName)
                .padding(horizontal = 24.dp, vertical = 10.dp)
        ) {
            Text(
                "Edit Profile",
                style = MaterialTheme.typography.labelLarge,
                color = DaybookColors.TextPrimary
            )
        }
        if (photoPath != null && onRemovePhoto != null) {
            Spacer(Modifier.height(4.dp))
            TextLink("Remove photo", onClick = onRemovePhoto, color = DaybookColors.Danger)
        }
    }
}
