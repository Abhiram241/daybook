package com.daybook.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.daybook.app.data.GlassPrefs
import com.daybook.app.ui.components.SettingsContentRow
import com.daybook.app.ui.components.SettingsNote
import com.daybook.app.ui.components.SettingsPrimaryRow
import com.daybook.app.ui.components.SettingsRowDivider
import com.daybook.app.ui.components.SettingsSection
import com.daybook.app.ui.components.SettingsSliderRow
import com.daybook.app.ui.components.SettingsSwitchRow
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.GlassArea
import com.daybook.app.ui.theme.GlassBlurSupported
import com.daybook.app.ui.theme.LocalHazeState
import com.daybook.app.ui.theme.T
import com.daybook.app.ui.theme.glassSurface
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.chrisbanes.haze.haze
import dev.chrisbanes.haze.HazeState
import javax.inject.Inject

@HiltViewModel
class GlassSettingsViewModel @Inject constructor(val prefs: GlassPrefs) : ViewModel()

/** Settings > Appearance > "Blur & transparency": master switch, strength sliders, per-area switches, live preview, reset. */
@Composable
fun GlassSettingsSection(viewModel: GlassSettingsViewModel = hiltViewModel()) {
    val g by viewModel.prefs.settings.collectAsStateWithLifecycle()
    val p = viewModel.prefs
    SettingsSection(
        "Blur & transparency",
        subtitle = if (GlassBlurSupported) "Frosted, see-through surfaces. Turn off for fully solid surfaces."
        else "This device can't blur, so surfaces are translucent only."
    ) {
        SettingsSwitchRow(
            icon = DaybookIcons.Palette,
            title = "Blur & transparency",
            subtitle = "Master switch (off = reduce transparency)",
            checked = g.enabled,
            onCheckedChange = { v -> p.update { it.copy(enabled = v) } }
        )
        SettingsRowDivider()
        SettingsSliderRow(
            icon = null, title = "Blur strength", value = g.blur,
            onValueChange = { v -> p.update { it.copy(blur = v) } },
            valueRange = 0f..1f, valueLabel = "${(g.blur * 100).toInt()}%",
            enabled = g.enabled && GlassBlurSupported
        )
        SettingsRowDivider()
        SettingsSliderRow(
            icon = null, title = "Transparency", value = g.transparency,
            onValueChange = { v -> p.update { it.copy(transparency = v) } },
            valueRange = 0f..1f, valueLabel = "${(g.transparency * 100).toInt()}%",
            subtitle = "Never drops below a readable level.",
            enabled = g.enabled
        )
        SettingsRowDivider()
        SettingsSwitchRow(null, "Navigation bar", g.applyToNav, { v -> p.update { it.copy(applyToNav = v) } }, enabled = g.enabled)
        SettingsRowDivider()
        SettingsSwitchRow(null, "Cards", g.applyToCards, { v -> p.update { it.copy(applyToCards = v) } }, enabled = g.enabled)
        SettingsRowDivider()
        SettingsSwitchRow(null, "Sheets & dialogs", g.applyToSheets, { v -> p.update { it.copy(applyToSheets = v) } }, enabled = g.enabled)
        SettingsRowDivider()
        SettingsSwitchRow(null, "Headers", g.applyToHeaders, { v -> p.update { it.copy(applyToHeaders = v) } }, enabled = g.enabled)
        SettingsRowDivider()
        SettingsContentRow { GlassPreview() }
        SettingsRowDivider()
        SettingsPrimaryRow(icon = null, title = "Reset to default", onClick = { p.reset() })
    }
    SettingsNote("Glass and Aurora styles already have frosted panels; blur is added to the bar, sheets and dialogs, not doubled on them.")
}

@Composable
private fun GlassPreview() {
    val state = androidx.compose.runtime.remember { HazeState() }
    Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(18.dp))) {
        Box(
            Modifier.fillMaxSize().haze(state).background(
                Brush.linearGradient(listOf(Color(0xFFFF6B6B), Color(0xFFFFD93D), Color(0xFF4D96FF), Color(0xFF9B5DE5)))
            )
        ) {
            Box(Modifier.offset(30.dp, 30.dp).size(60.dp).clip(CircleShape).background(Color(0xFF111111)))
            Box(Modifier.align(Alignment.BottomEnd).offset((-30).dp, (-20).dp).size(70.dp).clip(CircleShape).background(Color.White))
        }
        CompositionLocalProvider(LocalHazeState provides state) {
            Column(
                Modifier.align(Alignment.Center).fillMaxWidth(0.72f)
                    .glassSurface(RoundedCornerShape(16.dp), T.surface1, GlassArea.Sheets)
                    .padding(14.dp)
            ) {
                Text("Preview", style = MaterialTheme.typography.titleSmall, color = DaybookColors.TextPrimary)
                Text("Text stays readable over blur.", style = MaterialTheme.typography.bodySmall, color = DaybookColors.TextMuted)
            }
        }
    }
}
