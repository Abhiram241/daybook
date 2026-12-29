package com.daybook.app.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daybook.app.BuildConfig
import com.daybook.app.R
import androidx.compose.material.icons.Icons as MI
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import com.daybook.app.ui.components.SettingsContentRow
import com.daybook.app.ui.components.SettingsNavRow
import com.daybook.app.ui.components.SettingsNote
import com.daybook.app.ui.components.SettingsRowDivider
import com.daybook.app.ui.components.SettingsSection
import com.daybook.app.ui.components.SettingsSwitchRow
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.Spacing

/**
 * UX overhaul item 5 — the new "About & help" hub destination. Collects the version block, the
 * "Replay the tour" entry (item 1), the moved "Check for updates" toggle (item 8.4) and
 * "Diagnostics" buttons (item 8.5), and "Copy crash log" (moved out of the hub footer).
 */
@Composable
fun AboutSettingsScreen(
    onNavigateBack: () -> Unit = {},
    onReplayTour: () -> Unit = {},
    onPreviewFullFlow: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val clipboard = LocalClipboardManager.current
    val hasCrashLog = remember { viewModel.hasCrashLog() }
    val checkForUpdatesEnabled by viewModel.checkForUpdatesEnabled.collectAsStateWithLifecycle()
    val testNotificationResult by viewModel.testNotificationResult.collectAsStateWithLifecycle()

    SettingsSubScreen("Help & about", onNavigateBack) {
        // ---- Version block --------------------------------------------------------------
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(R.mipmap.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.size(56.dp).padding(bottom = 8.dp)
            )
            Text("Daybook", style = DaybookText.CardTitle, color = DaybookColors.TextPrimary)
            Text(
                "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                style = DaybookText.Metadata,
                color = DaybookColors.TextMuted
            )
        }
        Spacer(Modifier.height(Spacing.lg))

        SettingsSection("Help", subtitle = "Take the intro tour again any time.") {
            SettingsNavRow(
                icon = DaybookIcons.MenuBook,
                title = "Replay the tour",
                subtitle = "Walk through what each part of Daybook does.",
                onClick = onReplayTour
            )
        }

        // Onboarding test tools (reset flag, preview the full first-run flow, step state).
        OnboardingFlowTestSection(onReplayTour = onReplayTour, onPreviewFullFlow = onPreviewFullFlow)

        // ---- Updates (moved from Reminders & notifications — item 8.4) -------------------
        SettingsSection(
            "Updates",
            subtitle = "Checks Firebase App Distribution for a newer build each time you open the app."
        ) {
            SettingsSwitchRow(
                icon = DaybookIcons.Unarchive,
                title = "Check for updates",
                checked = checkForUpdatesEnabled,
                onCheckedChange = viewModel::setCheckForUpdatesEnabled
            )
        }

        // ---- Diagnostics (moved from Reminders & notifications — item 8.5) ---------------
        SettingsSection(
            "Diagnostics",
            subtitle = "Send a test notification to check the notification path on its own, " +
                "without waiting for a reminder time."
        ) {
            SettingsNavRow(
                icon = MI.Filled.Notifications,
                title = "Send test notification",
                onClick = { viewModel.sendTestNotification() }
            )
            SettingsRowDivider()
            SettingsNavRow(
                icon = MI.Filled.Notifications,
                title = "Send one of each notification",
                onClick = { viewModel.sendAllSampleNotifications() }
            )
            SettingsRowDivider()
            SettingsNavRow(
                icon = MI.Filled.Refresh,
                title = "Re-arm all reminders",
                onClick = { viewModel.resyncReminders() }
            )
            if (hasCrashLog) {
                SettingsRowDivider()
                SettingsNavRow(
                    icon = MI.Filled.Warning,
                    title = "Copy crash log",
                    onClick = {
                        val text = viewModel.crashLogText()
                        if (!text.isNullOrEmpty()) clipboard.setText(AnnotatedString(text))
                    }
                )
            }
        }
        testNotificationResult?.let { SettingsNote(it, modifier = Modifier.padding(bottom = Spacing.lg)) }

        // A7 (§3.3.5) — the required, permanent attribution line for the RepDB exercise catalog
        // (§3.3) free-tier licence: free for commercial in-app use, one visible credit line.
        SettingsSection("Credits") {
            SettingsContentRow {
                Text(
                    "Exercise data by RepDB (repdb.co)",
                    style = DaybookText.Caption,
                    color = DaybookColors.TextMuted
                )
            }
        }
    }
}
