package com.daybook.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons as MI
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.LocalAccent

/** Compact 44dp tile icon button (sort/filter) for header rows; small dot when [active]. */
@Composable
fun HeaderTileButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
) {
    val accent = LocalAccent.current
    val src = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .size(44.dp)
            .pressScale(src)
            .clip(shape)
            .background(DaybookColors.SurfaceElevated)
            .border(BorderStroke(1.dp, if (active) accent.copy(alpha = 0.6f) else DaybookColors.Hairline), shape)
            .clickable(interactionSource = src, indication = androidx.compose.material3.ripple(), role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = if (active) accent else DaybookColors.TextPrimary, modifier = Modifier.size(22.dp))
        if (active) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(7.dp).size(8.dp).clip(CircleShape).background(accent)
            )
        }
    }
}

/** Sort/filter tile using the standard filter icon. */
@Composable
fun HeaderFilterButton(onClick: () -> Unit, active: Boolean, modifier: Modifier = Modifier) =
    HeaderTileButton(DaybookIcons.FilterList, "Filter and sort", onClick, modifier, active)

/** Pill-shaped accent "+ Add" button, ~40dp high, press-scale. */
@Composable
fun HeaderAddPill(
    label: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val src = remember { MutableInteractionSource() }
    Row(
        modifier
            .height(40.dp)
            .pressScale(src)
            .clip(CircleShape)
            .background(accent)
            .clickable(interactionSource = src, indication = androidx.compose.material3.ripple(), role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .padding(start = 12.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(MI.Filled.Add, null, tint = DaybookColors.OnAccent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, color = DaybookColors.OnAccent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Header action cluster: filter tile, add pill (spaced 8dp). Compose inside ScreenHeader actions. */
@Composable
fun HeaderActionCluster(
    addLabel: String,
    addDescription: String,
    onAdd: () -> Unit,
    filter: @Composable () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        filter()
        Spacer(Modifier.width(8.dp))
        HeaderAddPill(addLabel, addDescription, onAdd)
    }
}
