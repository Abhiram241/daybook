package com.daybook.app.ui.workout

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.onSizeChanged
import com.daybook.app.data.workout.ExerciseProgress
import com.daybook.app.data.workout.TIMER_LONG_STEP_SECONDS
import com.daybook.app.data.workout.TIMER_STEP_SECONDS
import com.daybook.app.data.workout.TimedBlockPlan
import com.daybook.app.data.workout.TimedSetPlan
import com.daybook.app.data.workout.exerciseProgress
import com.daybook.app.data.workout.exerciseTargetLabel
import com.daybook.app.data.workout.hasTimedBlocks
import com.daybook.app.data.workout.isTimedTrackingMode
import com.daybook.app.data.workout.remainingSessionSeconds
import com.daybook.app.ui.components.clickableRole
import com.daybook.app.ui.theme.LocalReduceMotion
import com.daybook.app.ui.theme.Radius
import com.daybook.app.ui.theme.StateTokens
import kotlinx.coroutines.launch
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import com.daybook.app.ui.components.DragHandle
import com.daybook.app.ui.components.dragItem
import com.daybook.app.ui.components.rememberDragReorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.daybook.app.data.model.WorkoutSessionPhoto
import com.daybook.app.data.model.WorkoutSet
import com.daybook.app.data.workout.SetColumn
import com.daybook.app.data.workout.WeightUnit
import com.daybook.app.data.workout.columnsFor
import com.daybook.app.data.workout.formatElapsed
import com.daybook.app.data.workout.formatVolume
import com.daybook.app.data.workout.formatWeight
import com.daybook.app.data.workout.hasTrackedValue
import com.daybook.app.data.workout.isPersonalRecord
import com.daybook.app.data.workout.kgToLb
import com.daybook.app.data.workout.lbToKg
import com.daybook.app.ui.components.BackHeader
import com.daybook.app.ui.components.BottomSheetMenu
import com.daybook.app.ui.components.CircleIconButton
import com.daybook.app.ui.components.CircleStyle
import com.daybook.app.ui.components.ConfirmDeleteDialog
import com.daybook.app.ui.components.DaybookAlertDialog
import com.daybook.app.ui.components.DaybookTextField
import com.daybook.app.ui.components.GhostButton
import com.daybook.app.ui.components.SheetAction
import com.daybook.app.ui.workout.beast.BeastCard
import com.daybook.app.ui.components.SortOption
import com.daybook.app.ui.components.SortSheet
import com.daybook.app.ui.components.UndoSnack
import com.daybook.app.ui.components.clickableImpl
import com.daybook.app.ui.components.combinedClickableImpl
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.theme.AppShapes
import com.daybook.app.ui.workout.beast.BeastTints
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.theme.Motion
import com.daybook.app.ui.theme.Spacing
import com.daybook.app.ui.workout.beast.BeastPalette
import com.daybook.app.ui.workout.beast.BeastHeroHeader
import com.daybook.app.ui.workout.beast.BeastHeroIconButton
import com.daybook.app.ui.workout.beast.BeastStatTile
import com.daybook.app.ui.workout.beast.BeastAccentCard
import com.daybook.app.ui.workout.beast.BeastSetCheck
import com.daybook.app.ui.workout.beast.beastSetRow
import com.daybook.app.ui.workout.beast.BeastPrimaryButton
import com.daybook.app.ui.workout.beast.BeastStickyBar
import com.daybook.app.ui.workout.beast.BeastText
import com.daybook.app.ui.workout.beast.PrBadge
import com.daybook.app.ui.workout.beast.RingStat
import com.daybook.app.ui.workout.beast.StatGridTile
import com.daybook.app.ui.workout.beast.muscleTint
import com.daybook.app.ui.workout.beast.prCelebration
import kotlinx.coroutines.flow.collectLatest

private val REST_OPTIONS = linkedMapOf(0 to "Off", 30 to "30s", 60 to "60s", 90 to "90s", 120 to "2m", 180 to "3m", 300 to "5m")

// Bug fix round 2 — how much extra room `EditableSetCell`'s bring-into-view request reserves
// below a focused field, so it clears the floating Discard/Finish bar (`BeastStickyBar`) and not
// just the keyboard. Matches the 120dp trailing spacer the exercise list already appends after
// its last item for the same reason (see the `item { ... Spacer(height = 120.dp) }` block above),
// so a field in the very last exercise card has exactly that much real scroll room to use.
private const val REST_STEP_SECONDS = 15
private val STICKY_BAR_CLEARANCE = 120.dp

/**
 * A6b (§3.7.1) — the live log, the richest screen in Round A.
 *
 * Deviations from §3.7.1, documented in HEALTH_AND_WORKOUT_PROGRESS.md: no RepDB thumbnail per
 * block (icon fallback throughout, matching the picker — §3.3's asset pipeline is deferred); no
 * muscle silhouettes (already deferred by the plan itself, §3.1.2); the header does not swap its
 * title to elapsed time on scroll — elapsed time is always shown in the stats row instead. Every
 * P1–P3 rule (immediate per-set writes, no whole-screen recompose on the ticker, no whole-history
 * query on this screen) is honoured as specified.
 */
@Composable
fun WorkoutSessionScreen(
    sessionId: String,
    onNavigateBack: () -> Unit,
    onPickExercise: () -> Unit,
    onFinished: () -> Unit,
    viewModel: WorkoutSessionViewModel = hiltViewModel()
) {
    // Item 4 — a stale "Rest over" notification shouldn't linger once the user is back looking at
    // the ring it duplicates. Fires on every resume, not just first composition, so it also covers
    // "left the app while resting, it beeped, came back" without needing this screen to be
    // recreated.
    LifecycleResumeEffect(Unit) {
        viewModel.dismissRestNotification()
        onPauseOrDispose { }
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val elapsed by viewModel.elapsedSeconds.collectAsStateWithLifecycle()
    val restRemaining by viewModel.restRemainingSeconds.collectAsStateWithLifecycle()
    // Item 8 — the rest ring draws a DRAINING arc, so it needs the timer's total as well as what's
    // left of it.
    val restTotal by viewModel.restTotalSeconds.collectAsStateWithLifecycle()
    val setTimer by viewModel.setTimer.collectAsStateWithLifecycle()
    var showExerciseList by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val listScope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    // Timed-session remaining time: pure function over the CURRENT blocks + live clocks, so it
    // moves with the running countdown, +/-10s adjustments and rest.
    val timedPlans = remember(state.blocks) {
        state.blocks.map { b ->
            TimedBlockPlan(
                b.block.id, b.trackingMode, b.block.restSeconds,
                b.sets.map { TimedSetPlan(it.id, it.completedAt != null, it.durationSeconds) }
            )
        }
    }
    val showTimedRemaining = hasTimedBlocks(timedPlans)
    val sessionRemainingSeconds = remainingSessionSeconds(
        timedPlans, setTimer?.setId, setTimer?.remainingSeconds ?: 0L, restRemaining
    )
    val finished by viewModel.finished.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val errorToken by viewModel.errorToken.collectAsStateWithLifecycle()
    val weightUnit by viewModel.weightUnit.collectAsStateWithLifecycle()
    val sessionPhotos by viewModel.sessionPhotos.collectAsStateWithLifecycle()
    var restSheetForBlock by remember { mutableStateOf<String?>(null) }
    var showDiscardConfirm by remember { mutableStateOf(false) }
    var blockOverflowFor by remember { mutableStateOf<String?>(null) }
    var historyFor by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    // Item 12 — the Finish sheet, and the stock-camera capture flow it drives.
    var showFinishSheet by remember { mutableStateOf(false) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        viewModel.onCaptureResult(success)
    }
    val launchCapture: () -> Unit = { cameraLauncher.launch(viewModel.preparePendingCapture()) }
    // Feature addition — "I forgot to end this on time": the duration ring is tappable, opening
    // an editor that corrects the elapsed time before Finish (or any time mid-session).
    var showEditDuration by remember { mutableStateOf(false) }
    // Item 8 — which block the rest timer belongs to. The timer itself is session-wide (one
    // `_restEndsAt` in the ViewModel), but the rest-picker sheet edits ONE block's `restSeconds`,
    // so the rest ring's tap target needs to remember which block started the countdown. Set
    // wherever `startRest` is called; deliberately NOT cleared when the timer expires, so tapping
    // the idle ring still reopens the right block's rest picker.
    var restBlockId by remember { mutableStateOf<String?>(null) }
    // §2.12 fix — a set cell only commits on focus-loss; tapping Finish/Back/+Add Exercise while a
    // cell is still focused could otherwise leave its typed-but-uncommitted value never written.
    // Clearing focus here forces that commit (via `EditableSetCell`'s own `onFocusChanged`) before
    // any of the three actions run.
    val focusManager = LocalFocusManager.current

    LaunchedEffect(finished) { if (finished) onFinished() }

    // Drag-to-reorder (DragReorder.kt): the list order must change immediately on each crossing,
    // so a local id order overrides the DB-backed order until Room echoes the persisted one back.
    var localOrder by remember { mutableStateOf<List<String>?>(null) }
    val displayBlocks = remember(state.blocks, localOrder) {
        val order = localOrder
        if (order == null || order.size != state.blocks.size) state.blocks
        else order.mapNotNull { id -> state.blocks.firstOrNull { it.block.id == id } }
            .takeIf { it.size == state.blocks.size } ?: state.blocks
    }
    val dragReorder = rememberDragReorder(keys = displayBlocks.map { it.block.id }, listState = listState) { from, to ->
        val base = localOrder ?: state.blocks.map { it.block.id }
        if (from in base.indices && to in base.indices) {
            localOrder = base.toMutableList().apply { add(to, removeAt(from)) }
        }
    }
    LaunchedEffect(dragReorder.isDragging) {
        if (!dragReorder.isDragging) {
            localOrder?.let { viewModel.reorderExercises(it) }
        }
    }
    LaunchedEffect(state.blocks, dragReorder.isDragging) {
        val order = localOrder
        if (order != null && !dragReorder.isDragging) {
            if (state.blocks.map { it.block.id } == order) localOrder = null
            else { kotlinx.coroutines.delay(1500); localOrder = null }
        }
    }
    // Collapsed cards (per block id, survives rotation/process death): compact rows make long drags practical.
    var collapsedIds by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    val allCollapsed = displayBlocks.isNotEmpty() && displayBlocks.all { it.block.id in collapsedIds }
    var removeConfirmFor by remember { mutableStateOf<String?>(null) }
    var barHeightPx by remember { mutableStateOf(0) }

    // Bug fix — this screen had no `imePadding()` anywhere. In this edge-to-edge app
    // (`WindowCompat.setDecorFitsSystemWindows(window, false)`), the system keyboard does NOT
    // resize the window on its own; without this, the keyboard drew straight over the bottom
    // Discard/Finish bar and the tail of the exercise list with no reserved space to scroll past
    // it — editing a set's last row made both unreachable. `imePadding()` on the root shrinks
    // this Box by the keyboard's height while it's shown, so the `weight(1f)` LazyColumn and the
    // BottomCenter bar both reflow above it instead of being covered.
    Box(Modifier.fillMaxSize().imePadding().background(BeastPalette.groundBrush())) {
    Column(Modifier.fillMaxSize().padding(bottom = with(androidx.compose.ui.platform.LocalDensity.current) { barHeightPx.toDp() })) {
        // Bug fix (round 3) — root cause found: this header was a hand-rolled Row with NO
        // status-bar inset handling, unlike every other screen in the app (which uses
        // `BackHeader`/`ScreenHeader`, both of which explicitly add
        // `WindowInsets.statusBars.asPaddingValues().calculateTopPadding()`). Since
        // `MainActivity` calls `WindowCompat.setDecorFitsSystemWindows(window, false)` app-wide
        // (edge-to-edge drawing), this header was rendering partly UNDER the status bar, and the
        // content below it did not start at the same rhythm (`Spacing.listTop`) every other
        // screen uses — reusing `BackHeader` fixes both in one move instead of re-deriving the
        // inset math by hand a second time.
        //
        // Item 1/6 (Workout UI fixes plan, LOCKED) — "Finish" moved out of the header's trailing
        // slot into a floating pill docked bottom-right (see `FinishFab` below); the header now
        // shows just the back arrow and the session's own title (falling back to the local date,
        // then a generic label — same fallback chain `WorkoutDetailScreen` already uses).
        BeastHeroHeader(
            title = state.session?.title ?: state.session?.localDate ?: "Workout",
            eyebrow = "Live workout",
            subtitle = if (state.blocks.isEmpty()) "Add your first exercise" else {
                val done = state.blocks.sumOf { bl -> bl.sets.count { it.completedAt != null } }
                val total = state.blocks.sumOf { bl -> bl.sets.size }
                "$done of $total sets done"
            },
            leading = { on ->
                BeastHeroIconButton(
                    icon = com.daybook.app.ui.icons.ModeIcons.ChevronLeft.bold,
                    contentDescription = "Back",
                    onClick = { focusManager.clearFocus(force = true); onNavigateBack() },
                    onHero = on
                )
            }
        )

        // Bug fix (post-A6) — the stats card and the +Add Exercise/Discard actions used to live
        // as `item {}` entries inside the same `fillMaxSize()` LazyColumn as the (often empty)
        // exercise blocks list. With zero blocks that put a huge dead area wherever the
        // LazyColumn's layout pass placed the short content, reading as broken rather than an
        // intentional empty state. Now: the stats card is a plain, non-lazy child directly under
        // the header (no gap), and the blocks region is the ONLY flexible (`weight(1f)`) child —
        // it only claims space once there is content to show. Empty, it renders inline (zero
        // height); non-empty, it becomes the scrollable list with the action buttons at its end.
        val statsHeader: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth()) {
            Spacer(Modifier.height(14.dp))
            BeastCard(tint = BeastTints.Neutral, glow = true, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    // §3.2/§4.2 — the elapsed-time ring against a typical 60-minute session
                    // baseline. Kept a LIVE ticker off `viewModel.elapsedSeconds`, same as the
                    // StatCol it replaces — see [[appforfood-workout-feedback]].
                    val elapsedLabel = formatElapsed(elapsed)
                    val ringInteraction = remember { MutableInteractionSource() }
                    // Item 8 — the duration ring and the rest ring are siblings in one
                    // centre-aligned column, so they share a vertical axis and the card's height
                    // is fixed by the taller (left) side. See [RestRing] for why the rest ring is
                    // ALWAYS composed.
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box {
                            RingStat(
                                progress = (elapsed / 3600f),
                                ringColor = BeastPalette.hotAccent(),
                                size = 108.dp,
                                strokeWidth = 9.dp,
                                // Feature addition — tapping the ring opens the duration editor, for
                                // the "I forgot to end this on time" case (or any mid-session fix).
                                modifier = Modifier.clickableImpl(ringInteraction) { showEditDuration = true }
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    // Bug fix — an hours-long session ("1:53:32") at a fixed 22sp
                                    // overflowed the ring's inner circle and crossed the stroke.
                                    // Sessions with an hour digit get a smaller size so it stays inside.
                                    Text(
                                        elapsedLabel,
                                        style = BeastText.BigNumber.copy(fontSize = if (elapsedLabel.count { it == ':' } > 1) 15.sp else 20.sp),
                                        color = com.daybook.app.ui.workout.beast.beastAccentInk(),
                                        maxLines = 1
                                    )
                                    Text("DURATION", style = BeastText.MicroLabel, color = DaybookColors.TextMuted)
                                }
                            }
                            // A small edit badge makes the ring's tap target discoverable rather than
                            // a hidden gesture.
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(DaybookColors.SurfaceElevated)
                                    .border(1.dp, DaybookColors.Hairline, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Filled.Edit,
                                    contentDescription = "Edit duration",
                                    tint = DaybookColors.TextMuted,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                        RestRing(
                            remainingSeconds = restRemaining,
                            totalSeconds = restTotal,
                            onClick = {
                                // Running (or in its "Done" hold): tapping stops it — the same
                                // meaning un-ticking the set that started it already has. Idle:
                                // reopens the rest picker for whichever block last started one.
                                if (restRemaining != null) viewModel.cancelRest()
                                else restBlockId?.let { restSheetForBlock = it }
                            },
                            actionable = restRemaining != null || restBlockId != null
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BeastStatTile(
                            value = formatVolume(state.stats.totalVolumeKg, weightUnit),
                            label = "Volume", hue = BeastTints.Mint.accent, icon = DaybookIcons.BarChart,
                            modifier = Modifier.fillMaxWidth()
                        )
                        BeastStatTile(
                            value = "${state.stats.setCount}",
                            label = "Sets", hue = BeastTints.SlateBlue.accent, icon = DaybookIcons.Task,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                // Item 8 — the "Rest: 45s" pill that used to be appended here, INSIDE the card
                // and behind an `if (restRemaining != null)`, is gone: it made the card grow (and
                // everything below it reflow) the instant a set was ticked. The countdown is a
                // permanently-reserved ring next to the duration ring instead — see [RestRing].
            }
            if (state.blocks.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                SessionTimeStrip(
                    exerciseCount = state.blocks.size,
                    allCollapsed = allCollapsed,
                    onToggleCollapseAll = {
                        focusManager.clearFocus(force = true)
                        collapsedIds = if (allCollapsed) emptyList() else displayBlocks.map { it.block.id }
                    },
                    showRemaining = showTimedRemaining,
                    remainingSeconds = sessionRemainingSeconds,
                    onOpenList = { focusManager.clearFocus(force = true); showExerciseList = true }
                )
            }
            Spacer(Modifier.height(16.dp))
        }
        }

        if (state.blocks.isEmpty()) {
            // No dead scroll area: the action sits directly under the stats card, and a single
            // trailing Spacer absorbs whatever room is left at the BOTTOM of the screen only.
            // Round 2 fix — "Discard" moved out of here into the bottom Discard/Finish bar below,
            // so it's always in the same place regardless of whether there are any blocks yet.
            Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.screenH)) {
                statsHeader()
                GhostButton(
                    text = "+ Add Exercise",
                    onClick = { focusManager.clearFocus(force = true); onPickExercise() },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.weight(1f))
        } else {
            LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = Spacing.screenH)) {
                item(key = "stats-header") { statsHeader() }
                itemsIndexed(displayBlocks, key = { _, it -> it.block.id }) { index, blockUi ->
                    val handleContent: @Composable () -> Unit = { DragHandle(dragReorder, blockUi.block.id, handleSize = 44.dp) }
                    ExerciseBlockCard(
                        blockUi = blockUi,
                        weightUnit = weightUnit,
                        onNotesChange = { viewModel.setExerciseNotes(blockUi.block.id, it) },
                        onRestClick = { restSheetForBlock = blockUi.block.id },
                        runningSetId = setTimer?.setId,
                        onStartSetTimer = { setId ->
                            val rest = blockUi.block.restSeconds
                            if (rest != null && rest > 0) restBlockId = blockUi.block.id
                            viewModel.startSetTimer(blockUi.block.id, setId)
                        },
                        onStopSetTimer = { viewModel.stopSetTimer() },
                        onAddSet = { viewModel.addSet(blockUi.block.id, blockUi.block.exerciseId) },
                        onToggleComplete = { setId ->
                            // H8 fix — completing a set is the trigger the per-block rest timer was
                            // built for; previously the only way to start it was re-opening the rest
                            // picker sheet. `set.completedAt == null` here means the tap is about to
                            // MARK the set complete (toggleSetComplete flips it after this reads).
                            val wasIncomplete = blockUi.sets.firstOrNull { s -> s.id == setId }?.completedAt == null
                            viewModel.toggleSetComplete(setId)
                            val rest = blockUi.block.restSeconds
                            if (wasIncomplete) {
                                if (rest != null && rest > 0) {
                                    // Item 8 — remember whose timer this is, so the rest ring's
                                    // tap can reopen the right block's rest picker.
                                    restBlockId = blockUi.block.id
                                    viewModel.startRest(rest)
                                }
                            } else {
                                viewModel.cancelRest()
                            }
                        },
                        onUpdateWeight = { setId, v -> viewModel.updateSetWeight(setId, v) },
                        onUpdateReps = { setId, v -> viewModel.updateSetReps(setId, v) },
                        onUpdateDuration = { setId, v -> viewModel.updateSetDuration(setId, v) },
                        onUpdateDistance = { setId, v -> viewModel.updateSetDistance(setId, v) },
                        onDeleteSet = { viewModel.deleteSet(it) },
                        onOverflow = { blockOverflowFor = blockUi.block.id },
                        onOpenHistory = { historyFor = Triple(blockUi.block.exerciseId, blockUi.exerciseName, blockUi.trackingMode) },
                        onSetRest = { sec ->
                            viewModel.setExerciseRest(blockUi.block.id, sec)
                            if (sec == null) viewModel.cancelRest()
                        },
                        onUpdateSetType = { setId, t -> viewModel.updateSetType(setId, t) },
                        onRequestRemove = { removeConfirmFor = blockUi.block.id },
                        dragHandle = if (displayBlocks.size > 1) handleContent else null,
                        collapsed = blockUi.block.id in collapsedIds,
                        onToggleCollapsed = {
                            val id = blockUi.block.id
                            collapsedIds = if (id in collapsedIds) collapsedIds - id else collapsedIds + id
                        },
                        modifier = Modifier.dragItem(dragReorder, blockUi.block.id)
                            // animateItem on the dragged row would animate its slot change on top of
                            // the drag offset compensation (visible jump), so it is skipped while held.
                            .then(if (reduceMotion || dragReorder.draggedKey == blockUi.block.id) Modifier else Modifier.animateItem())
                    )
                    Spacer(Modifier.height(12.dp))
                }
                item {
                    GhostButton(
                        text = "+ Add Exercise",
                        onClick = { focusManager.clearFocus(force = true); onPickExercise() },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    // Item 1 (Workout UI fixes plan, LOCKED) + round 2 feedback — "Discard" and "Finish" now dock
    // together as one bottom bar (Discard left, Finish right) instead of Discard living inside the
    // scrolling list and Finish floating alone; both stay visible while scrolling, never push
    // content. Finish keeps its compact-pill styling (PrimaryButton itself always fills its row).
    // Bug fix — this used to be a bare Row with no backing, so scrolled list content showed
    // through/behind it; `BeastStickyBar` gives it a scrim + solid footer, proper insets, padding.
    Column(Modifier.align(Alignment.BottomCenter).onSizeChanged { barHeightPx = it.height }) {
    TimerDock(
        setTimer = setTimer,
        restRemainingSeconds = restRemaining,
        onAdjustSet = { viewModel.adjustSetTimer(it) },
        onStopSet = { viewModel.stopSetTimer() },
        onAdjustRest = { viewModel.adjustRest(it) },
        onSkipRest = { viewModel.cancelRest() }
    )
    BeastStickyBar {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GhostButton(text = "Discard", onClick = { showDiscardConfirm = true }, filled = true)
            // Item 12 — Finish now opens the photo-capture sheet instead of finishing directly;
            // the sheet's own Finish button is what actually calls `viewModel.finish()`.
            FinishFab(onClick = { focusManager.clearFocus(force = true); showFinishSheet = true })
        }
    }
    }
    UndoSnack(token = errorToken, text = errorMessage ?: "")
    }

    if (showFinishSheet) {
        FinishWorkoutSheet(
            photos = sessionPhotos,
            onDismiss = { showFinishSheet = false },
            onDiscard = { showFinishSheet = false; showDiscardConfirm = true },
            onFinish = { showFinishSheet = false; viewModel.finish() },
            onCapture = launchCapture,
            onRetake = { photo -> viewModel.removePhoto(photo); launchCapture() },
            onRemove = { photo -> viewModel.removePhoto(photo) }
        )
    }

    // §2.15 fix — this used to hardcode "0" ("Off"), so the sheet never reflected the block's
    // actual rest setting (visible correctly on the card header just above it).
    val restSheetBlockUi = state.blocks.firstOrNull { it.block.id == restSheetForBlock }
    SortSheet(
        visible = restSheetForBlock != null,
        onDismiss = { restSheetForBlock = null },
        title = "Rest timer",
        sortOptions = REST_OPTIONS.map { (k, v) -> SortOption(k.toString(), v) },
        selectedSortKey = (restSheetBlockUi?.block?.restSeconds ?: 0).toString(),
        onSelectSort = { key ->
            val blockId = restSheetForBlock
            if (blockId != null) {
                val seconds = key.toInt()
                viewModel.setExerciseRest(blockId, seconds.takeIf { it > 0 })
                if (seconds > 0) {
                    restBlockId = blockId   // item 8 — see `restBlockId`'s declaration
                    viewModel.startRest(seconds)
                } else {
                    viewModel.cancelRest()
                }
            }
        },
        dismissOnSelect = true,
        neutralHeader = true
    )

    if (showExerciseList) {
        val runningIdx = setTimer?.let { t -> state.blocks.indexOfFirst { it.block.id == t.blockId } }?.takeIf { it >= 0 }
        val progress = exerciseProgress(state.blocks.map { b -> b.sets.map { it.completedAt != null } }, runningIdx)
        val entries = state.blocks.mapIndexed { i, b ->
            ExerciseListEntry(
                name = b.exerciseName,
                progress = progress[i],
                target = exerciseTargetLabel(b.trackingMode, b.sets.map { it.durationSeconds }),
                setsDone = b.sets.count { it.completedAt != null },
                setsTotal = b.sets.size
            )
        }
        ExerciseListSheet(
            entries = entries,
            remainingSeconds = if (showTimedRemaining) sessionRemainingSeconds else null,
            runningSeconds = setTimer?.remainingSeconds,
            onDismiss = { showExerciseList = false },
            onJump = { index ->
                showExerciseList = false
                // View-only navigation: the session model has no "current exercise" to switch, so
                // jumping just scrolls the list. The clocks live in the ViewModel and are untouched.
                listScope.launch {
                    if (reduceMotion) listState.scrollToItem(index + 1) else listState.animateScrollToItem(index + 1)
                }
            }
        )
    }

    val overflowBlockId = blockOverflowFor
    val overflowBlock = state.blocks.firstOrNull { it.block.id == overflowBlockId }
    BottomSheetMenu(
        visible = overflowBlock != null,
        onDismiss = { blockOverflowFor = null },
        actions = overflowBlock?.let { bu ->
            val id = bu.block.id
            val cur = bu.block.restSeconds
            fun setRest(sec: Int?) {
                viewModel.setExerciseRest(id, sec)
                if (sec == null) viewModel.cancelRest()
                blockOverflowFor = null
            }
            listOf(
                SheetAction(Icons.Filled.Refresh, if (cur != null) "Rest timer: on (tap to turn off)" else "Rest timer: off (tap to turn on)") {
                    setRest(if (cur != null) null else 90)
                },
                SheetAction(Icons.Filled.Refresh, "Rest 60s" + if (cur == 60) "  (current)" else "") { setRest(60) },
                SheetAction(Icons.Filled.Refresh, "Rest 90s" + if (cur == 90) "  (current)" else "") { setRest(90) },
                SheetAction(Icons.Filled.Refresh, "Rest 2m" + if (cur == 120) "  (current)" else "") { setRest(120) },
                SheetAction(Icons.Filled.Refresh, "Rest 3m" + if (cur == 180) "  (current)" else "") { setRest(180) },
                SheetAction(Icons.Filled.Edit, "History and how-to") {
                    historyFor = Triple(bu.block.exerciseId, bu.exerciseName, bu.trackingMode)
                    blockOverflowFor = null
                },
                SheetAction(Icons.Filled.Delete, "Remove exercise", destructive = true) {
                    removeConfirmFor = id; blockOverflowFor = null
                }
            )
        } ?: emptyList()
    )
    ConfirmDeleteDialog(
        visible = removeConfirmFor != null,
        itemName = "exercise",
        title = "Remove this exercise?",
        body = "Its sets in this workout are removed.",
        onConfirm = { removeConfirmFor?.let { viewModel.removeExercise(it) }; removeConfirmFor = null },
        onDismiss = { removeConfirmFor = null }
    )

    ConfirmDeleteDialog(
        visible = showDiscardConfirm,
        itemName = "workout",
        title = "Discard this workout?",
        body = "This can't be undone.",
        onConfirm = { viewModel.discard() },
        onDismiss = { showDiscardConfirm = false }
    )

    val history = historyFor
    if (history != null) {
        ExerciseHistorySheet(
            exerciseId = history.first,
            exerciseName = history.second,
            trackingMode = history.third,
            onDismiss = { historyFor = null }
        )
    }

    if (showEditDuration) {
        EditDurationDialog(
            currentElapsedSeconds = elapsed,
            onDismiss = { showEditDuration = false },
            onConfirm = { newSeconds -> viewModel.setElapsedSeconds(newSeconds); showEditDuration = false }
        )
    }
}

/** Time-left strip under the stats card: total remaining time for timed (DURATION) sessions plus
 *  the entry point to the exercise list. Always laid out when the session has exercises, so its
 *  height never changes as the clock ticks. */
@Composable
private fun SessionTimeStrip(exerciseCount: Int, allCollapsed: Boolean, onToggleCollapseAll: () -> Unit, showRemaining: Boolean, remainingSeconds: Long, onOpenList: () -> Unit) {
    val shape = RoundedCornerShape(Radius.md)
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = StateTokens.minTouch)
            .clip(shape)
            .background(DaybookColors.SurfaceElevated)
            .border(1.dp, DaybookColors.Hairline, shape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showRemaining) {
            val label = formatElapsed(remainingSeconds)
            Column(
                Modifier.semantics {
                    contentDescription = "Session time remaining, ${remainingSeconds / 60} minutes ${remainingSeconds % 60} seconds"
                }
            ) {
                Text("TIME LEFT", style = BeastText.MicroLabel, color = DaybookColors.TextMuted)
                Text(label, style = DaybookText.Numeral, color = com.daybook.app.ui.workout.beast.beastAccentInk(), maxLines = 1)
            }
        } else {
            Text(
                if (exerciseCount == 1) "1 exercise" else "$exerciseCount exercises",
                style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted
            )
        }
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .heightIn(min = StateTokens.minTouch)
                .clickableRole(remember { MutableInteractionSource() }, Role.Button, onToggleCollapseAll)
                .padding(horizontal = 8.dp)
                .semantics { contentDescription = if (allCollapsed) "Expand all exercises" else "Minimize all exercises to reorder" },
            contentAlignment = Alignment.Center
        ) {
            Text(if (allCollapsed) "Expand all" else "Minimize / Reorder", style = DaybookText.CardSubtitle, color = com.daybook.app.ui.workout.beast.beastAccentInk())
        }
        Box(
            Modifier
                .heightIn(min = StateTokens.minTouch)
                .clickableRole(interaction, Role.Button, onOpenList)
                .padding(horizontal = 8.dp)
                .semantics { contentDescription = "Open exercise list" },
            contentAlignment = Alignment.Center
        ) {
            Text("View all  ›", style = DaybookText.CardSubtitle, color = com.daybook.app.ui.workout.beast.beastAccentInk())
        }
    }
}

/** Floating clock controls above the Discard/Finish bar: shown only while an exercise clock or a
 *  rest is running, as an overlay so it never reflows the exercise cards. */
@Composable
private fun TimerDock(
    setTimer: SetTimerUi?,
    restRemainingSeconds: Long?,
    onAdjustSet: (Int) -> Unit,
    onStopSet: () -> Unit,
    onAdjustRest: (Int) -> Unit,
    onSkipRest: () -> Unit
) {
    val restRunning = (restRemainingSeconds ?: 0L) > 0L
    if (setTimer == null && !restRunning) return
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.screenH)
            .clip(RoundedCornerShape(Radius.lg))
            .background(DaybookColors.Surface)
            .border(1.dp, DaybookColors.Hairline, RoundedCornerShape(Radius.lg))
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        if (setTimer != null) {
            ClockAdjustRow(
                label = "EXERCISE", seconds = setTimer.remainingSeconds,
                what = "exercise time", onAdjust = onAdjustSet, onStop = onStopSet
            )
        }
        if (restRunning) {
            ClockAdjustRow(
                label = "REST", seconds = restRemainingSeconds ?: 0L,
                what = "rest time", onAdjust = onAdjustRest, onStop = onSkipRest,
                step = REST_STEP_SECONDS, stopText = "Skip", stopDescription = "Skip rest"
            )
        }
    }
}

@Composable
private fun ClockAdjustRow(
    label: String,
    seconds: Long,
    what: String,
    onAdjust: (Int) -> Unit,
    onStop: (() -> Unit)?,
    step: Int = TIMER_STEP_SECONDS,
    stopText: String = "Stop",
    stopDescription: String = "Stop exercise timer"
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = BeastText.MicroLabel, color = DaybookColors.TextMuted)
            Text(formatElapsed(seconds), style = DaybookText.Numeral, color = com.daybook.app.ui.workout.beast.beastAccentInk(), maxLines = 1)
        }
        ClockStepButton(
            text = "−${step}s",
            description = "Subtract $step seconds from $what",
            longDescription = "Subtract $TIMER_LONG_STEP_SECONDS seconds from $what",
            onClick = { onAdjust(-step) },
            onLongClick = { onAdjust(-TIMER_LONG_STEP_SECONDS) }
        )
        ClockStepButton(
            text = "+${step}s",
            description = "Add $step seconds to $what",
            longDescription = "Add $TIMER_LONG_STEP_SECONDS seconds to $what",
            onClick = { onAdjust(step) },
            onLongClick = { onAdjust(TIMER_LONG_STEP_SECONDS) }
        )
        if (onStop != null) {
            ClockStepButton(
                text = stopText, description = stopDescription,
                longDescription = stopDescription, onClick = onStop, onLongClick = onStop
            )
        }
    }
}

/** >= 48dp tap target. Tap = +/-10s; long-press = +/-30s (optional extra). */
@Composable
private fun ClockStepButton(
    text: String,
    description: String,
    longDescription: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(Radius.md)
    Box(
        Modifier
            .size(width = 60.dp, height = StateTokens.minTouch)
            .clip(shape)
            .background(DaybookColors.SurfaceElevated)
            .border(1.dp, DaybookColors.Hairline, shape)
            .combinedClickableImpl(
                interaction = interaction,
                onLongClickLabel = longDescription,
                onLongClick = onLongClick,
                onClick = onClick
            )
            .semantics { role = Role.Button; contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = DaybookText.Numeral, color = DaybookColors.TextPrimary, maxLines = 1)
    }
}

private data class ExerciseListEntry(
    val name: String,
    val progress: ExerciseProgress,
    val target: String,
    val setsDone: Int,
    val setsTotal: Int
)

/** Read-only overview of every exercise (done / current / remaining + target). Pure UI state: it
 *  does not touch the ViewModel's clocks, so they keep running underneath. Tapping a row only
 *  scrolls the session list to that exercise. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExerciseListSheet(
    entries: List<ExerciseListEntry>,
    remainingSeconds: Long?,
    runningSeconds: Long?,
    onDismiss: () -> Unit,
    onJump: (Int) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = com.daybook.app.ui.theme.DaybookColors.SurfaceElevated,
        shape = AppShapes.sheet
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.screenH, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Exercises", style = DaybookText.SectionTitle, color = DaybookColors.TextPrimary, modifier = Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    if (runningSeconds != null) {
                        Text("Running ${formatElapsed(runningSeconds)}", style = DaybookText.Numeral, color = com.daybook.app.ui.workout.beast.beastAccentInk())
                    }
                    if (remainingSeconds != null) {
                        Text("Time left ${formatElapsed(remainingSeconds)}", style = DaybookText.Caption, color = DaybookColors.TextMuted)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                itemsIndexed(entries) { index, e ->
                    val interaction = remember { MutableInteractionSource() }
                    val (statusText, statusColor) = when (e.progress) {
                        ExerciseProgress.DONE -> "Done" to BeastTints.Mint.accent
                        ExerciseProgress.CURRENT -> "Now" to BeastPalette.hotAccent()
                        ExerciseProgress.UPCOMING -> "Next" to DaybookColors.TextMuted
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickableRole(interaction, Role.Button) { onJump(index) }
                            .padding(vertical = 6.dp)
                            .semantics { contentDescription = "${e.name}, $statusText, ${e.target}. Go to exercise" },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                e.name, style = DaybookText.CardTitle,
                                color = if (e.progress == ExerciseProgress.DONE) DaybookColors.TextMuted else DaybookColors.TextPrimary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${e.target} · ${e.setsDone}/${e.setsTotal} done",
                                style = DaybookText.Caption, color = DaybookColors.TextMuted
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(statusText, style = DaybookText.CardSubtitle, color = statusColor)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * Item 8 (Beast Mode round 2026-09-16) — the rest countdown, as a proper ring under the duration
 * ring instead of the pill that used to be appended inside the stats card.
 *
 * **Its space is permanently reserved.** There is no `if (running)` around this composable: it is
 * always laid out at the same fixed size, and only its CONTENT changes between the three states
 * below. That is the whole point of the item — the old pill appeared and disappeared inside the
 * card, so ticking a set grew the card and reflowed every exercise block under it.
 *
 * | State | Ring | Centre |
 * |---|---|---|
 * | idle (`remainingSeconds == null`) | empty, hairline, un-animated | "–", faint |
 * | counting down | draining arc, hot accent | "45s" |
 * | the 5s "Rest over" hold (`remainingSeconds == 0`) | empty, hot accent | "Done" |
 *
 * The arc DRAINS (full → empty) where the duration ring FILLS, which is the correct affordance for
 * a countdown. [RingStat] is reused exactly as-is, so this is visually the same family as the
 * duration ring by construction, one size down (88dp/8dp against 108dp/9dp — secondary, not a
 * competing hero).
 */
@Composable
private fun RestRing(
    remainingSeconds: Long?,
    totalSeconds: Int?,
    onClick: () -> Unit,
    actionable: Boolean,
    modifier: Modifier = Modifier
) {
    val running = remainingSeconds != null
    val interaction = remember { MutableInteractionSource() }
    val accent = BeastPalette.hotAccent()
    // Guarded against a missing/zero total (a rest started before this build, or cancelled mid-
    // tick) — a zero denominator would otherwise be NaN, which draws nothing at all.
    val total = totalSeconds?.takeIf { it > 0 }
    val progress = if (running && total != null) {
        (remainingSeconds!!.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    } else 0f
    // Heartbeat pulse while the rest is running (faster in the last 3 s); one-shot pop on "Done".
    val reduceMotion = com.daybook.app.ui.components.rememberReducedMotion()
    val remaining = remainingSeconds ?: -1L
    val pulseOn = running && !reduceMotion && remaining > 0L
    val pulse = if (pulseOn) {
        val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "restPulse")
        val v by t.animateFloat(
            1f, if (remaining <= 3L) 1.07f else 1.025f,
            androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(if (remaining <= 3L) 450 else 900, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                androidx.compose.animation.core.RepeatMode.Reverse
            ),
            label = "restPulseV"
        )
        v
    } else 1f
    val donePop by androidx.compose.animation.core.animateFloatAsState(
        if (running && remaining == 0L && !reduceMotion) 1.12f else 1f,
        com.daybook.app.ui.components.MotionTokens.bouncySpring(), label = "restDonePop"
    )
    Box(modifier.graphicsLayer { val sc = pulse * donePop; scaleX = sc; scaleY = sc }) {
        RingStat(
            progress = progress,
            ringColor = if (running) accent else DaybookColors.Hairline,
            size = 88.dp,
            strokeWidth = 8.dp,
            // Idle: nothing to animate, and animating the ring to 0 on every recomposition of an
            // inactive control is wasted frames.
            animate = running,
            modifier = if (actionable) Modifier.clickableImpl(interaction, onClick) else Modifier
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    when {
                        remainingSeconds == null -> "–"
                        remainingSeconds > 0L -> "${remainingSeconds}s"
                        else -> "Done"
                    },
                    style = BeastText.BigNumber.copy(fontSize = 18.sp),
                    color = if (running) com.daybook.app.ui.workout.beast.beastAccentInk() else DaybookColors.TextMuted,
                    maxLines = 1
                )
                Text(
                    "REST",
                    style = BeastText.MicroLabel,
                    color = if (running) DaybookColors.TextMuted else DaybookColors.TextFaint
                )
            }
        }
        // Same discoverability badge the duration ring carries, shown only when the tap actually
        // does something (a session that has never started a rest timer has no block to edit).
        if (actionable) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(DaybookColors.SurfaceElevated)
                    .border(1.dp, DaybookColors.Hairline, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = if (running) "Stop rest timer" else "Rest timer",
                    tint = DaybookColors.TextMuted,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

/** Feature addition — "I forgot to end this on time": lets the elapsed time be corrected by
 *  hand, in H/M, rather than only ever ticking forward from when the session actually started. */
@Composable
private fun EditDurationDialog(
    currentElapsedSeconds: Long,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit
) {
    var hours by remember { mutableStateOf((currentElapsedSeconds / 3600).toString()) }
    var minutes by remember { mutableStateOf(((currentElapsedSeconds % 3600) / 60).toString()) }
    DaybookAlertDialog(
        onDismissRequest = onDismiss,
        title = "Edit duration",
        text = {
            Column {
                Text(
                    "Forgot to end the session on time? Set how long you actually worked out.",
                    style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DaybookTextField(
                        value = hours,
                        // §3 fix — no upper clamp meant a stray `999` (or a fat-fingered `500`)
                        // was happily accepted as an hour count.
                        onValueChange = { v -> if (v.all { it.isDigit() } && (v.toIntOrNull() ?: 0) <= 99) hours = v },
                        label = "Hours", placeholder = "0",
                        modifier = Modifier.weight(1f)
                    )
                    DaybookTextField(
                        value = minutes,
                        onValueChange = { v -> if (v.all { it.isDigit() } && v.length <= 2) minutes = v },
                        label = "Minutes", placeholder = "0",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmLabel = "Save",
        onConfirm = {
            val h = hours.toLongOrNull() ?: 0L
            val m = (minutes.toLongOrNull() ?: 0L).coerceIn(0, 59)
            onConfirm(h * 3600 + m * 60)
        },
        dismissLabel = "Cancel",
        onDismiss = onDismiss
    )
}

/** Item 1 (Workout UI fixes plan, LOCKED) + §3.6/§4.2 — a compact pill FAB, now skinned as
 *  [BeastPrimaryButton]'s pill variant (sharper corners, accent-glow shadow) instead of
 *  `PrimaryButton`'s soft styling. Same click target/position/behaviour as before. */
@Composable
private fun FinishFab(onClick: () -> Unit, modifier: Modifier = Modifier) {
    BeastPrimaryButton(text = "Finish", onClick = onClick, modifier = modifier, pill = true)
}

/**
 * Item 12 (BEAST_MODE_ROUND_2026-09-16_PLAN.md) — the "Finish workout?" sheet: up to 3 optional
 * photos (a capture tile while under 3, existing photos otherwise — tap one for Retake/Remove),
 * then Discard/Finish. Optional by construction: Finish is always enabled regardless of photo
 * count. Reuses [ModalBottomSheet] + [BottomSheetMenu], no new sheet primitive.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FinishWorkoutSheet(
    photos: List<WorkoutSessionPhoto>,
    onDismiss: () -> Unit,
    onDiscard: () -> Unit,
    onFinish: () -> Unit,
    onCapture: () -> Unit,
    onRetake: (WorkoutSessionPhoto) -> Unit,
    onRemove: (WorkoutSessionPhoto) -> Unit
) {
    var menuFor by remember { mutableStateOf<WorkoutSessionPhoto?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = com.daybook.app.ui.theme.DaybookColors.SurfaceElevated,
        shape = AppShapes.sheet
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.screenH, vertical = 8.dp)) {
            Text("Finish workout?", style = DaybookText.SectionTitle, color = DaybookColors.TextPrimary)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                photos.forEach { photo ->
                    WorkoutPhotoTile(photo = photo, onClick = { menuFor = photo })
                }
                if (photos.size < 3) {
                    AddPhotoTile(onClick = onCapture)
                }
            }
            Spacer(Modifier.height(10.dp))
            // Owner-decided (item 12, open question 2): phone-only, not backed up. Stated plainly
            // rather than discovered later on a reinstall.
            Text(
                "Photos stay on this phone — they're not backed up.",
                style = DaybookText.Caption,
                color = DaybookColors.TextMuted
            )
            Spacer(Modifier.height(20.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GhostButton(text = "Discard", onClick = onDiscard)
                FinishFab(onClick = onFinish)
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    val target = menuFor
    BottomSheetMenu(
        visible = target != null,
        onDismiss = { menuFor = null },
        actions = listOfNotNull(
            target?.let { p -> SheetAction(Icons.Filled.Edit, "Retake") { onRetake(p); menuFor = null } },
            target?.let { p -> SheetAction(Icons.Filled.Delete, "Remove", destructive = true) { onRemove(p); menuFor = null } }
        )
    )
}

private val PHOTO_TILE_SIZE = 64.dp

@Composable
private fun WorkoutPhotoTile(photo: WorkoutSessionPhoto, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .size(PHOTO_TILE_SIZE)
            .clip(AppShapes.tile)
            .background(DaybookColors.SurfaceElevated)
            .clickableImpl(interaction, onClick)
    ) {
        AsyncImage(
            model = remember(photo.filePath) {
                ImageRequest.Builder(context)
                    .data(java.io.File(photo.filePath))
                    // The file in filesDir IS the store — disk-caching a local file is pointless
                    // and can serve a stale copy after a retake (same reasoning as Avatar.kt's
                    // identical profile-photo pattern).
                    .diskCachePolicy(CachePolicy.DISABLED)
                    .memoryCacheKey(photo.filePath)
                    .crossfade(true)
                    .build()
            },
            contentDescription = "Workout photo",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun AddPhotoTile(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(PHOTO_TILE_SIZE)
            .clip(AppShapes.tile)
            .background(DaybookColors.SurfaceElevated)
            .border(1.dp, DaybookColors.Hairline, AppShapes.tile)
            .clickableImpl(interaction, onClick)
            .semantics { contentDescription = "Add a photo" },
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Filled.Add, contentDescription = null, tint = DaybookColors.TextMuted)
    }
}

@Composable
private fun ExerciseBlockCard(
    blockUi: BlockUi,
    weightUnit: WeightUnit,
    onNotesChange: (String) -> Unit,
    onRestClick: () -> Unit,
    runningSetId: String?,
    onStartSetTimer: (String) -> Unit,
    onStopSetTimer: () -> Unit,
    onAddSet: () -> Unit,
    onToggleComplete: (String) -> Unit,
    onUpdateWeight: (String, Float?) -> Unit,
    onUpdateReps: (String, Int?) -> Unit,
    onUpdateDuration: (String, Int?) -> Unit,
    onUpdateDistance: (String, Float?) -> Unit,
    onDeleteSet: (String) -> Unit,
    onOverflow: () -> Unit,
    onOpenHistory: () -> Unit,
    onSetRest: (Int?) -> Unit,
    onUpdateSetType: (String, String) -> Unit,
    onRequestRemove: () -> Unit,
    dragHandle: (@Composable () -> Unit)?,
    collapsed: Boolean,
    onToggleCollapsed: () -> Unit,
    modifier: Modifier = Modifier
) {
    // §3 fix — this used to call `onNotesChange` (a DB write) on every keystroke, contradicting
    // this composable's own stated "save on focus-loss, never per-keystroke" convention
    // (`EditableSetCell`'s KDoc below). Now commits only on focus-loss, matching that cell.
    var notesText by remember(blockUi.block.id) { mutableStateOf(blockUi.block.notes.orEmpty()) }
    var notesWasFocused by remember(blockUi.block.id) { mutableStateOf(false) }
    val nameInteraction = remember { MutableInteractionSource() }
    val restInteraction = remember { MutableInteractionSource() }
    // §3.7/§4.2 — the block picks up its exercise's muscle-group tint instead of always Neutral.
    val tint = muscleTint(blockUi.primaryMuscle)
    if (collapsed) {
        val doneSets = blockUi.sets.count { it.completedAt != null }
        val restSecsC = blockUi.block.restSeconds
        BeastAccentCard(hue = tint.accent, modifier = modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                dragHandle?.invoke()
                ExerciseThumbnail(
                    imageId = blockUi.imageId, hasStartPeak = blockUi.hasStartPeak,
                    fallbackIcon = DaybookIcons.Category, tint = tint, size = 36.dp,
                    primaryMuscle = blockUi.primaryMuscle, equipment = blockUi.equipment
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    blockUi.exerciseName,
                    style = DaybookText.CardTitle.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold),
                    color = tint.accent, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text("$doneSets/${blockUi.sets.size}", style = DaybookText.CardSubtitle, color = tint.onFill)
                if (restSecsC != null && restSecsC > 0) {
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.clip(CircleShape).background(tint.fillRaised).padding(horizontal = 8.dp, vertical = 3.dp)) {
                        Text(REST_OPTIONS[restSecsC] ?: "${restSecsC}s", style = DaybookText.CardSubtitle, color = tint.onFill)
                    }
                }
                CircleIconButton(icon = Icons.Filled.KeyboardArrowDown, contentDescription = "Expand exercise", onClick = onToggleCollapsed)
            }
        }
        return
    }
    BeastAccentCard(hue = tint.accent, modifier = modifier.fillMaxWidth()) {
        // Owner feedback round 4 (2026-09-20) — Top-alignment (from the prior spacing pass, meant
        // to keep the icon buttons pinned to a wrapped 3-line name's first line) broke the far more
        // common case: a short, single-line name no longer lines up with the 40dp thumbnail beside
        // it. Back to CenterVertically — the actual name-crowds-the-notes-field bug that pass fixed
        // was the spacer height below this Row, not this alignment, so reverting it doesn't
        // reintroduce that issue.
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            ExerciseThumbnail(
                imageId = blockUi.imageId,
                hasStartPeak = blockUi.hasStartPeak,
                fallbackIcon = DaybookIcons.Category,
                tint = tint,
                size = 40.dp,
                // Item 3 — equipment/muscle fallback art for a fully-described exercise with no
                // RepDB photo.
                primaryMuscle = blockUi.primaryMuscle,
                equipment = blockUi.equipment
            )
            Spacer(Modifier.width(12.dp))
            Text(
                blockUi.exerciseName, style = DaybookText.CardTitle.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold),
                color = tint.accent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).clickableImpl(nameInteraction, onOpenHistory)
            )
            dragHandle?.invoke()
            CircleIconButton(icon = Icons.Filled.KeyboardArrowUp, contentDescription = "Collapse exercise", onClick = onToggleCollapsed)
            CircleIconButton(icon = Icons.Filled.MoreVert, contentDescription = "More", onClick = onOverflow)
        }
        Spacer(Modifier.height(Spacing.sm))
        DaybookTextField(
            value = notesText,
            onValueChange = { notesText = it.replace('\n', ' ') },
            label = null, placeholder = "Add a note or cue…",
            // Wraps to as many lines as the cue needs (it used to clip to one line mid-sentence).
            singleLine = false,
            tint = tint,
            modifier = Modifier.onFocusChanged { state ->
                if (notesWasFocused && !state.isFocused) onNotesChange(notesText)
                notesWasFocused = state.isFocused
            }
        )
        Spacer(Modifier.height(6.dp))
        val restSecs = blockUi.block.restSeconds
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .heightIn(min = StateTokens.minTouch)
                    .clip(CircleShape)
                    .background(tint.fillRaised)
                    .clickableImpl(restInteraction, onRestClick)
                    .padding(horizontal = 14.dp)
                    .semantics { contentDescription = "Rest timer length, opens presets" },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (restSecs != null && restSecs > 0) "Rest  ${REST_OPTIONS[restSecs] ?: "${restSecs}s"}" else "Rest  off",
                    style = DaybookText.CardSubtitle, color = tint.onFill
                )
            }
            Spacer(Modifier.weight(1f))
            androidx.compose.material3.Switch(
                checked = restSecs != null && restSecs > 0,
                onCheckedChange = { on -> onSetRest(if (on) 90 else null) },
                modifier = Modifier.semantics { contentDescription = "Rest timer on or off" }
            )
        }
        Spacer(Modifier.height(8.dp))
        SetTable(
            blockUi = blockUi, tint = tint, weightUnit = weightUnit, onToggleComplete = onToggleComplete,
            onUpdateWeight = onUpdateWeight, onUpdateReps = onUpdateReps,
            onUpdateDuration = onUpdateDuration, onUpdateDistance = onUpdateDistance,
            onDeleteSet = onDeleteSet, onUpdateSetType = onUpdateSetType
        )
        if (isTimedTrackingMode(blockUi.trackingMode)) {
            Spacer(Modifier.height(8.dp))
            val runningHere = blockUi.sets.firstOrNull { it.id == runningSetId }
            val nextSet = blockUi.sets.firstOrNull { it.completedAt == null && (it.durationSeconds ?: 0) > 0 }
            if (runningHere != null) {
                GhostButton(
                    text = "Stop timer (set ${runningHere.setNumber})",
                    onClick = onStopSetTimer, modifier = Modifier.fillMaxWidth()
                )
            } else if (nextSet != null) {
                GhostButton(
                    text = "Start set ${nextSet.setNumber} · ${nextSet.durationSeconds}s",
                    onClick = { onStartSetTimer(nextSet.id) },
                    enabled = runningSetId == null,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        GhostButton(text = "+ Add Set", onClick = onAddSet, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SetTable(
    blockUi: BlockUi,
    tint: com.daybook.app.ui.theme.CardTint,
    weightUnit: WeightUnit,
    onToggleComplete: (String) -> Unit,
    onUpdateWeight: (String, Float?) -> Unit,
    onUpdateReps: (String, Int?) -> Unit,
    onUpdateDuration: (String, Int?) -> Unit,
    onUpdateDistance: (String, Float?) -> Unit,
    onDeleteSet: (String) -> Unit,
    onUpdateSetType: (String, String) -> Unit
) {
    val columns = columnsFor(blockUi.trackingMode)
    // Redesign — the per-row bin icon is gone: it was both a mis-tap hazard (sitting right next
    // to the COMPLETE checkmark, same row height) and, since it had no matching header cell, the
    // reason the header row and the data rows didn't line up column-for-column. Deleting a set is
    // now a deliberate long-press on its SET number, opening the same bottom-sheet-menu pattern
    // the block header's own "More" overflow already uses.
    var deleteSetTarget by remember(blockUi.block.id) { mutableStateOf<String?>(null) }
    val haptics = com.daybook.app.ui.theme.rememberDaybookHaptics()
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            columns.forEach { c ->
                // Round 2 fix — these used to left-align, so adjacent long labels (e.g. "PREVIOUS"
                // next to "DISTANCE") ran together with no visible gap between columns. Centering
                // each label over its own column (matching the centered body cells below) is what
                // actually separates them.
                Text(
                    columnLabel(c, weightUnit), style = DaybookText.Caption, color = DaybookColors.TextMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        blockUi.sets.forEach { s ->
            // §3 fix — `prCelebration`'s internal `remember` used to be positional inside this
            // plain `forEach` loop (not a keyed `items`), so once sets became deletable (§2.9) a
            // deletion could shift every later row's position and mis-attribute its PR pulse to
            // the wrong set. `key(s.id)` gives each row's subtree its own remembered slot.
            key(s.id) {
            val prevForSet = blockUi.previous[s.setNumber]
            val completed = s.completedAt != null
            // Bug fix round 3 (coordinator-confirmed) — `EditableSetCell` only commits typed text
            // to the DB (and so to `s.weightKg`/`s.reps`/etc.) on focus-loss, by design. Evaluating
            // `isPersonalRecord` straight off `s` therefore judged the PR badge/highlight against
            // the OLD, already-committed number while the user was still mid-keystroke on a new
            // one — the badge could show (or fail to show) a PR that plainly didn't match the
            // digits on screen until the field lost focus and re-committed.
            //
            // Fix: mirror each PR-relevant cell's LIVE (uncommitted) text up to this row via
            // `EditableSetCell`'s `onTextChange`, and evaluate against a "candidate" `WorkoutSet`
            // built from that live text where it parses, falling back to the last COMMITTED value
            // (`s.<field>`) whenever the live text is blank/unparsable — the same "bad input ->
            // null -> falls back" shape `onCommit`'s own `toFloatOrNull()/toIntOrNull()` already
            // uses, so a cleared/ambiguous field reverts to the true committed state rather than
            // ever crashing or silently zeroing a PR check. The commit-on-blur persistence timing
            // itself is untouched — this only changes what the badge/highlight are computed from.
            // C1 fix — the WEIGHT cell is now shown/edited in the user's `weightUnit`, so its live
            // text is in that unit; seed and reconvert through `kgToLb`/`lbToKg` to keep this
            // (kg-space) candidate consistent with the committed `s.weightKg` column.
            var liveWeightText by remember { mutableStateOf(formatEditableNumber(displayWeight(s.weightKg, weightUnit))) }
            var liveRepsText by remember { mutableStateOf(s.reps?.toString() ?: "") }
            var liveDurationText by remember { mutableStateOf(s.durationSeconds?.toString() ?: "") }
            var liveDistanceText by remember { mutableStateOf(formatEditableNumber(s.distanceMeters?.let { it / 1000f })) }
            val candidateSet = s.copy(
                weightKg = liveWeightText.toFloatOrNull()?.let { storedWeightKg(it, weightUnit) } ?: s.weightKg,
                reps = liveRepsText.toIntOrNull() ?: s.reps,
                durationSeconds = liveDurationText.toIntOrNull() ?: s.durationSeconds,
                // DISTANCE is edited/displayed in km (matches the cell below) but stored in metres.
                distanceMeters = liveDistanceText.toFloatOrNull()?.let { it * 1000f } ?: s.distanceMeters
            )
            val isPr = completed && isPersonalRecord(candidateSet, blockUi.best, blockUi.trackingMode)
            // Screenshot-confirmed fix — `tint.fillRaised` alone read as almost no different from
            // the block's own resting background, so a completed set barely registered at a
            // glance. Still the block's own muscle tint (§3.5/§4.2's "no flat green wash" call
            // stands), just at a strength that actually reads as "done": accent-tinted fill,
            // animated in the instant `completedAt` flips from null so the transition itself
            // draws the eye, plus a solid accent bar down the row's left edge for a highlight that
            // survives even if the fill tint is close to the block colour on a given tint/theme.
            Row(
                Modifier
                    .fillMaxWidth()
                    .beastSetRow(completed)
                    .prCelebration(trigger = isPr)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                columns.forEach { c ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        when (c) {
                            // Redesign — hold the SET number to delete this set, replacing the
                            // old always-visible bin icon column. Same `combinedClickableImpl`
                            // long-press pattern the bottom nav already uses; only this cell
                            // carries the gesture so the editable WEIGHT/REPS/etc. cells keep
                            // their normal tap-to-focus behaviour untouched.
                            SetColumn.SET -> {
                                val setInteraction = remember { MutableInteractionSource() }
                                Box(
                                    Modifier
                                        .clip(CircleShape)
                                        .combinedClickableImpl(
                                            interaction = setInteraction,
                                            onLongClickLabel = "Delete set",
                                            onLongClick = { deleteSetTarget = s.id },
                                            onClick = { deleteSetTarget = s.id }
                                        )
                                        .padding(6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isPr) {
                                        PrBadge()
                                    } else {
                                        val typeLabel = when (s.setType) { "WARMUP" -> "W"; "DROPSET" -> "D"; "FAILURE" -> "F"; else -> null }
                                        // Warm-ups are excluded from the working-set numbering.
                                        val workingNo = blockUi.sets.takeWhile { it.id != s.id }.count { it.setType != "WARMUP" } + 1
                                        Text(
                                            typeLabel ?: "$workingNo",
                                            style = DaybookText.CardSubtitle,
                                            color = if (typeLabel != null) tint.accent else DaybookColors.TextPrimary,
                                            fontWeight = if (typeLabel != null) androidx.compose.ui.text.font.FontWeight.ExtraBold else null
                                        )
                                    }
                                }
                            }
                            // User feedback round — bumping this to CardSubtitle (14sp, kept per
                            // user's "as expected" confirmation) made longer values like
                            // "20.0kg × 12" wrap to a second line inside this equal-weight column,
                            // unlike every other single-line cell in the row. Force single line
                            // with ellipsis truncation rather than reverting the size.
                            SetColumn.PREVIOUS -> Text(
                                formatPrevious(prevForSet, weightUnit),
                                style = DaybookText.CardSubtitle,
                                color = DaybookColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                softWrap = false
                            )
                            // Item 4 (Workout UI fixes plan, LOCKED) — these four columns used to
                            // be plain read-only Text (the bug: a new set could only ever be
                            // marked complete, never actually filled in). Now a compact numeric
                            // table-cell field, saving via column-scoped commits (§2.13) on
                            // focus-loss (not per-keystroke, per the decided fix).
                            SetColumn.WEIGHT -> EditableSetCell(
                                // C1 fix — was hard-coded to kg regardless of `weightUnit`; the
                                // cell now displays/accepts values in the user's chosen unit and
                                // converts back to kg on commit so `workout_sets.weight_kg` keeps
                                // meaning kilograms no matter what the user typed.
                                initialValue = formatEditableNumber(displayWeight(s.weightKg, weightUnit)),
                                keyboardType = KeyboardType.Decimal,
                                placeholder = if (weightUnit == WeightUnit.LB) "lb" else "kg",
                                placeholderValue = formatEditableNumber(displayWeight(prevForSet?.weightKg, weightUnit)).ifEmpty { null },
                                onCommit = { text ->
                                    onUpdateWeight(s.id, text.toFloatOrNull()?.let { storedWeightKg(it, weightUnit) })
                                },
                                onTextChange = { liveWeightText = it }
                            )
                            SetColumn.REPS -> EditableSetCell(
                                initialValue = s.reps?.toString() ?: "",
                                keyboardType = KeyboardType.Number,
                                placeholder = "reps",
                                placeholderValue = prevForSet?.reps?.toString(),
                                onCommit = { text -> onUpdateReps(s.id, text.toIntOrNull()) },
                                onTextChange = { liveRepsText = it }
                            )
                            SetColumn.DURATION -> EditableSetCell(
                                initialValue = s.durationSeconds?.toString() ?: "",
                                keyboardType = KeyboardType.Number,
                                placeholder = "sec",
                                placeholderValue = prevForSet?.durationSeconds?.toString(),
                                onCommit = { text -> onUpdateDuration(s.id, text.toIntOrNull()) },
                                onTextChange = { liveDurationText = it }
                            )
                            SetColumn.DISTANCE -> EditableSetCell(
                                // Displayed/edited in km (matches `formatPrevious`'s convention);
                                // stored in metres.
                                initialValue = formatEditableNumber(s.distanceMeters?.let { it / 1000f }),
                                keyboardType = KeyboardType.Decimal,
                                placeholder = "km",
                                placeholderValue = formatEditableNumber(prevForSet?.distanceMeters?.let { it / 1000f }).ifEmpty { null },
                                onCommit = { text -> onUpdateDistance(s.id, text.toFloatOrNull()?.let { it * 1000f }) },
                                onTextChange = { liveDistanceText = it }
                            )
                            // Reference-screenshot fix — the old `CircleIconButton` toggle
                            // (32/36dp circle) read as a small, tentative tap target next to a
                            // reference app's large filled-square checkbox. Swapped to a
                            // rounded-square target (`AppShapes.tile`, the same shape convention
                            // `IconTile`/`TintPicker` swatches already use elsewhere) at a
                            // meaningfully bigger 46dp. A raw solid `Success` fill clashed against
                            // an exercise card's own accent tint (e.g. Rose/Lavender cards), so the
                            // completed state instead reuses the same muted mint tonal look already
                            // used by the Volume/Sets stat tiles above, which reads as "confident"
                            // without fighting the surrounding card color. Row-level green highlight
                            // above is untouched.
                            SetColumn.COMPLETE -> {
                                // Item 10 fix (owner LOCKED decision) — a set with nothing typed in
                                // any of its tracked cells cannot be ticked. `candidateSet` already
                                // mirrors live uncommitted text (see the PR-badge comment above),
                                // so this enables the tick the instant a digit is typed, not only
                                // after the field commits on blur. Already-completed rows stay
                                // tappable regardless, so un-ticking is never blocked.
                                val canComplete = completed || hasTrackedValue(blockUi.trackingMode, candidateSet)
                                BeastSetCheck(
                                    completed = completed,
                                    enabled = canComplete,
                                    onClick = {
                                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                        onToggleComplete(s.id)
                                    },
                                    description = if (canComplete) "Complete set" else "Complete set — enter a value first"
                                )
                            }
                        }
                    }
                }
            }
            }
        }
    }
    // §2.9 — the previously-dead `WorkoutSessionViewModel.deleteSet` wired up: a mistyped or
    // accidentally-added set is no longer permanent for the session. Now reached via long-press
    // on the set's number (see the SET column above) rather than an always-visible bin icon.
    val typeTargetSet = blockUi.sets.firstOrNull { it.id == deleteSetTarget }
    BottomSheetMenu(
        visible = typeTargetSet != null,
        onDismiss = { deleteSetTarget = null },
        actions = typeTargetSet?.let { ts ->
            fun pick(t: String) { onUpdateSetType(ts.id, t); deleteSetTarget = null }
            fun mark(t: String, l: String) = if (ts.setType == t) "$l  (current)" else l
            listOf(
                SheetAction(Icons.Filled.Check, mark("NORMAL", "Normal")) { pick("NORMAL") },
                SheetAction(Icons.Filled.Refresh, mark("WARMUP", "Warm-up"), description = "Not counted in set numbering") { pick("WARMUP") },
                SheetAction(Icons.Filled.KeyboardArrowDown, mark("DROPSET", "Drop set")) { pick("DROPSET") },
                SheetAction(Icons.Filled.Warning, mark("FAILURE", "To failure")) { pick("FAILURE") },
                SheetAction(Icons.Filled.Delete, "Delete set", destructive = true) {
                    onDeleteSet(ts.id); deleteSetTarget = null
                }
            )
        } ?: emptyList()
    )
}

/** Item 4 — a compact "table-cell" numeric input, distinct from the full-width `DaybookTextField`
 *  (which always carries a label row + 14dp padding sized for a form, not a dense table). Commits
 *  via [onCommit] only on focus-loss, never per-keystroke — a per-digit DB write would be wasteful
 *  and would fight the user mid-type ("Decided: save on focus-loss / moving to the next field").
 *  Local `text` is keyed on [initialValue] so a value pushed from Room (e.g. another device's
 *  sync — item 10 fix: "+ Add Set" no longer seeds a real committed value here at all, only the
 *  greyed [placeholderValue] hint) overwrites the field only when it's not the one
 *  currently being edited. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun EditableSetCell(
    initialValue: String,
    keyboardType: KeyboardType,
    // Round 2 fix — empty DISTANCE/TIME (and WEIGHT/REPS) cells used to render as identical blank
    // boxes with nothing to tell them apart short of tracing back up to the (also-too-cramped)
    // column header. A per-column unit hint, shown only while the cell is empty (same convention
    // `DaybookTextField`'s own `placeholder` uses), makes each field self-explanatory on its own.
    placeholder: String,
    // Item 10 fix — last session's number for this exact cell (already formatted, same string
    // `formatPrevious` would show for it), or null when there isn't one. Item 10 stopped `addSet`
    // from writing this into the row's real columns, so it is shown here ONLY as a greyed hint —
    // a stronger nudge than the generic unit placeholder, and typing over it replaces it with no
    // extra code (same `remember(initialValue)`/`onValueChange` path, untouched).
    placeholderValue: String? = null,
    onCommit: (String) -> Unit,
    // Bug fix round 3 — mirrors this cell's live (not-yet-committed) text up to the set-row level,
    // on every change, for whichever cell governs the current tracking mode's PR-relevant value(s)
    // (see `SetTable`'s `candidateSet` above). Fired from a `LaunchedEffect(text)` below rather
    // than from `onValueChange` directly so it reflects `text`'s true current value regardless of
    // WHY it changed — a keystroke, or the `remember(initialValue)` reset when a fresh committed
    // value arrives from Room. Defaults to a no-op so every other (non-PR-relevant) caller is
    // unaffected.
    onTextChange: (String) -> Unit = {}
) {
    var text by remember(initialValue) { mutableStateOf(initialValue) }
    var wasFocused by remember { mutableStateOf(false) }
    // §2.12 fix — focus-loss is the only commit path; if this cell (and its focused BasicTextField)
    // leaves composition without ever losing focus first — the block was removed, "+ Add Exercise"
    // or Finish navigated away before a recomposition moved focus elsewhere — `onFocusChanged`
    // never fires and the typed value is lost. Committing again on teardown, when still focused,
    // is the belt to the screen-level `focusManager.clearFocus()` suspenders (WorkoutSessionScreen).
    val onCommitState = rememberUpdatedState(onCommit)
    val textState = rememberUpdatedState(text)
    val wasFocusedState = rememberUpdatedState(wasFocused)
    DisposableEffect(Unit) {
        onDispose { if (wasFocusedState.value) onCommitState.value(textState.value) }
    }
    LaunchedEffect(text) { onTextChange(text) }
    // Bug fix round 2 (screen-recording) — the original fix (a single `bringIntoView()` call
    // after a flat `delay(250)`) wasn't reliable: on a real device the IME's own resize
    // animation — especially with a tall system keyboard like Gboard's suggestion-strip toolbar,
    // which adds real height on top of the key rows — can easily run longer than 250ms. That
    // race had two visible symptoms in the recording: (1) the fixed delay sometimes fired the
    // single `bringIntoView()` call MID-animation, against layout coordinates that were still
    // sliding as `imePadding()` on the root Box kept resizing after the call had already
    // finished, so the field settled back under the keyboard once the resize caught up; and
    // (2) because it was a one-shot call instead of tracking the animation, the LazyColumn could
    // jump to a stale scroll position and then jump again when the resize completed a moment
    // later — the "sticky bar overlapping oddly" jump in the video.
    //
    // Fix: drive `bringIntoView()` off the SAME animated value that drives `imePadding()` itself
    // — `WindowInsets.ime`'s bottom inset — instead of a guessed duration. `collectLatest` means
    // every intermediate frame of the IME's resize animation cancels the previous (now-stale)
    // scroll request and re-issues it against the current inset, so this cell is chased into view
    // in lockstep with the keyboard for the whole animation; the LAST emission (once the inset
    // stops changing) is always the one that actually completes, landing the field in its final,
    // correct position with no separate settle step needed.
    //
    // Second fix: `bringIntoView()` with no `Rect` only guarantees the field's own tiny bounds
    // clear the *keyboard* — the sticky Discard/Finish bar (`BeastStickyBar`, a ~96dp overlay:
    // ~50dp Finish/Discard row + its own 24dp top / 12dp bottom padding) is a separate overlay on
    // top of the LazyColumn, not something the list's own viewport math knows to avoid. A field
    // could clear the keyboard and still land right behind that bar. Passing a [Rect] that
    // extends STICKY_BAR_CLEARANCE below the field's own measured bounds asks the scrollable
    // parent to keep that much extra room clear too — the same 120dp margin the list's own
    // trailing spacer already budgets for this bar, so it's guaranteed to have that much scroll
    // room even for a field in the very last exercise card.
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val density = LocalDensity.current
    var fieldSize by remember { mutableStateOf(IntSize.Zero) }
    var isFocused by remember { mutableStateOf(false) }
    val imeInsets = WindowInsets.ime
    LaunchedEffect(isFocused) {
        if (isFocused) {
            snapshotFlow { imeInsets.getBottom(density) }
                .collectLatest {
                    val clearancePx = with(density) { STICKY_BAR_CLEARANCE.toPx() }
                    val rect = Rect(
                        left = 0f,
                        top = 0f,
                        right = fieldSize.width.toFloat(),
                        bottom = fieldSize.height.toFloat() + clearancePx
                    )
                    bringIntoViewRequester.bringIntoView(rect)
                }
        }
    }
    BasicTextField(
        value = text,
        onValueChange = { text = it },
        singleLine = true,
        // User feedback round — enlarged alongside the set-complete toggle (46.dp) so the row
        // doesn't read as one big target next to several small ones: bigger cell + larger digits.
        textStyle = MaterialTheme.typography.bodyLarge.copy(
            color = DaybookColors.TextPrimary, textAlign = TextAlign.Center
        ),
        cursorBrush = SolidColor(LocalAccent.current),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Next),
        modifier = Modifier
            .width(58.dp)
            .clip(AppShapes.field)
            .background(DaybookColors.SurfaceElevated)
            .padding(horizontal = 6.dp, vertical = 10.dp)
            .onSizeChanged { fieldSize = it }
            .bringIntoViewRequester(bringIntoViewRequester)
            .onFocusEvent { state -> isFocused = state.isFocused }
            .onFocusChanged { state ->
                if (wasFocused && !state.isFocused) onCommit(text)
                wasFocused = state.isFocused
            },
        decorationBox = { innerField ->
            Box(contentAlignment = Alignment.Center) {
                if (text.isEmpty()) {
                    // Bug fix — the unit placeholder ("kg"/"reps"/"sec"/"km") used to render at
                    // the same size/weight as a real typed value, just in TextMuted — easy to
                    // mistake for an already-filled cell at a glance in a dense table. Smaller +
                    // lower alpha keeps it readable as a hint without competing with real digits.
                    //
                    // Item 10 fix — when a prior value exists, show IT (greyed, italic) instead of
                    // the generic unit hint: a stronger, more useful nudge, and — because it is
                    // rendered at the same size real typed text uses — italic is the one purely
                    // structural cue (not just contrast) that stops it from being mistaken for an
                    // already-typed value at a glance.
                    Text(
                        placeholderValue ?: placeholder,
                        style = if (placeholderValue != null) {
                            // Owner feedback round 4 (2026-09-20) — italics on the previous-value
                            // ghost read as a styling bug on real kg/reps entries, not a hint.
                            // Dimmed color/alpha alone is enough to distinguish it from typed text.
                            MaterialTheme.typography.bodyLarge
                        } else {
                            MaterialTheme.typography.bodySmall
                        },
                        color = DaybookColors.TextMuted.copy(alpha = if (placeholderValue != null) 0.45f else 0.55f),
                        textAlign = TextAlign.Center
                    )
                }
                innerField()
            }
        }
    )
}

/** Trims a trailing ".0" the same way a set's PREVIOUS/PR text already does, and renders `null` as
 *  an empty string (an empty editable cell, not a "–" dash — the dash is for read-only display). */
private fun formatEditableNumber(v: Float?): String {
    if (v == null) return ""
    return if (v == v.toLong().toFloat()) v.toLong().toString() else v.toString()
}

// Bug fix (units clarity) — WEIGHT already showed its unit ("KG") as the header instead of a
// generic "WEIGHT" label, but DURATION/DISTANCE showed the generic "TIME"/"DISTANCE" — the unit
// hint only lived in the empty-cell placeholder, so it vanished the moment a value was entered
// and there was nothing to tell "12" apart from "12 seconds" vs "12 km". DURATION/DISTANCE now
// follow the same "header IS the unit" convention as WEIGHT, for every tracking mode.
// C1 fix — the stored `weight_kg` column always means kilograms; these two are the single
// choke point that converts to/from whatever unit the WEIGHT cell is currently displaying, so a
// typed value round-trips correctly (type 135 in lb mode -> ~61.23 kg stored -> displays as 135
// lb again) instead of being persisted verbatim regardless of unit.
private fun displayWeight(kg: Float?, unit: WeightUnit): Float? =
    kg?.let { if (unit == WeightUnit.LB) kgToLb(it) else it }

private fun storedWeightKg(typed: Float, unit: WeightUnit): Float =
    if (unit == WeightUnit.LB) lbToKg(typed) else typed

private fun columnLabel(c: SetColumn, weightUnit: WeightUnit): String = when (c) {
    SetColumn.SET -> "SET"
    SetColumn.PREVIOUS -> "PREV"
    SetColumn.WEIGHT -> if (weightUnit == WeightUnit.LB) "LB" else "KG"
    SetColumn.REPS -> "REPS"
    SetColumn.DURATION -> "SEC"
    SetColumn.DISTANCE -> "KM"
    SetColumn.COMPLETE -> "✓"
}

private fun formatPrevious(s: WorkoutSet?, weightUnit: WeightUnit): String {
    if (s == null) return "–"
    val w = s.weightKg
    val r = s.reps
    // User feedback round — bumping this column's text style to CardSubtitle (14sp) made the old
    // "20.0kg × 12" formatting (padded spaces, an always-shown ".0") wrap to a second line inside
    // the column's equal-weight width. Ellipsis-truncating that string hides the rep count
    // entirely, which is just as bad as wrapping, so the format itself is tightened first: reuse
    // `formatEditableNumber`'s trailing-".0" trim (20.0 -> "20") and drop the spaces around "×"
    // (matches the compact convention header labels already use). This alone fits the common
    // case on one line; `maxLines = 1` + ellipsis at the call site is kept only as a safety net
    // for genuinely long values (e.g. 3-digit reps with a decimal weight).
    // C1 fix — this used to hardcode "kg" regardless of `weightUnit`, unlike every other weight
    // display in the app (`formatWeight`). Reuse `formatWeight` for the weight portion so PREVIOUS
    // matches the unit the WEIGHT cell above it is showing.
    return when {
        w != null && r != null -> "${formatWeight(w, weightUnit).replace(" ", "")}×$r"
        r != null -> "$r"
        // §3 fix — a weight-only PREVIOUS (weight logged, reps left blank — reachable from a Hevy
        // import or from filling only the KG cell) used to fall through every branch to "–" even
        // though the data was there.
        w != null -> formatWeight(w, weightUnit).replace(" ", "")
        s.durationSeconds != null -> "${s.durationSeconds}s"
        s.distanceMeters != null -> "${formatEditableNumber(s.distanceMeters / 1000f)}km"
        else -> "–"
    }
}

