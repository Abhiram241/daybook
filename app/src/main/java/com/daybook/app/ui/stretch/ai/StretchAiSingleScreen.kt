package com.daybook.app.ui.stretch.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daybook.app.ui.components.AiErrorCard
import com.daybook.app.ui.components.AiWorkingPanel
import com.daybook.app.ui.components.BackHeader
import com.daybook.app.ui.components.ChipSize
import com.daybook.app.ui.components.DaybookChip
import com.daybook.app.ui.components.DaybookTextField
import com.daybook.app.ui.components.EmptyState
import com.daybook.app.ui.components.GhostButton
import com.daybook.app.ui.components.PrimaryButton
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.stretch.StretchLogic
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.Spacing

private val IMPROVE_CHIPS = listOf(
    "Clearer cue" to "Write a clearer, shorter form cue.",
    "Longer hold" to "Use a longer hold time.",
    "Shorter hold" to "Use a shorter hold time.",
    "Beginner friendly" to "Make the cue and hold suitable for a beginner.",
)

/** "Improve this stretch" (stretchId set) or "Generate stretch" (single new library item by name). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StretchAiSingleScreen(
    onNavigateBack: () -> Unit,
    onOpenAiProviders: () -> Unit,
    viewModel: StretchAiSingleViewModel = hiltViewModel()
) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val work by viewModel.work.collectAsStateWithLifecycle()
    LaunchedEffect(s.done) { if (s.done) onNavigateBack() }
    val improving = s.current != null
    Column(Modifier.fillMaxSize()) {
        BackHeader(title = if (improving) "Improve with AI" else "Generate stretch", onBack = onNavigateBack)
        when {
            s.providers.isEmpty() && s.loaded -> EmptyState(
                icon = com.daybook.app.ui.icons.ModeIcons.Wave.bold, title = "Add an AI key first",
                body = "This uses your own API key. Add one in Settings, then come back.",
                actionLabel = "Open AI Providers", onAction = onOpenAiProviders
            )
            s.phase == EditPhase.WORKING -> AiWorkingPanel(work = work, noun = "stretch", onCancel = viewModel::cancel)
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = Spacing.screenH, vertical = Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                val r = s.result
                if (r == null) {
                    item {
                        Text(
                            if (improving) "AI suggests a better cue and hold time for \"${s.current?.name}\". You review it before it is saved."
                            else "Type a stretch name. AI fills in a hold time and a short cue, and adds it to your library.",
                            style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted
                        )
                    }
                    if (!improving) item { DaybookTextField(value = s.name, onValueChange = viewModel::setName, label = "Stretch name", placeholder = "e.g. Pigeon pose") }
                    else {
                        item { Text(currentLine(s), style = DaybookText.Caption, color = DaybookColors.TextMuted) }
                        item {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                IMPROVE_CHIPS.forEach { (l, t) -> DaybookChip(label = l, selected = s.instruction == t, onClick = { viewModel.setInstruction(t) }, size = ChipSize.Small) }
                            }
                            Spacer(Modifier.height(8.dp))
                            DaybookTextField(value = s.instruction, onValueChange = viewModel::setInstruction, label = null, placeholder = "optional: what to improve")
                        }
                    }
                    item { ProviderBlock(s.states, s.selectedProvider, s.noticeAcknowledged, viewModel::selectProvider, viewModel::acknowledgeNotice, onOpenAiProviders, sentWhat = "the stretch name" + if (improving) ", its hold time and cue" else "") }
                    s.error?.let { item { AiErrorCard(it, s.errorKind, s.errorDetail, if (s.errorDetail != null) viewModel::start else null, viewModel::dismissError, viewModel::discard, onOpenAiProviders) } }
                    item { PrimaryButton(text = if (improving) "Suggest improvements" else "Generate", onClick = viewModel::start, enabled = viewModel.canStart(s), modifier = Modifier.fillMaxWidth()) }
                } else {
                    item { Text("Nothing is saved yet. Edit anything, then save.", style = DaybookText.Caption, color = DaybookColors.TextMuted) }
                    if (improving) item { Text("Before: " + currentLine(s), style = DaybookText.Caption, color = DaybookColors.TextMuted) }
                    item { DaybookTextField(value = r.name, onValueChange = viewModel::setResultName, label = "Name") }
                    item { HoldStepper(r.durationSeconds, viewModel::nudgeHold) }
                    item { DaybookTextField(value = r.repeats.orEmpty(), onValueChange = viewModel::setResultRepeats, label = "Repeats (label only)") }
                    item { DaybookTextField(value = r.notes.orEmpty(), onValueChange = viewModel::setResultNotes, label = "Cue", singleLine = false, minLines = 2) }
                    s.error?.let { item { Text(it, style = DaybookText.Caption, color = DaybookColors.Danger) } }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GhostButton(text = "Discard", onClick = viewModel::discard, modifier = Modifier.weight(1f))
                            GhostButton(text = "Try again", onClick = viewModel::start, modifier = Modifier.weight(1f))
                            PrimaryButton(
                                text = if (improving) "Save" else "Add to library", onClick = viewModel::save,
                                enabled = r.name.isNotBlank() && !s.saving, loading = s.saving, modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun currentLine(s: StretchSingleState): String {
    val c = s.current ?: return ""
    return StretchLogic.formatDurationLabel(c.durationSeconds) + (c.notes?.let { " - cue: $it" } ?: " - no cue yet")
}
