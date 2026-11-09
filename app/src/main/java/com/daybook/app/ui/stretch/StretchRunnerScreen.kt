package com.daybook.app.ui.stretch

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.daybook.app.stretch.engine.PauseReason
import com.daybook.app.stretch.engine.RunStatus
import com.daybook.app.stretch.engine.StretchEvent
import com.daybook.app.stretch.engine.StretchState
import com.daybook.app.ui.components.BackHeader
import com.daybook.app.ui.components.GhostButton
import com.daybook.app.ui.components.PrimaryButton
import com.daybook.app.ui.components.SoftCard
import com.daybook.app.ui.theme.CardTints
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.theme.Spacing
import com.daybook.app.ui.workout.beast.BeastPalette

/**
 * Runner + completion. Driven only by the process-wide session state: Idle pops the screen,
 * Active shows the runner, Finished shows the completion view until Dismiss.
 */
@Composable
fun StretchRunnerScreen(onNavigateBack: () -> Unit, viewModel: StretchRunnerViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Idle = nothing to show (finished and dismissed, or the process lost the run).
    LaunchedEffect(state is StretchState.Idle) { if (state is StretchState.Idle) onNavigateBack() }

    // Keep the screen on only while this screen is visible and a routine is active.
    val view = LocalView.current
    val active = state is StretchState.Active
    DisposableEffect(active) {
        view.keepScreenOn = active
        onDispose { view.keepScreenOn = false }
    }

    when (val s = state) {
        is StretchState.Active -> {
            // Back leaves the screen; the routine keeps running (service + notification).
            BackHandler { onNavigateBack() }
            RunnerContent(s, onEvent = viewModel::send, onLeave = onNavigateBack)
        }
        is StretchState.Finished -> {
            BackHandler { viewModel.send(StretchEvent.Dismiss) }
            CompletionContent(s, onDone = { viewModel.send(StretchEvent.Dismiss) })
        }
        StretchState.Idle -> Box(Modifier.fillMaxSize().background(BeastPalette.ground()))
    }
}

@Composable
private fun RunnerContent(state: StretchState.Active, onEvent: (StretchEvent) -> Unit, onLeave: () -> Unit) {
    // Only ticks while the screen is STARTED (nothing runs with the screen off; the service owns timing).
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = SystemClock.elapsedRealtime()
                kotlinx.coroutines.delay(100)
            }
        }
    }
    val display = StretchLogic.display(state, now)
    val step = state.step
    val accent = LocalAccent.current
    val paused = display.paused

    Box(Modifier.fillMaxSize().background(BeastPalette.groundBrush())) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .padding(horizontal = Spacing.screenH).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(12.dp))
            Text(
                "${state.plan.routineName} · ${state.index + 1} of ${state.plan.steps.size}",
                style = DaybookText.Caption, color = DaybookColors.TextMuted
            )
            Spacer(Modifier.height(20.dp))
            Text(
                step.name, style = DaybookText.ScreenTitle, color = DaybookColors.TextPrimary,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (paused) "PAUSED" else when (display.phase) {
                    StretchLogic.RunnerPhase.SPEAKING -> "LISTEN"
                    StretchLogic.RunnerPhase.PREP -> "GET READY"
                    StretchLogic.RunnerPhase.GO -> "GO"
                },
                style = DaybookText.CardTitle.copy(letterSpacing = 2.sp, fontWeight = FontWeight.Bold),
                color = if (paused) DaybookColors.TextMuted else accent
            )
            if (paused) {
                Text(pauseHint(state.pausedBy), style = DaybookText.Caption, color = DaybookColors.TextMuted, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(16.dp))
            Text(
                StretchLogic.formatClock(display.countdownSec),
                style = DaybookText.Hero.copy(fontSize = 96.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                color = if (display.phase == StretchLogic.RunnerPhase.GO && !paused) accent else DaybookColors.TextPrimary
            )
            Spacer(Modifier.height(16.dp))
            if (!step.repeatsLabel.isNullOrBlank()) {
                Text(step.repeatsLabel, style = DaybookText.CardTitle, color = DaybookColors.TextPrimary)
                Spacer(Modifier.height(8.dp))
            }
            if (!step.notes.isNullOrBlank()) {
                Text(
                    step.notes, style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
            }
            StretchLogic.upNext(state)?.let {
                Text("Up next: $it", style = DaybookText.Caption, color = DaybookColors.TextMuted)
            } ?: Text("Last stretch", style = DaybookText.Caption, color = DaybookColors.TextMuted)

            if (state.ttsUnavailable) {
                Spacer(Modifier.height(16.dp))
                SoftCard(tint = CardTints.Butter, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "No text-to-speech voice is available, so names are not spoken. Beeps and on-screen names still work. " +
                            "You can install voice data from the Stretches tab, voice settings.",
                        style = DaybookText.Caption, color = CardTints.Butter.onFill
                    )
                }
            }

            Spacer(Modifier.height(28.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GhostButton(text = "Previous", onClick = { onEvent(StretchEvent.Prev) }, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                GhostButton(text = "Next", onClick = { onEvent(StretchEvent.Next) }, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                text = if (paused) "Resume" else "Pause",
                onClick = { onEvent(if (paused) StretchEvent.Resume else StretchEvent.Pause(PauseReason.USER)) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            GhostButton(text = "Stop routine", onClick = { onEvent(StretchEvent.Stop) }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            GhostButton(text = "Close (keeps running)", onClick = onLeave, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun pauseHint(reason: PauseReason?): String = when (reason) {
    PauseReason.AUDIO_TRANSIENT -> "Another app took the audio. Resumes by itself."
    PauseReason.AUDIO_LOST -> "Another app took the audio. Tap Resume."
    PauseReason.CALL -> "A call is active. Tap Resume when done."
    PauseReason.NOISY -> "Headphones disconnected. Tap Resume."
    PauseReason.USER, null -> ""
}

@Composable
private fun CompletionContent(state: StretchState.Finished, onDone: () -> Unit) {
    val completed = state.status == RunStatus.COMPLETED
    Box(Modifier.fillMaxSize().background(BeastPalette.groundBrush())) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = Spacing.screenH),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
        ) {
            Text(
                if (completed) "Routine complete" else "Routine stopped",
                style = DaybookText.ScreenTitle, color = DaybookColors.TextPrimary, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(state.plan.routineName, style = DaybookText.CardTitle, color = LocalAccent.current)
            Spacer(Modifier.height(20.dp))
            Text(
                "${state.completed} of ${state.total} stretches done",
                style = DaybookText.CardSubtitle, color = DaybookColors.TextPrimary
            )
            Text(
                "Active time ${StretchLogic.formatActive(state.activeMs)}",
                style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted
            )
            if (state.status == RunStatus.DISCARDED) {
                Spacer(Modifier.height(8.dp))
                Text("Too short to save to History.", style = DaybookText.Caption, color = DaybookColors.TextMuted)
            }
            Spacer(Modifier.height(32.dp))
            PrimaryButton(text = "Done", onClick = onDone, modifier = Modifier.fillMaxWidth())
        }
    }
}
