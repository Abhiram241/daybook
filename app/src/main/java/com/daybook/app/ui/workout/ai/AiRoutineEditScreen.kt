package com.daybook.app.ui.workout.ai

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daybook.app.data.ai.routine.DiffRow
import com.daybook.app.data.ai.routine.DiffStatus
import com.daybook.app.data.ai.routine.PreviewItem
import com.daybook.app.data.ai.routine.RoutineDiff
import com.daybook.app.data.ai.routine.RoutineQuickEdits
import com.daybook.app.data.workout.WeightUnit
import com.daybook.app.data.workout.kgToLb
import com.daybook.app.ui.components.AiErrorCard
import com.daybook.app.ui.components.AiWorkingPanel
import com.daybook.app.ui.components.DaybookTextField
import com.daybook.app.ui.components.GhostButton
import com.daybook.app.ui.components.staggeredEnter
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.Spacing
import com.daybook.app.ui.workout.BeastActionButton
import com.daybook.app.ui.workout.BeastEmptyState
import com.daybook.app.ui.workout.BeastScreenHero
import com.daybook.app.ui.workout.beast.BeastAccentCard
import com.daybook.app.ui.workout.beast.BeastPalette
import com.daybook.app.ui.workout.beast.BeastSectionLabel
import com.daybook.app.ui.workout.beast.BeastStickyBar
import com.daybook.app.ui.workout.beast.BeastTints

/** Edit an existing routine with AI: instruction -> diff preview -> Apply / Discard / Refine. */
@Composable
fun AiRoutineEditScreen(
    onNavigateBack: () -> Unit,
    onOpenAiProviders: () -> Unit,
    viewModel: AiRoutineEditViewModel = hiltViewModel()
) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val work by viewModel.work.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(BeastPalette.groundBrush())) {
        Column(Modifier.fillMaxSize()) {
            BeastScreenHero(
                title = if (s.phase == EditPhase.DIFF) "Review changes" else "Edit with AI",
                eyebrow = s.before?.name ?: "AI routine editor",
                subtitle = when (s.phase) {
                    EditPhase.DIFF -> "Nothing is saved until you apply"
                    EditPhase.APPLIED -> if (s.undone) "Change undone" else "Routine updated"
                    else -> "Describe the change you want"
                },
                onBack = onNavigateBack
            )
            when {
                s.phase == EditPhase.LOADING -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                s.phase == EditPhase.MISSING -> BeastEmptyState(
                    icon = com.daybook.app.ui.icons.ModeIcons.Dumbbell.bold, title = "Routine not found",
                    body = "It may have been deleted.", actionLabel = "Back", onAction = onNavigateBack
                )
                s.providers.isEmpty() && s.phase != EditPhase.APPLIED -> BeastEmptyState(
                    icon = com.daybook.app.ui.icons.ModeIcons.Sparkles.bold, title = "Add an AI key first",
                    body = "Edit with AI uses your own API key. Add one in Settings, then come back.",
                    actionLabel = "Open AI Providers", onAction = onOpenAiProviders
                )
                s.phase == EditPhase.WORKING -> AiWorkingPanel(work = work, noun = "routine", onCancel = viewModel::cancel)
                s.phase == EditPhase.DIFF -> DiffState(s, viewModel, onOpenAiProviders)
                s.phase == EditPhase.APPLIED -> AppliedState(s, viewModel, onNavigateBack)
                else -> InstructionState(s, viewModel, onOpenAiProviders)
            }
        }
    }
}

@Composable
private fun InstructionState(s: EditUiState, vm: AiRoutineEditViewModel, onOpenAiProviders: () -> Unit) {
    val before = s.before
    LazyColumn(
        Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(horizontal = Spacing.screenH, vertical = Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        if (before != null) item {
            Text(
                before.items.joinToString(" / ") { it.name }.ifBlank { "This routine has no exercises yet." },
                style = DaybookText.Caption, color = DaybookColors.TextMuted, maxLines = 3
            )
        }
        if (s.trail.isNotEmpty()) item {
            Text("Applied so far: " + s.trail.joinToString(", then "), style = DaybookText.Caption, color = DaybookColors.TextMuted)
        }
        item {
            DaybookTextField(
                value = s.instruction, onValueChange = vm::setInstruction, label = "What should change?",
                placeholder = "e.g. make it 30 minutes", singleLine = false, minLines = 3
            )
        }
        item {
            Text("Quick ideas", style = DaybookText.CardTitle, color = DaybookColors.TextPrimary)
            Spacer(Modifier.height(6.dp))
            ChipFlow(
                options = RoutineQuickEdits.ALL.map { it to it },
                selected = { it == s.instruction }, onToggle = vm::setInstruction
            )
        }
        item { ProviderDropdown(s.providerStates, s.selectedProvider, vm::selectProvider, onOpenAiProviders) }
        item {
            PrivacyNote(
                s.selectedProvider?.label, s.noticeAcknowledged, vm::acknowledgeNotice,
                "Your routine (exercises and targets) and your instruction"
            )
        }
        s.error?.let {
            item { AiErrorCard(it, s.errorKind, s.errorDetail, if (s.errorDetail != null) vm::retryLast else null, vm::dismissError, vm::dismissError, onOpenAiProviders) }
        }
        item {
            BeastActionButton(text = if (s.proposal != null) "Refine" else "Suggest changes", onClick = vm::submit, enabled = vm.canSubmit(s), modifier = Modifier.fillMaxWidth())
            if (s.proposal != null) {
                Spacer(Modifier.height(8.dp))
                GhostButton(text = "Back to the proposal", onClick = vm::cancel, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun DiffState(s: EditUiState, vm: AiRoutineEditViewModel, onOpenAiProviders: () -> Unit) {
    val diff = s.diff ?: return
    val proposal = s.proposal ?: return
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Spacing.screenH, end = Spacing.screenH, top = Spacing.lg, bottom = 170.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            item {
                Text(
                    s.trail.lastOrNull()?.let { "\"$it\"" }.orEmpty(),
                    style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted
                )
                Spacer(Modifier.height(4.dp))
                Text(summaryLine(diff), style = DaybookText.CardTitle.copy(fontWeight = FontWeight.ExtraBold), color = DaybookColors.TextPrimary)
            }
            diff.nameChange?.let { (a, b) ->
                item { Text("Name: $a  ->  $b", style = DaybookText.Caption, color = DaybookColors.TextMuted) }
            }
            if (diff.isEmpty) item {
                Text("The AI made no changes. Try a more specific instruction.", style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted)
            }
            item { BeastSectionLabel("Proposed routine", trailing = "${proposal.items.size}") }
            items(diff.rows, key = { it.item.key }) { row ->
                Box(Modifier.staggeredEnter(diff.rows.indexOf(row))) { DiffRowCard(row, s.weightUnit) }
            }
            if (diff.removed.isNotEmpty()) {
                item { BeastSectionLabel("Removed", trailing = "${diff.removed.size}") }
                items(diff.removed, key = { "rm-" + it.key }) { RemovedCard(it) }
            }
            s.error?.let {
                item { AiErrorCard(it, s.errorKind, s.errorDetail, if (s.errorDetail != null) vm::retryLast else null, vm::dismissError, vm::dismissError, onOpenAiProviders) }
            }
        }
        BeastStickyBar(Modifier.align(Alignment.BottomCenter).imePadding()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                GhostButton(text = "Discard", onClick = vm::discardProposal, modifier = Modifier.weight(1f))
                GhostButton(text = "Refine", onClick = vm::refine, modifier = Modifier.weight(1f))
            }
            BeastActionButton(
                text = "Apply changes", onClick = vm::apply, enabled = !diff.isEmpty && proposal.canSave && !s.applying,
                loading = s.applying, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            )
        }
    }
}

private fun summaryLine(d: RoutineDiff): String {
    val parts = buildList {
        if (d.addedCount > 0) add("${d.addedCount} added")
        if (d.removed.isNotEmpty()) add("${d.removed.size} removed")
        if (d.changedCount > 0) add("${d.changedCount} changed")
    }
    return if (parts.isEmpty()) "No changes" else parts.joinToString(", ")
}

@Composable
private fun DiffRowCard(row: DiffRow, unit: WeightUnit) {
    val hue = when (row.status) {
        DiffStatus.ADDED -> BeastTints.Mint.accent
        DiffStatus.CHANGED -> BeastTints.Butter.accent
        else -> BeastTints.SlateBlue.accent
    }
    val tag = when (row.status) {
        DiffStatus.ADDED -> "ADDED"; DiffStatus.CHANGED -> "CHANGED"; DiffStatus.MOVED -> "MOVED"; DiffStatus.UNCHANGED -> ""
    }
    BeastAccentCard(hue = hue, modifier = Modifier.fillMaxWidth().animateContentSize(), contentPadding = Spacing.md) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.item.name, modifier = Modifier.weight(1f),
                style = DaybookText.CardTitle.copy(fontWeight = FontWeight.ExtraBold), color = DaybookColors.TextPrimary
            )
            if (tag.isNotEmpty()) Text(tag, style = DaybookText.Caption.copy(fontWeight = FontWeight.Bold), color = hue)
        }
        Text(targetText(row.item, unit), style = DaybookText.Caption, color = DaybookColors.TextMuted)
        row.changes.forEach { c ->
            Text("${c.label}: ${c.before}  ->  ${c.after}", style = DaybookText.Caption.copy(fontWeight = FontWeight.SemiBold), color = hue)
        }
        if (row.item.isNew) Text("New exercise, will be added to your library", style = DaybookText.Caption, color = DaybookColors.TextMuted)
    }
}

@Composable
private fun RemovedCard(item: PreviewItem) {
    BeastAccentCard(hue = BeastTints.Rose.accent, modifier = Modifier.fillMaxWidth(), contentPadding = Spacing.md) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.name, modifier = Modifier.weight(1f),
                style = DaybookText.CardTitle.copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough),
                color = DaybookColors.TextMuted
            )
            Text("REMOVED", style = DaybookText.Caption.copy(fontWeight = FontWeight.Bold), color = BeastTints.Rose.accent)
        }
    }
}

@Composable
private fun AppliedState(s: EditUiState, vm: AiRoutineEditViewModel, onDone: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = Spacing.screenH, vertical = Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        BeastAccentCard(hue = (if (s.undone) BeastTints.SlateBlue else BeastTints.Mint).accent, modifier = Modifier.fillMaxWidth()) {
            Text(
                if (s.undone) "Back to how it was" else "Routine updated",
                style = DaybookText.CardTitle.copy(fontWeight = FontWeight.ExtraBold), color = DaybookColors.TextPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (s.undone) "Your routine is restored exactly as before." else s.diff?.let { summaryLine(it) }.orEmpty(),
                style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted
            )
            if (!s.undone) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = vm::undo) { Text("Undo") }
                }
            }
        }
        BeastActionButton(text = "Done", onClick = onDone, modifier = Modifier.fillMaxWidth())
        GhostButton(text = "Edit again", onClick = vm::startOver, modifier = Modifier.fillMaxWidth())
    }
}

private fun targetText(i: PreviewItem, unit: WeightUnit): String = when (i.trackingMode) {
    "DURATION" -> "${i.sets} x ${i.durationSeconds ?: 0}s"
    "DISTANCE_DURATION" -> "${i.sets} sets" + (i.distanceMeters?.takeIf { it > 0f }?.let { ", ${RoutineDiff.fmt(it)} m" } ?: "") + (i.durationSeconds?.let { ", ${it}s" } ?: "")
    "REPS_ONLY" -> "${i.sets} x ${i.reps ?: 0}"
    else -> "${i.sets} x ${i.reps ?: 0}" + (i.weightKg?.let { w ->
        " @ " + if (unit == WeightUnit.LB) "${RoutineDiff.fmt(kgToLb(w))} lb" else "${RoutineDiff.fmt(w)} kg"
    } ?: "")
}
