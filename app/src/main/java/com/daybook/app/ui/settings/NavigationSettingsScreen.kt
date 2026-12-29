package com.daybook.app.ui.settings

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons as MI
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.daybook.app.ui.NavConfig
import com.daybook.app.ui.components.SettingsDropdownRow
import com.daybook.app.ui.components.SettingsRowDivider
import com.daybook.app.ui.components.SettingsSection
import com.daybook.app.ui.components.SettingsSwitchRow
import com.daybook.app.ui.components.SettingsValueRow
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.theme.Spacing

/**
 * UX overhaul item 5 / 8.6 — the standalone "Navigation" sub-screen is folded into
 * Appearance → Layout. These two sections (default landing tab + which tabs show) are exported as
 * a reusable [NavigationLayoutSections] and called from `AppearanceSettingsScreen`. The old
 * `NavigationSettingsScreen` composable + its `settings_navigation` route are gone.
 *
 * rec 7 (SD-2) — default landing tab + hide/show tabs. Reorder is NOT offered. Today is a locked
 * row ("Always shown"); it stays present and first everywhere.
 */
@Composable
fun ColumnScope.NavigationLayoutSections(
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val navTabs by viewModel.navTabs.collectAsStateWithLifecycle()
    val landing by viewModel.defaultLandingTab.collectAsStateWithLifecycle()
    val visible = remember(navTabs) { NavConfig.visibleRoutesFrom(navTabs) }
    // A landing tab that got hidden falls back to Today.
    val effectiveLanding = if (landing in visible) landing else "home"

    val labelFor = mapOf(
        "home" to "Today", "routines" to "Habits", "foodmed" to "Intake",
        // DAILY_REPORT_PLAN.md §2 — the fourth tab.
        "report" to "Daily Report"
    )

    SettingsSection("Layout", subtitle = "Which tab opens on launch, and which tabs show in the bottom bar.") {
        SettingsDropdownRow(
            icon = DaybookIcons.Category,
            title = "Default tab",
            subtitle = "The tab Daybook opens on launch.",
            options = visible.map { it to (labelFor[it] ?: it) },
            selectedKey = effectiveLanding,
            onSelect = viewModel::setDefaultLandingTab
        )
    }

    SettingsSection(
        "Show tabs",
        subtitle = "Turn a tab off to hide it from the bottom bar. Today is always shown."
    ) {
        // Today is locked.
        SettingsValueRow(icon = DaybookIcons.Star, title = "Today", value = "Always shown")
        SettingsRowDivider()
        SettingsSwitchRow(
            icon = DaybookIcons.Task,
            title = "Show Habits tab",
            checked = "routines" in visible,
            onCheckedChange = { viewModel.setNavTabs(NavConfig.toggleRoute(navTabs, "routines")) }
        )
        SettingsRowDivider()
        SettingsSwitchRow(
            icon = DaybookIcons.Restaurant,
            title = "Show Intake tab",
            checked = "foodmed" in visible,
            onCheckedChange = { viewModel.setNavTabs(NavConfig.toggleRoute(navTabs, "foodmed")) }
        )
        SettingsRowDivider()
        SettingsSwitchRow(
            icon = DaybookIcons.BarChart,
            title = "Show Daily Report tab",
            checked = "report" in visible,
            onCheckedChange = { viewModel.setNavTabs(NavConfig.toggleRoute(navTabs, "report")) }
        )
    }
}
