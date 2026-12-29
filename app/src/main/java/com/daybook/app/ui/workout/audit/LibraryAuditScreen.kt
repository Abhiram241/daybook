package com.daybook.app.ui.workout.audit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daybook.app.data.audit.AuditEntry
import com.daybook.app.data.audit.AuditKind
import com.daybook.app.data.audit.AuditScope
import com.daybook.app.data.audit.DuplicateGroup
import com.daybook.app.data.audit.PropertyFix
import com.daybook.app.data.audit.Severity
import com.daybook.app.ui.components.AiErrorCard
import com.daybook.app.ui.components.AiProviderPicker
import com.daybook.app.ui.components.AiWorkingPanel
import com.daybook.app.ui.components.BackHeader
import com.daybook.app.ui.components.DaybookChip
import com.daybook.app.ui.components.DaybookTextField
import com.daybook.app.ui.components.GhostButton
import com.daybook.app.ui.components.PrimaryButton
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.theme.Spacing

/**
 * Beast Mode > "Audit exercise library with AI". Nothing is written until the user taps Apply;
 * Apply first writes a backup, and the result snackbar offers Undo.
 */
@Composable
fun LibraryAuditScreen(
    onNavigateBack: () -> Unit,
    onOpenAiProviders: () -> Unit,
    viewModel: LibraryAuditViewModel = hiltViewModel()
) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val work by viewModel.work.collectAsStateWithLifecycle()
    val snack = remember_snack()
    LaunchedEffect(Unit) {
        viewModel.events.collect { (text, undo) ->
            val r = snack.showSnackbar(
                message = text, actionLabel = if (undo) "Undo" else null,
                withDismissAction = !undo, duration = if (undo) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (undo && r == SnackbarResult.ActionPerformed) viewModel.undo()
        }
    }

    Box(Modifier.fillMaxSize().background(DaybookColors.Bg)) {
        Column(Modifier.fillMaxSize()) {
            BackHeader(title = "Library audit", onBack = {
                if (s.phase == AuditPhase.REVIEW || s.phase == AuditPhase.DONE) viewModel.backToSetup() else onNavigateBack()
            })
            when (s.phase) {
                AuditPhase.SCANNING -> {
                    Text(
                        s.batchLabel, style = DaybookText.CardTitle, color = DaybookColors.TextPrimary,
                        modifier = Modifier.padding(horizontal = Spacing.screenH, vertical = Spacing.sm)
                    )
                    AiWorkingPanel(work = work, noun = "audit", onCancel = viewModel::cancel)
                }
                AuditPhase.APPLYING -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Backing up and applying...", color = DaybookColors.TextMuted, style = DaybookText.CardSubtitle)
                }
                AuditPhase.REVIEW -> ReviewList(s, viewModel)
                else -> SetupList(s, viewModel, onOpenAiProviders)
            }
        }
        SnackbarHost(
            snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp)
        ) { data ->
            Snackbar(
                action = data.visuals.actionLabel?.let { l -> { TextButton(onClick = { data.performAction() }) { Text(l) } } },
                dismissAction = if (data.visuals.withDismissAction) ({ TextButton(onClick = { data.dismiss() }) { Text("OK") } }) else null
            ) { Text(data.visuals.message) }
        }
    }
}

@Composable
private fun remember_snack(): SnackbarHostState = androidx.compose.runtime.remember { SnackbarHostState() }

private val listPad = PaddingValues(start = Spacing.screenH, end = Spacing.screenH, top = 8.dp, bottom = 96.dp)

// ---------------------------------------------------------------------- setup

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetupList(s: AuditUiState, vm: LibraryAuditViewModel, onOpenAiProviders: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = listPad, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(
                "Checks your gym exercises and stretches for duplicates and wrong properties. " +
                    "Nothing changes until you review the results and tap Apply. A backup is saved first, and you can undo.",
                style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted
            )
        }
        s.summary?.let { sum -> item { Banner(sum, DaybookColors.Success) } }
        s.error?.let { e ->
            item {
                AiErrorCard(
                    message = e, kind = s.errorKind, detail = null, onRetry = null,
                    onEdit = vm::dismissError, onCancel = vm::dismissError,
                    onOpenProviders = onOpenAiProviders
                )
            }
        }
        item {
            Text("What to check", style = DaybookText.Caption, color = DaybookColors.TextMuted)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DaybookChip("Gym exercises", s.scope == AuditScope.GYM, { vm.setScope(AuditScope.GYM) })
                DaybookChip("Stretches", s.scope == AuditScope.STRETCH, { vm.setScope(AuditScope.STRETCH) })
                DaybookChip("Both", s.scope == AuditScope.BOTH, { vm.setScope(AuditScope.BOTH) })
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Use AI", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = DaybookColors.TextPrimary)
                    Text(
                        "Off = local checks only (near-identical names, empty or impossible values).",
                        style = DaybookText.Caption, color = DaybookColors.TextMuted
                    )
                }
                Switch(checked = s.useAi, onCheckedChange = vm::setUseAi)
            }
        }
        if (s.useAi) {
            item {
                AiProviderPicker(
                    states = s.providerStates, selected = s.provider,
                    onSelect = vm::selectProvider, onAddKey = onOpenAiProviders
                )
            }
            if (!s.noticeAcknowledged) {
                item {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(DaybookColors.Warning.copy(alpha = 0.12f)).padding(Spacing.md),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Before you continue", style = DaybookText.CardTitle, color = DaybookColors.TextPrimary)
                        Text(
                            "Only exercise and stretch names and their properties are sent to " +
                                (s.provider?.label ?: "the AI provider") + ", in batches of about 40. " +
                                "No workout history, notes, photos or personal data leave your phone.",
                            style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted
                        )
                        GhostButton(text = "I understand", onClick = vm::acknowledgeNotice)
                    }
                }
            }
        }
        item {
            PrimaryButton(
                text = "Scan library", onClick = vm::scan, modifier = Modifier.fillMaxWidth(),
                enabled = !s.useAi || s.noticeAcknowledged
            )
        }
        if (s.hasBackup) {
            item {
                GhostButton(text = "Restore last audit backup", onClick = vm::undo, modifier = Modifier.fillMaxWidth())
                Text(
                    "Puts every row the last Apply changed or merged back exactly as it was.",
                    style = DaybookText.Caption, color = DaybookColors.TextMuted, modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------- review

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewList(s: AuditUiState, vm: LibraryAuditViewModel) {
    val groups = LibraryAuditViewModel.visibleGroups(s)
    val fixes = LibraryAuditViewModel.visibleFixes(s)
    val selectedMerges = s.groups.count { it.id in s.mergeChecked }
    val selectedFixes = s.fixes.count { it.key in s.fixChecked }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = listPad, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                DaybookTextField(
                    value = s.query, onValueChange = vm::setQuery, label = "Search", placeholder = "Filter by name", singleLine = true
                )
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DaybookChip("All", s.severity == null, { vm.setSeverity(null) })
                    DaybookChip("High", s.severity == Severity.HIGH, { vm.setSeverity(Severity.HIGH) })
                    DaybookChip("Medium", s.severity == Severity.MEDIUM, { vm.setSeverity(Severity.MEDIUM) })
                    DaybookChip("Low", s.severity == Severity.LOW, { vm.setSeverity(Severity.LOW) })
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "$selectedMerges merge${if (selectedMerges == 1) "" else "s"}, $selectedFixes fix${if (selectedFixes == 1) "" else "es"} selected",
                        style = DaybookText.Caption, color = DaybookColors.TextMuted, modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { vm.selectAllVisible(true) }) { Text("Select all") }
                    TextButton(onClick = { vm.selectAllVisible(false) }) { Text("None") }
                }
            }
            s.warnings.forEach { w -> item { Banner(w, DaybookColors.Warning) } }
            s.error?.let { e -> item { Banner(e, DaybookColors.Danger) } }
            if (s.groups.isEmpty() && s.fixes.isEmpty()) {
                item { Banner("Nothing to fix. Your library looks clean.", DaybookColors.Success) }
            }
            if (s.groups.isNotEmpty()) {
                item { SectionTitle("Duplicates (${s.groups.size} group${if (s.groups.size == 1) "" else "s"})") }
                items(groups, key = { it.id }) { g ->
                    DuplicateCard(g, s, vm)
                }
            }
            if (s.fixes.isNotEmpty()) {
                item { SectionTitle("Property fixes (${s.fixes.size})") }
                items(fixes, key = { it.key }) { f -> FixRow(f, f.key in s.fixChecked) { vm.toggleFix(f.key) } }
            }
        }
        Surface(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding(),
            color = DaybookColors.Bg, shadowElevation = 8.dp
        ) {
            Row(Modifier.padding(horizontal = Spacing.screenH, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton(text = "Discard", onClick = vm::backToSetup, modifier = Modifier.weight(1f))
                PrimaryButton(
                    text = "Apply", onClick = vm::apply, modifier = Modifier.weight(1f),
                    enabled = selectedMerges + selectedFixes > 0
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(t: String) {
    Text(
        t.uppercase(), style = DaybookText.Caption.copy(fontWeight = FontWeight.Bold), color = LocalAccent.current,
        modifier = Modifier.padding(top = 10.dp)
    )
}

@Composable
private fun Banner(text: String, color: Color) {
    Text(
        text, style = DaybookText.CardSubtitle, color = DaybookColors.TextPrimary,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.14f)).padding(12.dp)
    )
}

@Composable
private fun SeverityDot(sev: Severity) {
    val c = when (sev) { Severity.HIGH -> DaybookColors.Danger; Severity.MEDIUM -> DaybookColors.Warning; Severity.LOW -> DaybookColors.TextFaint }
    Text(
        sev.name.lowercase().replaceFirstChar { it.uppercase() }, style = DaybookText.Caption.copy(fontWeight = FontWeight.Bold), color = c,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

@Composable
private fun DuplicateCard(g: DuplicateGroup, s: AuditUiState, vm: LibraryAuditViewModel) {
    val accent = LocalAccent.current
    val keeperId = s.keepers[g.id] ?: g.keeperId
    val members = g.memberIds.mapNotNull { s.entries[it] }
    val keeper = members.firstOrNull { it.id == keeperId }
    val removed = members.filter { it.id != keeperId && !it.builtin }
    val keptBuiltins = members.filter { it.id != keeperId && it.builtin }
    val checked = g.id in s.mergeChecked
    Surface(
        shape = RoundedCornerShape(16.dp), color = DaybookColors.Surface,
        border = BorderStroke(1.dp, if (checked) accent.copy(alpha = 0.6f) else DaybookColors.Border)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = checked, onCheckedChange = { vm.toggleMerge(g.id) },
                    colors = CheckboxDefaults.colors(checkedColor = accent)
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        if (g.kind == AuditKind.GYM) "Gym exercise duplicates" else "Stretch duplicates",
                        style = DaybookText.CardTitle, color = DaybookColors.TextPrimary
                    )
                    Text(g.reason + if (g.fromAi) " · AI" else "", style = DaybookText.Caption, color = DaybookColors.TextMuted)
                }
                SeverityDot(g.severity)
            }
            Text("Keep this one", style = DaybookText.Caption, color = DaybookColors.TextMuted)
            members.forEach { m ->
                Row(
                    Modifier.fillMaxWidth().clickable { vm.setKeeper(g.id, m.id) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = m.id == keeperId, onClick = { vm.setKeeper(g.id, m.id) },
                        colors = RadioButtonDefaults.colors(selectedColor = accent)
                    )
                    Column(Modifier.weight(1f)) {
                        Text(m.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = DaybookColors.TextPrimary)
                        Text(describe(m), style = DaybookText.Caption, color = DaybookColors.TextMuted)
                    }
                }
            }
            if (keeper != null) {
                val preview = buildString {
                    append("Merge preview: keep \"${keeper.name}\"")
                    if (removed.isNotEmpty()) append(", remove ${removed.joinToString { "\"${it.name}\"" }}")
                    append(". Routines, workout history and sets that used the removed ")
                    append(if (removed.size == 1) "entry move" else "entries move")
                    append(" to \"${keeper.name}\".")
                    if (keptBuiltins.isNotEmpty()) append(" Built-in ${keptBuiltins.joinToString { "\"${it.name}\"" }} stays (built-ins are never deleted).")
                }
                Text(
                    preview, style = DaybookText.Caption, color = DaybookColors.TextMuted,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.08f)).padding(8.dp)
                )
            }
        }
    }
}

private fun describe(e: AuditEntry): String =
    (if (e.builtin) "Built-in · " else "Custom · ") +
        if (e.kind == AuditKind.GYM) listOf(e.muscle, e.equipment).filter { it.isNotBlank() }.joinToString(" · ") { it.lowercase().replace('_', ' ') }
        else "${e.durationSeconds}s" + (e.repeats?.let { " · $it" } ?: "")

@Composable
private fun FixRow(f: PropertyFix, checked: Boolean, onToggle: () -> Unit) {
    val accent = LocalAccent.current
    Surface(
        shape = RoundedCornerShape(14.dp), color = DaybookColors.Surface, border = BorderStroke(1.dp, DaybookColors.Border),
        modifier = Modifier.clickable(onClick = onToggle)
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = checked, onCheckedChange = { onToggle() }, colors = CheckboxDefaults.colors(checkedColor = accent))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        f.targetName, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = DaybookColors.TextPrimary, modifier = Modifier.weight(1f, fill = false)
                    )
                    SeverityDot(f.severity)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(f.field.label, style = DaybookText.Caption, color = DaybookColors.TextMuted)
                    ValueChip(pretty(f.before), DaybookColors.TextMuted)
                    Text("->", style = DaybookText.Caption, color = DaybookColors.TextMuted)
                    ValueChip(pretty(f.after), accent)
                }
                Text(f.reason + if (f.fromAi) " · AI" else "", style = DaybookText.Caption, color = DaybookColors.TextMuted)
            }
        }
    }
}

private fun pretty(v: String): String =
    if (v.isNotEmpty() && v.all { it.isUpperCase() || it == '_' || it.isDigit() } && v.any { it.isLetter() })
        v.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() } else v

@Composable
private fun ValueChip(text: String, color: Color) {
    Text(
        text, style = DaybookText.Caption.copy(fontWeight = FontWeight.SemiBold), color = color, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(color.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 2.dp)
    )
}
