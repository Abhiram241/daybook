package com.daybook.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import com.daybook.app.data.ai.AiProviderChoice
import com.daybook.app.ui.theme.LocalAccent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daybook.app.data.ai.AiProviderId
import com.daybook.app.ui.components.BottomSheetMenu
import com.daybook.app.ui.components.DaybookAlertDialog
import com.daybook.app.ui.components.FormGroup
import com.daybook.app.ui.components.DaybookTextField
import com.daybook.app.ui.components.GhostButton
import com.daybook.app.ui.components.PrimaryButton
import com.daybook.app.ui.components.SettingsCard
import com.daybook.app.ui.components.SettingsContentRow
import com.daybook.app.ui.components.SettingsDropdownRow
import com.daybook.app.ui.components.SettingsNavRow
import com.daybook.app.ui.components.SettingsNote
import com.daybook.app.ui.components.SettingsRow
import com.daybook.app.ui.components.SettingsRowDivider
import com.daybook.app.ui.components.SettingsSectionLabel
import com.daybook.app.ui.components.SettingsSwitchRow
import com.daybook.app.ui.components.SheetAction
import com.daybook.app.ui.components.SoftCard
import com.daybook.app.ui.components.TextLink
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.theme.CardTints
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.Spacing

/**
 * DAILY_REPORT_PLAN.md §3.2 — one row per provider: empty / a key saved (masked, reveal toggle) /
 * a key saved and last verified working ("test this key"). Main-app Settings, not Beast Mode's.
 */
@Composable
fun AiProvidersSettingsScreen(
    onNavigateBack: () -> Unit = {},
    viewModel: AiProvidersViewModel = hiltViewModel()
) {
    val states by viewModel.providerStates.collectAsStateWithLifecycle()
    val testingProvider by viewModel.testingProvider.collectAsStateWithLifecycle()
    val testResults by viewModel.testResults.collectAsStateWithLifecycle()
    val modelLists by viewModel.modelLists.collectAsStateWithLifecycle()
    val usingFallbackStorage by viewModel.isUsingFallbackStorage.collectAsStateWithLifecycle()
    val isBusyWithKeysFile by viewModel.isBusyWithKeysFile.collectAsStateWithLifecycle()
    val keysFileResult by viewModel.keysFileResult.collectAsStateWithLifecycle()
    val defaultProvider by viewModel.defaultProvider.collectAsStateWithLifecycle()
    val freeOnly by viewModel.freeOnly.collectAsStateWithLifecycle()
    val expanded = remember { androidx.compose.runtime.mutableStateMapOf<AiProviderId, Boolean>() }
    var privacyOpen by remember { mutableStateOf(false) }
    var modelPickerFor by remember { mutableStateOf<AiProviderId?>(null) }
    val haptics = com.daybook.app.ui.theme.rememberDaybookHaptics()

    // User request ("export API keys and import them via JSON — that way it never hits the
    // cloud") — same confirm-first-then-pick order SettingsScreen's own JSON import uses.
    val openKeysFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.importApiKeysFromUri(it) } }
    var confirmImportKeys by remember { mutableStateOf(false) }
    // SEC-008: exporting writes plaintext keys to Downloads, so confirm first.
    var confirmExportKeys by remember { mutableStateOf(false) }
    if (confirmExportKeys) {
        DaybookAlertDialog(
            onDismissRequest = { confirmExportKeys = false },
            title = "Export API keys?",
            text = {
                Text(
                    "This saves your keys as a plaintext file in Downloads. Anyone with access to " +
                        "the file can use your keys. Delete the file after importing it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DaybookColors.TextMuted
                )
            },
            confirmLabel = "Export",
            onConfirm = {
                confirmExportKeys = false
                viewModel.exportApiKeys()
            },
            dismissLabel = "Cancel",
            onDismiss = { confirmExportKeys = false },
            destructive = true
        )
    }
    // SEC-007: shown once at first key save (also gated at send time in the Daily Report).
    var consentForKeyId by remember { mutableStateOf<AiProviderId?>(null) }
    consentForKeyId?.let { cid ->
        com.daybook.app.ui.components.AiConsentDialog(
            providerLabel = cid.label,
            onAccept = { viewModel.acceptAiConsent(); consentForKeyId = null },
            onCancel = { consentForKeyId = null }
        )
    }
    if (confirmImportKeys) {
        DaybookAlertDialog(
            onDismissRequest = { confirmImportKeys = false },
            title = "Import API keys?",
            text = {
                Text(
                    "This overwrites any key already saved for a provider named in the file. " +
                        "Providers not in the file are left untouched.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DaybookColors.TextMuted
                )
            },
            confirmLabel = "Choose file",
            onConfirm = {
                confirmImportKeys = false
                openKeysFileLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
            },
            dismissLabel = "Cancel",
            onDismiss = { confirmImportKeys = false },
            destructive = false
        )
    }

    SettingsSubScreen("AI Providers", onNavigateBack) {
        if (usingFallbackStorage) {
            SettingsCard {
                SettingsRow(
                    icon = com.daybook.app.ui.icons.ModeIcons.Shield.current(),
                    title = "Secure storage unavailable",
                    subtitle = "API keys are being saved unencrypted on this device.",
                    titleColor = DaybookColors.Warning,
                    trailing = {}
                )
            }
            Spacer(Modifier.height(Spacing.listGap))
        }
        val effectiveDefault = defaultProvider ?: AiProviderId.entries.firstOrNull { states[it]?.hasKey == true }

        // ---- summary: default provider, model, test
        SettingsSectionLabel("Default", subtitle = "Used by the Daily Report, routine builders and library audit.")
        SettingsCard {
            SettingsDropdownRow(
                icon = com.daybook.app.ui.icons.ModeIcons.Sparkles.current(),
                title = "Provider",
                options = AiProviderId.entries.map { it.name to (it.label + if (states[it]?.hasKey == true) "" else " (no key)") },
                selectedKey = effectiveDefault?.name ?: "",
                onSelect = { key -> AiProviderId.fromNameOrNull(key)?.let { viewModel.setDefaultProvider(it) } }
            )
            if (effectiveDefault != null) {
                val dState = states[effectiveDefault]
                SettingsRowDivider()
                SettingsRow(
                    icon = DaybookIcons.Bolt, title = "Model",
                    subtitle = dState?.model?.takeIf { it.isNotBlank() } ?: "Not set. Expand the provider below to choose one.",
                    onClick = { expanded[effectiveDefault] = true }
                )
                SettingsRowDivider()
                SettingsContentRow {
                    val testing = testingProvider == effectiveDefault
                    TestButton(testing, dState?.hasKey == true) {
                        viewModel.testKey(effectiveDefault, dState?.apiKey.orEmpty(), dState?.model.orEmpty())
                    }
                    ResultChip(testResults[effectiveDefault])
                }
            }
        }
        Spacer(Modifier.height(Spacing.listGap))

        // ---- models
        SettingsSectionLabel("Models")
        SettingsCard {
            SettingsSwitchRow(
                icon = DaybookIcons.Bolt,
                title = "Show free models only",
                subtitle = "Model lists hide paid models. Your selected model always stays available.",
                checked = freeOnly,
                onCheckedChange = viewModel::setFreeOnly
            )
        }
        Spacer(Modifier.height(Spacing.listGap))

        // ---- privacy (collapsed info row)
        SettingsSectionLabel("Privacy and backup")
        SettingsCard {
            SettingsRow(
                icon = com.daybook.app.ui.icons.ModeIcons.Shield.current(),
                title = "Keys stay on this device",
                subtitle = if (privacyOpen) "Keys are stored on this device only. They are never synced to the cloud or included in the Daybook backup. Only the export below can move them, as a plaintext file." else "Tap for details",
                onClick = { privacyOpen = !privacyOpen }
            )
            SettingsRowDivider()
            SettingsNavRow(
                icon = com.daybook.app.ui.icons.ModeIcons.Cloud.current(),
                title = if (isBusyWithKeysFile) "Working..." else "Export API keys",
                subtitle = "Plaintext JSON in Downloads",
                onClick = { if (!isBusyWithKeysFile) confirmExportKeys = true }
            )
            SettingsRowDivider()
            SettingsNavRow(
                icon = com.daybook.app.ui.icons.ModeIcons.Plus.current(),
                title = if (isBusyWithKeysFile) "Working..." else "Import API keys",
                subtitle = "Load keys from a JSON file",
                onClick = { if (!isBusyWithKeysFile) confirmImportKeys = true }
            )
        }
        keysFileResult?.let { msg ->
            val ok = msg.startsWith("Exported ") || msg.startsWith("Imported ")
            Text(msg, style = DaybookText.Caption, color = if (ok) DaybookColors.Success else DaybookColors.Danger,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp))
        }
        Spacer(Modifier.height(Spacing.listGap))

        // ---- one card per provider
        SettingsSectionLabel("Providers")
        AiProviderId.entries.forEach { id ->
            val state = states[id]
            val isOpen = expanded[id] ?: (id == effectiveDefault)
            ProviderCard(
                id = id, state = state, open = isOpen, isDefault = id == effectiveDefault,
                models = modelLists[id].orEmpty(), freeOnly = freeOnly,
                testing = testingProvider == id, testResult = testResults[id],
                maskedKey = viewModel.maskedKey(state?.apiKey),
                onToggle = { expanded[id] = !isOpen },
                onMakeDefault = { viewModel.setDefaultProvider(id) },
                onSaveKey = { k ->
                    viewModel.setApiKey(id, k)
                    if (!viewModel.aiConsentAccepted) consentForKeyId = id
                },
                onRemoveKey = { viewModel.setApiKey(id, null) },
                onModel = { viewModel.setModel(id, it) },
                onTest = { viewModel.testKey(id, state?.apiKey.orEmpty(), state?.model.orEmpty()) },
                onShowAll = { viewModel.setFreeOnly(false) }
            )
            LaunchedEffect(id, state?.hasKey) {
                if (state?.hasKey == true && modelLists[id] == null && testingProvider != id) {
                    viewModel.testKey(id, state.apiKey.orEmpty(), state.model)
                }
            }
            LaunchedEffect(testResults[id]) {
                if (testResults[id]?.startsWith("Key verified") == true) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            Spacer(Modifier.height(Spacing.listGap))
        }
    }
}

private fun isGoogle(id: AiProviderId) = id == AiProviderId.GOOGLE_AI_STUDIO
private const val AI_STUDIO_URL = "https://aistudio.google.com/apikey"
private const val AI_STUDIO_VIDEO = "https://youtu.be/JdKcFCLotZY?si=C_eUIMVcNVAzlzy9"

@Composable
private fun TestButton(testing: Boolean, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick, enabled = enabled && !testing, shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, DaybookColors.Border)
    ) {
        if (testing) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = LocalAccent.current)
            Spacer(Modifier.width(8.dp))
        }
        Text(if (testing) "Testing..." else "Test connection", color = DaybookColors.TextPrimary)
    }
}

@Composable
private fun ResultChip(msg: String?) {
    AnimatedVisibility(visible = msg != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        val ok = msg?.startsWith("Key verified") == true
        val c = if (ok) DaybookColors.Success else DaybookColors.Danger
        Text(
            msg.orEmpty(), style = DaybookText.Caption, color = c,
            modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(10.dp))
                .background(c.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Text(
        text, style = DaybookText.Caption.copy(fontWeight = FontWeight.Bold), color = color,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

@Composable
private fun ProviderCard(
    id: AiProviderId, state: com.daybook.app.data.ai.AiProviderState?, open: Boolean, isDefault: Boolean,
    models: List<com.daybook.app.data.ai.AiModel>, freeOnly: Boolean, testing: Boolean, testResult: String?,
    maskedKey: String?, onToggle: () -> Unit, onMakeDefault: () -> Unit, onSaveKey: (String) -> Unit,
    onRemoveKey: () -> Unit, onModel: (String) -> Unit, onTest: () -> Unit, onShowAll: () -> Unit
) {
    val hasKey = state?.hasKey == true
    val accent = LocalAccent.current
    val rot by animateFloatAsState(if (open) 180f else 0f, label = "chev")
    var keyDraft by remember(id, hasKey) { mutableStateOf("") }
    var revealed by remember(id) { mutableStateOf(false) }
    var editingKey by remember(id, hasKey) { mutableStateOf(!hasKey) }
    var helpOpen by remember(id) { mutableStateOf(false) }
    var pickerOpen by remember(id) { mutableStateOf(false) }
    var custom by remember(id) { mutableStateOf(false) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current

    SettingsCard {
        SettingsRow(
            icon = if (isGoogle(id)) com.daybook.app.ui.icons.ModeIcons.Sparkles.current() else DaybookIcons.Bolt,
            title = id.label.substringBefore(" ("),
            subtitle = state?.model?.takeIf { it.isNotBlank() && hasKey },
            onClick = onToggle
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isDefault) Badge("Default", accent)
                Badge(if (hasKey) "Key saved" else "No key", if (hasKey) DaybookColors.Success else DaybookColors.TextMuted)
                Icon(com.daybook.app.ui.icons.ModeIcons.ChevronDown.current(), null, tint = DaybookColors.TextMuted,
                    modifier = Modifier.graphicsLayer { rotationZ = rot })
            }
        }
        AnimatedVisibility(visible = open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // ---- key
                if (editingKey) {
                    OutlinedTextField(
                        value = keyDraft, onValueChange = { keyDraft = it },
                        label = { Text("API key") }, placeholder = { Text("Paste your key") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, autoCorrectEnabled = false
                        ),
                        visualTransformation = if (revealed) androidx.compose.ui.text.input.VisualTransformation.None
                        else androidx.compose.ui.text.input.PasswordVisualTransformation()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { clipboard.getText()?.text?.trim()?.let { keyDraft = it } }) { Text("Paste") }
                        TextButton(onClick = { revealed = !revealed }) { Text(if (revealed) "Hide" else "Show") }
                        Spacer(Modifier.weight(1f))
                        if (hasKey) TextButton(onClick = { editingKey = false; keyDraft = "" }) { Text("Cancel") }
                        Button(
                            onClick = { onSaveKey(keyDraft); editingKey = false; revealed = false },
                            enabled = keyDraft.isNotBlank(), shape = RoundedCornerShape(14.dp)
                        ) { Text("Save key") }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (revealed) state?.apiKey.orEmpty() else maskedKey.orEmpty(),
                            style = MaterialTheme.typography.bodyLarge, color = DaybookColors.TextPrimary,
                            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        TextButton(onClick = { revealed = !revealed }) { Text(if (revealed) "Hide" else "Reveal") }
                        TextButton(onClick = { editingKey = true }) { Text("Change") }
                        TextButton(onClick = onRemoveKey) { Text("Remove", color = DaybookColors.Danger) }
                    }
                }
                // ---- help (AI Studio)
                if (isGoogle(id)) {
                    if (hasKey) {
                        Text(
                            if (helpOpen) "Hide help" else "Help: how to get a free API key",
                            style = DaybookText.Caption.copy(fontWeight = FontWeight.Bold), color = accent,
                            modifier = Modifier.clickable { helpOpen = !helpOpen }.padding(vertical = 4.dp)
                        )
                    }
                    AnimatedVisibility(visible = !hasKey || helpOpen) {
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(accent.copy(alpha = 0.08f)).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("How to get a free API key", style = DaybookText.CardTitle, color = DaybookColors.TextPrimary)
                            listOf(
                                "Open aistudio.google.com/apikey",
                                "Sign in with your Google account",
                                "Tap Create API key, copy it and paste it above"
                            ).forEachIndexed { n, t ->
                                Text("${n + 1}. $t", style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { runCatching { uriHandler.openUri(AI_STUDIO_URL) } }, shape = RoundedCornerShape(14.dp)) {
                                    Text("Open AI Studio")
                                }
                                OutlinedButton(
                                    onClick = { runCatching { uriHandler.openUri(AI_STUDIO_VIDEO) } },
                                    shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, DaybookColors.Border)
                                ) { Text("Watch the video guide", color = DaybookColors.TextPrimary) }
                            }
                        }
                    }
                }
                // ---- default radio
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onMakeDefault),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = isDefault, onClick = onMakeDefault, colors = RadioButtonDefaults.colors(selectedColor = accent))
                    Text("Make default provider", style = MaterialTheme.typography.bodyMedium, color = DaybookColors.TextPrimary)
                }
                // ---- model
                val shown = AiProviderChoice.visibleModels(models, freeOnly, state?.model.orEmpty())
                Surface(
                    shape = RoundedCornerShape(14.dp), color = DaybookColors.Surface, border = BorderStroke(1.dp, DaybookColors.Border),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(enabled = shown.isNotEmpty()) { pickerOpen = true }
                ) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Model", style = DaybookText.Caption, color = DaybookColors.TextMuted)
                            Text(
                                state?.model?.takeIf { it.isNotBlank() } ?: id.modelPlaceholder,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (state?.model.isNullOrBlank()) DaybookColors.TextFaint else DaybookColors.TextPrimary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (models.firstOrNull { it.id == state?.model }?.free == true) Badge("free", DaybookColors.Success)
                        Icon(com.daybook.app.ui.icons.ModeIcons.ChevronDown.current(), null, tint = DaybookColors.TextMuted)
                    }
                }
                if (shown.isEmpty() || custom) {
                    var text by remember(id, state?.model) { mutableStateOf(state?.model.orEmpty()) }
                    OutlinedTextField(
                        value = text, onValueChange = { text = it; onModel(it) },
                        label = { Text(if (shown.isEmpty()) "Model id" else "Custom model id") },
                        placeholder = { Text(id.modelPlaceholder) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
                    )
                }
                if (freeOnly && models.isNotEmpty() && shown.size < models.size) {
                    Text(
                        "Showing ${shown.size} free of ${models.size}. Show all", style = DaybookText.Caption.copy(fontWeight = FontWeight.Bold),
                        color = accent, modifier = Modifier.clickable(onClick = onShowAll).padding(vertical = 2.dp)
                    )
                }
                // ---- test
                TestButton(testing, hasKey, onTest)
                ResultChip(testResult)
            }
        }
    }
    if (pickerOpen) {
        ModelPickerDialog(
            models = AiProviderChoice.visibleModels(models, freeOnly, state?.model.orEmpty()),
            current = state?.model.orEmpty(),
            onPick = { onModel(it); custom = false; pickerOpen = false },
            onCustom = { custom = true; pickerOpen = false },
            onDismiss = { pickerOpen = false }
        )
    }
}

@Composable
private fun ModelPickerDialog(
    models: List<com.daybook.app.data.ai.AiModel>, current: String,
    onPick: (String) -> Unit, onCustom: () -> Unit, onDismiss: () -> Unit
) {
    var q by remember { mutableStateOf("") }
    val list = remember(models, q) { models.filter { q.isBlank() || it.id.contains(q.trim(), ignoreCase = true) } }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(20.dp), color = DaybookColors.SurfaceElevated) {
            Column(Modifier.padding(16.dp)) {
                OutlinedTextField(
                    value = q, onValueChange = { q = it }, singleLine = true, placeholder = { Text("Search models") },
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    item {
                        Text(
                            "Custom model id...", color = LocalAccent.current, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.fillMaxWidth().clickable(onClick = onCustom).padding(vertical = 12.dp)
                        )
                    }
                    items(list, key = { it.id }) { m ->
                        Row(Modifier.fillMaxWidth().clickable { onPick(m.id) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                (if (m.id == current) "\u2713 " else "") + m.id, style = MaterialTheme.typography.bodyMedium,
                                color = if (m.id == current) DaybookColors.Success else DaybookColors.TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            if (m.free == true) Badge("free", DaybookColors.Success)
                            else if (m.id == current) Badge("not free", DaybookColors.Warning)
                        }
                    }
                }
            }
        }
    }
}
