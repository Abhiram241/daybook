package com.daybook.app.ui.stretch

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daybook.app.ui.components.BackHeader
import com.daybook.app.ui.components.CircleIconButton
import com.daybook.app.ui.components.DaybookTextField
import com.daybook.app.ui.components.EmptyState
import com.daybook.app.ui.components.GhostButton
import com.daybook.app.ui.components.PrimaryButton
import com.daybook.app.ui.components.SectionHeader
import com.daybook.app.ui.components.SoftCard
import com.daybook.app.ui.components.StickySaveBar
import com.daybook.app.ui.components.clickableImpl
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.theme.AppShapes
import com.daybook.app.ui.theme.CardTints
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.IconButtonSize
import com.daybook.app.ui.theme.Spacing

private fun errorText(e: StretchLogic.StretchFormError?): String? = when (e) {
    StretchLogic.StretchFormError.NameBlank -> "Give the stretch a name"
    StretchLogic.StretchFormError.DurationInvalid -> "Use seconds (45) or mm:ss with two-digit seconds (1:30), from 1 s to 60:00"
    null -> null
}

/** Library stretch create/edit. */
@Composable
fun StretchEditScreen(onNavigateBack: () -> Unit, viewModel: StretchEditViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.done) { if (state.done) onNavigateBack() }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            BackHeader(title = if (state.isEdit) "Edit stretch" else "New stretch", onBack = onNavigateBack)
            if (state.loaded) {
                Column(
                    Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
                        .padding(horizontal = Spacing.screenH).padding(bottom = 140.dp)
                ) {
                    StretchFields(
                        name = state.name, onName = viewModel::setName,
                        duration = state.duration, onDuration = viewModel::setDuration,
                        repeats = state.repeats, onRepeats = viewModel::setRepeats,
                        notes = state.notes, onNotes = viewModel::setNotes,
                        error = errorText(state.error),
                    )
                }
            }
        }
        StickySaveBar(modifier = Modifier.align(Alignment.BottomCenter)) {
            PrimaryButton(text = "Save stretch", onClick = viewModel::save, enabled = state.loaded && !state.busy)
        }
    }
}

@Composable
internal fun StretchFields(
    name: String, onName: (String) -> Unit,
    duration: String, onDuration: (String) -> Unit,
    repeats: String, onRepeats: (String) -> Unit,
    notes: String, onNotes: (String) -> Unit,
    error: String?,
) {
    DaybookTextField(value = name, onValueChange = onName, label = "Name", placeholder = "e.g. Hamstring stretch")
    Spacer(Modifier.height(12.dp))
    DaybookTextField(
        value = duration, onValueChange = onDuration, label = "Duration",
        placeholder = "45 or 1:30", supportingText = "Seconds, or minutes:seconds",
        isError = error != null && error.startsWith("Use"),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text)
    )
    Spacer(Modifier.height(12.dp))
    DaybookTextField(
        value = repeats, onValueChange = onRepeats, label = "Repeats (label only)",
        placeholder = "e.g. 3 times", supportingText = "Shown on screen. The app does not count rounds."
    )
    Spacer(Modifier.height(12.dp))
    DaybookTextField(
        value = notes, onValueChange = onNotes, label = "Notes",
        placeholder = "Anything to remember", singleLine = false, minLines = 2
    )
    if (error != null) {
        Spacer(Modifier.height(8.dp))
        Text(error, style = DaybookText.Caption, color = DaybookColors.Danger)
    }
}

/** Routine editor with ordered stretches, per-slot prep override and create-on-the-go. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StretchRoutineEditScreen(onNavigateBack: () -> Unit, viewModel: StretchRoutineEditViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val library by viewModel.library.collectAsStateWithLifecycle()
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var showCreate by rememberSaveable { mutableStateOf(false) }
    val byId = remember(library) { library.associateBy { it.id } }

    LaunchedEffect(state.done) { if (state.done) onNavigateBack() }
    LaunchedEffect(state.createdToken) { if (state.createdToken > 0) showCreate = false }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            BackHeader(title = if (state.isEdit) "Edit routine" else "New routine", onBack = onNavigateBack)
            LazyColumn(
                modifier = Modifier.fillMaxSize().imePadding().padding(horizontal = Spacing.screenH),
                contentPadding = PaddingValues(bottom = 160.dp)
            ) {
                item {
                    DaybookTextField(value = state.name, onValueChange = viewModel::setName, label = "Name", placeholder = "e.g. Morning mobility")
                    Spacer(Modifier.height(12.dp))
                    DaybookTextField(
                        value = state.prepText, onValueChange = viewModel::setPrep, label = "Default prep wait (seconds)",
                        supportingText = "Pause after the name is spoken, before the start beep",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    Spacer(Modifier.height(16.dp))
                    SectionHeader("Stretches")
                }
                if (state.slots.isEmpty()) {
                    item {
                        EmptyState(
                            icon = DaybookIcons.SelfImprovement,
                            title = "No stretches yet",
                            body = "Add stretches from your library or create a new one right here."
                        )
                    }
                } else {
                    itemsIndexed(state.slots, key = { _, s -> s.key }) { index, slot ->
                        val stretch = byId[slot.stretchId]
                        val tint = CardTints.byIndex(index)
                        SoftCard(tint = tint, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "${index + 1}. ${stretch?.name ?: "Missing stretch (skipped)"}",
                                        style = DaybookText.CardTitle, color = tint.onFill, maxLines = 1
                                    )
                                    if (stretch != null) Text(
                                        StretchLogic.formatDurationLabel(stretch.durationSeconds) +
                                            (stretch.repeats?.let { " · $it" } ?: ""),
                                        style = DaybookText.Caption, color = tint.onFillMuted
                                    )
                                }
                                Column {
                                    CircleIconButton(
                                        icon = Icons.Filled.KeyboardArrowUp, contentDescription = "Move up",
                                        onClick = { viewModel.move(index, index - 1) },
                                        enabled = index > 0, size = IconButtonSize.Sm.dp
                                    )
                                    CircleIconButton(
                                        icon = Icons.Filled.KeyboardArrowDown, contentDescription = "Move down",
                                        onClick = { viewModel.move(index, index + 1) },
                                        enabled = index < state.slots.lastIndex, size = IconButtonSize.Sm.dp
                                    )
                                }
                                CircleIconButton(
                                    icon = Icons.Filled.Close, contentDescription = "Remove",
                                    onClick = { viewModel.remove(slot.key) }
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            DaybookTextField(
                                value = slot.overrideText, onValueChange = { viewModel.setOverride(slot.key, it) },
                                label = null, placeholder = "Prep override (s), blank = ${state.prepText.ifBlank { "default" }}",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                tint = tint
                            )
                        }
                    }
                }
                item {
                    GhostButton(text = "+ Add from library", onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    GhostButton(text = "+ Create new stretch", onClick = { viewModel.clearCreateError(); showCreate = true }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        StickySaveBar(modifier = Modifier.align(Alignment.BottomCenter)) {
            if (state.error != null) {
                Text(state.error!!, style = DaybookText.Caption, color = DaybookColors.Danger)
                Spacer(Modifier.height(8.dp))
            }
            PrimaryButton(
                text = "Save routine", onClick = viewModel::save,
                enabled = state.name.isNotBlank() && !state.busy
            )
        }
    }

    if (showPicker) {
        ModalBottomSheet(
            onDismissRequest = { showPicker = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = DaybookColors.Surface, shape = AppShapes.sheet
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Spacing.screenH)) {
                Text("Add from library", style = DaybookText.SectionTitle, color = DaybookColors.TextPrimary)
                Spacer(Modifier.height(8.dp))
                if (library.isEmpty()) {
                    Text("Your library is empty. Create a stretch first.", style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted)
                }
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    itemsIndexed(library, key = { _, s -> s.id }) { _, s ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clickableImpl(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {
                                    viewModel.addExisting(s.id)
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(s.name, style = DaybookText.CardTitle, color = DaybookColors.TextPrimary, modifier = Modifier.weight(1f), maxLines = 1)
                            Spacer(Modifier.width(8.dp))
                            Text(StretchLogic.formatDurationLabel(s.durationSeconds), style = DaybookText.Caption, color = DaybookColors.TextMuted)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                PrimaryButton(text = "Done", onClick = { showPicker = false })
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showCreate) {
        CreateStretchSheet(
            error = errorText(state.createError),
            onCreate = viewModel::createAndAdd,
            onDismiss = { showCreate = false }
        )
    }
}

/** Create-on-the-go sheet: saves into the reusable library and adds the stretch to the routine. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateStretchSheet(error: String?, onCreate: (String, String, String, String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var duration by rememberSaveable { mutableStateOf("30") }
    var repeats by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DaybookColors.Surface, shape = AppShapes.sheet
    ) {
        Column(
            Modifier.fillMaxWidth()
                .imePadding().navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screenH)
        ) {
            Text("New stretch", style = DaybookText.SectionTitle, color = DaybookColors.TextPrimary)
            Spacer(Modifier.height(12.dp))
            StretchFields(
                name = name, onName = { name = it.take(com.daybook.app.stretch.StretchLimits.NAME_MAX) },
                duration = duration, onDuration = { duration = it.take(8) },
                repeats = repeats, onRepeats = { repeats = it.take(com.daybook.app.stretch.StretchLimits.REPEATS_MAX) },
                notes = notes, onNotes = { notes = it.take(com.daybook.app.stretch.StretchLimits.NOTES_MAX) },
                error = error,
            )
            Spacer(Modifier.height(16.dp))
            PrimaryButton(text = "Save and add", onClick = { onCreate(name, duration, repeats, notes) })
            Spacer(Modifier.height(16.dp))
        }
    }
}
