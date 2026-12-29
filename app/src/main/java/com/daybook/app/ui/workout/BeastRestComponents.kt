package com.daybook.app.ui.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import com.daybook.app.ui.components.MotionTokens
import com.daybook.app.ui.components.pressScale
import com.daybook.app.ui.components.rememberReducedMotion
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.workout.beast.BeastColors
import com.daybook.app.ui.workout.beast.BeastPrimaryButton
import com.daybook.app.ui.workout.beast.LocalBeastSurface

/**
 * Beast filter chip: label is truly centred (Box, not a content-sized Row), so a chip given
 * `weight(1f)` in a row keeps its text in the middle. Selected = accent fill + contrast label.
 */
@Composable
fun BeastChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalAccent.current
    val surf = LocalBeastSurface.current
    val shape = RoundedCornerShape(14.dp)
    val bg by animateColorAsState(if (selected) accent else surf.cardBottom, tween(200), label = "chipBg")
    val fg by animateColorAsState(if (selected) BeastColors.buttonFace(accent).label else surf.text, tween(200), label = "chipFg")
    val border by animateColorAsState(if (selected) accent else DaybookColors.Hairline, tween(200), label = "chipBorder")
    val source = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .pressScale(source)
            .heightIn(min = 40.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .selectable(
                selected = selected,
                interactionSource = source,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

/** Drop-in for the shared PrimaryButton in Beast screens (adds the `loading` flag). */
@Composable
fun BeastActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false
) {
    BeastPrimaryButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled && !loading
    )
}

/** Hero used across the secondary Beast screens: eyebrow + title + optional stat row / actions. */
@Composable
fun BeastScreenHero(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    subtitle: String? = null,
    stats: List<Pair<String, String>> = emptyList(),
    onBack: (() -> Unit)? = null,
    actions: (@Composable androidx.compose.foundation.layout.RowScope.(Color) -> Unit)? = null
) {
    com.daybook.app.ui.workout.beast.BeastHeroHeader(
        title = title,
        modifier = modifier,
        eyebrow = eyebrow,
        subtitle = subtitle,
        leading = onBack?.let { back ->
            { on ->
                com.daybook.app.ui.workout.beast.BeastHeroIconButton(
                    icon = com.daybook.app.ui.icons.ModeIcons.ChevronLeft.bold,
                    contentDescription = "Back", onClick = back, onHero = on
                )
            }
        },
        actions = actions,
        content = if (stats.isEmpty()) null else { on ->
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)
            ) {
                stats.forEach { (v, l) ->
                    com.daybook.app.ui.workout.beast.BeastHeroStat(v, l, on, Modifier.weight(1f))
                }
            }
        }
    )
}

/** Satisfying empty state: glowing accent disc with a bold icon, big title, body and optional CTA. */
@Composable
fun BeastEmptyState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String = "",
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val accent = LocalAccent.current
    val surf = LocalBeastSurface.current
    val reduce = rememberReducedMotion()
    val floatY = if (reduce) 0f else {
        val t = rememberInfiniteTransition(label = "emptyFloat")
        val v by t.animateFloat(
            -5f, 5f,
            infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "emptyFloatY"
        )
        v
    }
    androidx.compose.foundation.layout.Column(
        modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.graphicsLayer { translationY = floatY * density }.size(104.dp).clip(androidx.compose.foundation.shape.CircleShape)
                .background(androidx.compose.ui.graphics.Brush.radialGradient(listOf(accent.copy(alpha = 0.40f), accent.copy(alpha = 0.06f))))
                .border(1.dp, accent.copy(alpha = 0.4f), androidx.compose.foundation.shape.CircleShape),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.material3.Icon(icon, null, tint = accent, modifier = Modifier.size(50.dp))
        }
        androidx.compose.foundation.layout.Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold), color = surf.text, textAlign = TextAlign.Center)
        androidx.compose.foundation.layout.Spacer(Modifier.height(8.dp))
        if (body.isNotBlank()) Text(body, style = MaterialTheme.typography.bodyMedium, color = surf.muted, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            androidx.compose.foundation.layout.Spacer(Modifier.height(22.dp))
            BeastPrimaryButton(text = actionLabel, onClick = onAction)
        }
    }
}
