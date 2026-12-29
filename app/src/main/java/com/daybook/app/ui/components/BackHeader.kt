package com.daybook.app.ui.components

import com.daybook.app.ui.theme.ThemedTitle
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.IconButtonSize
import com.daybook.app.ui.theme.Spacing

/**
 * v0.5.3 Phase 0 (§2.3 / backlog #3) — the pinned back header. Owns the status-bar inset +
 * [Spacing.headerInset]; the list below uses `contentPadding(top = Spacing.listTop)`. Carries a
 * compact title so context is not lost when a screen's identity block scrolls (UI Q6). Phase 4
 * adopts it on the ~8 sub-screens; nothing calls it yet.
 *
 * @param actions trailing content in the title row, laid out in a [RowScope].
 */
@Composable
fun BackHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(com.daybook.app.ui.theme.glassFill(DaybookColors.Bg, com.daybook.app.ui.theme.GlassArea.Headers))
            .padding(
                start = Spacing.screenH,
                end = Spacing.screenH,
                top = statusBarTop + Spacing.headerInset,
                bottom = Spacing.listTop + 4.dp
            )
            .heightIn(min = 48.dp)
    ) {
        // Rounded-square back tile (reference look).
        val backShape = RoundedCornerShape(14.dp)
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .size(44.dp)
                .clip(backShape)
                .background(DaybookColors.SurfaceElevated)
                .border(1.dp, DaybookColors.Hairline, backShape)
                .clickableImpl(remember { MutableInteractionSource() }, onBack),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = DaybookColors.TextPrimary, modifier = Modifier.size(20.dp))
        }
        // Centered title, clear of the 44dp tile and trailing actions on both sides.
        Box(Modifier.align(Alignment.Center).padding(horizontal = 56.dp)) {
            ThemedTitle(title, DaybookText.SectionTitle.copy(textAlign = TextAlign.Center), Modifier)
        }
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}
