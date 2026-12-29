package com.daybook.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daybook.app.ui.icons.ModeIcons
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.workout.beast.BeastColors

/** Supplied by MainActivity: current mode + "switch now, wipe from this root-space point". */
@Immutable
class ModeSwitchController(val inBeast: Boolean, val onSwitch: (origin: Offset) -> Unit)

val LocalModeSwitch = compositionLocalOf<ModeSwitchController?> { null }

/**
 * Compact icon-only pill (86dp x 36dp): Daybook | Beast. A selection thumb springs between the
 * two segments. Tapping the inactive segment switches mode with the wipe from this pill.
 * [onHero] non-null = drawn on a Beast hero gradient (translucent plate, light selected thumb).
 */
@Composable
fun ModeSwitch(modifier: Modifier = Modifier, onHero: Color? = null) {
    val ctl = LocalModeSwitch.current ?: return
    var center by remember { mutableStateOf(Offset.Zero) }
    val accent = LocalAccent.current
    val plate = if (onHero != null) onHero.copy(alpha = 0.16f) else DaybookColors.SurfaceElevated
    val selFill = onHero ?: accent
    val selInk = if (onHero != null) BeastColors.buttonFace(accent).lo else com.daybook.app.ui.theme.onAccentInk(accent)
    val idleInk = onHero?.copy(alpha = 0.85f) ?: DaybookColors.TextMuted
    val thumbX by animateDpAsState(
        if (ctl.inBeast) SegW else 0.dp,
        spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow), label = "modeThumb"
    )
    Box(
        modifier
            .size(width = SegW * 2 + 6.dp, height = 36.dp)
            .clip(CircleShape)
            .background(plate)
            .padding(3.dp)
            .onGloballyPositioned { center = it.boundsInRoot().center }
            .semantics { contentDescription = if (ctl.inBeast) "Mode: Beast. Switch to Daybook" else "Mode: Daybook. Switch to Beast" }
    ) {
        Box(
            Modifier
                .offset(x = thumbX)
                .size(width = SegW, height = 30.dp)
                .clip(CircleShape)
                .background(selFill)
        )
        Row {
            Segment("Daybook", ModeIcons.Calendar.outline, !ctl.inBeast, selInk, idleInk) { if (ctl.inBeast) ctl.onSwitch(center) }
            Segment("Beast", ModeIcons.Flame.bold, ctl.inBeast, selInk, idleInk) { if (!ctl.inBeast) ctl.onSwitch(center) }
        }
    }
}

private val SegW = 40.dp

@Composable
private fun Segment(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    selInk: Color,
    idleInk: Color,
    onClick: () -> Unit
) {
    val ink by animateColorAsState(if (selected) selInk else idleInk, label = "segInk")
    Box(
        Modifier
            .size(width = SegW, height = 30.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClickLabel = "Switch to $label",
                onClick = onClick
            )
            .semantics { contentDescription = label; this.selected = selected },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
    }
}
