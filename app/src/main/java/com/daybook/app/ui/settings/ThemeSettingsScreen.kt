package com.daybook.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.daybook.app.data.AppSettingsRepository
import com.daybook.app.ui.components.SegmentSpec
import com.daybook.app.ui.components.SegmentedControl
import com.daybook.app.ui.components.SettingsCard
import com.daybook.app.ui.components.SettingsNavRow
import com.daybook.app.ui.components.SettingsNote
import com.daybook.app.ui.components.SettingsRowDivider
import com.daybook.app.ui.components.SettingsSectionLabel
import com.daybook.app.ui.components.SettingsSwitchRow
import com.daybook.app.ui.components.SettingsValueRow
import com.daybook.app.ui.components.ThemeLivePreview
import com.daybook.app.ui.components.ThemePicker
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.theme.AppMode
import com.daybook.app.ui.theme.AppModeState
import com.daybook.app.ui.theme.SYSTEM_PREFIX
import com.daybook.app.ui.theme.SYSTEM_THEME_ID
import com.daybook.app.ui.theme.beastFamilyOf
import com.daybook.app.ui.theme.isSystemThemeId
import com.daybook.app.ui.theme.resolveThemeId
import com.daybook.app.ui.theme.Spacing
import com.daybook.app.ui.theme.THEMES
import com.daybook.app.ui.theme.defaultThemeIdFor
import com.daybook.app.ui.theme.themeOf
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Per-mode theme state for [ThemeSettingsScreen]. Each mode has its own palette id (see Theme.kt KDoc). */
@HiltViewModel
class ThemeSettingsViewModel @Inject constructor(
    private val repo: AppSettingsRepository
) : ViewModel() {
    val daybookThemeId: StateFlow<String> = repo.observeThemeId(AppMode.Daybook)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), defaultThemeIdFor(AppMode.Daybook))
    val beastThemeId: StateFlow<String> = repo.observeThemeId(AppMode.Beast)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), defaultThemeIdFor(AppMode.Beast))

    fun idFor(mode: AppMode): StateFlow<String> = if (mode == AppMode.Beast) beastThemeId else daybookThemeId

    fun setTheme(mode: AppMode, id: String) {
        viewModelScope.launch { runCatching { repo.setThemeId(mode, id) } }
    }
}

/**
 * Theme editor (nav route `settings_theme`, optional `?mode=DAYBOOK|BEAST`). A Daybook | Beast switch picks which
 * mode's theme is being edited; the two are stored independently and never touch each other.
 *
 * While the screen is open it sets [AppModeState.override], so the WHOLE screen (title, tabs, cards, fonts, shapes)
 * wears the edited mode's theme, and a tab switch blends from one look to the other. The override is cleared when the
 * screen leaves, so the real mode's look is back on exit. Sections: preview, light/dark, palette, shortcuts.
 */
@Composable
fun ThemeSettingsScreen(
    onNavigateBack: () -> Unit,
    initialMode: AppMode = AppMode.Daybook,
    viewModel: ThemeSettingsViewModel = hiltViewModel()
) {
    var modeKey by rememberSaveable { mutableStateOf(initialMode.storageKey) }
    val mode = AppMode.fromKeyOrDefault(modeKey)
    val beast = mode == AppMode.Beast
    DisposableEffect(mode) {
        AppModeState.override = mode
        onDispose { AppModeState.override = null }
    }
    val other = if (beast) AppMode.Daybook else AppMode.Beast
    val id by viewModel.idFor(mode).collectAsStateWithLifecycle()
    val otherId by viewModel.idFor(other).collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    val isSystem = isSystemThemeId(id)
    val palette = themeOf(resolveThemeId(id, systemDark, beast))
    // Remember the last real palette so switching "Match system" off returns to it.
    var lastReal by rememberSaveable(modeKey) { mutableStateOf(if (isSystem) defaultThemeIdFor(mode) else id) }
    SideEffect { if (!isSystem && lastReal != id) lastReal = id }
    // Beast pairs a vibrant dark palette with its Day twin; Daybook switches between Black and Light.
    val systemId = if (beast) SYSTEM_PREFIX + beastFamilyOf(lastReal) else SYSTEM_THEME_ID

    SettingsSubScreen("Theme", onNavigateBack) {
        SegmentedControl(
            options = listOf(
                SegmentSpec(AppMode.Daybook.storageKey, AppMode.Daybook.label, DaybookIcons.Palette),
                SegmentSpec(AppMode.Beast.storageKey, AppMode.Beast.label, DaybookIcons.Bolt)
            ),
            selectedKey = modeKey,
            onSelect = { modeKey = it }
        )
        Spacer(Modifier.height(Spacing.sm))
        Crossfade(beast, label = "themeNote") { b ->
            SettingsNote(
                if (b) "Beast Mode has its own look. Changes here do not affect Daybook."
                else "Daybook's look. Beast Mode keeps its own theme."
            )
        }

        Spacer(Modifier.height(Spacing.md))
        SettingsSectionLabel("Preview")
        ThemeLivePreview(palette, mode = mode)
        Spacer(Modifier.height(Spacing.xl))

        SettingsSectionLabel("Light and dark")
        SettingsCard(Modifier.animateContentSize()) {
            SettingsSwitchRow(
                icon = DaybookIcons.Palette,
                title = "Match phone's dark mode",
                subtitle = if (beast) "Your vibrant palette at night, its Day twin by day"
                else "Black at night, Light by day",
                checked = isSystem,
                onCheckedChange = { on -> viewModel.setTheme(mode, if (on) systemId else lastReal) }
            )
            SettingsRowDivider()
            SettingsValueRow(
                icon = null,
                title = "Showing now",
                value = (if (isSystem) "Auto: " else "") + "${palette.label} · ${palette.style.label}"
            )
        }
        Spacer(Modifier.height(Spacing.xl))

        SettingsSectionLabel(
            "Palette",
            subtitle = if (beast) "${com.daybook.app.ui.theme.BEAST_FEATURED_IDS.size} vibrant picks come first; all ${THEMES.size} palettes are available."
            else "${THEMES.size} palettes in 8 styles, each with its own font. Applies straight away."
        )
        SettingsCard {
            Column(Modifier.padding(Spacing.cardInner)) {
                ThemePicker(
                    selected = if (isSystem) palette.id else id,
                    onSelectTheme = { viewModel.setTheme(mode, it) },
                    mode = mode,
                    showHeader = false,
                    showPreview = false,
                    showSystemCard = false
                )
            }
        }
        Spacer(Modifier.height(Spacing.xl))

        SettingsSectionLabel("Shortcuts")
        SettingsCard {
            SettingsNavRow(
                icon = DaybookIcons.Palette,
                title = "Use ${other.label}'s theme here",
                subtitle = describe(otherId),
                onClick = {
                    viewModel.setTheme(mode, if (isSystemThemeId(otherId)) systemId else otherId)
                },
                enabled = otherId != id
            )
            SettingsRowDivider()
            SettingsNavRow(
                icon = DaybookIcons.Bolt,
                title = "Reset ${mode.label} theme",
                subtitle = describe(defaultThemeIdFor(mode)),
                onClick = { viewModel.setTheme(mode, defaultThemeIdFor(mode)) },
                enabled = id != defaultThemeIdFor(mode)
            )
        }
        Spacer(Modifier.height(Spacing.xl))
    }
}

private fun describe(id: String): String =
    if (isSystemThemeId(id)) "Match phone" else themeOf(id).let { "${it.label} · ${it.style.label}" }
