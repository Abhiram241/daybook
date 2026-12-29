package com.daybook.app.ui.stretch

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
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
import com.daybook.app.ui.workout.BeastActionButton
import com.daybook.app.ui.workout.beast.BeastCard
import com.daybook.app.ui.theme.AppShapes
import com.daybook.app.ui.workout.beast.BeastTints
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
    var showAll by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(BeastPalette.groundBrush())) {
        Column(
            Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            com.daybook.app.ui.workout.beast.BeastHeroHeader(
                title = step.name,
                eyebrow = "${state.plan.routineName} · ${state.index + 1} of ${state.plan.steps.size}",
                subtitle = if (paused) pauseHint(state.pausedBy).ifBlank { null } else null,
                content = { on ->
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (paused) "PAUSED" else when (display.phase) {
                                StretchLogic.RunnerPhase.SPEAKING -> "LISTEN"
                                StretchLogic.RunnerPhase.PREP -> "GET READY"
                                StretchLogic.RunnerPhase.GO -> "GO"
                            },
                            style = DaybookText.CardTitle.copy(letterSpacing = 3.sp, fontWeight = FontWeight.ExtraBold),
                            color = on
                        )
                        Text(
                            StretchLogic.formatClock(display.countdownSec),
                            style = DaybookText.Hero.copy(fontSize = 104.sp, fontWeight = FontWeight.ExtraBold, fontFeatureSettings = "tnum"),
                            color = on
                        )
                        Text(
                            "${StretchLogic.formatClock(StretchLogic.routineRemainingSec(state, now))} left in routine",
                            style = DaybookText.CardTitle.copy(fontFeatureSettings = "tnum"), color = on
                        )
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { StretchLogic.routineProgress(state, now) },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp)),
                            color = on, trackColor = on.copy(alpha = 0.25f)
                        )
                    }
                }
            )
            Column(Modifier.padding(horizontal = Spacing.screenH), horizontalAlignment = Alignment.CenterHorizontally) {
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
            Spacer(Modifier.height(8.dp))
            StretchImagesPanel(step.id, thumb = 160.dp, showEmptyHint = false)
            Spacer(Modifier.height(8.dp))
            StretchLogic.upNext(state)?.let {
                Text("Up next: $it", style = DaybookText.Caption, color = DaybookColors.TextMuted)
            } ?: Text("Last stretch", style = DaybookText.Caption, color = DaybookColors.TextMuted)

            if (state.ttsUnavailable) {
                Spacer(Modifier.height(16.dp))
                BeastCard(tint = BeastTints.Butter, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "No text-to-speech voice is available, so names are not spoken. Beeps and on-screen names still work. " +
                            "You can install voice data from the Stretches tab, voice settings.",
                        style = DaybookText.Caption, color = BeastTints.Butter.onFill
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
            BeastActionButton(
                text = if (paused) "Resume" else "Pause",
                onClick = { onEvent(if (paused) StretchEvent.Resume else StretchEvent.Pause(PauseReason.USER)) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            GhostButton(text = "All stretches", onClick = { showAll = true }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            GhostButton(text = "Stop routine", onClick = { onEvent(StretchEvent.Stop) }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            GhostButton(text = "Close (keeps running)", onClick = onLeave, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(24.dp))
            }
        }
    }
    if (showAll) AllStretchesSheet(state, now, onDismiss = { showAll = false })
}

/** View-only list of every stretch with done / current / upcoming status. Live while open. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AllStretchesSheet(state: StretchState.Active, now: Long, onDismiss: () -> Unit) {
    val rows = StretchLogic.stepRows(state, now)
    val sheetSurf = com.daybook.app.ui.workout.beast.LocalBeastSurface.current
    val accentInk = com.daybook.app.ui.workout.beast.readableOn(sheetSurf.cardBottom, LocalAccent.current, sheetSurf.text)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = com.daybook.app.ui.workout.beast.LocalBeastSurface.current.cardBottom, shape = AppShapes.sheet
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Spacing.screenH)) {
            Text(state.plan.routineName, style = DaybookText.SectionTitle, color = DaybookColors.TextPrimary)
            val doneCount = rows.count { it.status == StretchLogic.RowStatus.DONE }
            Text(
                "$doneCount of ${rows.size} done · ${StretchLogic.formatClock(StretchLogic.routineRemainingSec(state, now))} left",
                style = DaybookText.Caption, color = DaybookColors.TextMuted
            )
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { StretchLogic.routineProgress(state, now) },
                modifier = Modifier.fillMaxWidth(), color = LocalAccent.current,
                trackColor = DaybookColors.TextMuted.copy(alpha = 0.25f)
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.weight(1f, fill = false)) {
                itemsIndexed(rows) { i, r ->
                    val current = r.status == StretchLogic.RowStatus.CURRENT
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            when (r.status) {
                                StretchLogic.RowStatus.DONE -> "✓"
                                StretchLogic.RowStatus.SKIPPED -> "–"
                                StretchLogic.RowStatus.CURRENT -> "▶"
                                StretchLogic.RowStatus.UPCOMING -> "${i + 1}"
                            },
                            style = DaybookText.CardTitle,
                            color = if (current) accentInk else DaybookColors.TextMuted,
                            modifier = Modifier.width(28.dp)
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                r.name, style = DaybookText.CardTitle, maxLines = 1,
                                color = if (r.status == StretchLogic.RowStatus.UPCOMING || current) DaybookColors.TextPrimary else DaybookColors.TextMuted,
                                fontWeight = if (current) FontWeight.Bold else null
                            )
                            if (r.status == StretchLogic.RowStatus.SKIPPED) {
                                Text("Skipped", style = DaybookText.Caption, color = DaybookColors.TextMuted)
                            }
                        }
                        Text(
                            if (current && r.countdownSec != null) StretchLogic.formatClock(r.countdownSec)
                            else StretchLogic.formatDurationLabel(r.durationSec),
                            style = DaybookText.Caption.copy(fontFeatureSettings = "tnum"),
                            color = if (current) accentInk else DaybookColors.TextMuted
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            BeastActionButton(text = "Close", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.dp))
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
    val doneSurf = com.daybook.app.ui.workout.beast.LocalBeastSurface.current
    val doneInk = com.daybook.app.ui.workout.beast.readableOn(doneSurf.ground, LocalAccent.current, doneSurf.text)
    Box(Modifier.fillMaxSize().background(BeastPalette.groundBrush())) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = Spacing.screenH),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
        ) {
            Box(
                Modifier.size(112.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(androidx.compose.ui.graphics.Brush.radialGradient(listOf(LocalAccent.current.copy(alpha = 0.45f), LocalAccent.current.copy(alpha = 0.06f)))),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.material3.Icon(
                    if (completed) com.daybook.app.ui.icons.ModeIcons.Trophy.bold else com.daybook.app.ui.icons.ModeIcons.Stretch.bold,
                    null, tint = doneInk, modifier = Modifier.size(56.dp)
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                if (completed) "Routine complete" else "Routine stopped",
                style = DaybookText.ScreenTitle.copy(fontWeight = FontWeight.ExtraBold), color = DaybookColors.TextPrimary, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(state.plan.routineName, style = DaybookText.CardTitle, color = doneInk)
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
            BeastActionButton(text = "Done", onClick = onDone, modifier = Modifier.fillMaxWidth())
        }
    }
}
