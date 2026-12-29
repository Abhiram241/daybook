package com.daybook.app.ui.workout.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.itemsIndexed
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
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daybook.app.R
import com.daybook.app.data.ai.AiProviderId
import com.daybook.app.data.ai.routine.PreviewItem
import com.daybook.app.data.ai.routine.RoutineBrief
import com.daybook.app.data.workout.WeightUnit
import com.daybook.app.data.workout.kgToLb
import com.daybook.app.data.workout.lbToKg
import com.daybook.app.ui.components.BackHeader
import com.daybook.app.ui.components.AiErrorCard
import com.daybook.app.ui.components.AiWorkingPanel
import com.daybook.app.ui.components.staggeredEnter
import com.daybook.app.ui.components.CircleIconButton
import com.daybook.app.ui.workout.BeastChip
import com.daybook.app.ui.components.DaybookTextField
import com.daybook.app.ui.components.EmptyState
import com.daybook.app.ui.components.GhostButton
import com.daybook.app.ui.workout.BeastActionButton
import com.daybook.app.ui.components.SectionHeader
import com.daybook.app.ui.workout.beast.BeastCard
import com.daybook.app.ui.workout.beast.BeastStickyBar
import com.daybook.app.ui.workout.beast.BeastTints
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.Spacing

/** AI_ROUTINE_BUILDER_PLAN.md §8 — paste -> (chat) -> editable preview -> Save. */
@Composable
fun AiRoutineBuilderScreen(
    onNavigateBack: () -> Unit,
    onOpenAiProviders: () -> Unit,
    viewModel: AiRoutineBuilderViewModel = hiltViewModel()
) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val work by viewModel.work.collectAsStateWithLifecycle()
    LaunchedEffect(s.phase) { if (s.phase == BuilderPhase.SAVED) onNavigateBack() }

    Box(Modifier.fillMaxSize().background(com.daybook.app.ui.workout.beast.BeastPalette.groundBrush())) {
        Column(Modifier.fillMaxSize()) {
            com.daybook.app.ui.workout.BeastScreenHero(
                title = if (s.phase == BuilderPhase.PREVIEW) "Review routine" else "Build with AI",
                eyebrow = "AI routine builder",
                subtitle = when (s.phase) {
                    BuilderPhase.PREVIEW -> "Edit anything, then save"
                    BuilderPhase.CHAT -> "A few quick questions"
                    else -> null
                },
                onBack = onNavigateBack
            )
            when {
                s.providers.isEmpty() -> NoKeyState(onOpenAiProviders)
                s.phase == BuilderPhase.WORKING -> WorkingState(work, onCancel = viewModel::cancel)
                s.phase == BuilderPhase.CHAT -> ChatState(s, viewModel, onOpenAiProviders)
                s.phase == BuilderPhase.PREVIEW -> PreviewState(s, viewModel, onOpenAiProviders)
                else -> InputState(s, viewModel, onOpenAiProviders)
            }
        }
    }
}

@Composable
private fun NoKeyState(onOpenAiProviders: () -> Unit) {
    val icon: ImageVector = ImageVector.vectorResource(id = R.drawable.ic_workout)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        com.daybook.app.ui.workout.BeastEmptyState(
            icon = com.daybook.app.ui.icons.ModeIcons.Sparkles.bold,
            title = "Add an AI key first",
            body = "Build with AI uses your own API key. Add one in Settings, then come back and paste your routine.",
            actionLabel = "Open AI Providers",
            onAction = onOpenAiProviders
        )
    }
}

@Composable
private fun WorkingState(work: com.daybook.app.data.ai.AiWorkState, onCancel: () -> Unit) {
    AiWorkingPanel(work = work, noun = "routine", onCancel = onCancel)
}

private val GOAL_OPTIONS = listOf(
    GoalOption("Strength", AiGoalIcons.strength, "Strength", "Heavy compound lifts, low reps, long rests"),
    GoalOption("Hypertrophy", AiGoalIcons.hypertrophy, "Hypertrophy", "Muscle size: moderate weight, 8-12 reps"),
    GoalOption("Fat loss", AiGoalIcons.fatLoss, "Fat loss", "Higher volume, short rests, big calorie burn"),
    GoalOption("Endurance", AiGoalIcons.endurance, "Endurance", "Lighter loads, high reps, steady pace"),
    GoalOption("Mobility", AiGoalIcons.mobility, "Mobility", "Controlled range of motion and joint health"),
)

@Composable
private fun InputState(s: BuilderUiState, vm: AiRoutineBuilderViewModel, onOpenAiProviders: () -> Unit) {
    val describe = s.mode == BuilderMode.DESCRIBE
    val b = s.brief
    val summary = listOfNotNull(
        b.goal.takeIf { it.isNotBlank() }, b.level.takeIf { it.isNotBlank() },
        b.minutes?.let { "$it min" }, b.daysPerWeek?.let { "$it d/wk" }
    ).joinToString(" \u00B7 ")
    val canStart = vm.canStart(s)
    val hint = when {
        !s.noticeAcknowledged -> "Tap Got it on the privacy note to continue."
        s.model.isBlank() -> "Set a model for this provider in Settings."
        describe -> "Pick a goal, a focus muscle or add a note."
        else -> "Paste a routine first."
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = Spacing.screenH, end = Spacing.screenH, top = Spacing.lg, bottom = Spacing.xl
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            item {
                SegmentedPicker(
                    options = listOf(BuilderMode.DESCRIBE to "Guided builder", BuilderMode.PASTE to "Paste a routine"),
                    selected = s.mode, onSelect = vm::setMode
                )
                Spacer(Modifier.height(Spacing.md))
            }
            if (describe) {
                item {
                    BuilderStep(1, "Goal", Modifier.staggeredEnter(0), hint = "What should this routine train?") {
                        GoalCards(GOAL_OPTIONS, b.goal.takeIf { it.isNotBlank() }, { g -> vm.setBrief { x -> x.copy(goal = if (x.goal == g) "" else g) } })
                    }
                }
                item {
                    BuilderStep(2, "Experience", Modifier.staggeredEnter(1)) {
                        SegmentedPicker(RoutineBrief.LEVELS.map { it to it }, b.level.takeIf { it.isNotBlank() }, { v -> vm.setBrief { x -> x.copy(level = if (x.level == v) "" else v) } })
                    }
                }
                item {
                    BuilderStep(
                        3, "Equipment", Modifier.staggeredEnter(2), hint = "Leave empty for anything",
                        count = if (b.equipment.isEmpty()) null else "${b.equipment.size} selected"
                    ) {
                        ChipFlow(RoutineBrief.EQUIPMENT.map { it to it }, { it in b.equipment }, { e ->
                            vm.setBrief { x -> x.copy(equipment = if (e in x.equipment) x.equipment - e else x.equipment + e) }
                        })
                    }
                }
                item {
                    BuilderStep(4, "Schedule", Modifier.staggeredEnter(3)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            StepperCard(
                                "Days per week", b.daysPerWeek?.toString() ?: "Any",
                                onMinus = { vm.setBrief { x -> x.copy(daysPerWeek = ((x.daysPerWeek ?: 3) - 1).takeIf { it >= RoutineBrief.DAYS_RANGE.first }) } },
                                onPlus = { vm.setBrief { x -> x.copy(daysPerWeek = ((x.daysPerWeek ?: 2) + 1).coerceAtMost(RoutineBrief.DAYS_RANGE.last)) } }
                            )
                            StepperCard(
                                "Session length", b.minutes?.let { "$it min" } ?: "Any",
                                onMinus = { vm.setBrief { x -> x.copy(minutes = ((x.minutes ?: 50) - RoutineBrief.MINUTES_STEP).takeIf { it >= RoutineBrief.MINUTES_RANGE.first }) } },
                                onPlus = { vm.setBrief { x -> x.copy(minutes = ((x.minutes ?: 40) + RoutineBrief.MINUTES_STEP).coerceAtMost(RoutineBrief.MINUTES_RANGE.last)) } }
                            )
                        }
                    }
                }
                item {
                    BuilderStep(
                        5, "Focus muscles", Modifier.staggeredEnter(4), hint = "Optional",
                        count = if (b.focusMuscles.isEmpty()) null else "${b.focusMuscles.size} selected"
                    ) {
                        ChipFlow(RoutineBrief.MUSCLES.map { it to it }, { it in b.focusMuscles }, { m ->
                            vm.setBrief { x -> x.copy(focusMuscles = if (m in x.focusMuscles) x.focusMuscles - m else x.focusMuscles + m) }
                        })
                    }
                }
                item {
                    BuilderStep(6, "Notes", Modifier.staggeredEnter(5), hint = "Injuries, likes, limits", last = true) {
                        DaybookTextField(
                            value = b.freeText, onValueChange = { t -> vm.setBrief { it.copy(freeText = t.take(600)) } },
                            label = null, placeholder = "e.g. sore left shoulder, no jumping, love dips",
                            singleLine = false, minLines = 3
                        )
                    }
                }
                item {
                    BriefSummaryCard(
                        listOfNotNull(
                            b.goal.takeIf { it.isNotBlank() }?.let { "Goal" to it },
                            b.level.takeIf { it.isNotBlank() }?.let { "Experience" to it },
                            b.equipment.takeIf { it.isNotEmpty() }?.let { "Equipment" to it.joinToString(", ") },
                            b.daysPerWeek?.let { "Days" to "$it per week" },
                            b.minutes?.let { "Length" to "$it min" },
                            b.focusMuscles.takeIf { it.isNotEmpty() }?.let { "Focus" to it.joinToString(", ") },
                            b.freeText.takeIf { it.isNotBlank() }?.let { "Notes" to it.take(80) },
                        )
                    )
                }
            } else {
                item {
                    BuilderStep(1, "Paste your routine", hint = "Any format: plain text, a list, a screenshot's text", last = true) {
                        DaybookTextField(
                            value = s.input, onValueChange = vm::setInput, label = null,
                            placeholder = "e.g. Push day: bench press 4x8, incline dumbbell press 3x10... Stretch: hamstrings 2x30s",
                            singleLine = false, minLines = 8
                        )
                    }
                }
            }
            item { ProviderDropdown(s.providerStates, s.selectedProvider, vm::selectProvider, onOpenAiProviders) }
            item {
                PrivacyNote(
                    s.selectedProvider?.label, s.noticeAcknowledged, vm::acknowledgeNotice,
                    if (describe) "Your answers above" else "The text you paste"
                )
            }
            s.error?.let { item { AiErrorCard(it, s.errorKind, s.errorDetail, if (s.errorDetail != null) vm::retryLast else null, vm::dismissError, vm::reset, onOpenAiProviders) } }
        }
        BuilderActionBar(
            summary = if (describe) summary else "Convert pasted text",
            cta = if (describe) "Build routine" else "Convert",
            enabled = canStart, onClick = vm::start, hint = hint
        )
    }
}

@Composable
private fun ChatState(s: BuilderUiState, vm: AiRoutineBuilderViewModel, onOpenAiProviders: () -> Unit) {
    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Spacing.screenH, vertical = Spacing.lg),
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
                BeastActionButton(text = "Send", onClick = vm::sendAnswer, enabled = s.answer.isNotBlank(), modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PreviewState(s: BuilderUiState, vm: AiRoutineBuilderViewModel, onOpenAiProviders: () -> Unit) {
    val preview = s.preview ?: return
    var expanded by remember { mutableStateOf<String?>(null) }
    var renameFor by remember { mutableStateOf<PreviewItem?>(null) }
    var changeText by remember { mutableStateOf("") }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val drag = rememberDragReorder(keys = preview.items.map { it.key }, listState = listState) { from, to -> vm.moveItemTo(from, to) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val newCount = preview.items.count { it.isNew }
    Column(Modifier.fillMaxSize().imePadding()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = Spacing.screenH, end = Spacing.screenH, top = Spacing.lg, bottom = Spacing.xl
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                item { DaybookTextField(value = preview.name, onValueChange = vm::setRoutineName, label = "Routine name") }
                item {
                    Text(
                        "Nothing is saved yet. Edit anything, then tap Save." +
                            if (preview.items.size > 1) " Drag the grip to reorder." else "",
                        style = DaybookText.Caption, color = DaybookColors.TextMuted
                    )
                }
                item {
                    com.daybook.app.ui.workout.beast.BeastSectionLabel(
                        "Exercises",
                        trailing = "${preview.items.size}" + if (newCount > 0) " \u00B7 $newCount new" else ""
                    )
                }
                if (preview.items.isEmpty()) {
                    item { Text("All exercises removed. Tap Discard to start over.", style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted) }
                }
                itemsIndexed(preview.items, key = { _, it -> it.key }) { index, item ->
                    PreviewRow(
                        item = item, unit = s.weightUnit, expanded = expanded == item.key,
                        drag = drag, canDrag = preview.items.size > 1,
                        modifier = Modifier.staggeredEnter(index).animateItem(),
                        onToggle = { expanded = if (expanded == item.key) null else item.key },
                        onRemove = {
                            val at = preview.items.indexOfFirst { it.key == item.key }
                            vm.removeItem(item.key)
                            scope.launch {
                                snackbar.currentSnackbarData?.dismiss()
                                val r = snackbar.showSnackbar("Removed ${item.name}", actionLabel = "Undo", duration = SnackbarDuration.Short)
                                if (r == SnackbarResult.ActionPerformed) vm.insertItem(at, item)
                            }
                        },
                        onRename = { renameFor = item },
                        onEdit = { f -> vm.updateItem(item.key, f) }
                    )
                }
                item {
                    Spacer(Modifier.height(Spacing.sm))
                    BuilderStep(1, "Ask the AI for a change", hint = "Optional", last = true) {
                        DaybookTextField(
                            value = changeText, onValueChange = { changeText = it }, label = null,
                            placeholder = "e.g. make every exercise 3 sets", singleLine = false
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
        com.daybook.app.ui.workout.beast.BeastStickyBar {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton(text = "Discard", onClick = vm::reset, modifier = Modifier.weight(1f))
                BeastActionButton(
                    text = "Save routine", onClick = vm::save, enabled = preview.canSave && !s.saving,
                    loading = s.saving, modifier = Modifier.weight(1f)
                )
            }
        }
    }
    renameFor?.let { target ->
        var text by remember(target.key) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameFor = null },
            title = { Text("Rename exercise") },
            text = {
                Column {
                    DaybookTextField(value = text, onValueChange = { text = it }, label = "Exercise name")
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
    item: PreviewItem, unit: WeightUnit, expanded: Boolean,
    drag: DragReorderState<String>, canDrag: Boolean, modifier: Modifier,
    onToggle: () -> Unit, onRemove: () -> Unit, onRename: () -> Unit,
    onEdit: ((PreviewItem) -> PreviewItem) -> Unit
) {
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
                if (canDrag) DragHandle(drag, item.key, tint = surf.muted)
                else Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.name, style = DaybookText.CardTitle.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold),
                        color = surf.text, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 3.dp)) {
                        StatusBadge(if (item.isNew) "New" else "In library", hue)
                        Text(summary(item, unit), style = DaybookText.Caption, color = surf.muted)
                    }
                }
                CircleIconButton(Icons.Filled.Close, "Remove ${item.name}", onRemove, size = com.daybook.app.ui.theme.IconButtonSize.Sm.dp)
            }
            androidx.compose.animation.AnimatedVisibility(visible = expanded) {
                Column(Modifier.padding(start = 12.dp, top = 8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField("Sets", item.sets, item.key + "s", Modifier.weight(1f)) { v -> onEdit { it.copy(sets = v ?: it.sets) } }
                        if (item.trackingMode == "WEIGHT_REPS" || item.trackingMode == "REPS_ONLY") {
                            NumberField("Reps", item.reps, item.key + "r", Modifier.weight(1f)) { v -> onEdit { it.copy(reps = v) } }
                        }
                        if (item.trackingMode == "DURATION" || item.trackingMode == "DISTANCE_DURATION") {
                            NumberField("Seconds", item.durationSeconds, item.key + "d", Modifier.weight(1f)) { v -> onEdit { it.copy(durationSeconds = v?.coerceIn(5, 3600)) } }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (item.trackingMode == "WEIGHT_REPS") {
                            val shown = item.weightKg?.let { if (unit == WeightUnit.LB) kgToLb(it) else it }
                            DecimalField(if (unit == WeightUnit.LB) "Weight (lb)" else "Weight (kg)", shown, item.key + "w", Modifier.weight(1f)) { v ->
                                onEdit { it.copy(weightKg = v?.let { x -> (if (unit == WeightUnit.LB) lbToKg(x) else x).coerceIn(0f, 1000f) }) }
                            }
                        }
                        NumberField("Rest (s)", item.restSeconds, item.key + "t", Modifier.weight(1f)) { v -> onEdit { it.copy(restSeconds = v?.coerceIn(0, 600)) } }
                    }
                    Spacer(Modifier.height(8.dp))
                    GhostButton(text = "Rename", onClick = onRename, modifier = Modifier.fillMaxWidth())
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

@Composable
private fun DecimalField(label: String, value: Float?, resetKey: String, modifier: Modifier, onCommit: (Float?) -> Unit) {
    var text by remember(resetKey) { mutableStateOf(value?.let { fmt(it) }.orEmpty()) }
    DaybookTextField(
        value = text,
        onValueChange = { t ->
            val d = t.filter { it.isDigit() || it == '.' }.take(7); text = d; onCommit(d.toFloatOrNull())
        },
        label = label, modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    )
}

private fun fmt(f: Float): String = if (f % 1f == 0f) f.toInt().toString() else "%.1f".format(f)

private fun summary(i: PreviewItem, unit: WeightUnit): String = when (i.trackingMode) {
    "DURATION" -> "${i.sets} x ${i.durationSeconds ?: 0}s"
    "DISTANCE_DURATION" -> "${i.sets} sets" + (i.distanceMeters?.let { ", ${fmt(it)} m" } ?: "") + (i.durationSeconds?.let { ", ${it}s" } ?: "")
    "REPS_ONLY" -> "${i.sets} x ${i.reps ?: 0}"
    else -> "${i.sets} x ${i.reps ?: 0}" + (i.weightKg?.let { w ->
        " @ " + if (unit == WeightUnit.LB) "${fmt(kgToLb(w))} lb" else "${fmt(w)} kg"
    } ?: "")
}

private fun shortLabel(id: AiProviderId): String = id.label.substringBefore(" (")
