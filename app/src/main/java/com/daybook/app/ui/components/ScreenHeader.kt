package com.daybook.app.ui.components

import com.daybook.app.ui.theme.TitleRule
import com.daybook.app.ui.theme.ThemedTitle
import com.daybook.app.ui.theme.Style
import com.daybook.app.ui.theme.T
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.Spacing

/**
 * The one pinned screen header. Owns the status-bar inset; the list below it uses
 * `contentPadding(top = 4.dp)`. Habits and Intake render this identically so their titles,
 * first-card Y and scroll behaviour match exactly (Section 4).
 *
 * @param actions trailing content in the title row (avatar, filter button…), laid out in a
 *   [RowScope] so callers can add their own [androidx.compose.foundation.layout.Spacer]s.
 */
@Composable
fun ScreenHeader(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(com.daybook.app.ui.theme.glassFill(DaybookColors.Bg, com.daybook.app.ui.theme.GlassArea.Headers))
            .padding(start = Spacing.screenH, end = Spacing.screenH, top = statusBarTop + 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (T.style == Style.Terminal || T.style == Style.Neon || T.style == Style.Aurora) {
                ThemedTitle(title, MaterialTheme.typography.displaySmall, Modifier.weight(1f).padding(top = 8.dp, bottom = 16.dp))
            } else BigHeadline(title, modifier = Modifier.weight(1f))
            actions()
        }
        TitleRule()
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = DaybookColors.TextMuted,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
            )
        }
    }
}
