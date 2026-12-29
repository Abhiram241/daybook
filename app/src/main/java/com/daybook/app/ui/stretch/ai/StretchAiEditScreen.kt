package com.daybook.app.ui.stretch.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daybook.app.data.ai.AiProviderId
import com.daybook.app.data.ai.routine.StretchChange
import com.daybook.app.data.ai.routine.StretchDiff
import com.daybook.app.ui.components.AiErrorCard
import com.daybook.app.ui.components.AiWorkingPanel
import com.daybook.app.ui.components.BackHeader
import com.daybook.app.ui.components.ChipSize
import com.daybook.app.ui.components.DaybookChip
import com.daybook.app.ui.components.DaybookTextField
import com.daybook.app.ui.components.EmptyState
import com.daybook.app.ui.components.GhostButton
import com.daybook.app.ui.components.PrimaryButton
import com.daybook.app.ui.components.SectionHeader
import com.daybook.app.ui.components.StickySaveBar
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.stretch.StretchLogic
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.Spacing

private val QUICK_EDITS = listOf(
    "Shorter, 5 min" to "Make the whole routine about 5 minutes: shorten holds and drop the least important stretches.",
    "Focus lower back" to "Focus on the lower back: add or favour lower back stretches and trim unrelated ones.",
    "Add hip openers" to "Add two or three hip opener stretches in sensible places.",
    "Slower holds" to "Hold every stretch longer (about 50% more) for a slower pace.",
    "Improve cues" to "Rewrite every cue to be a clear, short form cue.",
    "Beginner friendly" to "Make it gentler and more beginner friendly: easier stretches, no deep holds.",
)

/** Edit a routine with AI: instruction -> diff preview -> Apply / Discard / Refine; Apply keeps the routine id. */
@Composable
fun StretchAiEditScreen(
    onNavigateBack: () -> Unit,
    onOpenAiProviders: () -> Unit,
    viewModel: StretchAiEditViewModel = hiltViewModel()
) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val work by viewModel.work.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(s.undoToken) {
        if (s.undoToken > 0) {
            val r = snackbar.showSnackbar("Routine updated", actionLabel = "Undo", duration = SnackbarDuration.Long)
            if (r == SnackbarResult.ActionPerformed) viewModel.undoApply()
        }
    }
    LaunchedEffect(s.undone) { if (s.undone) snackbar.showSnackbar("Changes undone") }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            BackHeader(
                title = when (s.phase) { EditPhase.DIFF -> "Review changes"; EditPhase.APPLIED -> "Done"; else -> "Edit with AI" },
                onBack = onNavigateBack
            )
            when {
                s.loaded && s.missing -> EmptyState(icon = com.daybook.app.ui.icons.ModeIcons.Wave.bold, title = "Routine not found", body = "It may have been deleted.", actionLabel = "Back", onAction = onNavigateBack)
                s.providers.isEmpty() && s.loaded -> EmptyState(
                    icon = com.daybook.app.ui.icons.ModeIcons.Wave.bold, title = "Add an AI key first",
                    body = "Edit with AI uses your own API key. Add one in Settings, then come back.",
                    actionLabel = "Open AI Providers", onAction = onOpenAiProviders
                )
                s.phase == EditPhase.WORKING -> AiWorkingPanel(work = work, noun = "edit", onCancel = viewModel::cancel)
                s.phase == EditPhase.DIFF -> DiffState(s, viewModel, onOpenAiProviders)
                s.phase == EditPhase.APPLIED -> AppliedState(s, onNavigateBack, viewModel)
                else -> InputPane(s, viewModel, onOpenAiProviders)
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InputPane(s: StretchEditAiState, vm: StretchAiEditViewModel, onOpenAiProviders: () -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = Spacing.screenH, vertical = Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        item {
            Text(
                "Change \"${s.routineName}\" by describing what you want. You see exactly what changes before anything is saved.",
                style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted
            )
        }
        item {
            DaybookTextField(
                value = s.instruction, onValueChange = vm::setInstruction, label = "What should change?",
                placeholder = "e.g. make it 8 minutes and add hamstrings", singleLine = false, minLines = 3
            )
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                QUICK_EDITS.forEach { (label, text) ->
                    DaybookChip(label = label, selected = s.instruction == text, onClick = { vm.setInstruction(text) }, size = ChipSize.Small)
                }
            }
        }
        item { ProviderBlock(s.states, s.selectedProvider, s.noticeAcknowledged, vm::selectProvider, vm::acknowledgeNotice, onOpenAiProviders, sentWhat = "this routine (stretch names, hold times and cues) and your instruction") }
        s.error?.let { item { AiErrorCard(it, s.errorKind, s.errorDetail, if (s.errorDetail != null) vm::retryLast else null, vm::dismissError, vm::discard, onOpenAiProviders) } }
        item {
            PrimaryButton(text = "Preview changes", onClick = vm::start, enabled = vm.canStart(s), modifier = Modifier.fillMaxWidth())
            if (!s.noticeAcknowledged) {
                Spacer(Modifier.height(4.dp))
                Text("Tap \"Got it\" above to continue.", style = DaybookText.Caption, color = DaybookColors.TextMuted)
            }
        }
    }
}

@Composable
private fun DiffState(s: StretchEditAiState, vm: StretchAiEditViewModel, onOpenAiProviders: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Spacing.screenH, end = Spacing.screenH, top = Spacing.lg, bottom = 230.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            item { SectionHeader(StretchDiff.summary(s.changes)) }
            item {
                Text(
                    "Nothing is saved yet. Hold, cue and repeats changes to stretches in your library also update those stretches.",
                    style = DaybookText.Caption, color = DaybookColors.TextMuted
                )
            }
            if (s.changes.isEmpty()) item { Text("The AI returned the routine unchanged. Refine your request below.", style = DaybookText.CardSubtitle) }
            s.changes.forEach { c -> item { ChangeRow(c) } }
            s.preview?.warnings?.takeIf { it.isNotEmpty() }?.let { w ->
                item { Text(w.joinToString("\n") { "- $it" }, style = DaybookText.Caption, color = DaybookColors.TextMuted) }
            }
            s.error?.let { item { AiErrorCard(it, s.errorKind, s.errorDetail, if (s.errorDetail != null) vm::retryLast else null, vm::dismissError, vm::discard, onOpenAiProviders) } }
        }
        StickySaveBar(Modifier.align(Alignment.BottomCenter)) {
            Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DaybookTextField(
                    value = s.refine, onValueChange = vm::setRefine, label = null,
                    placeholder = "Refine: e.g. keep the neck stretches", singleLine = false
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton(text = "Discard", onClick = vm::discard, modifier = Modifier.weight(1f))
                    GhostButton(text = "Refine", onClick = vm::sendRefine, enabled = s.refine.isNotBlank(), modifier = Modifier.weight(1f))
                    PrimaryButton(
                        text = "Apply", onClick = vm::apply, enabled = s.changes.isNotEmpty() && !s.applying,
                        loading = s.applying, modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChangeRow(c: StretchChange) {
    val (mark, color, title, sub) = when (c) {
        is StretchChange.Added -> Quad("+", DaybookColors.Success, c.item.name, buildString {
            append(StretchLogic.formatDurationLabel(c.item.durationSeconds)); c.item.notes?.let { append(" - ").append(it) }
        })
        is StretchChange.Removed -> Quad("-", DaybookColors.Danger, c.item.name, "Removed from this routine (stays in your library)")
        is StretchChange.Changed -> Quad("~", DaybookColors.Warning, c.name, c.details.joinToString(", "))
        is StretchChange.Reordered -> Quad("~", DaybookColors.Warning, "Order", c.note)
        is StretchChange.RoutineField -> Quad("~", DaybookColors.Warning, c.label, "${c.from} to ${c.to}")
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics(mergeDescendants = true) { contentDescription = "$mark $title. $sub" },
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top
    ) {
        Text(mark, style = DaybookText.CardTitle, color = color, modifier = Modifier.padding(top = 1.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = DaybookText.CardTitle)
            Text(sub, style = DaybookText.Caption, color = DaybookColors.TextMuted)
        }
    }
}

private data class Quad(val a: String, val b: androidx.compose.ui.graphics.Color, val c: String, val d: String)

@Composable
private fun AppliedState(s: StretchEditAiState, onDone: () -> Unit, vm: StretchAiEditViewModel) {
    Column(Modifier.fillMaxSize().padding(Spacing.screenH), verticalArrangement = Arrangement.Center) {
        Text(if (s.undone) "Changes undone" else "Routine updated", style = DaybookText.CardTitle)
        Spacer(Modifier.height(4.dp))
        Text(
            if (s.undone) "\"${s.routineName}\" is back to how it was." else "\"${s.routineName}\" now has your changes. Use Undo in the bar below to revert.",
            style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!s.undone) GhostButton(text = "Undo", onClick = vm::undoApply, modifier = Modifier.weight(1f))
            PrimaryButton(text = "Done", onClick = onDone, modifier = Modifier.weight(1f))
        }
    }
}

/** Provider picker (all providers, key badges) plus the data-sent notice, shared by the stretch AI screens. */
@Composable
internal fun ProviderBlock(
    states: Map<AiProviderId, com.daybook.app.data.ai.AiProviderState>, selected: AiProviderId?, acknowledged: Boolean,
    onSelect: (AiProviderId) -> Unit, onAck: () -> Unit, onOpenAiProviders: () -> Unit, sentWhat: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        com.daybook.app.ui.components.AiProviderPicker(states, selected, onSelect, onOpenAiProviders)
        Text(
            "Sent to ${selected?.label?.substringBefore(" (") ?: "your AI provider"} with your own key: $sentWhat. Nothing else leaves your device.",
            style = DaybookText.Caption, color = DaybookColors.TextMuted
        )
        if (!acknowledged) TextButton(onClick = onAck) { Text("Got it") }
    }
}
