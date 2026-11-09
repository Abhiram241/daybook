package com.daybook.app.ui.settings

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons as MI
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.daybook.app.BuildConfig
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import com.daybook.app.R
import com.daybook.app.ui.DaybookDatePickerDialog
import com.daybook.app.ui.TimePickerDialog
import com.daybook.app.ui.components.*
import com.daybook.app.util.DateTimeUtils
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.theme.AccentColor
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.AppShapes
import com.daybook.app.ui.theme.CORNER_SCALE_SLIDER_STEPS
import com.daybook.app.ui.theme.DarkStyle
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.FontChoice
import com.daybook.app.ui.theme.LightStyle
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.theme.MAX_CORNER_SCALE
import com.daybook.app.ui.theme.MIN_CORNER_SCALE
import com.daybook.app.ui.theme.ThemeMode
import com.daybook.app.ui.theme.Spacing
import com.daybook.app.ui.theme.fontChoiceFamily
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/* ------------------------------------------------------------------------- */
/* Hub                                                                        */
/* ------------------------------------------------------------------------- */

@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit = {},
    onOpenAppearance: () -> Unit = {},
    onOpenTodayCalendar: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenData: () -> Unit = {},
    onOpenAccount: () -> Unit = {},
    onOpenAppLock: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    // DAILY_REPORT_PLAN.md §3.2.
    onOpenAiProviders: () -> Unit = {},
    // DAILY_REPORT_REDESIGN_PLAN.md §2/§6/§7.
    onOpenDailyReportAi: () -> Unit = {},
    // A7 (§3.8.1) — the ONE Workout row Daybook's main Settings carries. Unconditional, behind
    // no toggle: the accessibility floor for anyone who never sees or cannot perform the
    // long-press gesture (§3.6.4).
    onOpenWorkout: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    accountViewModel: com.daybook.app.ui.account.AccountViewModel = hiltViewModel(),
    lockViewModel: com.daybook.app.ui.lock.LockViewModel = hiltViewModel()
) {
    val accountSubtitle by accountViewModel.accountSubtitle.collectAsStateWithLifecycle()
    val appLockEnabled by lockViewModel.isEnabled.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val fontChoice by viewModel.fontChoice.collectAsStateWithLifecycle()
    val nameDraft by viewModel.nameDraft.collectAsStateWithLifecycle()
    val profilePhotoPath by viewModel.profilePhotoPath.collectAsStateWithLifecycle()
    val photoError by viewModel.photoError.collectAsStateWithLifecycle()

    var editingName by remember { mutableStateOf(false) }
    // v0.5.4 Phase 1 (S1) — confirm dialog visibility for the hub "Sign out" row.
    var showSignOut by remember { mutableStateOf(false) }
    // v0.5.3 Phase 5 (§5.12) — a brief "Saved" cue after the debounced auto-commit, so the silent
    // 500ms commit is visible. Purely presentational.
    var nameSavedCue by remember { mutableStateOf(false) }
    LaunchedEffect(nameSavedCue) { if (nameSavedCue) { delay(1800); nameSavedCue = false } }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) viewModel.onProfilePhotoPicked(uri) }
    val pickPhoto: () -> Unit = {
        photoPicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    // Re-read the notification block state whenever the screen resumes (e.g. back from
    // system settings), same pattern the notifications sub-screen uses.
    var tick by remember { mutableStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    val notifSubtitle = remember(tick) {
        if (viewModel.notificationBlockReason() == null) "All set" else "Action needed"
    }

    val accentName = (settings?.accentColor ?: AccentColor.DEFAULT).name
        .lowercase().replaceFirstChar { it.uppercase() }

    // F-040: leaving the screen (back, hub navigation) must not drop an uncommitted name edit.
    DisposableEffect(Unit) { onDispose { viewModel.commitName() } }

    if (nameDraft != null && editingName) {
        LaunchedEffect(nameDraft) {
            nameSavedCue = false
            delay(500)
            viewModel.commitName()
            nameSavedCue = true
        }
    }

    // v0.5.4 Phase 1 (S1) — confirm before signing out. Exercises the build-11
    // wipeLocalForSignOut path; the auth gate recomposes to sign-in, so no nav callback.
    if (showSignOut) {
        DaybookAlertDialog(
            onDismissRequest = { showSignOut = false },
            title = "Sign out?",
            text = {
                Text(
                    "Signing out clears Daybook's data on this device. Your data re-syncs when you sign back in. " +
                        "If you have changes that have not synced yet, sign-out may be refused; use " +
                        "'Sign out anyway' on the Account screen to discard them.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DaybookColors.TextMuted
                )
            },
            confirmLabel = "Sign out",
            onConfirm = { showSignOut = false; accountViewModel.signOut() },
            dismissLabel = "Cancel",
            onDismiss = { showSignOut = false },
            destructive = true
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(DaybookColors.Bg)
    ) {
        // v0.5.3 Phase 4 (§4.1) — pinned back header; the BigHeadline("Settings") list item is gone.
        BackHeader(title = "Settings", onBack = onNavigateBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(
                start = Spacing.screenH, end = Spacing.screenH,
                top = Spacing.listTop, bottom = Spacing.screenBottomInset
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.listGap)
        ) {
            item {
                ProfileHeader(
                    name = settings?.userName ?: "",
                    subtitle = "Your Daybook",
                    photoPath = profilePhotoPath,
                    onEditName = { if (editingName) viewModel.commitName(); editingName = !editingName },
                    onPickPhoto = pickPhoto
                )
                if (profilePhotoPath != null) {
                    // v0.5.3 Phase 4 (§4.3) — TextLink primitive (44dp tap target).
                    TextLink(
                        "Remove photo",
                        onClick = viewModel::onRemoveProfilePhoto,
                        color = DaybookColors.TextMuted,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                photoError?.let {
                    Text(
                        it,
                        style = DaybookText.Caption,
                        color = DaybookColors.Warning,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                if (editingName) {
                    Spacer(Modifier.height(12.dp))
                    DaybookTextField(
                        value = nameDraft ?: settings?.userName ?: "",
                        onValueChange = { viewModel.onNameDraftChange(it) },
                        label = "Name",
                        placeholder = "Add your name"
                    )
                    AnimatedVisibility(visible = nameSavedCue, enter = fadeIn(), exit = fadeOut()) {
                        Text(
                            "Saved",
                            style = DaybookText.Metadata,
                            color = DaybookColors.TextMuted,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }

            item {
                SettingsGroup {
                    SettingsRow(
                        icon = MI.Filled.Person,
                        title = "Account & sync",
                        subtitle = accountSubtitle,
                        onClick = onOpenAccount
                    )
                    SettingsRowDivider()
                    SettingsRow(
                        icon = DaybookIcons.Palette,
                        title = "Appearance",
                        subtitle = "$accentName · ${fontChoice.label}",
                        onClick = onOpenAppearance
                    )
                    SettingsRowDivider()
                    SettingsRow(
                        icon = MI.Filled.DateRange,
                        title = "Today & calendar",
                        subtitle = "Week start, clock, greeting, streaks",
                        onClick = onOpenTodayCalendar
                    )
                    SettingsRowDivider()
                    SettingsRow(
                        icon = MI.Filled.Notifications,
                        title = "Reminders & notifications",
                        subtitle = notifSubtitle,
                        onClick = onOpenNotifications
                    )
                    SettingsRowDivider()
                    SettingsRow(
                        icon = DaybookIcons.Lock,
                        title = "Privacy & lock",
                        subtitle = if (appLockEnabled) "On" else "Off",
                        onClick = onOpenAppLock
                    )
                    SettingsRowDivider()
                    SettingsRow(
                        icon = DaybookIcons.ImportExport,
                        title = "Backup & data",
                        subtitle = "Back up or restore your data",
                        onClick = onOpenData
                    )
                    SettingsRowDivider()
                    // DAILY_REPORT_PLAN.md §3.2 — a main-app section (not Beast Mode Settings).
                    SettingsRow(
                        icon = DaybookIcons.Bolt,
                        title = "AI Providers",
                        subtitle = "API keys for the Daily Report's AI summary",
                        onClick = onOpenAiProviders
                    )
                    SettingsRowDivider()
                    // DAILY_REPORT_REDESIGN_PLAN.md §2/§6/§7 — meta-prompt + category toggles +
                    // Chat's custom context date range.
                    SettingsRow(
                        icon = DaybookIcons.Bolt,
                        title = "Daily Report AI",
                        subtitle = "Custom instructions and what the AI can see",
                        onClick = onOpenDailyReportAi
                    )
                    SettingsRowDivider()
                    SettingsRow(
                        icon = MI.Filled.Info,
                        title = "About & help",
                        subtitle = "Version, replay the tour, diagnostics",
                        onClick = onOpenAbout
                    )
                }
            }

            // v0.5.1 §M: the "Monthly backup reminder" SettingsGroup used to sit here. Removed —
            // the feature had no scheduling logic behind it, only a switch. Its dead column
            // `backup_reminder_enabled` was dropped by MIGRATION_11_12 (v0.5.2 D2).

            item {
                // A7 (§3.8.1) — exactly one row. Every actual Workout *setting* (weight unit,
                // accent, rest timer default, Show-on-Today) lives on Beast Mode's own settings
                // screen, reachable only from inside it — this row is the entrance, not a
                // setting itself, so it stays behind no toggle, ever.
                SectionHeader("Workout", subtitle = "Beast Mode has its own settings, inside it.")
                SettingsGroup {
                    SettingsRow(
                        icon = ImageVector.vectorResource(R.drawable.ic_workout),
                        title = "Open Workout",
                        onClick = onOpenWorkout
                    )
                }
            }

            item {
                // v0.5.4 Phase 1 (S1) — sign out from the hub. Own group above the version footer;
                // no chevron (it is an action, not a nav row). Confirm via DaybookAlertDialog below.
                SettingsGroup {
                    SettingsRow(
                        icon = MI.AutoMirrored.Filled.ExitToApp,
                        title = "Sign out",
                        onClick = { showSignOut = true },
                        trailing = {}
                    )
                }
            }

            item {
                // v0.5.3 Phase 5 (§5.12) — the app's one deliberately centred standalone label:
                // CardTitle "Daybook" over a Metadata version line.
                // UX overhaul item 5 — the footer now just opens About & help; "Copy crash log"
                // and everything else moved into that screen.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AppShapes.card)
                        .clickableImpl(remember { MutableInteractionSource() }, onOpenAbout)
                        .padding(top = 24.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 1 — the app's own launcher mark as a
                    // brand touch here. Image (not Icon): ic_launcher_foreground already renders in
                    // greyscale, so it re-themes cleanly under any AccentColor without needing a
                    // content tint.
                    Image(
                        painter = painterResource(R.mipmap.ic_launcher_foreground),
                        contentDescription = null,
                        modifier = Modifier
                            .size(48.dp)
                            .padding(bottom = 8.dp)
                    )
                    Text(
                        "Daybook",
                        style = DaybookText.CardTitle,
                        color = DaybookColors.TextMuted
                    )
                    Text(
                        "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        style = DaybookText.Metadata,
                        color = DaybookColors.TextMuted // finding 10
                    )
                }
            }
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Sub-screen shell                                                           */
/* ------------------------------------------------------------------------- */

@Composable
internal fun SettingsSubScreen(
    title: String,
    onNavigateBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(DaybookColors.Bg)
    ) {
        // v0.5.3 Phase 4 (§4.1) — pinned back header; the in-list BigHeadline(title) is gone.
        BackHeader(title = title, onBack = onNavigateBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(
                    start = Spacing.screenH, end = Spacing.screenH,
                    top = Spacing.listTop, bottom = Spacing.screenBottomInset
                )
        ) {
            content()
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Appearance                                                                 */
/* ------------------------------------------------------------------------- */

@Composable
fun AppearanceSettingsScreen(
    onNavigateBack: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val fontChoice by viewModel.fontChoice.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val darkStyle by viewModel.darkStyle.collectAsStateWithLifecycle()
    val lightStyle by viewModel.lightStyle.collectAsStateWithLifecycle()
    val cornerScale by viewModel.cornerScale.collectAsStateWithLifecycle()
    val hapticsEnabled by viewModel.hapticsEnabled.collectAsStateWithLifecycle()
    SettingsSubScreen("Appearance", onNavigateBack) {
        // UX overhaul item 4 — app theme. Light is the fresh-install default (build 43).
        SectionHeader("Theme", subtitle = "Choose a dark or light look, or follow your system setting.")
        SettingsGroup {
            Column(Modifier.padding(Spacing.cardInner)) {
                SegmentedControl(
                    options = listOf(
                        SegmentSpec("DARK", "Dark"),
                        SegmentSpec("LIGHT", "Light"),
                        SegmentSpec("SYSTEM", "System")
                    ),
                    selectedKey = themeMode.storageKey,
                    onSelect = { viewModel.setThemeMode(ThemeMode.fromKeyOrDefault(it)) }
                )
            }
        }

        // UX refinement round — Item 3 (D1): a Dark-style and a Light-style picker, both always
        // shown so the user can configure the mode they're not currently in. Live preview: both
        // feed DaybookTheme at the Activity root, so picking one restyles the whole app — and
        // this very screen — instantly.
        Spacer(Modifier.height(Spacing.listGap))
        SectionHeader("Dark style", subtitle = "Background palette used in dark mode.")
        SettingsGroup {
            Column(Modifier.padding(Spacing.cardInner)) {
                StyleSwatchRow(DarkStyle.entries, current = darkStyle, onPick = viewModel::setDarkStyle)
            }
        }

        Spacer(Modifier.height(Spacing.listGap))
        SectionHeader("Light style", subtitle = "Background palette used in light mode.")
        SettingsGroup {
            Column(Modifier.padding(Spacing.cardInner)) {
                StyleSwatchRow(LightStyle.entries, current = lightStyle, onPick = viewModel::setLightStyle)
            }
        }

        // UX refinement round — Item 4 (LD10/LD11/LD12): the global corner-radius slider.
        Spacer(Modifier.height(Spacing.listGap))
        SectionHeader("Corners", subtitle = "How rounded cards, buttons and fields look.")
        SettingsGroup {
            Column(Modifier.padding(Spacing.cardInner)) {
                val valueCaption = when {
                    cornerScale <= 0f -> "Square"
                    cornerScale == com.daybook.app.ui.theme.DEFAULT_CORNER_SCALE -> "${cornerScale}× · Default"
                    else -> "${cornerScale}×"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Square", style = DaybookText.Caption, color = DaybookColors.TextMuted)
                    Text(valueCaption, style = DaybookText.Caption, color = DaybookColors.TextMuted)
                    Text("Round", style = DaybookText.Caption, color = DaybookColors.TextMuted)
                }
                Slider(
                    value = cornerScale,
                    onValueChange = viewModel::setCornerScale,
                    valueRange = MIN_CORNER_SCALE..MAX_CORNER_SCALE,
                    steps = CORNER_SCALE_SLIDER_STEPS,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { stateDescription = valueCaption }
                )
            }
        }

        Spacer(Modifier.height(Spacing.listGap))
        SectionHeader("Accent color", subtitle = "Tints buttons, toggles and highlights across the app.")
        SettingsGroup {
            Column(Modifier.padding(Spacing.cardInner)) {
                val current = settings?.accentColor ?: AccentColor.DEFAULT
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val darkTheme = com.daybook.app.ui.theme.isDaybookDarkThemeActive
                    AccentColor.entries.forEach { a ->
                        // v0.5.3 Phase 5 (§5.13 / backlog #24) — shared Swatch grammar with TintPicker:
                        // rounded-square, 44dp target, selected Check.
                        Swatch(
                            color = a.colorFor(darkTheme),
                            selected = a == current,
                            onClick = { if (settings != null) viewModel.setAccentColor(a.storageKey) },
                            checkColor = DaybookColors.OnAccent,
                            contentDescription = a.name.lowercase().replaceFirstChar { it.uppercase() }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(Spacing.listGap))
        SectionHeader("Font", subtitle = "Changes the typeface across the whole app.")
        // v0.5.3 Phase 5 (§5.13) — SettingsGroup container. A font list needs no per-row leading
        // icon (unlike the hub's badged rows); the family preview on each label carries it.
        SettingsGroup {
          Column(Modifier.padding(horizontal = Spacing.cardInner)) {
            FontChoice.entries.forEachIndexed { index, choice ->
                if (index > 0) {
                    HorizontalDivider(color = DaybookColors.Hairline, thickness = 1.dp)
                }
                val selected = choice == fontChoice
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickableImpl(remember { MutableInteractionSource() }) {
                            viewModel.setFontChoice(choice.storageKey)
                        }
                        .padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        choice.label,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = fontChoiceFamily(choice)
                        ),
                        color = DaybookColors.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    if (selected) {
                        Icon(
                            MI.Filled.Check,
                            contentDescription = "Selected",
                            tint = LocalAccent.current,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
          }
        }

        Spacer(Modifier.height(Spacing.listGap))
        // UX overhaul item 5 / 8.6 — the standalone Navigation sub-screen folded in here.
        NavigationLayoutSections(viewModel)

        // UX overhaul item 8.3 — the "Reduce motion" (was "Accessibility"/"Motion") toggle is
        // removed. The reduce_motion column stays live and is still OR-ed with the OS
        // "Remove animations" setting in effectiveReduceMotion().

        Spacer(Modifier.height(Spacing.listGap))
        SectionHeader("Feel", subtitle = "Tactile feedback for taps and actions.")
        SettingsGroup {
            Column(Modifier.padding(Spacing.cardInner)) {
                SettingsToggleRow(
                    label = "Vibration / Haptics",
                    subtitle = "Short vibration feedback on taps, toggles, and completions.",
                    checked = hapticsEnabled,
                    onCheckedChange = viewModel::setHapticsEnabled
                )
            }
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Shared toggle row                                                          */
/* ------------------------------------------------------------------------- */

/** A label + optional subtitle + trailing [Switch]; the whole row toggles. Dark-only palette. */
@Composable
internal fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true
) {
    val haptics = com.daybook.app.ui.theme.rememberDaybookHaptics()
    val toggle: (Boolean) -> Unit = { next ->
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        onCheckedChange(next)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickableImpl(remember { MutableInteractionSource() }) { if (enabled) toggle(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) DaybookColors.TextPrimary else DaybookColors.TextFaint
            )
            if (subtitle != null) {
                Text(subtitle, style = DaybookText.Caption, color = DaybookColors.TextMuted)
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = { if (enabled) toggle(it) },
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedTrackColor = LocalAccent.current,
                checkedThumbColor = DaybookColors.OnAccent
            )
        )
    }
}

/** rec 5 — a "Start" / "End" quiet-hours time row; greyed out and inert when the switch is off. */
@Composable
private fun QuietTimeRow(label: String, value: String, enabled: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) DaybookColors.TextPrimary else DaybookColors.TextFaint,
            modifier = Modifier.weight(1f)
        )
        Box(Modifier.weight(1f)) {
            GhostButton(
                text = value,
                onClick = onClick,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Today & calendar (rec 1 / 2 / 6)                                           */
/* ------------------------------------------------------------------------- */

@Composable
fun TodayCalendarSettingsScreen(
    onNavigateBack: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    // UX overhaul item 8.1 / 8.2 / 8.11 — the greeting-tone / hero-style / streak-mode / rest-days /
    // default-calendar-view columns stay live but their tuning UI is hidden, so they are no longer
    // read here.
    val weekStart by viewModel.weekStart.collectAsStateWithLifecycle()
    val clock24h by viewModel.clock24h.collectAsStateWithLifecycle()
    val greetingTone by viewModel.greetingTone.collectAsStateWithLifecycle()
    val hideResolved by viewModel.homeHideResolved.collectAsStateWithLifecycle()
    val showStreaks by viewModel.showStreaks.collectAsStateWithLifecycle()

    SettingsSubScreen("Today & calendar", onNavigateBack) {
        // ---- Calendar (rec 1) ------------------------------------------------------------
        SectionHeader("Calendar")
        SettingsGroup {
            Column(Modifier.padding(Spacing.cardInner), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Week starts on", style = MaterialTheme.typography.bodyLarge, color = DaybookColors.TextPrimary)
                SegmentedControl(
                    options = listOf(
                        SegmentSpec("SUNDAY", "Sun"),
                        SegmentSpec("MONDAY", "Mon"),
                        SegmentSpec("SATURDAY", "Sat")
                    ),
                    selectedKey = weekStart,
                    onSelect = viewModel::setWeekStart
                )
                HorizontalDivider(color = DaybookColors.Hairline, thickness = 1.dp)
                SettingsToggleRow(
                    label = "24-hour time",
                    subtitle = "Show times as 18:05 instead of 6:05 PM.",
                    checked = clock24h,
                    onCheckedChange = viewModel::setClock24h
                )
                // UX overhaul item 8.11 — "Default calendar view" UI removed. The
                // calendar_default_expanded column stays live and is still read by HomeScreen.
            }
        }

        Spacer(Modifier.height(Spacing.listGap))

        // ---- Greeting (rec 2) — UX overhaul item 8.1: 3 controls collapsed to one. ------
        // L2 — the Full/Simple/Off segmented control had no indication of what each does;
        // ships per LD14 as a label subtitle, not help text (D2).
        SectionHeader("Greeting", subtitle = "How much the Today greeting says.")
        SettingsGroup {
            Column(Modifier.padding(Spacing.cardInner)) {
                // Full = WARM + time-of-day word; Simple = PLAIN; Off = MINIMAL. Also pins
                // hero_style to COUNT_LEFT (the Hero-line radio is retired). The underlying
                // greeting_tone / greeting_time_word / hero_style columns stay live.
                val greetingKey = when (greetingTone) {
                    "WARM" -> "FULL"
                    "MINIMAL" -> "OFF"
                    else -> "SIMPLE"
                }
                SegmentedControl(
                    options = listOf(
                        SegmentSpec("FULL", "Full"),
                        SegmentSpec("SIMPLE", "Simple"),
                        SegmentSpec("OFF", "Off")
                    ),
                    selectedKey = greetingKey,
                    onSelect = { key ->
                        when (key) {
                            "FULL" -> { viewModel.setGreetingTone("WARM"); viewModel.setGreetingTimeWord(true) }
                            "SIMPLE" -> { viewModel.setGreetingTone("PLAIN"); viewModel.setGreetingTimeWord(false) }
                            "OFF" -> { viewModel.setGreetingTone("MINIMAL"); viewModel.setGreetingTimeWord(false) }
                        }
                        viewModel.setHeroStyle("COUNT_LEFT")
                    }
                )
            }
        }

        Spacer(Modifier.height(Spacing.listGap))

        // ---- Reminders list (rec 3, hide-resolved only) ------------------------------
        SectionHeader("Reminders list")
        SettingsGroup {
            Column(Modifier.padding(Spacing.cardInner)) {
                SettingsToggleRow(
                    label = "Hide resolved reminders by default",
                    subtitle = "The Today list starts with completed / skipped / logged items hidden.",
                    checked = hideResolved,
                    onCheckedChange = viewModel::setHomeHideResolved
                )
            }
        }

        Spacer(Modifier.height(Spacing.listGap))

        // ---- Streaks (rec 6) — UX overhaul item 8.2: just the on/off toggle. -----------
        // The streak_mode ("STRICT"/"LENIENT") and streak_rest_days columns stay live and are
        // still read by StreakCalculator; only the Strict/Lenient + Rest-days UI is hidden.
        SectionHeader("Streaks")
        SettingsGroup {
            Column(Modifier.padding(Spacing.cardInner)) {
                SettingsToggleRow(
                    label = "Show streak flames",
                    // L1 — the old subtitle said "Hides…" while the label says "Show…", a direct
                    // contradiction. Rewritten to describe what the toggle covers instead.
                    subtitle = "The streak flame on Today and the streak figure on Detail stats. Turn this off to hide them.",
                    checked = showStreaks,
                    onCheckedChange = viewModel::setShowStreaks
                )
            }
        }
    }
}


/* ------------------------------------------------------------------------- */
/* Notifications & alarms                                                     */
/* ------------------------------------------------------------------------- */

@Composable
fun NotificationSettingsScreen(
    onNavigateBack: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    SettingsSubScreen("Reminders & notifications", onNavigateBack) {
        val ctx = LocalContext.current
        val clock24h by viewModel.clock24h.collectAsStateWithLifecycle()
        var tick by remember { mutableStateOf(0) }
        LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }

        // App-level toggle AND per-channel state. A channel the user turned off reports
        // IMPORTANCE_NONE and silently drops every post while the app-level check still
        // says "enabled" — so showing only the app-level state hides the real blocker.
        val blockReason = remember(tick) { viewModel.notificationBlockReason() }
        val notifsOn = blockReason == null
        val exactOn = remember(tick) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
            else true
        }
        // LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 12 (N-5): an OEM battery restriction can silently
        // drain the 7-day reminder window with no signal the user ever sees — surface both real
        // platform APIs (not just the generic "on some phones..." caption below, which stays as a
        // model-specific hint since Android's own APIs don't cover every OEM's proprietary killer).
        val batteryOk = remember(tick) {
            val ignoringOptimizations = (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager)
                .isIgnoringBatteryOptimizations(ctx.packageName)
            val backgroundRestricted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isBackgroundRestricted
            } else false
            ignoringOptimizations && !backgroundRestricted
        }
        val privacyPrefs = remember { com.daybook.app.data.PrivacyPrefs(ctx.applicationContext) }
        var hideNames by remember { mutableStateOf(privacyPrefs.hideNamesOnLockScreen) }
        // F-029 / F-073: never let a settings Intent crash the screen; say so instead.
        fun safeStart(intent: Intent, fallback: Intent? = null) {
            val ok = runCatching { ctx.startActivity(intent) }.isSuccess
            if (!ok) {
                val ok2 = fallback != null && runCatching { ctx.startActivity(fallback) }.isSuccess
                if (!ok2) android.widget.Toast.makeText(ctx, "Couldn't open that settings page on this device.", android.widget.Toast.LENGTH_LONG).show()
            }
        }
        fun openAppNotificationSettings() = safeStart(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
        )
        val notifLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            tick++
            val act = ctx as? Activity
            // Permanently denied: the system dialog returns instantly without showing; send the user to Settings.
            if (!granted && act != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !ActivityCompat.shouldShowRequestPermissionRationale(act, Manifest.permission.POST_NOTIFICATIONS)
            ) openAppNotificationSettings()
        }

        SectionHeader("Permissions", subtitle = "Reminders can only alert you when both are allowed.")
        FormGroup(title = null) {
            PermissionRow(label = "Notifications", granted = notifsOn, onFix = {
                val act = ctx as? Activity
                val perm = Manifest.permission.POST_NOTIFICATIONS
                val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED
                val rationale = act != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ActivityCompat.shouldShowRequestPermissionRationale(act, perm)
                val action = notifFixAction(
                    Build.VERSION.SDK_INT, granted, privacyPrefs.notifPermissionRequested, rationale
                )
                if (action == NotifFixAction.REQUEST && act != null) {
                    privacyPrefs.notifPermissionRequested = true
                    notifLauncher.launch(perm)
                } else {
                    openAppNotificationSettings()
                }
            })
            Spacer(Modifier.height(12.dp))
            PermissionRow(label = "Exact alarms", granted = exactOn, onFix = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    safeStart(
                        Intent(
                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:" + ctx.packageName)
                        ),
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
                    )
                }
            })
            Spacer(Modifier.height(12.dp))
            PermissionRow(label = "Battery", granted = batteryOk, onFix = {
                // Some OEM builds don't implement this action; fall back to the app's own details
                // page, then to general Settings, then a Toast (safeStart never throws).
                safeStart(
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + ctx.packageName)
                    ),
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
                )
            })
            if (!notifsOn || !exactOn || !batteryOk) {
                Spacer(Modifier.height(8.dp))
                // v0.5.3 Phase 5 (§5.14) — shorter copy; only shown while a permission is actually off.
                Text(
                    (blockReason?.plus(". ") ?: "") +
                        "On some phones (e.g. Motorola) also set Daybook's battery usage to Unrestricted.",
                    style = DaybookText.Caption,
                    color = DaybookColors.Warning
                )
            }
        }

        Spacer(Modifier.height(Spacing.listGap))
        SectionHeader("Privacy", subtitle = "Reminder names can be shown on a locked phone.")
        FormGroup(title = null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Hide names on lock screen", style = MaterialTheme.typography.bodyLarge, color = DaybookColors.TextPrimary, modifier = Modifier.weight(1f))
                androidx.compose.material3.Switch(
                    checked = hideNames,
                    onCheckedChange = { hideNames = it; privacyPrefs.hideNamesOnLockScreen = it }
                )
            }
        }

        Spacer(Modifier.height(Spacing.listGap))
        SectionHeader(
            "Batch check-in",
            subtitle = "When the single daily notification for your Batch-type habits fires. Stored on this phone and not synced."
        )
        FormGroup(title = null) {
            val checkinHhmm by viewModel.habitCheckinTime.collectAsStateWithLifecycle()
            var showTimePicker by remember { mutableStateOf(false) }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Check-in time",
                    style = MaterialTheme.typography.bodyLarge,
                    color = DaybookColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                // v0.5.4 Phase 1 (S2) — wrap the button in a weighted Box (mirrors DateFieldRow),
                // so it fills its half instead of grabbing the whole row and collapsing the label.
                Box(Modifier.weight(1f)) {
                    GhostButton(
                        text = DateTimeUtils.formatTime(DateTimeUtils.stringToTime(checkinHhmm), clock24h),
                        onClick = { showTimePicker = true },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            if (showTimePicker) {
                TimePickerDialog(
                    initial = DateTimeUtils.stringToTime(checkinHhmm),
                    onDismiss = { showTimePicker = false },
                    onConfirm = { t -> viewModel.setHabitCheckinTime(t); showTimePicker = false },
                    force24h = clock24h
                )
            }
        }

        // ---- Quiet hours (rec 5) --------------------------------------------------------
        Spacer(Modifier.height(Spacing.listGap))
        SectionHeader(
            "Quiet hours",
            subtitle = "Reminders due inside this window are held until it ends — nothing is dropped."
        )
        FormGroup(title = null) {
            val qhEnabled by viewModel.quietHoursEnabled.collectAsStateWithLifecycle()
            val qhStart by viewModel.quietStart.collectAsStateWithLifecycle()
            val qhEnd by viewModel.quietEnd.collectAsStateWithLifecycle()
            var showQhStart by remember { mutableStateOf(false) }
            var showQhEnd by remember { mutableStateOf(false) }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SettingsToggleRow(
                    label = "Quiet hours",
                    checked = qhEnabled,
                    onCheckedChange = viewModel::setQuietHoursEnabled
                )
                QuietTimeRow("Start", DateTimeUtils.formatTime(DateTimeUtils.stringToTime(qhStart), clock24h), qhEnabled) { showQhStart = true }
                QuietTimeRow("End", DateTimeUtils.formatTime(DateTimeUtils.stringToTime(qhEnd), clock24h), qhEnabled) { showQhEnd = true }
            }
            if (showQhStart) {
                TimePickerDialog(
                    initial = DateTimeUtils.stringToTime(qhStart),
                    onDismiss = { showQhStart = false },
                    onConfirm = { t -> viewModel.setQuietStart(t); showQhStart = false },
                    force24h = clock24h
                )
            }
            if (showQhEnd) {
                TimePickerDialog(
                    initial = DateTimeUtils.stringToTime(qhEnd),
                    onDismiss = { showQhEnd = false },
                    onConfirm = { t -> viewModel.setQuietEnd(t); showQhEnd = false },
                    force24h = clock24h
                )
            }
        }

        // ---- Notification break (cooldown) -----------------------------------------------
        Spacer(Modifier.height(Spacing.listGap))
        SectionHeader("Notification break")
        FormGroup(title = null) {
            val cooldownActive by viewModel.isCooldownActive.collectAsStateWithLifecycle()
            val cooldownUntilEpoch by viewModel.cooldownUntilEpoch.collectAsStateWithLifecycle()
            val savedDays by viewModel.cooldownDays.collectAsStateWithLifecycle()
            // Local slider state — does not write to DB until the button is tapped.
            var sliderDays by remember(savedDays) { mutableStateOf(savedDays.toFloat()) }
            val days = sliderDays.toInt()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Pause all reminders for a set number of days, including hydration, the " +
                           "batch check-in and the rest timer alert. Reminders during the break " +
                           "are recorded as skipped, and your schedule resumes automatically. The break " +
                           "follows the device clock, so moving the clock forward ends it early.",
                    style = DaybookText.Caption,
                    color = DaybookColors.TextMuted
                )

                Spacer(Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("1 day", style = DaybookText.Caption,
                        color = DaybookColors.TextMuted)
                    Text(
                        "$days ${if (days == 1) "day" else "days"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text("30 days", style = DaybookText.Caption,
                        color = DaybookColors.TextMuted)
                }

                Slider(
                    value = sliderDays,
                    onValueChange = { sliderDays = it },
                    valueRange = 1f..30f,
                    steps = 28, // 28 steps = 30 positions (1 through 30)
                    modifier = Modifier.fillMaxWidth()
                )

                if (cooldownActive) {
                    // Minute ticker so the count stays right while the screen is open.
                    val nowMs by produceState(System.currentTimeMillis(), cooldownActive) {
                        while (cooldownActive) { value = System.currentTimeMillis(); delay(60_000L) }
                    }
                    val remaining = cooldownUntilEpoch - nowMs
                    val daysLeft = ((remaining / 86_400_000L) + 1L).coerceAtLeast(1L)
                    Text(
                        text = "Break active — $daysLeft ${if (daysLeft == 1L) "day" else "days"} remaining.",
                        style = DaybookText.Caption,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = { viewModel.clearCooldown() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("End break early")
                    }
                } else {
                    Button(
                        onClick = { viewModel.startCooldown(days) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Start $days-day break")
                    }
                }
            }
        }

        // ---- Per-item snooze (DB v40). Settings-only entry point. -----------------------
        ItemSnoozeSection()

        // ---- Default snooze (rec 3 / N2) ----------------------------------------------
        Spacer(Modifier.height(Spacing.listGap))
        SectionHeader("Default snooze")
        FormGroup(title = null) {
            val snoozeMin by viewModel.defaultSnoozeMinutes.collectAsStateWithLifecycle()
            Text(
                "New reminders start with this snooze interval. The batch check-in also uses it.",
                style = DaybookText.Caption,
                color = DaybookColors.TextMuted
            )
            Spacer(Modifier.height(8.dp))
            SnoozeStepper(minutes = snoozeMin, onChange = viewModel::setDefaultSnoozeMinutes)
        }

        // ---- Hydration habit ------------------------------------------------------------
        HydrationSettingsSection(clock24h = clock24h)

        // UX overhaul item 5 / 8.4 / 8.5 — "Updates" (Check for updates) and "Diagnostics"
        // (Send test notification, Re-arm all reminders) moved to About & help.
    }
}

/* ------------------------------------------------------------------------- */
/* Data (export & import)                                                     */
/* ------------------------------------------------------------------------- */

@Composable
fun DataSettingsScreen(
    onNavigateBack: () -> Unit = {},
    // Item 1 (BEAST_MODE_ROUND_2026-09-16_PLAN.md, step D) — "Add details for N new exercises"
    // after a successful Hevy import, navigating into Beast Mode's review queue scoped to exactly
    // this import's new ids.
    onReviewNewExercises: (List<String>) -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val exportResult by viewModel.exportResult.collectAsStateWithLifecycle()
    val importResult by viewModel.importResult.collectAsStateWithLifecycle()
    val newHevyExerciseIds by viewModel.newHevyExerciseIds.collectAsStateWithLifecycle()
    val isExporting by viewModel.isExporting.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
    // v0.5.3 Phase 6 (D2) — (done, total) while a signed-in range export hydrates cloud months.
    val hydrateProgress by viewModel.hydrateProgress.collectAsStateWithLifecycle()

    // v0.5.3 Phase 6 (D2) — the chosen export span. Defaults to "this month so far".
    var startDate by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1)) }
    var endDate by remember { mutableStateOf(LocalDate.now()) }
    var showStartPicker by remember { mutableStateOf(false) }
    var showEndPicker by remember { mutableStateOf(false) }
    val dateFmt = remember { DateTimeFormatter.ofPattern("d MMM yyyy") }

    if (showStartPicker) {
        DaybookDatePickerDialog(
            initial = startDate,
            // Bug fix: exporting a future date range makes no sense — no data exists yet for a
            // day that hasn't happened. Structurally unselectable, matching the Ongoing-habit
            // "Start" date picker's existing precedent.
            maxDate = LocalDate.now(),
            onDismiss = { showStartPicker = false },
            onConfirm = { picked ->
                startDate = picked
                if (endDate.isBefore(picked)) endDate = picked
                showStartPicker = false
            }
        )
    }
    if (showEndPicker) {
        DaybookDatePickerDialog(
            initial = endDate,
            maxDate = LocalDate.now(),
            onDismiss = { showEndPicker = false },
            onConfirm = { picked ->
                endDate = picked
                if (startDate.isAfter(picked)) startDate = picked
                showEndPicker = false
            }
        )
    }

    val openDocLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.importFromUri(it) } }

    // v0.5.3 Phase 5 (§5.15) — confirm before the picker, since import replaces all current data.
    var confirmImport by remember { mutableStateOf(false) }
    if (confirmImport) {
        DaybookAlertDialog(
            onDismissRequest = { confirmImport = false },
            title = "Import a backup?",
            text = {
                Text(
                    "Importing replaces all current data on this phone with the backup's contents. " +
                        "This can't be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DaybookColors.TextMuted
                )
            },
            confirmLabel = "Choose file",
            onConfirm = {
                confirmImport = false
                openDocLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
            },
            dismissLabel = "Cancel",
            onDismiss = { confirmImport = false },
            destructive = true
        )
    }

    // A8 (§3.9.1) — Hevy CSV import. Same confirm-first-then-pick order as the JSON import
    // above; NOT destructive, since this merges (skipping duplicates) rather than replacing.
    val openHevyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.importHevyFromUri(it) } }
    var confirmHevyImport by remember { mutableStateOf(false) }
    if (confirmHevyImport) {
        DaybookAlertDialog(
            onDismissRequest = { confirmHevyImport = false },
            title = "Import from Hevy?",
            text = {
                Text(
                    "This adds your Hevy workouts to Daybook. Nothing already in Daybook is changed " +
                        "or removed, and workouts you've already imported are skipped.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DaybookColors.TextMuted
                )
            },
            confirmLabel = "Choose file",
            onConfirm = {
                confirmHevyImport = false
                openHevyLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*"))
            },
            dismissLabel = "Cancel",
            onDismiss = { confirmHevyImport = false },
            destructive = false
        )
    }

    SettingsSubScreen("Backup & data", onNavigateBack) {
        // v0.5.3 Phase 6 (D2) — pick a start and end date, download a JSON of just that range.
        SectionHeader(
            "Export a date range",
            subtitle = "Downloads a JSON of just the days you pick. On a signed-in account, months " +
                "no longer stored on this phone are fetched from the cloud first."
        )
        FormGroup(title = null) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.listGap)) {
                DateFieldRow(
                    label = "Start",
                    value = startDate.format(dateFmt),
                    enabled = !isExporting,
                    onClick = { showStartPicker = true }
                )
                DateFieldRow(
                    label = "End",
                    value = endDate.format(dateFmt),
                    enabled = !isExporting,
                    onClick = { showEndPicker = true }
                )

                val progress = hydrateProgress
                if (progress != null) {
                    val (done, total) = progress
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = { if (total <= 0) 0f else done.toFloat() / total },
                            modifier = Modifier.fillMaxWidth(),
                            color = LocalAccent.current
                        )
                        Text(
                            "Fetching $done/$total months from the cloud…",
                            style = DaybookText.Caption,
                            color = DaybookColors.TextMuted
                        )
                    }
                }

                val rangeValid = !startDate.isAfter(endDate)
                PrimaryButton(
                    text = if (isExporting) "Exporting…" else "Export range",
                    onClick = { viewModel.exportRange(startDate, endDate) },
                    enabled = !isExporting && rangeValid,
                    loading = isExporting
                )
                // B5a (§7.5.1) — same picked range, a separately filtered/filenamed "Beast Mode"
                // file (workout + health data, no habits/intake). Beast Mode's own import button
                // lives in Beast Mode Settings, not here (§7.5.1's placement asymmetry).
                GhostButton(
                    text = if (isExporting) "Exporting…" else "Export Beast Mode data",
                    onClick = { viewModel.exportBeastModeRange(startDate, endDate) },
                    enabled = !isExporting && rangeValid,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!rangeValid) {
                    Text(
                        "The start date must be on or before the end date.",
                        style = DaybookText.Caption,
                        color = DaybookColors.Warning
                    )
                }

                // v0.5.3 Phase 5 (§5.15) — a fixed-height result slot so feedback doesn't shift layout.
                // A8 (§3.9.9): extended with the "Imported " success prefix and the S3 neutral
                // (TextMuted) case — re-importing an already-imported file is not a failure.
                Box(Modifier.fillMaxWidth().heightIn(min = 36.dp)) {
                    val msg = importResult ?: exportResult
                    if (msg != null) {
                        val neutral = msg.startsWith("Nothing new to import")
                        // Hevy import — a "⚠" marker means some exercise names weren't in the
                        // catalog and got auto-created as custom (see `HevyImporter.summarise`).
                        // Still a successful import, just worth flagging distinctly from a plain
                        // "Imported" success line.
                        val warning = msg.contains("⚠")
                        val ok = msg.startsWith("Exported ") || msg.startsWith("Import successful") ||
                            msg.startsWith("Imported ")
                        Text(
                            msg,
                            style = DaybookText.Caption,
                            color = when {
                                neutral -> DaybookColors.TextMuted
                                warning -> DaybookColors.Warning
                                ok -> DaybookColors.Success
                                else -> DaybookColors.Danger
                            }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(Spacing.listGap))
        SectionHeader(
            "Restore & share",
            subtitle = "Your data stays on this device. Import a JSON backup, or share your latest export."
        )
        FormGroup(title = null) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.listGap)) {
                GhostButton(
                    // B5a (§7.5.1) — relabelled now that a second import (Beast Mode, in Beast
                    // Mode Settings) exists elsewhere. Behaviour unchanged: still accepts an old
                    // unsplit full export, rejects only a Beast Mode file.
                    text = if (isImporting) "Importing…" else "Import Daybook JSON",
                    onClick = { confirmImport = true },
                    enabled = !isImporting,
                    modifier = Modifier.fillMaxWidth()
                )
                GhostButton(
                    text = "Share backup…",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        viewModel.shareLatestExport(
                            onNoFile = {},
                            onShare = { uri ->
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/json"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(send, "Share backup"))
                            }
                        )
                    }
                )
            }
        }

        // A8 (§3.9.1) — a separate group so it reads as its own import source, not a JSON option.
        Spacer(Modifier.height(Spacing.listGap))
        SectionHeader("Import from another app")
        FormGroup(title = null) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                GhostButton(
                    text = if (isImporting) "Importing…" else "Import from Hevy (CSV)",
                    onClick = { confirmHevyImport = true },
                    enabled = !isImporting,
                    modifier = Modifier.fillMaxWidth()
                )
                // Item 1 (BEAST_MODE_ROUND_2026-09-16_PLAN.md, step D) — offered once, right after
                // a successful import that auto-created custom exercises; declining is fine, item
                // 2's "missing details" popup catches it later on Beast Mode's Routines landing.
                if (newHevyExerciseIds.isNotEmpty()) {
                    PrimaryButton(
                        text = "Add details for ${newHevyExerciseIds.size} new " +
                            (if (newHevyExerciseIds.size == 1) "exercise" else "exercises"),
                        onClick = {
                            onReviewNewExercises(newHevyExerciseIds)
                            viewModel.dismissNewHevyExercisePrompt()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

/** v0.5.3 Phase 6 (D2) — a labelled row whose trailing control opens a date picker. Mirrors the
 *  "Check-in time" row in Notifications settings. */
@Composable
private fun DateFieldRow(
    label: String,
    value: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = DaybookColors.TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Box(Modifier.weight(1f)) {
            GhostButton(
                text = value,
                onClick = onClick,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/* ------------------------------------------------------------------------- */

@Composable
private fun PermissionRow(label: String, granted: Boolean, onFix: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = DaybookColors.TextPrimary)
            // v0.5.3 Phase 5 (§5.14) — the status line uses the app-wide Metadata (labelSmall) slot.
            Text(
                if (granted) "Allowed" else "Not allowed",
                style = DaybookText.Metadata,
                color = if (granted) DaybookColors.Success else DaybookColors.Warning
            )
        }
        if (!granted) {
            Spacer(Modifier.width(12.dp))
            // v0.5.3 Phase 5 (§5.14) — a compact PrimaryButton (width-constrained by the Box), not
            // a bespoke accent pill (which was a 3rd button shape).
            Box(Modifier.width(84.dp)) {
                PrimaryButton(text = "Fix", onClick = onFix)
            }
        }
    }
}

enum class NotifFixAction { REQUEST, OPEN_SETTINGS }

/**
 * F-029 / PERM-aps-1: decide what the Notifications "Fix" button does. Before API 33, or when the
 * permission is granted (so a channel/app toggle is the blocker), go to settings. Otherwise ask the
 * system once (or while it still wants to show a rationale); after a permanent denial the system
 * dialog silently returns, so go to settings instead.
 */
fun notifFixAction(sdk: Int, granted: Boolean, askedBefore: Boolean, canShowRationale: Boolean): NotifFixAction =
    when {
        sdk < 33 || granted -> NotifFixAction.OPEN_SETTINGS
        !askedBefore || canShowRationale -> NotifFixAction.REQUEST
        else -> NotifFixAction.OPEN_SETTINGS
    }
