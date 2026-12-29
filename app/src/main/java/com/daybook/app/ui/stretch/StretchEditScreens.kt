package com.daybook.app.ui.stretch

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daybook.app.ui.components.BackHeader
import com.daybook.app.ui.components.ChipSize
import com.daybook.app.ui.components.CircleIconButton
import com.daybook.app.ui.components.DaybookChip
import com.daybook.app.ui.components.DaybookTextField
import com.daybook.app.ui.components.EmptyState
import com.daybook.app.ui.components.GhostButton
import com.daybook.app.ui.workout.BeastActionButton
import com.daybook.app.ui.components.SectionHeader
import com.daybook.app.ui.workout.beast.BeastCard
import com.daybook.app.ui.workout.beast.BeastStickyBar
import com.daybook.app.ui.components.clickableImpl
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.theme.AppShapes
import com.daybook.app.ui.workout.beast.BeastTints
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
fun StretchEditScreen(
    onNavigateBack: () -> Unit,
    onImproveWithAi: (String) -> Unit = {},
    viewModel: StretchEditViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.done) { if (state.done) onNavigateBack() }
    Box(Modifier.fillMaxSize().background(com.daybook.app.ui.workout.beast.BeastPalette.groundBrush())) {
        Column(Modifier.fillMaxSize()) {
            com.daybook.app.ui.workout.BeastScreenHero(
                title = if (state.isEdit) "Edit stretch" else "New stretch",
                eyebrow = "Stretch library", onBack = onNavigateBack
            )
            if (state.loaded) {
                Column(
                    Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
                        .padding(horizontal = Spacing.screenH).padding(top = 16.dp, bottom = 140.dp)
                ) {
                    StretchFields(
                        name = state.name, onName = viewModel::setName,
                        duration = state.duration, onDuration = viewModel::setDuration,
                        repeats = state.repeats, onRepeats = viewModel::setRepeats,
                        notes = state.notes, onNotes = viewModel::setNotes,
                        error = errorText(state.error),
                    )
                    Spacer(Modifier.height(16.dp))
                    Text("Images", style = DaybookText.CardTitle, color = DaybookColors.TextPrimary)
                    Spacer(Modifier.height(8.dp))
                    val editId = viewModel.editingId
                    if (editId == null) Text("Save the stretch first, then reopen it to add images.", style = DaybookText.Caption, color = DaybookColors.TextMuted)
                    else StretchImagesPanel(editId, thumb = 120.dp)
                    viewModel.editingId?.let { id ->
                        Spacer(Modifier.height(16.dp))
                        GhostButton(text = "Improve with AI", onClick = { onImproveWithAi(id) }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
        BeastStickyBar(modifier = Modifier.align(Alignment.BottomCenter)) {
            BeastActionButton(text = "Save stretch", onClick = viewModel::save, enabled = state.loaded && !state.busy)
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
fun StretchRoutineEditScreen(
    onNavigateBack: () -> Unit,
    onEditWithAi: (String) -> Unit = {},
    viewModel: StretchRoutineEditViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val library by viewModel.library.collectAsStateWithLifecycle()
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var showCreate by rememberSaveable { mutableStateOf(false) }
    val byId = remember(library) { library.associateBy { it.id } }
    var prepOpen by rememberSaveable { mutableStateOf<String?>(null) }
    var imagesOpen by rememberSaveable { mutableStateOf<String?>(null) }

    val listState = rememberLazyListState()
    val drag = remember { SlotDragState() }
    val slotsNow by rememberUpdatedState(state.slots)

    LaunchedEffect(state.done) { if (state.done) onNavigateBack() }
    LaunchedEffect(state.createdToken) { if (state.createdToken > 0) showCreate = false }

    Box(Modifier.fillMaxSize().background(com.daybook.app.ui.workout.beast.BeastPalette.groundBrush())) {
        Column(Modifier.fillMaxSize()) {
            com.daybook.app.ui.workout.BeastScreenHero(
                title = if (state.isEdit) "Edit routine" else "New routine",
                eyebrow = "Stretch routine", onBack = onNavigateBack,
                stats = listOf(state.slots.size.toString() to "Stretches")
            )
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().imePadding().padding(horizontal = Spacing.screenH),
                contentPadding = PaddingValues(bottom = 160.dp)
            ) {
                item {
                    Spacer(Modifier.height(16.dp))
                    DaybookTextField(value = state.name, onValueChange = viewModel::setName, label = "Name", placeholder = "e.g. Morning mobility")
                    Spacer(Modifier.height(12.dp))
                    DaybookTextField(
                        value = state.prepText, onValueChange = viewModel::setPrep, label = "Default prep wait (seconds)",
                        supportingText = "Pause after the name is spoken, before the start beep",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    viewModel.editingId?.let { id ->
                        Spacer(Modifier.height(12.dp))
                        GhostButton(text = "Edit with AI", onClick = { onEditWithAi(id) }, modifier = Modifier.fillMaxWidth())
                        Text(
                            "Works on the saved version of this routine. Save your manual changes first.",
                            style = DaybookText.Caption, color = DaybookColors.TextMuted
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    com.daybook.app.ui.workout.beast.BeastSectionLabel("Stretches", trailing = "${state.slots.size}")
                }
                if (state.slots.isEmpty()) {
                    item {
                        com.daybook.app.ui.workout.BeastEmptyState(
                            icon = com.daybook.app.ui.icons.ModeIcons.Stretch.bold,
                            title = "No stretches yet",
                            body = "Add stretches from your library or create a new one right here."
                        )
                    }
                } else {
                    itemsIndexed(state.slots, key = { _, s -> s.key }) { index, slot ->
                        val stretch = byId[slot.stretchId]
                        val tint = BeastTints.byIndex(index)
                        val dragging = drag.key == slot.key
                        val prepIsOverride = slot.overrideText.isNotBlank()
                        com.daybook.app.ui.workout.beast.BeastAccentCard(
                            hue = tint.accent,
                            contentPadding = 12.dp,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                                .zIndex(if (dragging) 1f else 0f)
                                .graphicsLayer { translationY = if (dragging) drag.offset else 0f }
                                .alpha(if (dragging) 0.92f else 1f)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Icon(
                                    Icons.Filled.Menu, contentDescription = "Drag to reorder",
                                    tint = tint.onFillMuted,
                                    modifier = Modifier.padding(end = 10.dp).size(28.dp)
                                        .pointerInput(slot.key) {
                                            detectDragGestures(
                                                onDragStart = { drag.begin(slot.key) },
                                                onDragEnd = { drag.end() },
                                                onDragCancel = { drag.end() },
                                            ) { change, amount ->
                                                change.consume()
                                                drag.onDrag(amount.y, listState, slotsNow.map { it.key }) { f, t -> viewModel.move(f, t) }
                                            }
                                        }
                                )
                                Text(
                                    "${index + 1}. ${stretch?.name ?: "Missing stretch (skipped)"}",
                                    style = DaybookText.CardTitle, color = tint.onFill,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (stretch != null) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        StretchLogic.formatDurationLabel(stretch.durationSeconds),
                                        style = DaybookText.Caption, color = tint.onFillMuted, maxLines = 1
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                CircleIconButton(
                                    icon = Icons.Filled.Close, contentDescription = "Remove",
                                    onClick = { viewModel.remove(slot.key) }, size = IconButtonSize.Sm.dp
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            DaybookChip(
                                label = if (prepIsOverride) "prep: ${slot.overrideText}s (custom)"
                                else "prep: ${state.prepText.ifBlank { "default" }}" + (if (state.prepText.isNotBlank()) "s" else ""),
                                selected = prepOpen == slot.key || prepIsOverride,
                                onClick = { prepOpen = if (prepOpen == slot.key) null else slot.key },
                                size = ChipSize.Small
                            )
                            if (stretch != null) {
                                Spacer(Modifier.height(6.dp))
                                DaybookChip(
                                    label = if (imagesOpen == slot.key) "hide images" else "images",
                                    selected = imagesOpen == slot.key,
                                    onClick = { imagesOpen = if (imagesOpen == slot.key) null else slot.key },
                                    size = ChipSize.Small
                                )
                                if (imagesOpen == slot.key) {
                                    Spacer(Modifier.height(8.dp))
                                    StretchImagesPanel(stretch.id, thumb = 88.dp)
                                }
                            }
                            if (prepOpen == slot.key) {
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
                }
                item {
                    GhostButton(text = "+ Add from library", onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    GhostButton(text = "+ Create new stretch", onClick = { viewModel.clearCreateError(); showCreate = true }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        BeastStickyBar(modifier = Modifier.align(Alignment.BottomCenter)) {
            if (state.error != null) {
                Text(state.error!!, style = DaybookText.Caption, color = DaybookColors.Danger)
                Spacer(Modifier.height(8.dp))
            }
            BeastActionButton(
                text = "Save routine", onClick = viewModel::save,
                enabled = state.name.isNotBlank() && !state.busy
            )
        }
    }

    if (showPicker) {
        ModalBottomSheet(
            onDismissRequest = { showPicker = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = com.daybook.app.ui.theme.DaybookColors.SurfaceElevated, shape = AppShapes.sheet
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
                BeastActionButton(text = "Done", onClick = { showPicker = false })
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
        containerColor = com.daybook.app.ui.theme.DaybookColors.SurfaceElevated, shape = AppShapes.sheet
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
            BeastActionButton(text = "Save and add", onClick = { onCreate(name, duration, repeats, notes) })
            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * Drag-to-reorder state for the routine editor and the AI review list. [onDrag] moves the dragged slot whenever its centre
 * crosses a neighbour, then re-bases [offset] so the card stays under the finger. After a move it
 * waits until the lazy layout reports the dragged item at the target's old lazy index, so stale
 * layout info cannot retrigger it.
 */
internal class SlotDragState {
    var key by mutableStateOf<String?>(null)
        private set
    private val offsetState = mutableFloatStateOf(0f)
    val offset: Float get() = offsetState.floatValue
    private var awaitingIndex = -1

    fun begin(k: String) { key = k; offsetState.floatValue = 0f; awaitingIndex = -1 }
    fun end() { key = null; offsetState.floatValue = 0f; awaitingIndex = -1 }

    fun onDrag(dy: Float, list: LazyListState, keys: List<String>, move: (Int, Int) -> Unit) {
        val k = key ?: return
        offsetState.floatValue += dy
        val from = keys.indexOf(k)
        if (from < 0) return
        val visible = list.layoutInfo.visibleItemsInfo
        val me = visible.firstOrNull { it.key == k } ?: return
        if (awaitingIndex >= 0) {
            if (me.index != awaitingIndex) return
            awaitingIndex = -1
        }
        val center = me.offset + me.size / 2f + offsetState.floatValue
        val target = visible.firstOrNull { it.key != k && it.key in keys && center >= it.offset && center <= it.offset + it.size }
            ?: return
        val to = keys.indexOf(target.key as String)
        val newOffset = if (to > from) target.offset + target.size - me.size else target.offset
        offsetState.floatValue += (me.offset - newOffset).toFloat()
        awaitingIndex = target.index
        move(from, to)
    }
}
