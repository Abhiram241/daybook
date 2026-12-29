package com.daybook.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.daybook.app.data.AppSettingsRepository
import com.daybook.app.data.health.HealthConnectAvailability
import com.daybook.app.data.health.HealthConnectHydrationWriter
import com.daybook.app.data.health.HealthConnectSdkState
import com.daybook.app.data.health.HealthPermissions
import com.daybook.app.data.hydration.HydrationIntakeSync
import com.daybook.app.data.hydration.HydrationRepository
import com.daybook.app.data.hydration.HydrationUnits
import com.daybook.app.data.model.AppSettings
import com.daybook.app.ui.components.SettingsContentRow
import com.daybook.app.ui.components.SettingsRowDivider
import com.daybook.app.ui.components.SettingsSection
import com.daybook.app.ui.components.SettingsSwitchRow
import com.daybook.app.ui.components.SettingsValueRow
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.components.PrimaryButton
import com.daybook.app.ui.components.UnitDropdown
import com.daybook.app.ui.TimePickerDialog
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.Spacing
import com.daybook.app.util.DateTimeUtils
import com.daybook.app.util.safeLaunch
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class HydrationSettingsViewModel @Inject constructor(
    private val settingsRepository: AppSettingsRepository,
    private val hydrationRepository: HydrationRepository,
    private val hydrationIntakeSync: HydrationIntakeSync,
    @ApplicationContext private val appContext: android.content.Context
) : ViewModel() {
    val settings = settingsRepository.observeSettings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null as AppSettings?)

    private val _hcWriteGranted = MutableStateFlow(false)
    val hcWriteGranted = _hcWriteGranted.asStateFlow()

    val healthConnectAvailable: Boolean
        get() = HealthConnectAvailability.state(appContext) == HealthConnectSdkState.AVAILABLE

    fun refreshPermission() = safeLaunch { _hcWriteGranted.value = hydrationRepository.hasHealthConnectWrite() }

    fun setEnabled(enabled: Boolean) = safeLaunch {
        settingsRepository.setHydrationEnabled(enabled)
        hydrationIntakeSync.sync(enabled, settingsRepository.getSettings().hydrationReminderTime)
    }
    fun setUnit(unit: String) = safeLaunch { settingsRepository.setHydrationUnit(unit) }
    fun setGoalMl(ml: Int) = safeLaunch { settingsRepository.setHydrationGoalMl(ml) }

    /** Owner feedback round 3 (2026-09-20) — the Hydration Intake reminder's configurable time.
     *  Re-syncs the underlying system-managed `food_med_tasks` row so the next alarm reflects it. */
    fun setReminderTime(t: LocalTime) = safeLaunch {
        val hhmm = t.format(DateTimeFormatter.ofPattern("HH:mm"))
        settingsRepository.setHydrationReminderTime(hhmm)
        hydrationIntakeSync.sync(settingsRepository.getSettings().hydrationEnabled, hhmm)
    }
}

/**
 * Settings > Reminders & notifications > Hydration. Turning the reminder on asks for Health Connect
 * "write hydration" access (the water is still saved in Daybook if that's denied). Water is
 * logged from the Hydration card in Beast Mode; the toggle only controls the daily reminder.
 */
@Composable
fun HydrationSettingsSection(
    clock24h: Boolean = false,
    viewModel: HydrationSettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val granted by viewModel.hcWriteGranted.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) { viewModel.refreshPermission(); onPauseOrDispose { } }
    val permissionLauncher = rememberLauncherForActivityResult(HealthPermissions.requestPermissionsContract()) {
        viewModel.refreshPermission()
    }
    val s = settings ?: return

    SettingsSection(
        "Hydration",
        subtitle = "Log water from the Hydration card in Beast Mode. The reminder nudges you once a day."
    ) {
        SettingsSwitchRow(
            icon = DaybookIcons.WaterDrop,
            title = "Daily hydration reminder",
            checked = s.hydrationEnabled,
            onCheckedChange = { on ->
                viewModel.setEnabled(on)
                if (on && viewModel.healthConnectAvailable && !granted) {
                    runCatching { permissionLauncher.launch(setOf(HealthConnectHydrationWriter.WRITE_PERMISSION)) }
                }
            }
        )
        if (s.hydrationEnabled) {
            SettingsRowDivider()
            var goalText by rememberSaveable(s.hydrationUnit) {
                mutableStateOf(HydrationUnits.inputValue(s.hydrationGoalMl, s.hydrationUnit))
            }
            LaunchedEffect(s.hydrationGoalMl, s.hydrationUnit) {
                goalText = HydrationUnits.inputValue(s.hydrationGoalMl, s.hydrationUnit)
            }
            val goalMl = HydrationUnits.toMl(goalText, s.hydrationUnit)
            val dirty = goalMl != null && goalMl != s.hydrationGoalMl
            SettingsContentRow {
                Text("Daily goal", style = DaybookText.Caption, color = DaybookColors.TextMuted)
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    com.daybook.app.ui.components.DaybookTextField(
                        value = goalText,
                        onValueChange = { goalText = it.take(6) },
                        label = null,
                        placeholder = if (s.hydrationUnit == HydrationUnits.L) "2" else "2000",
                        isError = goalText.isNotBlank() && goalMl == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    UnitDropdown(
                        options = listOf(HydrationUnits.ML to "ml", HydrationUnits.L to "L"),
                        selectedKey = s.hydrationUnit,
                        onSelect = viewModel::setUnit
                    )
                    PrimaryButton(
                        text = "Save",
                        onClick = { goalMl?.let(viewModel::setGoalMl) },
                        enabled = dirty,
                        modifier = Modifier.width(88.dp)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "The ml / L choice is also used on the Beast Mode Hydration card.",
                    style = DaybookText.Caption,
                    color = DaybookColors.TextMuted
                )
            }

            // Owner feedback round 3 (2026-09-20) — Hydration-as-Intake: a configurable reminder
            // time, so it appears in the Intake tab and on Today at a set time like every other
            // intake item, instead of "no reminders" (its old behavior).
            SettingsRowDivider()
            var showTimePicker by rememberSaveable { mutableStateOf(false) }
            SettingsValueRow(
                icon = DaybookIcons.Clock,
                title = "Reminder time",
                subtitle = "Reminder notification fires at this time each day.",
                value = DateTimeUtils.formatTime(DateTimeUtils.stringToTime(s.hydrationReminderTime), clock24h),
                onClick = { showTimePicker = true }
            )
            if (showTimePicker) {
                TimePickerDialog(
                    initial = DateTimeUtils.stringToTime(s.hydrationReminderTime),
                    onDismiss = { showTimePicker = false },
                    onConfirm = { t -> viewModel.setReminderTime(t); showTimePicker = false },
                    force24h = clock24h
                )
            }

            SettingsRowDivider()
            SettingsValueRow(
                icon = DaybookIcons.Heart,
                title = "Write to Health Connect",
                subtitle = when {
                    !viewModel.healthConnectAvailable -> "Health Connect isn't available on this phone. Water is still saved in Daybook."
                    granted -> "Each day's amount is copied to Health Connect."
                    else -> "Not allowed: water is only saved in Daybook."
                },
                value = when {
                    !viewModel.healthConnectAvailable -> "Unavailable"
                    granted -> "Allowed"
                    else -> "Allow"
                },
                valueColor = if (granted) DaybookColors.Success else DaybookColors.Warning,
                onClick = if (viewModel.healthConnectAvailable && !granted) ({
                    runCatching { permissionLauncher.launch(setOf(HealthConnectHydrationWriter.WRITE_PERMISSION)) }
                }) else null
            )
        }
    }
}
