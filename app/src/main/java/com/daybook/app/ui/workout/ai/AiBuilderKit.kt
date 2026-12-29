package com.daybook.app.ui.workout.ai

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daybook.app.ui.components.MotionTokens
import com.daybook.app.ui.components.pressScale
import com.daybook.app.ui.icons.ModeIcons
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.theme.Spacing
import com.daybook.app.ui.workout.BeastActionButton
import com.daybook.app.ui.workout.beast.BeastText
import com.daybook.app.ui.workout.beast.LocalBeastSurface
import com.daybook.app.ui.workout.beast.over
import com.daybook.app.ui.workout.beast.readableOn

/*
 * Shared building blocks for the "Build with AI" pages (gym + stretch builders and their review screens).
 * Structure: numbered steps on a left rail, tactile goal cards, segmented pickers, counted chip groups,
 * a live brief summary card and a bottom action bar that sits BELOW the scrolling list (never overlaps).
 */

/** One goal option for [GoalCards]. */
class GoalOption<T>(val key: T, val icon: ImageVector, val title: String, val desc: String)

/** Numbered step on a left rail. [last] hides the connector line. [count] is a small right-aligned tally. */
@Composable
fun BuilderStep(
    step: Int,
    title: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    count: String? = null,
    last: Boolean = false,
    content: @Composable () -> Unit
) {
    val surf = LocalBeastSurface.current
    val accent = LocalAccent.current
    val ink = readableOn(accent, surf.ground, surf.text)
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(Modifier.width(30.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
                Text("$step", style = DaybookText.Caption.copy(fontWeight = FontWeight.ExtraBold), color = ink)
            }
            if (!last) {
                Box(
                    Modifier.padding(top = 4.dp).width(2.dp).weight(1f, fill = true)
                        .background(accent.copy(alpha = 0.22f))
                )
            }
        }
        Column(Modifier.weight(1f).padding(start = 12.dp, bottom = if (last) 0.dp else Spacing.lg)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = DaybookText.CardTitle.copy(fontWeight = FontWeight.ExtraBold), color = surf.text)
                if (count != null) Text(count, style = DaybookText.Caption, color = accent)
            }
            if (hint != null) {
                Text(hint, style = DaybookText.Caption, color = surf.muted, modifier = Modifier.padding(top = 2.dp))
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

/** Large tactile single-choice cards: icon tile, title, one-line description. Tap again to clear. */
@Composable
fun <T> GoalCards(
    options: List<GoalOption<T>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> GoalCard(o, o.key == selected) { onSelect(o.key) } }
    }
}

@Composable
private fun GoalCard(o: GoalOption<*>, selected: Boolean, onClick: () -> Unit) {
    val surf = LocalBeastSurface.current
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(20.dp)
    val fill by animateColorAsState(
        if (selected) accent.copy(alpha = if (surf.dark) 0.20f else 0.16f).over(surf.cardBottom) else surf.cardBottom,
        MotionTokens.softSpring(), label = "goalFill"
    )
    val ring by animateColorAsState(if (selected) accent else surf.faint.copy(alpha = 0.35f), label = "goalRing")
    val title = readableOn(fill, surf.text)
    val sub = readableOn(fill, surf.muted, surf.text)
    val tile = accent.copy(alpha = 0.22f).over(fill)
    val src = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().pressScale(src).clip(shape).background(fill, shape)
            .border(BorderStroke(if (selected) 2.dp else 1.dp, ring), shape)
            .clickable(interactionSource = src, indication = null, role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected; contentDescription = "${o.title}. ${o.desc}" }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(tile), contentAlignment = Alignment.Center) {
            Icon(o.icon, null, Modifier.size(24.dp), tint = readableOn(tile, accent, surf.text))
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(o.title, style = DaybookText.CardTitle.copy(fontWeight = FontWeight.ExtraBold), color = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(o.desc, style = DaybookText.Caption, color = sub, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        val dot by animateFloatAsState(if (selected) 1f else 0f, MotionTokens.softSpring(), label = "goalDot")
        Box(Modifier.size(22.dp).border(2.dp, ring, CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.size((12f * dot).dp).clip(CircleShape).background(accent))
        }
    }
}

/** One-line segmented control (3-4 short options). Tap the selected segment again to clear when [clearable]. */
@Composable
fun <T> SegmentedPicker(
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val surf = LocalBeastSurface.current
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.fillMaxWidth().clip(shape).background(surf.cardBottom, shape)
            .border(1.dp, surf.faint.copy(alpha = 0.35f), shape).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEach { (k, label) ->
            val on = k == selected
            val fill by animateColorAsState(if (on) accent else Color.Transparent, MotionTokens.softSpring(), label = "segFill")
            val ink = if (on) readableOn(accent, surf.ground, surf.text) else surf.muted
            Box(
                Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(fill)
                    .clickable(role = Role.RadioButton) { onSelect(k) }
                    .semantics { this.selected = on },
                contentAlignment = Alignment.Center
            ) {
                Text(label, style = DaybookText.CardSubtitle.copy(fontWeight = FontWeight.ExtraBold), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Compact -/+ value card (replaces the old chevron stepper rows). */
@Composable
fun StepperCard(
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier,
    caption: String? = null
) {
    val surf = LocalBeastSurface.current
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier.fillMaxWidth().clip(shape).background(surf.cardBottom, shape)
            .border(1.dp, surf.faint.copy(alpha = 0.35f), shape).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = DaybookText.CardSubtitle.copy(fontWeight = FontWeight.Bold), color = surf.text)
            if (caption != null) Text(caption, style = DaybookText.Caption, color = surf.muted)
        }
        RoundStep("−", "Decrease $label", onMinus)
        androidx.compose.animation.AnimatedContent(targetState = value, label = "stepperValue") { v ->
            Text(v, Modifier.widthIn(min = 76.dp), style = BeastText.TileNumber.copy(fontSize = 20.sp), color = surf.text, textAlign = TextAlign.Center)
        }
        RoundStep("+", "Increase $label", onPlus)
    }
}

@Composable
private fun RoundStep(glyph: String, desc: String, onClick: () -> Unit) {
    val accent = LocalAccent.current
    val surf = LocalBeastSurface.current
    val bg = accent.copy(alpha = 0.18f).over(surf.cardBottom)
    val src = remember { MutableInteractionSource() }
    Box(
        Modifier.size(44.dp).pressScale(src).clip(CircleShape).background(bg)
            .clickable(interactionSource = src, indication = null, role = Role.Button, onClick = onClick).semantics { contentDescription = desc },
        contentAlignment = Alignment.Center
    ) {
        Text(glyph, style = DaybookText.CardTitle.copy(fontSize = 22.sp, fontWeight = FontWeight.ExtraBold), color = readableOn(bg, accent, surf.text))
    }
}

/** Live "your brief" card: one row per answered question; empty state when nothing is chosen. */
@Composable
fun BriefSummaryCard(rows: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    val surf = LocalBeastSurface.current
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(surf.cardBottom, shape)
            .border(1.dp, accent.copy(alpha = 0.3f), shape).padding(14.dp)
    ) {
        Text("YOUR BRIEF", style = BeastText.MicroLabel.copy(letterSpacing = 1.6.sp), color = accent)
        Spacer(Modifier.height(6.dp))
        if (rows.isEmpty()) {
            Text("Nothing picked yet. Your choices appear here and are sent to the AI.", style = DaybookText.Caption, color = surf.muted)
        } else {
            rows.forEach { (k, v) ->
                Row(Modifier.padding(vertical = 2.dp)) {
                    Text(k, Modifier.width(96.dp), style = DaybookText.Caption, color = surf.muted)
                    Text(v, Modifier.weight(1f), style = DaybookText.CardSubtitle.copy(fontWeight = FontWeight.Bold), color = surf.text)
                }
            }
        }
    }
}

/**
 * Bottom action bar placed BELOW the scrolling list in a Column (so it never overlaps content).
 * [summary] is a compact "Strength . Beginner . 45 min" line; [hint] explains why [enabled] is false.
 */
@Composable
fun BuilderActionBar(
    summary: String,
    cta: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null
) {
    val surf = LocalBeastSurface.current
    val accent = LocalAccent.current
    Column(
        modifier.fillMaxWidth().background(surf.cardTop)
            .border(BorderStroke(1.dp, accent.copy(alpha = 0.2f)), RoundedCornerShape(0.dp))
            .padding(horizontal = Spacing.screenH, vertical = 12.dp).navigationBarsPadding()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    if (!enabled && hint != null) hint else summary.ifBlank { "Nothing selected" },
                    style = DaybookText.CardSubtitle.copy(fontWeight = FontWeight.Bold),
                    color = if (!enabled && hint != null) surf.muted else surf.text, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
            BeastActionButton(text = cta, onClick = onClick, enabled = enabled, modifier = Modifier.widthIn(min = 150.dp))
        }
    }
}

/** Small filled badge such as "In library" / "New". */
@Composable
fun StatusBadge(text: String, hue: Color, modifier: Modifier = Modifier) {
    val surf = LocalBeastSurface.current
    val bg = hue.copy(alpha = 0.24f).over(surf.cardBottom)
    Text(
        text.uppercase(), modifier.clip(RoundedCornerShape(8.dp)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp),
        style = BeastText.MicroLabel, color = readableOn(bg, hue, surf.text), maxLines = 1
    )
}

/** Icons used for the gym goal cards. */
internal object AiGoalIcons {
    val strength get() = ModeIcons.Barbell.bold
    val hypertrophy get() = ModeIcons.Dumbbell.bold
    val fatLoss get() = ModeIcons.Fire.bold
    val endurance get() = ModeIcons.Timer.bold
    val mobility get() = ModeIcons.Wave.bold
    val bolt get() = ModeIcons.Bolt.bold
    val heart get() = ModeIcons.HeartPulse.bold
    val sparkle get() = ModeIcons.Sparkles.bold
    val home get() = ModeIcons.Home.bold
}
