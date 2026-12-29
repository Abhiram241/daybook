package com.daybook.app.ui.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import com.daybook.app.ui.components.staggeredEnter
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.daybook.app.data.workout.formatElapsed
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daybook.app.R
import com.daybook.app.data.local.RoutineSummary
import com.daybook.app.data.workout.formatVolume
import com.daybook.app.ui.components.BottomSheetMenu
import com.daybook.app.ui.components.CircleIconButton
import com.daybook.app.ui.components.ConfirmDeleteDialog
import com.daybook.app.ui.components.DaybookAlertDialog
import com.daybook.app.ui.components.clickableImpl
import com.daybook.app.ui.components.EmptyState
import com.daybook.app.ui.components.GhostButton
import com.daybook.app.ui.components.IconTile
import com.daybook.app.ui.components.ScreenHeader
import com.daybook.app.ui.components.SectionHeader
import com.daybook.app.ui.components.SheetAction
import com.daybook.app.ui.workout.beast.BeastCard
import com.daybook.app.ui.components.UndoSnack
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.workout.beast.BeastTints
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.components.ringFraction
import com.daybook.app.ui.workout.beast.BeastPalette
import com.daybook.app.ui.workout.beast.BeastHeroHeader
import com.daybook.app.ui.workout.beast.BeastHeroIconButton
import com.daybook.app.ui.workout.beast.BeastSectionLabel
import com.daybook.app.ui.workout.beast.BeastStatTile
import com.daybook.app.ui.workout.beast.BeastAccentCard
import com.daybook.app.ui.workout.beast.BeastColors
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import com.daybook.app.ui.workout.beast.BeastPrimaryButton
import com.daybook.app.ui.workout.beast.BeastText
import com.daybook.app.ui.workout.beast.StatGrid
import com.daybook.app.ui.workout.beast.StatGridItem

/**
 * A6a (§3.7.4) — the Beast Mode landing: "My routines" + the empty-workout button.
 * `contentPadding` (from `DaybookScaffold`) already carries the Beast Mode nav's clearance.
 */
@Composable
fun WorkoutHomeScreen(
    contentPadding: PaddingValues,
    onOpenWorkoutSettings: () -> Unit,
    onStartSession: (sessionId: String) -> Unit,
    onNewRoutine: () -> Unit,
    onEditRoutine: (routineId: String) -> Unit,
    onBuildWithAi: () -> Unit = {},
    onEditRoutineWithAi: (routineId: String) -> Unit = {},
    // Item 2 (BEAST_MODE_ROUND_2026-09-16_PLAN.md) — "Fix them" on the missing-details popup.
    onFixExerciseDetails: () -> Unit,
    viewModel: WorkoutHomeViewModel = hiltViewModel()
) {
    val routines by viewModel.routines.collectAsStateWithLifecycle()
    val activeSession by viewModel.activeSession.collectAsStateWithLifecycle()
    val elapsedSeconds by viewModel.elapsedSeconds.collectAsStateWithLifecycle()
    val newSessionId by viewModel.newSessionId.collectAsStateWithLifecycle()
    val deletedToken by viewModel.deletedToken.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val errorToken by viewModel.errorToken.collectAsStateWithLifecycle()
    val weeklyStats by viewModel.weeklyStats.collectAsStateWithLifecycle()
    val weightUnit by viewModel.weightUnit.collectAsStateWithLifecycle()
    val workoutIcon: ImageVector = ImageVector.vectorResource(id = R.drawable.ic_workout)
    val exercisesNeedingDetailsCount by viewModel.exercisesNeedingDetailsCount.collectAsStateWithLifecycle()
    val exerciseDetailsPromptDismissed by viewModel.exerciseDetailsPromptDismissed.collectAsStateWithLifecycle()

    var overflowFor by remember { mutableStateOf<RoutineSummary?>(null) }
    var deleteTarget by remember { mutableStateOf<RoutineSummary?>(null) }
    var pendingStart by remember { mutableStateOf<(() -> Unit)?>(null) }
    // Item 2 — "Later" is screen-local only (not persisted): the popup reappears the next time
    // Beast Mode's Routines landing is entered, which is exactly this composable being recreated
    // (a fresh `rememberSaveable` slot) — leaving Beast Mode and coming back, or a process
    // restart, both count as "entering" again.
    var dismissedThisVisit by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val showMissingDetailsPrompt = exercisesNeedingDetailsCount > 0 &&
        !exerciseDetailsPromptDismissed && !dismissedThisVisit

    LaunchedEffect(newSessionId) {
        newSessionId?.let { onStartSession(it); viewModel.clearNewSessionId() }
    }
    LaunchedEffect(Unit) { viewModel.refreshWeeklyStats() }

    Box(Modifier.fillMaxSize().background(BeastPalette.groundBrush())) {
        Column(Modifier.fillMaxSize()) {
            BeastHeroHeader(
                title = "Beast Mode",
                eyebrow = if (activeSession != null) "Workout in progress" else "Ready to lift?",
                subtitle = if (routines.isEmpty()) "No routines yet" else "${routines.size} ${if (routines.size == 1) "routine" else "routines"}",
                actions = { on ->
                    com.daybook.app.ui.components.ModeSwitch(onHero = on)
                    com.daybook.app.ui.workout.beast.BeastSettingsButton(onClick = onOpenWorkoutSettings, onHero = on)
                },
                content = { on ->
                    val accentNow = LocalAccent.current
                    val face = remember(accentNow) { BeastColors.buttonFace(accentNow) }
                    HeroStartButton(
                        text = if (activeSession != null) "Resume workout" else "Start an empty workout",
                        onHero = on,
                        accentInk = face.lo,
                        onClick = {
                            if (activeSession != null) activeSession?.let { onStartSession(it.id) }
                            else viewModel.startEmptyWorkout()
                        }
                    )
                }
            )
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
                item {
                    Spacer(Modifier.height(18.dp))
                    BeastSectionLabel("This week")
                    // Vibrant 2x2 stat tiles (big numerals, hue-gradient plates).
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            BeastStatTile(formatVolume(weeklyStats.volumeKg, weightUnit), "Volume", BeastTints.Mint.accent, Modifier.weight(1f), DaybookIcons.BarChart)
                            BeastStatTile("${weeklyStats.workouts}", "Workouts", BeastTints.SlateBlue.accent, Modifier.weight(1f), workoutIcon)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            BeastStatTile("${weeklyStats.streakDays}", "Day streak", BeastTints.Peach.accent, Modifier.weight(1f), DaybookIcons.Flame)
                            BeastStatTile("${weeklyStats.prs}", "PRs this week", BeastTints.Butter.accent, Modifier.weight(1f), DaybookIcons.Star)
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                }
                item {
                    if (activeSession != null) {
                        // Live label backed by the ViewModel's per-second ticker (not a snapshot).
                        val elapsedLabel = formatElapsed(elapsedSeconds)
                        val resumeTint = BeastTints.Peach
                        BeastAccentCard(
                            hue = resumeTint.accent,
                            onClick = { activeSession?.let { onStartSession(it.id) } },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconTile(
                                    icon = if (activeSession?.routineId == null) DaybookIcons.Bolt else workoutIcon,
                                    tint = resumeTint,
                                    size = 40.dp
                                )
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text("WORKOUT IN PROGRESS", style = BeastText.MicroLabel, color = resumeTint.accent)
                                    Row(verticalAlignment = Alignment.Bottom) {
                                        Text(elapsedLabel, style = BeastText.BigNumber, color = resumeTint.onFill)
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            "tap to resume",
                                            style = DaybookText.Caption, color = resumeTint.onFillMuted,
                                            modifier = Modifier.padding(bottom = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }
                if (routines.isEmpty()) {
                    item {
                        BeastCard(tint = BeastTints.Neutral, modifier = Modifier.fillMaxWidth(), contentPadding = 20.dp) {
                            Text(
                                "No routines yet",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = BeastTints.Neutral.onFill
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "A routine is a list of exercises you do together. Build one once, start it with a tap.",
                                style = DaybookText.Caption, color = BeastTints.Neutral.onFillMuted
                            )
                            Spacer(Modifier.height(16.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                BeastPrimaryButton(text = "+ New routine", onClick = onNewRoutine, modifier = Modifier.weight(1f), minHeight = 48.dp)
                                GhostButton(text = "Build with AI", onClick = onBuildWithAi, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    item { BeastSectionLabel("My routines", trailing = "${routines.size}") }
                    itemsIndexed(routines, key = { _, r -> r.id }) { index, r ->
                        androidx.compose.foundation.layout.Box(Modifier.animateItem().staggeredEnter(index)) { RoutineCard(
                            summary = r,
                            icon = workoutIcon,
                            tint = BeastTints.byIndex(index),
                            onClick = {
                                if (activeSession != null) pendingStart = { viewModel.startRoutine(r.id) }
                                else viewModel.startRoutine(r.id)
                            },
                            onOverflow = { overflowFor = r }
                        ) }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            GhostButton(text = "+ New routine", onClick = onNewRoutine, modifier = Modifier.weight(1f))
                            GhostButton(text = "Build with AI", onClick = onBuildWithAi, modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
        UndoSnack(token = deletedToken, text = "Routine deleted")
        // Bug fix (BEAST_MODE_BUG_REPORT.md §1.1) — the ViewModel already produced
        // `errorMessage` on a failed start/delete; this screen never collected or showed it, so
        // a DB error left the user with no feedback at all.
        UndoSnack(token = errorToken, text = errorMessage ?: "")
    }

    val overflowTarget = overflowFor
    BottomSheetMenu(
        visible = overflowTarget != null,
        onDismiss = { overflowFor = null },
        actions = listOfNotNull(
            overflowTarget?.let { SheetAction(Icons.Filled.MoreVert, "Edit") { onEditRoutine(it.id); overflowFor = null } },
            overflowTarget?.let { SheetAction(Icons.Filled.MoreVert, "Edit with AI") { onEditRoutineWithAi(it.id); overflowFor = null } },
            overflowTarget?.let { SheetAction(Icons.Filled.MoreVert, "Duplicate") { viewModel.duplicateRoutine(it.id); overflowFor = null } },
            overflowTarget?.let {
                SheetAction(Icons.Filled.MoreVert, "Delete", destructive = true) { deleteTarget = it; overflowFor = null }
            }
        )
    )

    val toDelete = deleteTarget
    ConfirmDeleteDialog(
        visible = toDelete != null,
        itemName = "routine",
        title = "Delete this routine?",
        body = "The workouts you've already done with it are kept.",
        onConfirm = { toDelete?.let { viewModel.deleteRoutine(it.id) } },
        onDismiss = { deleteTarget = null }
    )

    val pending = pendingStart
    if (pending != null) {
        DaybookAlertDialog(
            onDismissRequest = { pendingStart = null },
            title = "Discard the current workout?",
            text = {
                Text(
                    "This permanently deletes the sets you've already logged in the workout that's " +
                        "still running. This can't be undone.",
                    style = DaybookText.CardSubtitle, color = DaybookColors.TextPrimary
                )
            },
            confirmLabel = "Discard & start new",
            onConfirm = { pendingStart = null; viewModel.discardActiveSessionAndThen(pending) },
            destructive = true,
            dismissLabel = "Cancel",
            onDismiss = { pendingStart = null }
        )
    }

    // Item 2 — shown once per entry into Beast Mode, using the same DaybookAlertDialog as the
    // discard-active-session confirm just above (no new visual language). Material3's AlertDialog
    // has only two button slots, so "Never ask again" rides as a small text link inside the body
    // rather than a third native button.
    if (showMissingDetailsPrompt) {
        DaybookAlertDialog(
            onDismissRequest = { dismissedThisVisit = true },
            title = "Some exercises are missing details",
            text = {
                Column {
                    Text(
                        "$exercisesNeedingDetailsCount ${if (exercisesNeedingDetailsCount == 1) "exercise doesn't" else "exercises don't"} " +
                            "have a muscle group or equipment set. That's why " +
                            "${if (exercisesNeedingDetailsCount == 1) "it shows" else "they show"} a plain icon instead of a " +
                            "picture, and why ${if (exercisesNeedingDetailsCount == 1) "it doesn't" else "they don't"} show up " +
                            "under a muscle-group filter.",
                        style = DaybookText.CardSubtitle, color = DaybookColors.TextPrimary
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Never ask again",
                        style = DaybookText.CardSubtitle,
                        color = DaybookColors.TextMuted,
                        modifier = Modifier.clickableImpl(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {
                            dismissedThisVisit = true
                            viewModel.neverAskAboutExerciseDetailsAgain()
                        }
                    )
                }
            },
            confirmLabel = "Fix them",
            onConfirm = { dismissedThisVisit = true; onFixExerciseDetails() },
            dismissLabel = "Later",
            onDismiss = { dismissedThisVisit = true }
        )
    }
}

@Composable
private fun RoutineCard(
    summary: RoutineSummary,
    icon: ImageVector,
    tint: com.daybook.app.ui.theme.CardTint,
    onClick: () -> Unit,
    onOverflow: () -> Unit
) {
    BeastAccentCard(hue = tint.accent, onClick = onClick, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconTile(icon = icon, tint = tint, size = 48.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(summary.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = tint.onFill, maxLines = 1)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Bottom) {
                    if (summary.exerciseCount == 0) {
                        Text("No exercises yet", style = DaybookText.Caption, color = tint.onFillMuted)
                    } else {
                        RoutineNumber(summary.exerciseCount, if (summary.exerciseCount == 1) "exercise" else "exercises", tint)
                        if (summary.targetSetCount > 0) RoutineNumber(summary.targetSetCount, "sets", tint)
                    }
                }
            }
            CircleIconButton(icon = Icons.Filled.MoreVert, contentDescription = "More", onClick = onOverflow)
        }
    }
}

@Composable
private fun RoutineNumber(n: Int, label: String, tint: com.daybook.app.ui.theme.CardTint) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text("$n", style = BeastText.TileNumber, color = tint.accent)
        Spacer(Modifier.width(4.dp))
        Text(label, style = DaybookText.Caption, color = tint.onFillMuted, modifier = Modifier.padding(bottom = 2.dp))
    }
}

/** High-contrast plate CTA that sits on the accent-gradient hero. */
@Composable
private fun HeroStartButton(text: String, onHero: androidx.compose.ui.graphics.Color, accentInk: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clip(shape)
            .background(onHero)
            .clickableImpl(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) { onClick() }
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        // Plate is the on-hero colour (near-black or white); its label is the opposite ink.
        val ink = if (onHero.luminance() > 0.5f) androidx.compose.ui.graphics.Color(0xFF111111) else androidx.compose.ui.graphics.Color.White
        Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = ink)
    }
}
