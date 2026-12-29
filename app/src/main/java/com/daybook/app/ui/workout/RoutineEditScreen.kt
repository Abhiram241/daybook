package com.daybook.app.ui.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daybook.app.data.RoutineExerciseDraft
import com.daybook.app.data.workout.WeightUnit
import com.daybook.app.data.workout.targetSummary
import com.daybook.app.ui.components.BackHeader
import com.daybook.app.ui.components.BottomSheetMenu
import com.daybook.app.ui.components.CircleIconButton
import com.daybook.app.ui.components.dragItem
import com.daybook.app.ui.components.DaybookTextField
import com.daybook.app.ui.components.EmptyState
import com.daybook.app.ui.components.GhostButton
import com.daybook.app.ui.components.SectionHeader
import com.daybook.app.ui.components.SheetAction
import com.daybook.app.ui.workout.beast.BeastCard
import com.daybook.app.ui.workout.beast.BeastStickyBar
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.data.workout.MuscleGroup
import com.daybook.app.ui.workout.beast.BeastTints
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.IconButtonSize
import com.daybook.app.ui.theme.Spacing
import com.daybook.app.ui.workout.beast.muscleTint

/**
 * A6c (§3.7.5) — create/edit a routine. The exercise picker (§3.6.6) sets
 * `"picked_exercise_id"` on the PREVIOUS back-stack entry's `SavedStateHandle` and pops;
 * [RoutineEditViewModel] observes its OWN injected `SavedStateHandle` for that key (Compose
 * Navigation scopes a `hiltViewModel()` to its `NavBackStackEntry`, so the two are the same
 * handle) — this composable needs no `NavController` reference at all.
 */
@Composable
fun RoutineEditScreen(
    onNavigateBack: () -> Unit,
    onPickExercise: () -> Unit,
    onEditWithAi: (routineId: String) -> Unit = {},
    viewModel: RoutineEditViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val weightUnit by viewModel.weightUnit.collectAsStateWithLifecycle()
    var overflowFor by remember { mutableStateOf<RoutineExerciseDraft?>(null) }
    var targetsFor by remember { mutableStateOf<RoutineExerciseDraft?>(null) }
    val swap by viewModel.swap.collectAsStateWithLifecycle()
    // After "Edit with AI" the routine in the DB may have changed; re-read it when we come back.
    var awaitingAi by remember { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        if (awaitingAi) { awaitingAi = false; viewModel.reload() }
    }

    // §2.11 fix — `if (state.done) onNavigateBack()` used to run directly in the composable body,
    // which re-runs on every recomposition while `state.done` stays true; two recompositions
    // between the flip and the screen actually leaving the back stack could pop two entries.
    LaunchedEffect(state.done) { if (state.done) onNavigateBack() }

    Box(Modifier.fillMaxSize().background(com.daybook.app.ui.workout.beast.BeastPalette.groundBrush())) {
        Column(Modifier.fillMaxSize()) {
            BeastScreenHero(
                title = if (state.isEdit) "Edit routine" else "New routine",
                eyebrow = "Routine builder",
                onBack = onNavigateBack,
                stats = listOf(
                    state.exercises.size.toString() to "Exercises",
                    state.exercises.sumOf { it.targetSets ?: 0 }.toString() to "Target sets"
                )
            )
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            val drag = com.daybook.app.ui.components.rememberDragReorder(
                keys = state.exercises.map { it.id }, listState = listState
            ) { from, to -> viewModel.moveExercise(from, to) }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(horizontal = Spacing.screenH),
                contentPadding = PaddingValues(bottom = 140.dp)
            ) {
                item {
                    Spacer(Modifier.height(16.dp))
                    DaybookTextField(value = state.name, onValueChange = viewModel::setName, label = "Name", placeholder = "e.g. Push day")
                    Spacer(Modifier.height(12.dp))
                    DaybookTextField(
                        value = state.notes, onValueChange = viewModel::setNotes, label = "Notes",
                        placeholder = "Anything to remember about this routine", singleLine = false, minLines = 2
                    )
                    Spacer(Modifier.height(16.dp))
                    com.daybook.app.ui.workout.beast.BeastSectionLabel("Exercises", trailing = "${state.exercises.size}")
                }
                if (state.exercises.isEmpty()) {
                    item {
                        BeastEmptyState(
                            icon = com.daybook.app.ui.icons.ModeIcons.Dumbbell.bold,
                            title = "No exercises yet",
                            body = "Add the exercises you do in this routine, in the order you do them."
                        )
                    }
                } else {
                    itemsIndexed(state.exercises, key = { _, it -> it.id }) { index, draft ->
                        val (name, mode, muscle) = state.exerciseNames[draft.exerciseId]
                            ?: Triple("Exercise", "WEIGHT_REPS", MuscleGroup.OTHER)
                        RoutineExerciseRow(
                            draft = draft,
                            name = name,
                            trackingMode = mode,
                            muscle = muscle,
                            weightUnit = weightUnit,
                            drag = if (state.exercises.size > 1) drag else null,
                            onClick = { targetsFor = draft },
                            onOverflow = { overflowFor = draft },
                            dragKey = draft.id
                        )
                    }
                }
                item {
                    GhostButton(text = "+ Add exercise", onClick = onPickExercise, modifier = Modifier.fillMaxWidth())
                    val aiRoutineId = viewModel.editingRoutineId
                    if (aiRoutineId != null) {
                        Spacer(Modifier.height(8.dp))
                        GhostButton(
                            text = "Edit with AI",
                            onClick = { viewModel.saveThen { awaitingAi = true; onEditWithAi(aiRoutineId) } },
                            enabled = state.name.isNotBlank() && !state.busy,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
        BeastStickyBar(modifier = Modifier.align(Alignment.BottomCenter).imePadding()) {
            if (state.rejectedMessage != null) {
                Text(state.rejectedMessage!!, style = DaybookText.Caption, color = DaybookColors.Danger)
                Spacer(Modifier.height(8.dp))
            }
            com.daybook.app.ui.workout.BeastActionButton(
                text = "Save routine",
                onClick = viewModel::save,
                enabled = state.name.isNotBlank() && !state.busy
            )
        }
    }

    val overflowTarget = overflowFor
    BottomSheetMenu(
        visible = overflowTarget != null,
        onDismiss = { overflowFor = null },
        actions = listOfNotNull(
            overflowTarget?.let { SheetAction(Icons.Filled.MoreVert, "Set targets") { targetsFor = it; overflowFor = null } },
            overflowTarget?.let { SheetAction(Icons.Filled.MoreVert, "Suggest swap") { viewModel.suggestSwap(it.id); overflowFor = null } },
            overflowTarget?.let { SheetAction(Icons.Filled.MoreVert, "Remove", destructive = true) { viewModel.removeExercise(it.id); overflowFor = null } }
        )
    )

    swap?.let { sw -> SwapDialog(sw, viewModel) }

    val target = targetsFor
    if (target != null) {
        val trackingMode = state.exerciseNames[target.exerciseId]?.second ?: "WEIGHT_REPS"
        RoutineTargetSheet(
            visible = true,
            draft = target,
            trackingMode = trackingMode,
            weightUnit = weightUnit,
            onDone = { updated -> viewModel.setTargets(target.id, updated); targetsFor = null },
            onDismiss = { targetsFor = null }
        )
    }
}

@Composable
private fun RoutineExerciseRow(
    draft: RoutineExerciseDraft,
    name: String,
    trackingMode: String,
    muscle: MuscleGroup,
    weightUnit: WeightUnit,
    drag: com.daybook.app.ui.components.DragReorderState<String>?,
    onClick: () -> Unit,
    onOverflow: () -> Unit,
    dragKey: String
) {
    val tint = muscleTint(muscle)
    com.daybook.app.ui.workout.beast.BeastAccentCard(
        hue = tint.accent, onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
            .let { if (drag != null) it.dragItem(drag, dragKey) else it }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            if (drag != null) {
                com.daybook.app.ui.components.DragHandle(drag, dragKey, tint = tint.onFillMuted)
            }
            Column(Modifier.weight(1f)) {
                Text(name, style = DaybookText.CardTitle.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold), color = tint.onFill, maxLines = 1)
                val summary = targetSummary(
                    draft.targetSets, draft.targetReps, draft.targetWeightKg,
                    draft.targetDurationSeconds, draft.targetDistanceMeters, trackingMode, weightUnit
                )
                Text(summary, style = DaybookText.Caption, color = tint.onFillMuted)
            }
            CircleIconButton(icon = Icons.Filled.MoreVert, contentDescription = "More", onClick = onOverflow)
        }
    }
}

@Composable
private fun SwapDialog(sw: RoutineEditViewModel.SwapState, vm: RoutineEditViewModel) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = vm::dismissSwap,
        title = { Text("Swap ${sw.exerciseName}") },
        text = {
            Column {
                when {
                    sw.loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.CircularProgressIndicator(Modifier.width(24.dp).height(24.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Finding alternatives for the same muscle...", style = DaybookText.CardSubtitle)
                    }
                    sw.noKey -> Text("Add an AI key in Settings (AI Providers) to get suggestions.", style = DaybookText.CardSubtitle)
                    sw.needsNotice -> Text(
                        "The exercise name, its muscle and the names of exercises in this routine and your library are sent to your AI provider using your own API key.",
                        style = DaybookText.CardSubtitle
                    )
                    sw.error != null -> Text(sw.error, style = DaybookText.CardSubtitle, color = DaybookColors.Danger)
                    else -> sw.suggestions.forEach { sug ->
                        androidx.compose.material3.TextButton(onClick = { vm.applySwap(sw.draftId, sug) }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(sug.name, style = DaybookText.CardTitle)
                                val sub = (if (sug.match == null) "New exercise" else "In your library") + (sug.reason?.let { " - $it" } ?: "")
                                Text(sub, style = DaybookText.Caption, color = DaybookColors.TextMuted)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            when {
                sw.needsNotice -> androidx.compose.material3.TextButton(onClick = vm::acknowledgeSwapNotice) { Text("Continue") }
                sw.error != null -> androidx.compose.material3.TextButton(onClick = { vm.suggestSwap(sw.draftId) }) { Text("Try again") }
            }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = vm::dismissSwap) { Text("Close") } }
    )
}
