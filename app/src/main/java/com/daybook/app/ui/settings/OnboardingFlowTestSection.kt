package com.daybook.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.daybook.app.data.AppSettingsRepository
import com.daybook.app.ui.components.DaybookAlertDialog
import com.daybook.app.ui.components.GhostButton
import com.daybook.app.ui.components.SoftCard
import com.daybook.app.ui.onboarding.OnboardingStateTracker
import com.daybook.app.ui.onboarding.OnboardingTourSteps
import com.daybook.app.ui.onboarding.buildWizardSteps
import com.daybook.app.ui.onboarding.wizardStepName
import com.daybook.app.ui.theme.CardTints
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.Spacing
import com.daybook.app.util.stateInSafe
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Backs [OnboardingFlowTestSection]: the persisted onboarding flag and a way to reset it. */
@HiltViewModel
class OnboardingFlowTestViewModel @Inject constructor(
    private val settingsRepository: AppSettingsRepository
) : ViewModel() {
    val completed: StateFlow<Boolean?> = settingsRepository.observeSettings()
        .map<_, Boolean?> { it.onboardingCompleted }
        .stateInSafe(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Clears the flag only. Takes effect on the next app launch (the gate reads it once). */
    fun resetOnboardingFlag() {
        viewModelScope.launch { settingsRepository.setOnboardingCompleted(false) }
    }
}

/**
 * Onboarding test tools for About / Help: replay the tour, preview the full first-run flow
 * (non-persisting), reset the "onboarding completed" flag behind a confirm, and show wizard
 * step state (live while a wizard is running, otherwise the planned step lists).
 */
@Composable
fun OnboardingFlowTestSection(
    onReplayTour: () -> Unit,
    onPreviewFullFlow: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OnboardingFlowTestViewModel = hiltViewModel()
) {
    val completed by viewModel.completed.collectAsStateWithLifecycle()
    val live by OnboardingStateTracker.state.collectAsStateWithLifecycle()
    var confirmReset by remember { mutableStateOf(false) }

    SoftCard(tint = CardTints.Neutral, modifier = modifier.fillMaxWidth()) {
        Text("Onboarding", style = DaybookText.CardTitle, color = DaybookColors.TextPrimary)
        Spacer(Modifier.height(4.dp))
        Text(
            "Completed flag: " + when (completed) { true -> "set"; false -> "not set"; null -> "loading" },
            style = DaybookText.CardSubtitle,
            color = DaybookColors.TextMuted
        )
        Spacer(Modifier.height(Spacing.md))
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            GhostButton(text = "Replay the tour", onClick = onReplayTour, modifier = Modifier.fillMaxWidth())
            GhostButton(text = "Preview full first-run flow", onClick = onPreviewFullFlow, modifier = Modifier.fillMaxWidth())
            GhostButton(text = "Reset onboarding flag", onClick = { confirmReset = true }, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(Spacing.md))
        val snap = live
        if (snap != null) {
            Text(
                "Running (${snap.mode}): step ${snap.index + 1} of ${snap.names.size}",
                style = DaybookText.CardSubtitle,
                color = DaybookColors.TextPrimary
            )
            Text(snap.names.joinToString(" > "), style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted)
        } else {
            Text(
                "No wizard running. Full flow: ${buildWizardSteps(false).size} steps, tour: ${OnboardingTourSteps.size} steps.",
                style = DaybookText.CardSubtitle,
                color = DaybookColors.TextMuted
            )
            Text(
                buildWizardSteps(false).joinToString(" > ") { wizardStepName(it) },
                style = DaybookText.CardSubtitle,
                color = DaybookColors.TextMuted
            )
        }
    }

    if (confirmReset) {
        DaybookAlertDialog(
            onDismissRequest = { confirmReset = false },
            title = "Reset onboarding?",
            text = { Text("The first-run wizard will show again the next time the app starts. Your data is not touched.") },
            confirmLabel = "Reset",
            onConfirm = { confirmReset = false; viewModel.resetOnboardingFlag() },
            dismissLabel = "Cancel",
            destructive = true
        )
    }
}
