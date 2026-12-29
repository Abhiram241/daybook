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
import androidx.compose.material.icons.filled.Share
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
    // Plan §9.2 — "Beast Mode settings" row (opens WorkoutRoutes.SETTINGS).
    onOpenBeastSettings: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    accountViewModel: com.daybook.app.ui.account.AccountViewModel = hiltViewModel(),
    lockViewModel: com.daybook.app.ui.lock.LockViewModel = hiltViewModel()
) {
    val accountSubtitle by accountViewModel.accountSubtitle.collectAsStateWithLifecycle()
    val appLockEnabled by lockViewModel.isEnabled.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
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

    val themeId by viewModel.themeId.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    val appearanceSubtitle = appearanceSummary(themeId, "", "")
    val entries = remember(appearanceSubtitle, notifSubtitle, accountSubtitle, appLockEnabled) {
        settingsEntries(
            appearanceSubtitle = appearanceSubtitle,
            notificationsSubtitle = notifSubtitle,
            accountSubtitle = accountSubtitle,
            lockSubtitle = if (appLockEnabled) "On" else "Off"
        )
    }
    val visibleGroups = remember(entries, query) { groupBySection(filterSettingsEntries(entries, query)) }
    @Composable fun iconFor(id: String): ImageVector = when (id) {
        SettingsIds.APPEARANCE -> DaybookIcons.Palette
        SettingsIds.TODAY -> MI.Filled.DateRange
        SettingsIds.NOTIFICATIONS -> MI.Filled.Notifications
        SettingsIds.OPEN_BEAST, SettingsIds.BEAST_SETTINGS -> ImageVector.vectorResource(R.drawable.ic_workout)
        SettingsIds.DATA -> DaybookIcons.ImportExport
        SettingsIds.AI_PROVIDERS, SettingsIds.DAILY_REPORT_AI -> DaybookIcons.Bolt
        SettingsIds.ACCOUNT -> MI.Filled.Person
        SettingsIds.LOCK -> DaybookIcons.Lock
        SettingsIds.SIGN_OUT -> MI.AutoMirrored.Filled.ExitToApp
        else -> MI.Filled.Info
    }
    fun actionFor(id: String): () -> Unit = when (id) {
        SettingsIds.APPEARANCE -> onOpenAppearance
        SettingsIds.TODAY -> onOpenTodayCalendar
        SettingsIds.NOTIFICATIONS -> onOpenNotifications
        SettingsIds.OPEN_BEAST -> onOpenWorkout
        SettingsIds.BEAST_SETTINGS -> onOpenBeastSettings
        SettingsIds.DATA -> onOpenData
        SettingsIds.AI_PROVIDERS -> onOpenAiProviders
        SettingsIds.DAILY_REPORT_AI -> onOpenDailyReportAi
        SettingsIds.ACCOUNT -> onOpenAccount
        SettingsIds.LOCK -> onOpenAppLock
        SettingsIds.SIGN_OUT -> ({ showSignOut = true })
        else -> onOpenAbout
    }

    SettingsPage {
        BackHeader(title = "Settings", onBack = onNavigateBack)

        SettingsScrollBody(Modifier.weight(1f)) {
            ProfileHeader(
                name = settings?.userName ?: "",
                subtitle = "Your Daybook",
                photoPath = profilePhotoPath,
                onEditName = { if (editingName) viewModel.commitName(); editingName = !editingName },
                onPickPhoto = pickPhoto,
                onRemovePhoto = viewModel::onRemoveProfilePhoto
            )
            photoError?.let {
                Text(it, style = DaybookText.Caption, color = DaybookColors.Warning, modifier = Modifier.padding(top = 6.dp))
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
                    Text("Saved", style = DaybookText.Metadata, color = DaybookColors.TextMuted, modifier = Modifier.padding(top = 6.dp))
                }
            }

            Spacer(Modifier.height(Spacing.lg))
            DaybookTextField(
                value = query,
                onValueChange = { query = it },
                label = null,
                placeholder = "Search settings"
            )
            Spacer(Modifier.height(Spacing.lg))

            if (visibleGroups.isEmpty()) {
                Text(
                    "No settings match \"${query.trim()}\". Try a word like theme, reminder or backup.",
                    style = DaybookText.CardSubtitle,
                    color = DaybookColors.TextMuted,
                    modifier = Modifier.padding(vertical = Spacing.lg)
                )
            }

            var showSignOutRow = false
            visibleGroups.forEach { (section, allRows) ->
                val rows = allRows.filter { it.id != SettingsIds.SIGN_OUT }
                if (allRows.size != rows.size) showSignOutRow = true
                if (rows.isNotEmpty()) {
                    SettingsSection(section.title, subtitle = if (query.isBlank()) section.blurb else null) {
                        rows.forEachIndexed { i, row ->
                            if (i > 0) SettingsRowDivider()
                            SettingsNavRow(
                                icon = iconFor(row.id),
                                title = row.title,
                                subtitle = row.subtitle,
                                onClick = actionFor(row.id)
                            )
                        }
                    }
                }
            }
            if (showSignOutRow) {
                SettingsPrimaryRow(
                    icon = MI.AutoMirrored.Filled.ExitToApp,
                    title = "Sign out",
                    onClick = { showSignOut = true }
                )
            }

            SettingsVersionFooter(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
        }
    }
}

/** Page shell: the theme's backdrop (plain bg, Glass room light, Aurora sky) behind a full-size column. */
@Composable
internal fun SettingsPage(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) {
        com.daybook.app.ui.theme.ThemeBackdrop()
        Column(Modifier.fillMaxSize(), content = content)
    }
}

/* ------------------------------------------------------------------------- */
/* Sub-screen shell                                                           */
/* ------------------------------------------------------------------------- */

/**
 * Shell for every settings sub-screen: pinned [BackHeader] + ONE scroll body ([SettingsScrollBody],
 * which handles keyboard + navigation-bar insets). The body takes `weight(1f)` so it is bounded by
 * the space under the header; never put another vertical scroller or a LazyColumn inside [content].
 */
@Composable
internal fun SettingsSubScreen(
    title: String,
    onNavigateBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    SettingsPage {
        BackHeader(title = title, onBack = onNavigateBack)
        SettingsScrollBody(Modifier.weight(1f), content = content)
    }
}

/* ------------------------------------------------------------------------- */
/* Appearance                                                                 */
/* ------------------------------------------------------------------------- */

@Composable
fun AppearanceSettingsScreen(
    onNavigateBack: () -> Unit = {},
    // Opens the per-mode theme editor; argument is the AppMode storage key ("DAYBOOK" / "BEAST").
    onOpenTheme: (String) -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val hapticsEnabled by viewModel.hapticsEnabled.collectAsStateWithLifecycle()
    val themeId by viewModel.themeId.collectAsStateWithLifecycle()
    SettingsSubScreen("Appearance", onNavigateBack) {
        SettingsSection("Theme", subtitle = "Daybook and Beast Mode each keep their own style and palette.") {
            SettingsNavRow(
                icon = DaybookIcons.Palette,
                title = "Daybook theme",
                value = appearanceSummary(themeId, "", ""),
                onClick = { onOpenTheme("DAYBOOK") }
            )
            SettingsRowDivider()
            SettingsNavRow(
                icon = ImageVector.vectorResource(R.drawable.ic_workout),
                title = "Beast Mode theme",
                subtitle = "Style, palette and accent for workouts",
                onClick = { onOpenTheme("BEAST") }
            )
        }

        // UX overhaul item 5 / 8.6 — the standalone Navigation sub-screen folded in here.
        NavigationLayoutSections(viewModel)

        // UX overhaul item 8.3 — the "Reduce motion" toggle is removed from the UI. The
        // reduce_motion column stays live and is still OR-ed with the OS "Remove animations"
        // setting in effectiveReduceMotion().

        GlassSettingsSection()

        SettingsSection("Feel", subtitle = "Tactile feedback for taps and actions.") {
            SettingsSwitchRow(
                icon = DaybookIcons.Bolt,
                title = "Vibration / Haptics",
                subtitle = "Short vibration feedback on taps, toggles, and completions.",
                checked = hapticsEnabled,
                onCheckedChange = viewModel::setHapticsEnabled
            )
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Shared toggle row (free-form; prefer SettingsSwitchRow inside a card)      */
/* ------------------------------------------------------------------------- */

/** A label + optional subtitle + trailing [Switch]; the whole row toggles. */
@Composable
internal fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true
) = SettingsSwitchRow(
    icon = null, title = label, checked = checked, onCheckedChange = onCheckedChange,
    modifier = modifier, subtitle = subtitle, enabled = enabled
)

/* ------------------------------------------------------------------------- */
/* Today & calendar (rec 1 / 2 / 6)                                           */
/* ------------------------------------------------------------------------- */

@Composable
fun TodayCalendarSettingsScreen(
    onNavigateBack: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    // UX overhaul item 8.1 / 8.2 / 8.11 — the greeting-tone / hero-style / streak-mode / rest-days /
    // default-calendar-view columns stay live but their tuning UI is hidden.
    val weekStart by viewModel.weekStart.collectAsStateWithLifecycle()
    val clock24h by viewModel.clock24h.collectAsStateWithLifecycle()
    val greetingTone by viewModel.greetingTone.collectAsStateWithLifecycle()
    val hideResolved by viewModel.homeHideResolved.collectAsStateWithLifecycle()
    val showStreaks by viewModel.showStreaks.collectAsStateWithLifecycle()

    SettingsSubScreen("Today & habits", onNavigateBack) {
        SettingsSection("Calendar") {
            SettingsSegmentedRow(
                icon = MI.Filled.DateRange,
                title = "Week starts on",
                options = listOf(
                    SegmentSpec("SUNDAY", "Sun"),
                    SegmentSpec("MONDAY", "Mon"),
                    SegmentSpec("SATURDAY", "Sat")
                ),
                selectedKey = weekStart,
                onSelect = viewModel::setWeekStart
            )
            SettingsRowDivider()
            SettingsSwitchRow(
                icon = DaybookIcons.Clock,
                title = "24-hour time",
                subtitle = "Show times as 18:05 instead of 6:05 PM.",
                checked = clock24h,
                onCheckedChange = viewModel::setClock24h
            )
        }

        // UX overhaul item 8.1: 3 controls collapsed to one.
        // Full = WARM + time-of-day word; Simple = PLAIN; Off = MINIMAL. Also pins hero_style to
        // COUNT_LEFT. The underlying greeting_tone / greeting_time_word / hero_style columns stay live.
        SettingsSection("Greeting", subtitle = "How much the Today greeting says.") {
            val greetingKey = when (greetingTone) {
                "WARM" -> "FULL"
                "MINIMAL" -> "OFF"
                else -> "SIMPLE"
            }
            SettingsSegmentedRow(
                icon = MI.Filled.Person,
                title = "Greeting style",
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

        SettingsSection("Reminders list") {
            SettingsSwitchRow(
                icon = DaybookIcons.CheckBox,
                title = "Hide resolved reminders by default",
                subtitle = "The Today list starts with completed / skipped / logged items hidden.",
                checked = hideResolved,
                onCheckedChange = viewModel::setHomeHideResolved
            )
        }

        // UX overhaul item 8.2: just the on/off toggle. streak_mode and streak_rest_days stay live.
        SettingsSection("Streaks") {
            SettingsSwitchRow(
                icon = DaybookIcons.Flame,
                title = "Show streak flames",
                subtitle = "The streak flame on Today and the streak figure on Detail stats. Turn this off to hide them.",
                checked = showStreaks,
                onCheckedChange = viewModel::setShowStreaks
            )
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Notifications & alarms                                                     */
/* ------------------------------------------------------------------------- */

private val SNOOZE_CHOICES = listOf(10, 15, 20, 30, 45, 60, 90, 120)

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
        // IMPORTANCE_NONE and silently drops every post while the app-level check still says "enabled".
        val blockReason = remember(tick) { viewModel.notificationBlockReason() }
        val notifsOn = blockReason == null
        val exactOn = remember(tick) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
            else true
        }
        // LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 12 (N-5): an OEM battery restriction can silently
        // drain the 7-day reminder window with no signal the user ever sees.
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

        SettingsSection("Permissions", subtitle = "Reminders can only alert you when all three are allowed.") {
            PermissionRow(MI.Filled.Notifications, "Notifications", notifsOn) {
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
            }
            SettingsRowDivider()
            PermissionRow(DaybookIcons.AlarmClock, "Exact alarms", exactOn) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    safeStart(
                        Intent(
                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:" + ctx.packageName)
                        ),
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
                    )
                }
            }
            SettingsRowDivider()
            PermissionRow(DaybookIcons.Bolt, "Battery", batteryOk) {
                // Some OEM builds don't implement this action; fall back to the app's details page, then a Toast.
                safeStart(
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + ctx.packageName)
                    ),
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
                )
            }
        }
        if (!notifsOn || !exactOn || !batteryOk) {
            SettingsNote(
                (blockReason?.plus(". ") ?: "") +
                    "On some phones (e.g. Motorola) also set Daybook's battery usage to Unrestricted.",
                color = DaybookColors.Warning,
                modifier = Modifier.padding(bottom = Spacing.lg)
            )
        }

        SettingsSection("Lock screen", subtitle = "Reminder names can be shown on a locked phone.") {
            SettingsSwitchRow(
                icon = DaybookIcons.Lock,
                title = "Hide names on lock screen",
                checked = hideNames,
                onCheckedChange = { hideNames = it; privacyPrefs.hideNamesOnLockScreen = it }
            )
        }

        SettingsSection(
            "Batch check-in",
            subtitle = "When the single daily notification for your Batch-type habits fires. Stored on this phone and not synced."
        ) {
            val checkinHhmm by viewModel.habitCheckinTime.collectAsStateWithLifecycle()
            var showTimePicker by remember { mutableStateOf(false) }
            SettingsValueRow(
                icon = DaybookIcons.Clock,
                title = "Check-in time",
                value = DateTimeUtils.formatTime(DateTimeUtils.stringToTime(checkinHhmm), clock24h),
                onClick = { showTimePicker = true }
            )
            if (showTimePicker) {
                TimePickerDialog(
                    initial = DateTimeUtils.stringToTime(checkinHhmm),
                    onDismiss = { showTimePicker = false },
                    onConfirm = { t -> viewModel.setHabitCheckinTime(t); showTimePicker = false },
                    force24h = clock24h
                )
            }
        }

        // ---- Quiet hours (rec 5) ----------------------------------------------------------
        SettingsSection(
            "Quiet hours",
            subtitle = "Reminders due inside this window are held until it ends. Nothing is dropped."
        ) {
            val qhEnabled by viewModel.quietHoursEnabled.collectAsStateWithLifecycle()
            val qhStart by viewModel.quietStart.collectAsStateWithLifecycle()
            val qhEnd by viewModel.quietEnd.collectAsStateWithLifecycle()
            var showQhStart by remember { mutableStateOf(false) }
            var showQhEnd by remember { mutableStateOf(false) }
            SettingsSwitchRow(
                icon = DaybookIcons.Bedtime,
                title = "Quiet hours",
                checked = qhEnabled,
                onCheckedChange = viewModel::setQuietHoursEnabled
            )
            SettingsRowDivider()
            SettingsValueRow(
                icon = DaybookIcons.Clock, title = "Start",
                value = DateTimeUtils.formatTime(DateTimeUtils.stringToTime(qhStart), clock24h),
                enabled = qhEnabled, onClick = { showQhStart = true }
            )
            SettingsRowDivider()
            SettingsValueRow(
                icon = DaybookIcons.Clock, title = "End",
                value = DateTimeUtils.formatTime(DateTimeUtils.stringToTime(qhEnd), clock24h),
                enabled = qhEnabled, onClick = { showQhEnd = true }
            )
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

        // ---- Notification break (cooldown) ------------------------------------------------
        SettingsSection(
            "Notification break",
            subtitle = "Pause all reminders for a set number of days, including hydration, the batch " +
                "check-in and the rest timer alert. Reminders during the break are recorded as skipped, " +
                "and your schedule resumes automatically. The break follows the device clock, so moving " +
                "the clock forward ends it early."
        ) {
            val cooldownActive by viewModel.isCooldownActive.collectAsStateWithLifecycle()
            val cooldownUntilEpoch by viewModel.cooldownUntilEpoch.collectAsStateWithLifecycle()
            val savedDays by viewModel.cooldownDays.collectAsStateWithLifecycle()
            // Local slider state; nothing is written until the button is tapped.
            var sliderDays by remember(savedDays) { mutableStateOf(savedDays.toFloat()) }
            val days = sliderDays.toInt()
            SettingsSliderRow(
                icon = DaybookIcons.AlarmClock,
                title = "Break length",
                value = sliderDays,
                onValueChange = { sliderDays = it },
                valueRange = 1f..30f,
                steps = 28, // 28 steps = 30 positions (1 through 30)
                valueLabel = "$days ${if (days == 1) "day" else "days"}"
            )
            SettingsRowDivider(indented = false)
            SettingsContentRow {
                if (cooldownActive) {
                    // Minute ticker so the count stays right while the screen is open.
                    val nowMs by produceState(System.currentTimeMillis(), cooldownActive) {
                        while (cooldownActive) { value = System.currentTimeMillis(); delay(60_000L) }
                    }
                    val remaining = cooldownUntilEpoch - nowMs
                    val daysLeft = ((remaining / 86_400_000L) + 1L).coerceAtLeast(1L)
                    Text(
                        text = "Break active: $daysLeft ${if (daysLeft == 1L) "day" else "days"} remaining.",
                        style = DaybookText.Caption,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { viewModel.clearCooldown() }, modifier = Modifier.fillMaxWidth()) {
                        Text("End break early")
                    }
                } else {
                    Button(onClick = { viewModel.startCooldown(days) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Start $days-day break")
                    }
                }
            }
        }

        // ---- Per-item snooze (DB v40). Settings-only entry point. -------------------------
        ItemSnoozeSection()

        // ---- Default snooze (rec 3 / N2) --------------------------------------------------
        SettingsSection("Default snooze") {
            val snoozeMin by viewModel.defaultSnoozeMinutes.collectAsStateWithLifecycle()
            // Floor at 10 min: below that, Doze rate-limits setExactAndAllowWhileIdle to roughly one
            // delivery per app per ~9-10 min, so a shorter interval silently degrades anyway.
            val choices = remember(snoozeMin) { (SNOOZE_CHOICES + snoozeMin).distinct().sorted() }
            SettingsDropdownRow(
                icon = DaybookIcons.AlarmClock,
                title = "Snooze interval",
                subtitle = "New reminders start with this snooze interval. The batch check-in also uses it.",
                options = choices.map { it.toString() to "$it min" },
                selectedKey = snoozeMin.toString(),
                onSelect = { viewModel.setDefaultSnoozeMinutes(it.toInt()) }
            )
        }

        // Hydration settings moved to Beast Mode settings (plan §7.2 / §9.2).
        // "Updates" and "Diagnostics" live in About & help.
    }
}

/* ------------------------------------------------------------------------- */
/* Data (export & import)                                                     */
/* ------------------------------------------------------------------------- */

@Composable
fun DataSettingsScreen(
    onNavigateBack: () -> Unit = {},
    // Item 1 (BEAST_MODE_ROUND_2026-09-16_PLAN.md, step D) — "Add details for N new exercises"
    // after a successful Hevy import, navigating into Beast Mode's review queue.
    onReviewNewExercises: (List<String>) -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val exportResult by viewModel.exportResult.collectAsStateWithLifecycle()
    val importResult by viewModel.importResult.collectAsStateWithLifecycle()
    val newHevyExerciseIds by viewModel.newHevyExerciseIds.collectAsStateWithLifecycle()
    val isExporting by viewModel.isExporting.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
    // (done, total) while a signed-in range export hydrates cloud months.
    val hydrateProgress by viewModel.hydrateProgress.collectAsStateWithLifecycle()

    var startDate by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1)) }
    var endDate by remember { mutableStateOf(LocalDate.now()) }
    var showStartPicker by remember { mutableStateOf(false) }
    var showEndPicker by remember { mutableStateOf(false) }
    val dateFmt = remember { DateTimeFormatter.ofPattern("d MMM yyyy") }

    if (showStartPicker) {
        DaybookDatePickerDialog(
            initial = startDate,
            // Exporting a future range makes no sense: no data exists yet.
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

    // Confirm before the picker, since import replaces all current data.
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

    // A8 (§3.9.1) — Hevy CSV import. NOT destructive: it merges, skipping duplicates.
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
        val rangeValid = !startDate.isAfter(endDate)
        SettingsSection(
            "Export a date range",
            subtitle = "Downloads a JSON of just the days you pick. On a signed-in account, months " +
                "no longer stored on this phone are fetched from the cloud first."
        ) {
            SettingsValueRow(
                icon = MI.Filled.DateRange, title = "Start", value = startDate.format(dateFmt),
                enabled = !isExporting, onClick = { showStartPicker = true }
            )
            SettingsRowDivider()
            SettingsValueRow(
                icon = MI.Filled.DateRange, title = "End", value = endDate.format(dateFmt),
                enabled = !isExporting, onClick = { showEndPicker = true }
            )
            SettingsRowDivider(indented = false)
            SettingsContentRow {
                val progress = hydrateProgress
                if (progress != null) {
                    val (done, total) = progress
                    LinearProgressIndicator(
                        progress = { if (total <= 0) 0f else done.toFloat() / total },
                        modifier = Modifier.fillMaxWidth(),
                        color = LocalAccent.current
                    )
                    Text(
                        "Fetching $done/$total months from the cloud…",
                        style = DaybookText.Caption,
                        color = DaybookColors.TextMuted,
                        modifier = Modifier.padding(top = 6.dp, bottom = 12.dp)
                    )
                }
                PrimaryButton(
                    text = if (isExporting) "Exporting…" else "Export range",
                    onClick = { viewModel.exportRange(startDate, endDate) },
                    enabled = !isExporting && rangeValid,
                    loading = isExporting
                )
                Spacer(Modifier.height(Spacing.sm))
                // B5a (§7.5.1) — same range, a separately filtered "Beast Mode" file (workout + health
                // data, no habits/intake). Beast's own import lives in Beast Mode Settings.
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
                        color = DaybookColors.Warning,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
        // Result line: extended with the "Imported " success prefix and the neutral case
        // (re-importing an already-imported file is not a failure).
        val msg = importResult ?: exportResult
        if (msg != null) {
            val neutral = msg.startsWith("Nothing new to import")
            val warning = msg.contains("⚠")
            val ok = msg.startsWith("Exported ") || msg.startsWith("Import successful") ||
                msg.startsWith("Imported ")
            SettingsNote(
                msg,
                color = when {
                    neutral -> DaybookColors.TextMuted
                    warning -> DaybookColors.Warning
                    ok -> DaybookColors.Success
                    else -> DaybookColors.Danger
                },
                modifier = Modifier.padding(bottom = Spacing.lg)
            )
        }

        SettingsSection(
            "Restore & share",
            subtitle = "Your data stays on this device. Import a JSON backup, or share your latest export."
        ) {
            SettingsNavRow(
                icon = DaybookIcons.Backup,
                // B5a (§7.5.1) — a second import (Beast Mode) exists in Beast Mode Settings.
                // Still accepts an old unsplit full export; rejects only a Beast Mode file.
                title = if (isImporting) "Importing…" else "Import Daybook JSON",
                subtitle = "Replaces everything on this phone with the backup.",
                enabled = !isImporting,
                onClick = { confirmImport = true }
            )
            SettingsRowDivider()
            SettingsNavRow(
                icon = MI.Filled.Share,
                title = "Share backup…",
                subtitle = "Send your latest export to another app.",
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

        // A8 (§3.9.1) — its own group so it reads as an import source, not a JSON option.
        SettingsSection("Import from another app") {
            SettingsNavRow(
                icon = DaybookIcons.ImportExport,
                title = if (isImporting) "Importing…" else "Import from Hevy (CSV)",
                subtitle = "Adds your Hevy workouts; nothing existing is changed.",
                enabled = !isImporting,
                onClick = { confirmHevyImport = true }
            )
            // Offered once, right after a successful import that auto-created custom exercises.
            if (newHevyExerciseIds.isNotEmpty()) {
                SettingsRowDivider(indented = false)
                SettingsContentRow {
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

/* ------------------------------------------------------------------------- */

/** Permission status row: "Allowed" in green, or a tappable "Fix" call to action. */
@Composable
private fun PermissionRow(icon: ImageVector, label: String, granted: Boolean, onFix: () -> Unit) {
    SettingsValueRow(
        icon = icon,
        title = label,
        value = if (granted) "Allowed" else "Fix",
        valueColor = if (granted) DaybookColors.Success else DaybookColors.Warning,
        onClick = if (granted) null else onFix
    )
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
