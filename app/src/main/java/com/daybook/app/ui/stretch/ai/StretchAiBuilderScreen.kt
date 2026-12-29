package com.daybook.app.ui.stretch.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import com.daybook.app.ui.components.DragHandle
import com.daybook.app.ui.components.DragReorderState
import com.daybook.app.ui.components.dragItem
import com.daybook.app.ui.components.rememberDragReorder
import com.daybook.app.ui.workout.ai.AiGoalIcons
import com.daybook.app.ui.workout.ai.BriefSummaryCard
import com.daybook.app.ui.workout.ai.BuilderActionBar
import com.daybook.app.ui.workout.ai.BuilderStep
import com.daybook.app.ui.workout.ai.GoalCards
import com.daybook.app.ui.workout.ai.GoalOption
import com.daybook.app.ui.workout.ai.SegmentedPicker
import com.daybook.app.ui.workout.ai.StatusBadge
import com.daybook.app.ui.workout.ai.StepperCard
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import com.daybook.app.ui.stretch.SlotDragState
import com.daybook.app.ui.theme.IconButtonSize
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daybook.app.data.ai.AiProviderId
import com.daybook.app.data.ai.routine.StretchPreviewItem
import com.daybook.app.data.ai.routine.StretchGoalRequest
import com.daybook.app.data.ai.routine.StretchMergeMode
import com.daybook.app.ui.components.ChipSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import com.daybook.app.ui.workout.BeastActionButton
import com.daybook.app.ui.workout.ai.ChipFlow
import com.daybook.app.ui.workout.beast.BeastAccentCard
import com.daybook.app.ui.workout.beast.BeastChipBar
import com.daybook.app.ui.workout.beast.BeastPalette
import com.daybook.app.ui.workout.beast.BeastStickyBar
import com.daybook.app.ui.components.BackHeader
import com.daybook.app.ui.components.AiErrorCard
import com.daybook.app.ui.components.AiWorkingPanel
import com.daybook.app.ui.components.staggeredEnter
import com.daybook.app.ui.components.CircleIconButton
import com.daybook.app.ui.components.DaybookChip
import com.daybook.app.ui.components.DaybookTextField
import com.daybook.app.ui.components.EmptyState
import com.daybook.app.ui.components.GhostButton
import com.daybook.app.ui.components.PrimaryButton
import com.daybook.app.ui.components.SectionHeader
import com.daybook.app.ui.workout.beast.BeastCard
import com.daybook.app.ui.components.StickySaveBar
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.stretch.StretchLogic
import com.daybook.app.ui.workout.beast.BeastTints
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.Spacing
import com.daybook.app.ui.workout.ai.BuilderPhase

/** Paste a stretch routine -> (chat) -> editable preview -> Save. Twin of the workout AI builder. */
@Composable
fun StretchAiBuilderScreen(
    onNavigateBack: () -> Unit,
    onOpenAiProviders: () -> Unit,
    viewModel: StretchAiBuilderViewModel = hiltViewModel()
) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val work by viewModel.work.collectAsStateWithLifecycle()
    LaunchedEffect(s.phase) { if (s.phase == BuilderPhase.SAVED) onNavigateBack() }

    Box(Modifier.fillMaxSize().background(BeastPalette.groundBrush())) {
        Column(Modifier.fillMaxSize()) {
            com.daybook.app.ui.workout.BeastScreenHero(
                title = if (s.phase == BuilderPhase.PREVIEW) "Review routine" else "Build with AI",
                eyebrow = "AI stretch builder",
                subtitle = when (s.phase) {
                    BuilderPhase.PREVIEW -> "Edit anything, then save"
                    BuilderPhase.CHAT -> "A few quick questions"
                    else -> null
                },
                onBack = onNavigateBack
            )
            when {
                s.providers.isEmpty() -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                    EmptyState(
                        icon = com.daybook.app.ui.icons.ModeIcons.Wave.bold,
                        title = "Add an AI key first",
                        body = "Build with AI uses your own API key. Add one in Settings, then come back and paste your stretch routine.",
                        actionLabel = "Open AI Providers",
                        onAction = onOpenAiProviders
                    )
                }
                s.phase == BuilderPhase.WORKING -> AiWorkingPanel(work = work, noun = "routine", onCancel = viewModel::cancel)
                s.phase == BuilderPhase.CHAT -> ChatState(s, viewModel, onOpenAiProviders)
                s.phase == BuilderPhase.PREVIEW -> PreviewState(s, viewModel, onOpenAiProviders)
                else -> InputState(s, viewModel, onOpenAiProviders)
            }
        }
    }
}

private val EXAMPLES = listOf(
    "Morning mobility" to "Morning mobility: neck rolls 30s, cat-cow 45s, hamstring stretch 2x30s each leg, child's pose 60s",
    "Desk break" to "Desk break: chest opener 30s, wrist stretches 20s each, seated spinal twist 30s each side, neck stretch 30s each side",
    "Yoga flow" to "Yoga flow: child's pose 45s, cat-cow 45s, downward dog 45s, pigeon pose 60s each side, savasana 2 min",
    "Bedtime" to "Bedtime wind-down: legs up the wall 2 min, lying twist 45s each side, deep breathing 60s",
)

private val GOAL_OPTIONS = listOf(
    GoalOption("Desk neck and back relief", AiGoalIcons.sparkle, "Desk relief", "Neck, shoulders and back after long sitting"),
    GoalOption("Post-run legs", AiGoalIcons.bolt, "Post-run legs", "Calves, quads and hamstrings after cardio"),
    GoalOption("Full-body wind-down", AiGoalIcons.heart, "Full-body wind-down", "Slow, calming sequence for the evening"),
    GoalOption("Yoga flow", AiGoalIcons.mobility, "Yoga flow", "Linked poses that move with your breath"),
    GoalOption("Pre-workout warm-up", AiGoalIcons.endurance, "Pre-workout warm-up", "Short dynamic prep before training"),
)

@Composable
private fun InputState(s: StretchBuilderUiState, vm: StretchAiBuilderViewModel, onOpenAiProviders: () -> Unit) {
    val goal = s.goalMode
    val goalTitle = GOAL_OPTIONS.firstOrNull { it.key == s.goal }?.title
    val summary = listOfNotNull(goalTitle, s.intensity.takeIf { it.isNotBlank() }, "${s.minutes} min").joinToString(" \u00B7 ")
    val hint = when {
        !s.noticeAcknowledged -> "Tap Got it on the privacy note to continue."
        s.model.isBlank() -> "Set a model for this provider in Settings."
        goal -> "Pick a goal or focus area, or add exercises or a note."
        else -> "Paste a routine first."
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = Spacing.screenH, end = Spacing.screenH, top = Spacing.lg, bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            item {
                SegmentedPicker(
                    options = listOf(true to "Guided builder", false to "Paste a routine"),
                    selected = goal, onSelect = vm::setGoalMode
                )
                Spacer(Modifier.height(Spacing.md))
            }
            if (goal) {
                item {
                    BuilderStep(1, "Goal", Modifier.staggeredEnter(0), hint = "What is this routine for?") {
                        GoalCards(GOAL_OPTIONS, s.goal.takeIf { it.isNotBlank() }, { g -> vm.setGoal(if (s.goal == g) "" else g) })
                    }
                }
                item {
                    BuilderStep(
                        2, "Focus areas", Modifier.staggeredEnter(1), hint = "Optional",
                        count = if (s.focus.isEmpty()) null else "${s.focus.size} selected"
                    ) { ChipFlow(StretchGoalRequest.FOCUS.map { it to it }, { it in s.focus }, vm::toggleFocus) }
                }
                item {
                    BuilderStep(3, "Intensity", Modifier.staggeredEnter(2)) {
                        SegmentedPicker(StretchGoalRequest.INTENSITY.map { it to it }, s.intensity, vm::setIntensity)
                    }
                }
                item {
                    BuilderStep(4, "Time", Modifier.staggeredEnter(3)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            StepperCard(
                                "Duration", "${s.minutes} min",
                                onMinus = { vm.setMinutes(s.minutes - if (s.minutes > 10) 5 else 1) },
                                onPlus = { vm.setMinutes(s.minutes + if (s.minutes >= 10) 5 else 1) }
                            )
                            Text("Hold time per stretch (optional)", style = DaybookText.Caption, color = com.daybook.app.ui.workout.beast.LocalBeastSurface.current.muted)
                            SegmentedPicker(
                                StretchGoalRequest.HOLDS.map { it to it.substringBefore(" (").replace("Extra long", "XL") },
                                s.hold.takeIf { it.isNotBlank() }, { h -> vm.setHold(if (s.hold == h) "" else h) }
                            )
                        }
                    }
                }
                item {
                    BuilderStep(5, "Your exercises", Modifier.staggeredEnter(4), hint = "Optional") {
                        DaybookTextField(
                            value = s.exercises, onValueChange = vm::setExercises, label = null,
                            placeholder = "e.g. bird dog, plank, cat-cow, child's pose", singleLine = false, minLines = 2
                        )
                    }
                }
                item {
                    BuilderStep(6, "Routines to create", Modifier.staggeredEnter(5), hint = "Auto reads the count from your notes") {
                        StepperCard(
                            "Routines", if (s.routineCount == 0) "Auto" else "${s.routineCount}",
                            onMinus = { vm.setRoutineCount(s.routineCount - 1) },
                            onPlus = { vm.setRoutineCount(s.routineCount + 1) }
                        )
                    }
                }
                item {
                    BuilderStep(7, "Notes or your plan", Modifier.staggeredEnter(6), hint = "Days, times per week, limits, tight spots", last = true) {
                        DaybookTextField(
                            value = s.notes, onValueChange = vm::setNotes, label = null,
                            placeholder = "e.g. 5 days free, repeat twice a week, 15 min each, give me 3 routines", singleLine = false, minLines = 3
                        )
                    }
                }
                item {
                    BriefSummaryCard(
                        listOfNotNull(
                            goalTitle?.let { "Goal" to it },
                            s.focus.takeIf { it.isNotEmpty() }?.let { "Focus" to it.joinToString(", ") },
                            "Intensity" to s.intensity,
                            "Duration" to "${s.minutes} min",
                            s.hold.takeIf { it.isNotBlank() }?.let { "Hold" to it.substringBefore(" (") },
                            s.exercises.takeIf { it.isNotBlank() }?.let { "Exercises" to it.take(80) },
                            s.routineCount.takeIf { it > 0 }?.let { "Routines" to "$it" },
                            s.notes.takeIf { it.isNotBlank() }?.let { "Notes" to it.take(80) },
                        )
                    )
                }
            } else {
                item {
                    BuilderStep(1, "Paste your routine", hint = "Any format works", last = true) {
                        DaybookTextField(
                            value = s.input, onValueChange = vm::setInput, label = null,
                            placeholder = "e.g. Morning: neck rolls 30s, hamstring stretch 2x30s each leg, child's pose 60s",
                            singleLine = false, minLines = 8
                        )
                    }
                }
                item {
                    Text("Try an example", style = DaybookText.Caption, color = com.daybook.app.ui.workout.beast.LocalBeastSurface.current.muted)
                    Spacer(Modifier.height(6.dp))
                    ChipFlow(EXAMPLES.map { (l, t) -> t to l }, { s.input == it }, vm::setInput)
                }
            }
            item { com.daybook.app.ui.components.AiProviderPicker(s.states, s.selectedProvider, vm::selectProvider, onOpenAiProviders) }
            item { StretchPrivacyNote(s.selectedProvider?.label?.substringBefore(" ("), s.noticeAcknowledged, vm::acknowledgeNotice, if (goal) "Your choices above" else "The text you paste") }
            s.error?.let { item { AiErrorCard(it, s.errorKind, s.errorDetail, if (s.errorDetail != null) vm::retryLast else null, vm::dismissError, vm::reset, onOpenAiProviders) } }
        }
        BuilderActionBar(
            summary = if (goal) summary else "Convert pasted text",
            cta = if (goal) "Build routine" else "Convert",
            enabled = vm.canStart(s), onClick = vm::start, hint = hint
        )
    }
}

/** Privacy row: collapsed to one line once accepted. Stretch wording (names of library stretches, not exercises). */
@Composable
private fun StretchPrivacyNote(providerLabel: String?, acknowledged: Boolean, onAck: () -> Unit, what: String) {
    var open by remember { mutableStateOf(!acknowledged) }
    BeastAccentCard(hue = BeastTints.SlateBlue.accent, modifier = Modifier.fillMaxWidth(), onClick = { open = !open }, contentPadding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Info, null, Modifier.padding(end = 10.dp))
            Text(
                if (acknowledged) "Sent to ${providerLabel ?: "your AI provider"} with your key" else "Privacy: tap to read, then accept",
                Modifier.weight(1f), style = DaybookText.CardSubtitle
            )
        }
        androidx.compose.animation.AnimatedVisibility(visible = open || !acknowledged) {
            Column {
                Spacer(Modifier.height(6.dp))
                Text(
                    "$what and the names of stretches in your library are sent to ${providerLabel ?: "your AI provider"} " +
                        "using your own API key. Nothing else leaves your device.",
                    style = DaybookText.Caption, color = DaybookColors.TextMuted
                )
                if (!acknowledged) {
                    Spacer(Modifier.height(8.dp))
                    GhostButton(text = "Got it", onClick = onAck, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun ChatState(s: StretchBuilderUiState, vm: StretchAiBuilderViewModel, onOpenAiProviders: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = Spacing.screenH, vertical = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            items(s.chat) { line ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (line.fromUser) Arrangement.End else Arrangement.Start) {
                    BeastCard(
                        tint = if (line.fromUser) BeastTints.Mint else BeastTints.Lavender,
                        modifier = Modifier.fillMaxWidth(0.88f).semantics {
                            contentDescription = (if (line.fromUser) "You: " else "AI: ") + line.text
                        },
                        contentPadding = Spacing.md
                    ) { Text(line.text, style = DaybookText.CardSubtitle) }
                }
            }
            s.error?.let { item { AiErrorCard(it, s.errorKind, s.errorDetail, if (s.errorDetail != null) vm::retryLast else null, vm::dismissError, vm::reset, onOpenAiProviders) } }
        }
        Column(Modifier.padding(horizontal = Spacing.screenH, vertical = Spacing.sm)) {
            DaybookTextField(value = s.answer, onValueChange = vm::setAnswer, label = null, placeholder = "Your answer", singleLine = false)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton(text = "Start over", onClick = vm::reset, modifier = Modifier.weight(1f))
                PrimaryButton(text = "Send", onClick = vm::sendAnswer, enabled = s.answer.isNotBlank(), modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PreviewState(s: StretchBuilderUiState, vm: StretchAiBuilderViewModel, onOpenAiProviders: () -> Unit) {
    val preview = s.preview ?: return
    var expanded by remember { mutableStateOf<String?>(null) }
    var renameFor by remember { mutableStateOf<StretchPreviewItem?>(null) }
    var changeText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val drag = rememberDragReorder(keys = preview.items.map { it.key }, listState = listState) { from, to -> vm.moveItemTo(from, to) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().imePadding()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = Spacing.screenH, end = Spacing.screenH, top = Spacing.lg, bottom = Spacing.xl),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                if (s.previews.size > 1) {
                    item {
                        com.daybook.app.ui.workout.beast.BeastSectionLabel("Routines", trailing = "${s.previews.size}")
                        Spacer(Modifier.height(6.dp))
                        ChipFlow(s.previews.mapIndexed { i, p -> i to p.name.ifBlank { "Routine ${i + 1}" } }, { it == s.active }, vm::selectRoutine)
                        Spacer(Modifier.height(6.dp))
                        GhostButton(text = "Remove this routine", onClick = { vm.removeRoutine(s.active) }, modifier = Modifier.fillMaxWidth())
                    }
                }
                item { DaybookTextField(value = preview.name, onValueChange = vm::setRoutineName, label = "Routine name") }
                item {
                    NumberField("Prep before each stretch (s)", preview.prepSeconds, "prep", Modifier.fillMaxWidth()) { v ->
                        vm.setPrep(v ?: 0)
                    }
                }
                item {
                    Text("Nothing is saved yet. Edit anything, then tap Save.", style = DaybookText.Caption, color = DaybookColors.TextMuted)
                }
                if (preview.warnings.isNotEmpty()) {
                    item {
                        Text(preview.warnings.joinToString("\n") { "- $it" }, style = DaybookText.Caption, color = DaybookColors.TextMuted)
                    }
                }
                item { com.daybook.app.ui.workout.beast.BeastSectionLabel("Stretches", trailing = "${preview.items.size}") }
                item {
                    Text(
                        if (preview.mode == StretchMergeMode.LEGACY) "Stretches already in your library keep their saved hold time." + (if (preview.items.size > 1) " Drag the grip to reorder." else "")
                        else "Hold times you set here also update those stretches in your library." + (if (preview.items.size > 1) " Drag the grip to reorder." else ""),
                        style = DaybookText.Caption, color = DaybookColors.TextMuted
                    )
                }
                if (preview.items.isEmpty()) {
                    item { Text("All stretches removed. Tap Discard to start over.", style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted) }
                }
                itemsIndexed(preview.items, key = { _, it -> it.key }) { index, item ->
                    PreviewRow(
                        item = item, expanded = expanded == item.key, holdEditable = preview.mode != StretchMergeMode.LEGACY || item.isNew,
                        onNudge = { vm.nudgeHold(item.key, it) },
                        modifier = Modifier.staggeredEnter(index).animateItem(),
                        drag = drag, canDrag = preview.items.size > 1,
                        onToggle = { expanded = if (expanded == item.key) null else item.key },
                        onRemove = {
                            val at = preview.items.indexOfFirst { it.key == item.key }
                            vm.removeItem(item.key)
                            scope.launch {
                                snackbar.currentSnackbarData?.dismiss()
                                val r = snackbar.showSnackbar("Removed ${item.stretch.name}", actionLabel = "Undo", duration = SnackbarDuration.Short)
                                if (r == SnackbarResult.ActionPerformed) vm.insertItem(at, item)
                            }
                        },
                        onRename = { renameFor = item }
                    )
                }
                item {
                    Spacer(Modifier.height(Spacing.sm))
                    BuilderStep(1, "Ask the AI for a change", hint = "Optional", last = true) {
                        DaybookTextField(
                            value = changeText, onValueChange = { changeText = it }, label = null,
                            placeholder = "e.g. hold every stretch 45 seconds", singleLine = false
                        )
                        Spacer(Modifier.height(6.dp))
                        GhostButton(
                            text = "Send change request",
                            onClick = { vm.requestChange(changeText); changeText = "" },
                            enabled = changeText.isNotBlank(), modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                s.error?.let { item { AiErrorCard(it, s.errorKind, s.errorDetail, if (s.errorDetail != null) vm::retryLast else null, vm::dismissError, vm::reset, onOpenAiProviders) } }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
        }
        BeastStickyBar {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton(text = "Discard", onClick = vm::reset, modifier = Modifier.weight(1f))
                BeastActionButton(
                    text = if (s.previews.size > 1) "Save ${s.previews.count { it.canSave }} routines" else "Save routine",
                    onClick = vm::save, enabled = s.previews.any { it.canSave } && !s.saving,
                    loading = s.saving, modifier = Modifier.weight(1f)
                )
            }
        }
    }
    renameFor?.let { target ->
        var text by remember(target.key) { mutableStateOf(target.stretch.name) }
        AlertDialog(
            onDismissRequest = { renameFor = null },
            title = { Text("Rename stretch") },
            text = {
                Column {
                    DaybookTextField(value = text, onValueChange = { text = it }, label = "Stretch name")
                    Spacer(Modifier.height(6.dp))
                    Text("It is matched to your library again after renaming.", style = DaybookText.Caption, color = DaybookColors.TextMuted)
                }
            },
            confirmButton = { TextButton(onClick = { vm.renameItem(target.key, text); renameFor = null }) { Text("Rename") } },
            dismissButton = { TextButton(onClick = { renameFor = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun PreviewRow(
    item: StretchPreviewItem, expanded: Boolean, holdEditable: Boolean, onNudge: (Int) -> Unit,
    modifier: Modifier, drag: DragReorderState<String>, canDrag: Boolean,
    onToggle: () -> Unit, onRemove: () -> Unit, onRename: () -> Unit
) {
    val name = item.stretch.name
    val surf = com.daybook.app.ui.workout.beast.LocalBeastSurface.current
    val hue = if (item.isNew) BeastTints.Butter.accent else BeastTints.Mint.accent
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)
    Row(
        modifier.dragItem(drag, item.key).fillMaxWidth().clip(shape).background(surf.cardBottom, shape)
            .border(1.dp, hue.copy(alpha = 0.28f), shape).height(androidx.compose.foundation.layout.IntrinsicSize.Min)
    ) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(hue.copy(alpha = 0.55f)))
        Column(Modifier.weight(1f).clickable(onClick = onToggle).padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (canDrag) DragHandle(drag, item.key, tint = surf.muted) else Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, style = DaybookText.CardTitle.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold), color = surf.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 3.dp)) {
                        StatusBadge(if (item.isNew) "New" else "In library", hue)
                        Text(
                            (if (holdEditable) StretchLogic.formatDurationLabel(item.stretch.durationSeconds) else "") +
                                (item.stretch.repeats?.let { (if (holdEditable) " \u00B7 " else "") + it } ?: ""),
                            style = DaybookText.Caption, color = surf.muted, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                CircleIconButton(Icons.Filled.Close, "Remove $name", onRemove, size = IconButtonSize.Sm.dp)
            }
            item.stretch.notes?.let {
                Text(it, Modifier.padding(start = 12.dp, top = 4.dp), style = DaybookText.Caption, color = surf.muted, maxLines = if (expanded) 4 else 1, overflow = TextOverflow.Ellipsis)
            }
            androidx.compose.animation.AnimatedVisibility(visible = expanded) {
                Column(Modifier.padding(start = 12.dp, top = 8.dp)) {
                    if (holdEditable) {
                        HoldStepper(item.stretch.durationSeconds, onNudge)
                        Spacer(Modifier.height(8.dp))
                    }
                    GhostButton(text = "Swap or rename", onClick = onRename, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun NumberField(label: String, value: Int?, resetKey: String, modifier: Modifier, onCommit: (Int?) -> Unit) {
    var text by remember(resetKey) { mutableStateOf(value?.toString().orEmpty()) }
    DaybookTextField(
        value = text,
        onValueChange = { t -> val d = t.filter(Char::isDigit).take(4); text = d; onCommit(d.toIntOrNull()) },
        label = label, modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
    )
}

/** Hold time -/+ in 5 s steps (1 s steps below 10 s). */
@Composable
internal fun HoldStepper(seconds: Int, onNudge: (Int) -> Unit) {
    val step = if (seconds <= 10) 1 else 5
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Hold", style = DaybookText.Caption, color = DaybookColors.TextMuted)
        GhostButton(text = "-$step s", onClick = { onNudge(-step) }, enabled = seconds > 1)
        Text(StretchLogic.formatDurationLabel(seconds), style = DaybookText.CardTitle)
        GhostButton(text = "+$step s", onClick = { onNudge(step) })
    }
}
