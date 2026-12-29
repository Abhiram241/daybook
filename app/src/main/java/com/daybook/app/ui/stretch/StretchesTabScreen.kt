package com.daybook.app.ui.stretch

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daybook.app.data.model.Stretch
import com.daybook.app.data.model.StretchRoutine
import com.daybook.app.stretch.android.StretchService
import com.daybook.app.stretch.engine.StretchState
import com.daybook.app.ui.components.BottomSheetMenu
import com.daybook.app.ui.components.CircleIconButton
import com.daybook.app.ui.components.ConfirmDeleteDialog
import com.daybook.app.ui.components.EmptyState
import com.daybook.app.ui.components.GhostButton
import com.daybook.app.ui.components.IconTile
import com.daybook.app.ui.components.ScreenHeader
import com.daybook.app.ui.components.SectionHeader
import com.daybook.app.ui.components.SheetAction
import com.daybook.app.ui.workout.beast.BeastCard
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.workout.beast.BeastTints
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.workout.beast.BeastPalette
import kotlinx.coroutines.launch

/**
 * Beast Mode fourth tab: routines (tap to start), the reusable stretch library, speech settings.
 * `contentPadding` (from `DaybookScaffold`) already carries the pill nav clearance.
 */
@Composable
fun StretchesTabScreen(
    contentPadding: PaddingValues,
    onNewRoutine: () -> Unit,
    onEditRoutine: (routineId: String) -> Unit,
    onNewStretch: () -> Unit,
    onEditStretch: (stretchId: String) -> Unit,
    onOpenRunner: () -> Unit,
    onBuildWithAi: () -> Unit = {},
    onEditRoutineWithAi: (routineId: String) -> Unit = {},
    /** Improve the stretch with this id, or generate a new one when null. */
    onAiStretch: (stretchId: String?) -> Unit = {},
    viewModel: StretchesViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val routines by viewModel.routines.collectAsStateWithLifecycle()
    val stretches by viewModel.stretches.collectAsStateWithLifecycle()
    val thumbs by viewModel.thumbnails.collectAsStateWithLifecycle()
    val runState by viewModel.runState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val messageToken by viewModel.messageToken.collectAsStateWithLifecycle()

    var routineMenu by remember { mutableStateOf<StretchRoutine?>(null) }
    var routineDelete by remember { mutableStateOf<StretchRoutine?>(null) }
    var stretchMenu by remember { mutableStateOf<Stretch?>(null) }
    var stretchDelete by remember { mutableStateOf<Stretch?>(null) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    // Two-mode page: Stretch (routines + library) or Meditate (silent timer with a gentle end tone).
    var meditateMode by rememberSaveable { mutableStateOf(false) }
    var showToneSheet by rememberSaveable { mutableStateOf(false) }
    val meditateVm: com.daybook.app.ui.stretch.meditate.MeditateViewModel = hiltViewModel()
    val (medToday, medWeek) = com.daybook.app.ui.stretch.meditate.rememberMeditateCounts(meditateVm)

    LaunchedEffect(messageToken) {
        if (messageToken > 0) message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }

    val startFailure by viewModel.runSession.startFailure.collectAsStateWithLifecycle()
    LaunchedEffect(startFailure) {
        startFailure?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            viewModel.runSession.clearStartFailure()
        }
    }

    val active = runState as? StretchState.Active
    fun start(routine: StretchRoutine) {
        if (active != null) { viewModel.toast("A stretch routine is already running"); return }
        scope.launch {
            val plan = viewModel.planFor(routine.id)
            when {
                plan == null -> viewModel.toast("Add at least one stretch to this routine first")
                !StretchService.start(context, plan, viewModel.runSession) ->
                    viewModel.toast("Android would not start the stretch service. Open the app and try again.")
            }
        }
    }

    Box(Modifier.fillMaxSize().background(BeastPalette.groundBrush())) {
        Column(Modifier.fillMaxSize()) {
            com.daybook.app.ui.workout.BeastScreenHero(
                title = if (meditateMode) "Meditate" else "Stretches",
                eyebrow = if (meditateMode) "Stillness" else "Mobility",
                stats = if (meditateMode) listOf(medToday.toString() to "Today", medWeek.toString() to "This week")
                else listOf(routines.size.toString() to "Routines", stretches.size.toString() to "Stretches"),
                actions = { on ->
                    com.daybook.app.ui.workout.beast.BeastSettingsButton(
                        onClick = { if (meditateMode) showToneSheet = true else showSettings = true }, onHero = on
                    )
                }
            )
            Spacer(Modifier.height(14.dp))
            PageModeSwitch(meditateMode, { meditateMode = it }, Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(12.dp))
            if (meditateMode) {
                com.daybook.app.ui.stretch.meditate.MeditateContent(
                    contentPadding = contentPadding, showToneSheet = showToneSheet,
                    onToneSheet = { showToneSheet = it }, viewModel = meditateVm
                )
                return@Column
            }
            val firstLoad = com.daybook.app.ui.workout.beast.rememberFirstLoad(routines.isEmpty() && stretches.isEmpty())
            if (firstLoad) {
                com.daybook.app.ui.workout.beast.BeastSkeletonList(rows = 4)
            } else
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
                if (active != null) {
                    item {
                        val tint = BeastTints.Peach
                        BeastCard(tint = tint, onClick = onOpenRunner, modifier = Modifier.fillMaxWidth()) {
                            Text("Routine running", style = DaybookText.CardTitle, color = tint.accent)
                            Text(
                                "${active.plan.routineName} · stretch ${active.index + 1} of ${active.plan.steps.size} · tap to open",
                                style = DaybookText.Caption, color = tint.onFillMuted
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }
                item {
                    com.daybook.app.ui.workout.BeastActionButton(
                        text = "Build with AI", onClick = onBuildWithAi, modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                }
                if (routines.isEmpty()) {
                    item {
                        com.daybook.app.ui.workout.BeastEmptyState(
                            icon = com.daybook.app.ui.icons.ModeIcons.Stretch.bold,
                            title = "No stretch routines yet",
                            body = "Build a routine from your stretches. It speaks each name, gives you a few seconds to get into position, then times the stretch.",
                            actionLabel = "+ New routine",
                            onAction = onNewRoutine
                        )
                    }
                } else {
                    item { com.daybook.app.ui.workout.beast.BeastSectionLabel("Routines", trailing = "${routines.size}") }
                    itemsIndexed(routines, key = { _, r -> r.id }) { index, r ->
                        val tint = BeastTints.byIndex(index)
                        com.daybook.app.ui.workout.beast.BeastAccentCard(
                            hue = tint.accent, onClick = { start(r) },
                            modifier = Modifier.animateItem().staggeredEnter(index).fillMaxWidth().padding(bottom = 8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                IconTile(icon = com.daybook.app.ui.icons.ModeIcons.Stretch.bold, tint = tint)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(r.name, style = DaybookText.CardTitle.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold), color = tint.onFill, maxLines = 1)
                                    Text("Tap to start · ${r.prepSeconds} s prep", style = DaybookText.Caption, color = tint.onFillMuted)
                                }
                                CircleIconButton(icon = Icons.Filled.MoreVert, contentDescription = "More", onClick = { routineMenu = r })
                            }
                        }
                    }
                    item { GhostButton(text = "+ New routine", onClick = onNewRoutine, modifier = Modifier.fillMaxWidth()) }
                }
                item {
                    Spacer(Modifier.height(20.dp))
                    com.daybook.app.ui.workout.beast.BeastSectionLabel("Stretch library", trailing = "Reusable across routines")
                }
                if (stretches.isEmpty()) {
                    item {
                        Text("No stretches yet.", style = DaybookText.CardSubtitle, color = com.daybook.app.ui.theme.DaybookColors.TextMuted)
                        Spacer(Modifier.height(8.dp))
                    }
                } else {
                    itemsIndexed(stretches, key = { _, s -> s.id }) { index, s ->
                        val tint = BeastTints.byIndex(index + 2)
                        com.daybook.app.ui.workout.beast.BeastAccentCard(
                            hue = tint.accent, onClick = { onEditStretch(s.id) },
                            modifier = Modifier.animateItem().staggeredEnter(index).fillMaxWidth().padding(bottom = 8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                thumbs[s.id]?.let { f ->
                                    coil.compose.AsyncImage(
                                        model = f, contentDescription = null,
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                        modifier = Modifier.size(48.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                                    )
                                    Spacer(Modifier.width(12.dp))
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(s.name, style = DaybookText.CardTitle, color = tint.onFill, maxLines = 1)
                                    val sub = buildString {
                                        append(StretchLogic.formatDurationLabel(s.durationSeconds))
                                        if (!s.repeats.isNullOrBlank()) append(" · ").append(s.repeats)
                                    }
                                    Text(sub, style = DaybookText.Caption, color = tint.onFillMuted, maxLines = 1)
                                }
                                CircleIconButton(icon = Icons.Filled.MoreVert, contentDescription = "More", onClick = { stretchMenu = s })
                            }
                        }
                    }
                }
                item { GhostButton(text = "+ New stretch", onClick = onNewStretch, modifier = Modifier.fillMaxWidth()) }
                item {
                    Spacer(Modifier.height(8.dp))
                    GhostButton(text = "Generate stretch with AI", onClick = { onAiStretch(null) }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }

    val rm = routineMenu
    BottomSheetMenu(
        visible = rm != null,
        onDismiss = { routineMenu = null },
        actions = listOfNotNull(
            rm?.let { SheetAction(Icons.Filled.MoreVert, "Edit") { onEditRoutine(it.id) } },
            rm?.let { SheetAction(Icons.Filled.MoreVert, "Edit with AI") { onEditRoutineWithAi(it.id) } },
            rm?.let { SheetAction(Icons.Filled.MoreVert, "Delete", destructive = true) { routineDelete = it } }
        )
    )
    val sm = stretchMenu
    BottomSheetMenu(
        visible = sm != null,
        onDismiss = { stretchMenu = null },
        actions = listOfNotNull(
            sm?.let { SheetAction(Icons.Filled.MoreVert, "Edit") { onEditStretch(it.id) } },
            sm?.let { SheetAction(Icons.Filled.MoreVert, "Improve with AI") { onAiStretch(it.id) } },
            sm?.let { SheetAction(Icons.Filled.MoreVert, "Delete", destructive = true) { stretchDelete = it } }
        )
    )
    val rd = routineDelete
    ConfirmDeleteDialog(
        visible = rd != null, itemName = "routine", title = "Delete this routine?",
        body = "Your stretches stay in the library. Past runs are kept.",
        onConfirm = { rd?.let { viewModel.deleteRoutine(it.id) }; routineDelete = null },
        onDismiss = { routineDelete = null }
    )
    val sd = stretchDelete
    ConfirmDeleteDialog(
        visible = sd != null, itemName = "stretch", title = "Delete this stretch?",
        body = "It is also removed from every routine that uses it.",
        onConfirm = { sd?.let { viewModel.deleteStretch(it.id) }; stretchDelete = null },
        onDismiss = { stretchDelete = null }
    )
    StretchSettingsSheet(
        visible = showSettings,
        settings = settings,
        onChange = viewModel::updateSettings,
        onDismiss = { showSettings = false }
    )
}

/** Top two-mode switch: Stretch vs Meditate. */
@Composable
private fun PageModeSwitch(meditate: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val surf = com.daybook.app.ui.workout.beast.LocalBeastSurface.current
    val accent = com.daybook.app.ui.theme.LocalAccent.current
    Row(
        modifier.fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
            .background(surf.cardBottom).padding(4.dp)
    ) {
        listOf(false to "Stretch", true to "Meditate").forEach { (isMed, label) ->
            val sel = meditate == isMed
            val bg by androidx.compose.animation.animateColorAsState(
                if (sel) accent else androidx.compose.ui.graphics.Color.Transparent, label = "modeBg"
            )
            val ink = if (sel) com.daybook.app.ui.workout.beast.readableOn(accent, surf.text, surf.ground) else surf.muted
            Box(
                Modifier.weight(1f).height(44.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                    .background(bg)
                    .clickable(role = androidx.compose.ui.semantics.Role.Tab) { onChange(isMed) },
                contentAlignment = Alignment.Center
            ) {
                Text(label, style = DaybookText.CardTitle, color = ink, fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold)
            }
        }
    }
}
