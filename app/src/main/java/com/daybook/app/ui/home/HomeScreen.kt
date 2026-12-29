package com.daybook.app.ui.home

import com.daybook.app.ui.icons.ModeIcons
import com.daybook.app.ui.theme.controlSurface
import com.daybook.app.ui.theme.T
import com.daybook.app.ui.theme.shape
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons as MI
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import com.daybook.app.ui.icons.DaybookIcons
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.repeatOnLifecycle
// Battery: lifecycle-aware collection so the ViewModel's minute/boundary tickers and Room
// pipelines stop while the app is backgrounded instead of running under WhileSubscribed forever.
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daybook.app.data.model.ColorTag
import com.daybook.app.ui.components.*
import com.daybook.app.ui.icons.Icons
import com.daybook.app.ui.theme.CardTint
import com.daybook.app.ui.theme.CardTints
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.IconButtonSize
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.theme.LocalReduceMotion
import com.daybook.app.ui.theme.Motion
import com.daybook.app.ui.theme.Spacing
import com.daybook.app.util.notification.NotificationUtils
import kotlinx.coroutines.delay

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    onNavigateToDetail: (itemType: String, itemId: String) -> Unit = { _, _ -> },
    onNavigateToJournal: (occurrenceId: String) -> Unit = {},
    onNavigateToJournalBackfill: (taskId: String, slotMillis: Long) -> Unit = { _, _ -> },
    // Journal Mode: edit a resolved (Logged) intake entry from the Today card, opening the same
    // editable RespondScreen the Detail→Activity list uses. Journal entries route via
    // onNavigateToJournal instead (the card picks the branch on item.isJournal).
    onOpenEntryEdit: (occurrenceId: String) -> Unit = {},
    // Journal-as-habit round: the habit-side counterparts. `onNavigateToHabitJournalChat` is for a
    // live PENDING occurrence id; `onNavigateToHabitJournalBackfill` is for a past-day synthetic
    // slot with no occurrence row yet (habitId + scheduled millis). A resolved (LOGGED) row's card
    // routes through `onOpenHabitJournalEdit` instead (B8) — the card picks the branch on
    // item.isHabitJournal, exactly like the existing FoodMed isJournal branch above.
    onNavigateToHabitJournalChat: (occurrenceId: String) -> Unit = {},
    onNavigateToHabitJournalBackfill: (habitId: String, slotMillis: Long) -> Unit = { _, _ -> },
    onOpenHabitJournalEdit: (occurrenceId: String) -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    // v0.5.3 Phase 4 (§4.8) — the scaffold PaddingValues contract; was a bare `Dp` clearance.
    contentPadding: PaddingValues = PaddingValues(0.dp),
    viewModel: HomeViewModel = hiltViewModel()
) {
    val items by viewModel.homeItems.collectAsStateWithLifecycle()
    val visibleItems by viewModel.visibleItems.collectAsStateWithLifecycle()
    val typeFilter by viewModel.typeFilter.collectAsStateWithLifecycle()
    val showResolved by viewModel.showResolved.collectAsStateWithLifecycle()
    val monthReady by viewModel.monthReady.collectAsStateWithLifecycle()
    val habitStreak by viewModel.habitStreak.collectAsStateWithLifecycle()
    val foodMedStreak by viewModel.foodMedStreak.collectAsStateWithLifecycle()
    val showStreaks by viewModel.showStreaks.collectAsStateWithLifecycle()
    val heroStyle by viewModel.heroStyle.collectAsStateWithLifecycle()
    val selectedDate by viewModel.selectedDate.collectAsStateWithLifecycle()
    val greeting by viewModel.greeting.collectAsStateWithLifecycle()
    val today by viewModel.today.collectAsStateWithLifecycle()
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val weekStart by viewModel.weekStart.collectAsStateWithLifecycle()
    val calendarDefaultExpanded by viewModel.calendarDefaultExpanded.collectAsStateWithLifecycle()
    val syncStatus by viewModel.syncStatus.collectAsStateWithLifecycle()
    // ROUND 0 (C9): revertItem() must not fail silently — this carries its outcome to UndoSnack.
    val undoFeedback by viewModel.undoFeedback.collectAsStateWithLifecycle()
    val reduceMotion = LocalReduceMotion.current
    val context = LocalContext.current

    // Hydration-as-Intake (2026-09-20) — the Today card's tap-to-log dialog. Non-null while open,
    // holding the HomeItem it was opened for (its scheduledEpoch gives the day to log against).
    var hydrationDialogItem by remember { mutableStateOf<HomeItem?>(null) }
    val showHydrationMovedHint by viewModel.showHydrationMovedHint.collectAsStateWithLifecycle()
    val hydrationGoalMl by viewModel.hydrationGoalMl.collectAsStateWithLifecycle()
    val hydrationUnit by viewModel.hydrationUnit.collectAsStateWithLifecycle()

    val cooldownActive by viewModel.cooldownActive.collectAsStateWithLifecycle()
    var cooldownBannerDismissed by rememberSaveable { mutableStateOf(false) }

    // LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 7 (N-2) — re-read on resume, same pattern
    // SettingsScreen's notification health row already uses (a channel/permission toggled in
    // system Settings and back doesn't otherwise trigger recomposition here).
    var notifTick by remember { mutableStateOf(0) }
    LifecycleResumeEffect(Unit) { notifTick++; viewModel.onResume(); onPauseOrDispose { } }
    // F-037: roll the date/greeting when the system clock, date or zone changes while we are open.
    val clockContext = LocalContext.current
    DisposableEffect(clockContext) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context?, i: Intent?) { viewModel.onResume() }
        }
        val filter = android.content.IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        androidx.core.content.ContextCompat.registerReceiver(
            clockContext, receiver, filter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose { runCatching { clockContext.unregisterReceiver(receiver) } }
    }
    // Minute tick while the screen is visible: re-buckets Overdue/Now/Later as time passes.
    var minuteTick by remember { mutableStateOf(0) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                delay(60_000L - System.currentTimeMillis() % 60_000L)
                minuteTick++
            }
        }
    }
    val notificationsBlocked = remember(notifTick) { viewModel.notificationBlockReason() != null }

    // rec 1 (C4): seed the calendar expand state from `calendar_default_expanded` on first
    // composition only, so a mid-session toggle wins and survives rotation (rememberSaveable).
    var calendarExpandedOverride by rememberSaveable { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(calendarDefaultExpanded) {
        if (calendarExpandedOverride == null) calendarExpandedOverride = calendarDefaultExpanded
    }
    val calendarExpanded = calendarExpandedOverride ?: calendarDefaultExpanded
    // F3-2: while the WeekStrip's 200 ms SizeTransform is running, every reminder card below it
    // is re-laid-out each frame. Gate the placement animation off for the duration so the cards
    // track the calendar in lockstep instead of each restarting a spring from a different frame.
    var calendarAnimating by remember { mutableStateOf(false) }
    LaunchedEffect(calendarExpanded) {
        // v0.5.3 Phase 5 (§3.9) — one shared duration with WeekStrip's SizeTransform.
        calendarAnimating = true; delay(Motion.calendarExpandMillis.toLong()); calendarAnimating = false
    }
    var remindersFilterOpen by remember { mutableStateOf(false) }
    // UX overhaul item 7 — "Group by type" is session state (survives rotation), never an
    // app_settings column. Off = the Overdue / Now / Later / Done time axis.
    var groupByType by rememberSaveable { mutableStateOf(false) }
    val reminderSections = remember(visibleItems, selectedDate, today, groupByType, minuteTick) {
        groupHomeItems(visibleItems, selectedDate, today, System.currentTimeMillis(), groupByType)
    }
    // HARD (D10.2): headline count + progress ratios stay bound to the UNFILTERED list.
    val pending = remember(items) { items.count { it.canComplete || it.canReply || it.canSkip } }
    val habitRatio = remember(items) { ratio(items, isHabit = true) }
    val foodRatio = remember(items) { ratio(items, isHabit = false) }
    val habitCounts = remember(items) { counts(items, isHabit = true) }
    val foodCounts = remember(items) { counts(items, isHabit = false) }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        // v0.5.3 Phase 5 (§5.4 / UI Q2 / backlog #11) — the whole header is pinned now, matching
        // the sibling tabs' ScreenHeader: greeting + date sub-row, the Hero "$n left today" line,
        // and the trailing Avatar all in one non-scrolling block. The Hero no longer rides in the
        // LazyColumn as an item.
        HomeHeader(
            greeting = greeting,
            dateLabel = selectedDate.format(java.time.format.DateTimeFormatter.ofPattern("EEE, d MMM")),
            heroText = heroLine(heroStyle, pending),
            showHero = heroStyle != "HIDDEN",
            profile = profile,
            onAvatarClick = onNavigateToSettings
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize().imePadding(),
            // v0.5.3 Phase 4 (§4.8) — the scaffold PaddingValues straight through.
            // Extra tail so the last card scrolls fully clear of the floating nav pill.
            contentPadding = PaddingValues(
                start = contentPadding.calculateStartPadding(androidx.compose.ui.unit.LayoutDirection.Ltr),
                top = contentPadding.calculateTopPadding(),
                end = contentPadding.calculateEndPadding(androidx.compose.ui.unit.LayoutDirection.Ltr),
                bottom = contentPadding.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.listGap)
        ) {
            // LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 4 (S-1) — a wedged/errored sync used to be
            // invisible outside Settings/Account. Surface it right on Today instead.
            if (syncStatus is com.daybook.app.data.sync.SyncStatus.Paused ||
                syncStatus is com.daybook.app.data.sync.SyncStatus.Error
            ) {
                item {
                    SyncStatusBanner(status = syncStatus, onClick = onNavigateToSettings)
                }
            }
            // LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 7 (N-2) — a blocked notification channel/
            // permission used to fail every reminder silently (a bare Log.w). Deep-links straight
            // to the channel-scoped system settings, same intent SettingsScreen's health row uses.
            if (notificationsBlocked) {
                item {
                    NotificationsBlockedBanner(onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        )
                    })
                }
            }
            if (cooldownActive && !cooldownBannerDismissed) {
                item(key = "cooldown_banner") {
                    SettingsCard {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.md),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.iconGap),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SettingsIconTile(ModeIcons.Bell.current())
                            Column(Modifier.weight(1f)) {
                                Text("Notification break active", style = DaybookText.CardTitle, color = T.textPrimary)
                                Text(
                                    "Reminders are paused. End the break in Settings.",
                                    style = DaybookText.Caption,
                                    color = T.textSecondary
                                )
                            }
                            androidx.compose.material3.IconButton(onClick = { cooldownBannerDismissed = true }) {
                                androidx.compose.material3.Icon(
                                    imageVector = MI.Default.Close,
                                    contentDescription = "Dismiss",
                                    tint = DaybookColors.TextMuted
                                )
                            }
                        }
                    }
                }
            }
            // Plan §7.3 — one-time hint for users who had the Today hydration row.
            if (showHydrationMovedHint) {
                item {
                    com.daybook.app.ui.components.SoftCard(
                        tint = CardTints.Neutral,
                        onClick = { viewModel.dismissHydrationMovedHint() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        androidx.compose.material3.Text(
                            "Hydration moved to the Health tab",
                            style = com.daybook.app.ui.theme.DaybookText.CardTitle,
                            color = CardTints.Neutral.onFill
                        )
                        androidx.compose.material3.Text(
                            "Log water from Beast Mode › Health. Your reminder still works. Tap to dismiss.",
                            style = com.daybook.app.ui.theme.DaybookText.Caption,
                            color = CardTints.Neutral.onFillMuted
                        )
                    }
                }
            }
            item {
                WeekStrip(
                    selectedDate = selectedDate,
                    today = today,
                    onSelect = { viewModel.selectDate(it) },
                    expanded = calendarExpanded,
                    onToggleExpanded = { calendarExpandedOverride = !calendarExpanded },
                    weekStart = weekStart
                )
            }
            item {
                Spacer(Modifier.height(Spacing.xs))
                SettingsSectionLabel("Your progress")
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.listGap)
                ) {
                    ProgressCard("Habits", Icons.RUN, habitRatio, habitCounts, habitStreak, showStreaks, CardTints.Mint, Modifier.weight(1f).fillMaxHeight())
                    ProgressCard("Intake", Icons.MEDICATION, foodRatio, foodCounts, foodMedStreak, showStreaks, CardTints.Peach, Modifier.weight(1f).fillMaxHeight())
                }
            }
            item {
                Spacer(Modifier.height(Spacing.xs))
                val filterActive = typeFilter.isNotEmpty() || showResolved
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SettingsSectionLabel("Reminders", modifier = Modifier.weight(1f))
                    Box {
                        CircleIconButton(
                            icon = DaybookIcons.FilterList,
                            contentDescription = "Filter reminders",
                            onClick = { remindersFilterOpen = true },
                            size = IconButtonSize.Lg.dp
                        )
                        if (filterActive) {
                            Box(
                                Modifier.align(Alignment.TopEnd).padding(2.dp).size(9.dp)
                                    .clip(CircleShape).background(LocalAccent.current)
                            )
                        }
                    }
                }
            }

            if (visibleItems.isEmpty()) {
                item {
                    val filtered = (typeFilter.isNotEmpty() || showResolved) && items.isNotEmpty()
                    SettingsCard {
                    EmptyState(
                        icon = Icons.getIcon(Icons.CHECK_CIRCLE),
                        title = if (filtered) "Nothing here" else "All caught up",
                        body = if (filtered) "No reminders match this filter." else "Nothing scheduled for this day.",
                        // v0.5.3 Phase 5 (§5.4) — curated glyph in a neutral tile, not a Mint one.
                        tint = CardTints.Neutral
                    )
                    }
                }
            } else {
              var precedingCount = 0
              reminderSections.forEach { section ->
                val base = precedingCount
                item(key = "section-${section.label}") {
                    ReminderSectionLabel(section.label, section.count)
                }
                itemsIndexed(section.items, key = { _, it -> it.id }) { indexInSection, item ->
                    val index = base + indexInSection
                    val openJournal = {
                        if (item.occurrenceId != null) onNavigateToJournal(item.occurrenceId)
                        else onNavigateToJournalBackfill(item.detailId, item.scheduledEpoch)
                    }
                    val openHabitJournalChat = {
                        if (item.occurrenceId != null) onNavigateToHabitJournalChat(item.occurrenceId)
                        else onNavigateToHabitJournalBackfill(item.detailId, item.scheduledEpoch)
                    }
                    // Hydration-as-Intake (2026-09-20): no more separate HydrationCard — a HYDRATION
                    // occurrence is an ordinary ReminderCard; only its tap action is special-cased
                    // (opens HydrationAmountDialog instead of the generic text reply / navigation).
                    val isHydration = item.taskType == com.daybook.app.data.model.TaskType.HYDRATION
                    ReminderCard(
                        item = item,
                        tint = CardTints.resolve(ColorTag.fromNameOrAuto(item.colorTag).name.takeIf { it != "AUTO" }, index),
                        backfillBlocked = item.isBackfill && !monthReady,
                        // F3-2 + F3-3: animateItem (not the deprecated animateItemPlacement) so a
                        // fully disjoint key set on a day switch cross-fades uniformly instead of
                        // popping. snap() during the calendar transition (F3-2) OR when reduce-motion
                        // is on (rec 4); otherwise the app's own placement spring.
                        modifier = Modifier.animateItem(
                            fadeInSpec = if (reduceMotion) snap() else Motion.medium(),
                            fadeOutSpec = if (reduceMotion) snap() else Motion.fast(),
                            placementSpec = if (calendarAnimating || reduceMotion) snap() else Motion.placementSpring()
                        ),
                        onComplete = { viewModel.completeItem(item) },
                        onSkip = { viewModel.skipItem(item) },
                        onSnooze = { viewModel.snoozeItem(item) },
                        onReply = { text, flag, suspected, outside -> viewModel.replyToItem(item, text, flag, suspected, outside) },
                        onUndo = { viewModel.revertItem(item) },
                        onOpenEntryEdit = {
                            if (isHydration) hydrationDialogItem = item
                            else item.occurrenceId?.let { onOpenEntryEdit(it) }
                        },
                        onOpenJournal = openJournal,
                        onOpenHabitJournalChat = openHabitJournalChat,
                        onOpenHabitJournalEdit = { item.occurrenceId?.let { onOpenHabitJournalEdit(it) } },
                        onOpenHydrationDialog = { hydrationDialogItem = item },
                        onOpen = {
                            when {
                                isHydration -> hydrationDialogItem = item
                                item.isJournal -> openJournal()
                                // B8: a resolved (LOGGED) Journal-habit entry opens the edit-form,
                                // never the chat, even from the whole-card tap.
                                item.isHabitJournal && item.statusLabel == LOGGED_LABEL ->
                                    item.occurrenceId?.let { onOpenHabitJournalEdit(it) } ?: openHabitJournalChat()
                                item.isHabitJournal -> openHabitJournalChat()
                                else -> onNavigateToDetail(if (item.isHabit) "habit" else "food_med", item.detailId)
                            }
                        }
                    )
                }
                precedingCount += section.items.size
              }
            }
        }
    }

        SortSheet(
            visible = remindersFilterOpen,
            onDismiss = { remindersFilterOpen = false },
            title = "Show",
            sortOptions = emptyList(),
            selectedSortKey = "",
            onSelectSort = {},
            facetTitle = "Type",
            facetOptions = listOf(
                FacetOption(ReminderFilter.HABITS.name, "Habits", null),
                FacetOption(ReminderFilter.INTAKE.name, "Intake", null),
                FacetOption(ReminderFilter.JOURNAL.name, "Journal", null),
            ),
            selectedFacetKeys = typeFilter.map { it.name }.toSet(),
            onToggleFacet = { key -> viewModel.toggleFilter(ReminderFilter.valueOf(key)) },
            showArchived = showResolved,
            onToggleArchived = { viewModel.setShowResolved(!showResolved) },
            archivedRowLabel = "Show completed",
            groupByType = groupByType,
            onToggleGroupByType = { groupByType = !groupByType },
            onReset = {
                groupByType = false
                viewModel.resetReminderFilter()
            },
        )

        // BUG_AUDIT_REPORT.md §1.10: token now comes from the ViewModel and only bumps once real
        // feedback lands, instead of on tap — see HomeViewModel.UndoFeedback's comment.
        UndoSnack(token = undoFeedback?.token ?: 0, text = undoFeedback?.message ?: "Undone")

        // Hydration-as-Intake (2026-09-20) — the Today card's tap-to-log dialog, shared with the
        // Intake tab's respond flow (see HydrationAmountDialog).
        hydrationDialogItem?.let { hItem ->
            val hDate = remember(hItem.scheduledEpoch) {
                com.daybook.app.util.DateTimeUtils.timestampToLocalDate(hItem.scheduledEpoch)
            }
            val hDay by viewModel.observeHydrationDay(hDate).collectAsStateWithLifecycle(initialValue = null)
            HydrationAmountDialog(
                unit = hydrationUnit,
                goalMl = hydrationGoalMl,
                currentMl = hDay?.amountMl ?: 0,
                onUnitChange = viewModel::setHydrationUnit,
                onSave = { ml ->
                    viewModel.logHydration(hItem, hDate, ml, hydrationUnit)
                    hydrationDialogItem = null
                },
                onDismiss = { hydrationDialogItem = null }
            )
        }
    }
}

/**
 * v0.5.3 Phase 5 (§5.4 / UI Q2) — the pinned Home header. Owns the status-bar inset like
 * [com.daybook.app.ui.components.ScreenHeader]; the list below uses `contentPadding(top = 0)`
 * straight from the scaffold. Greeting + date sub-row, trailing [Avatar], then the Hero line.
 */
/**
 * LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 4 (S-1) — a small, tappable Today-screen banner for a
 * sync that's paused (unresolved conflict — S-1's own bug was the most common way to reach this)
 * or persistently erroring. Deliberately reuses [SoftCard]/[CardTints.Butter] rather than
 * inventing a new visual language for "warning" — this app has no dedicated banner primitive yet.
 */
@Composable
private fun SyncStatusBanner(status: com.daybook.app.data.sync.SyncStatus, onClick: () -> Unit) {
    val (title, body) = when (status) {
        is com.daybook.app.data.sync.SyncStatus.Paused ->
            "Sync paused" to "There's a data conflict to resolve — tap to open Account."
        is com.daybook.app.data.sync.SyncStatus.Error ->
            "Sync error" to (status.message?.let { "Couldn't sync: $it. Tap to retry." }
                ?: "Couldn't sync — tap to open Account and retry.")
        else -> return
    }
    SoftCard(
        tint = CardTints.Butter,
        borderColor = DaybookColors.Warning.copy(alpha = 0.4f),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(title, style = DaybookText.CardTitle, color = CardTints.Butter.onFill)
        Text(body, style = DaybookText.CardSubtitle, color = CardTints.Butter.onFillMuted)
    }
}

/**
 * LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 7 (N-2) — Today-screen banner for a blocked notification
 * channel/permission, so a reminder silently failing to post is visible instead of only showing up
 * as "the app never buzzed." Shares [SoftCard]/[CardTints.Butter] with [SyncStatusBanner] rather
 * than a second visual language for "warning."
 */
@Composable
private fun NotificationsBlockedBanner(onClick: () -> Unit) {
    SoftCard(
        tint = CardTints.Butter,
        borderColor = DaybookColors.Warning.copy(alpha = 0.4f),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Notifications are off", style = DaybookText.CardTitle, color = CardTints.Butter.onFill)
        Text(
            "Reminders can't be shown right now — tap to fix in system settings.",
            style = DaybookText.CardSubtitle,
            color = CardTints.Butter.onFillMuted
        )
    }
}

/** rec 2 (H4) — the hero-line phrasing. HIDDEN is handled by the caller (BigHeadline not composed). */
internal fun heroLine(style: String, pending: Int): String = when {
    pending <= 0 -> "All done"
    style == "COUNT_TO_GO" -> "$pending to go"
    style == "COUNT_TASKS" -> "$pending task" + (if (pending == 1) "" else "s")
    else -> "$pending left today" // COUNT_LEFT (default) + HIDDEN (text unused)
}

@Composable
private fun HomeHeader(
    greeting: String,
    dateLabel: String,
    heroText: String,
    showHero: Boolean,
    profile: ProfileUi,
    onAvatarClick: () -> Unit
) {
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Spacing.screenH, end = Spacing.screenH, top = statusBarTop + Spacing.headerInset, bottom = Spacing.listTop)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Greeting wraps to up to 2 lines (never an ellipsis on the name); the switch + avatar keep their width.
            Column(Modifier.weight(1f).widthIn(min = 120.dp)) {
                // rec 2 (H1) — MINIMAL tone yields an empty string; skip the row entirely.
                if (greeting.isNotBlank()) {
                    Text(
                        greeting,
                        style = DaybookText.CardTitle,
                        color = DaybookColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Clip
                    )
                }
                Text(
                    dateLabel,
                    style = DaybookText.Metadata,
                    color = DaybookColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            com.daybook.app.ui.components.ModeSwitch()
            Spacer(Modifier.width(10.dp))
            Avatar(
                photoPath = profile.photoPath,
                name = profile.name,
                size = 40.dp,
                onClick = onAvatarClick
            )
        }
        // rec 2 (H4) — HIDDEN drops the BigHeadline and its top spacing.
        if (showHero) {
            val heroNum = heroText.takeWhile { it.isDigit() }.toIntOrNull()
            if (heroNum != null) {
                // Count-up/down on the leading number ("3 left today"); the suffix stays static.
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
                ) {
                    com.daybook.app.ui.components.AnimatedCounter(
                        value = heroNum,
                        style = DaybookText.Hero,
                        color = DaybookColors.TextPrimary
                    )
                    Text(
                        heroText.dropWhile { it.isDigit() },
                        style = DaybookText.Hero,
                        color = DaybookColors.TextPrimary
                    )
                }
            } else {
                androidx.compose.animation.AnimatedContent(
                    targetState = heroText,
                    transitionSpec = { androidx.compose.animation.fadeIn(Motion.medium()) togetherWith androidx.compose.animation.fadeOut(Motion.fast()) },
                    label = "heroText"
                ) { t -> BigHeadline(text = t, style = DaybookText.Hero) }
            }
        }
    }
}

/** (done, total) for the progress cards' "3 of 5" caption; same completeness rule as [ratio]. */
private fun counts(items: List<HomeItem>, isHabit: Boolean): Pair<Int, Int> {
    val group = items.filter { it.isHabit == isHabit }
    return group.count { it.statusLabel != null && it.statusLabel != MISSED_LABEL } to group.size
}

private fun ratio(items: List<HomeItem>, isHabit: Boolean): Float {
    val group = items.filter { it.isHabit == isHabit }
    if (group.isEmpty()) return 0f
    // Completeness is a function of status only: Done / Logged / Skipped count, everything
    // else does not. "Missed" is a status label but is not progress; future/unanswered
    // items have no label and never counted before this fix (REV-10).
    val done = group.count { it.statusLabel != null && it.statusLabel != MISSED_LABEL }
    return done.toFloat() / group.size
}

// Fixed so the two "Your progress" cards are always the same height and width, in every
// state — the streak pill only renders when streak > 0, and SoftCard otherwise wraps content,
// which used to leave one card taller than its sibling (Section 5).
private val ProgressCardHeight = 144.dp
private val StreakSlotHeight = 36.dp

@Composable
private fun ProgressCard(
    title: String,
    iconKey: String,
    progress: Float,
    counts: Pair<Int, Int>,
    streak: Int,
    showStreak: Boolean,
    tint: CardTint,
    modifier: Modifier = Modifier
) {
    val card = CardTints.Neutral
    SoftCard(
        tint = card,
        modifier = modifier
            .heightIn(min = ProgressCardHeight)
            .semantics {
                contentDescription = "$title ${(progress * 100).toInt()} percent complete" +
                    (if (streak > 0 && showStreak) ", $streak day streak" else "")
            }
    ) {
        Column(Modifier.fillMaxHeight()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(icon = Icons.getIcon(iconKey), tint = tint, size = IconButtonSize.Md.dp)
                Spacer(Modifier.weight(1f))
                if (streak > 0 && showStreak) {
                    StatPill(
                        icon = ModeIcons.Flame.current(),
                        value = "$streak",
                        label = if (streak == 1) "day" else "days",
                        tint = tint,
                        contentDescription = "$streak day streak"
                    )
                }
            }
            Spacer(Modifier.height(Spacing.md))
            Text(title, style = DaybookText.CardTitle, color = card.onFill, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (counts.second == 0) "Nothing today" else "${counts.first} of ${counts.second} done",
                style = DaybookText.Caption,
                color = card.onFillMuted
            )
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PastelProgressBar(progress = progress, tint = tint, modifier = Modifier.weight(1f), height = 8.dp, color = tint.accent)
                Spacer(Modifier.width(Spacing.sm))
                com.daybook.app.ui.components.AnimatedCounter(
                    value = (progress * 100).toInt(),
                    style = DaybookText.Metadata,
                    color = card.onFillMuted,
                    format = { "$it%" }
                )
            }
        }
    }
}

/**
 * UX overhaul item 7 — a lightweight muted section label for the grouped reminders list, e.g.
 * "NOW · 2". No card chrome, no new colours.
 */
@Composable
private fun ReminderSectionLabel(label: String, count: Int) {
    Row(
        Modifier.fillMaxWidth().padding(start = 6.dp, top = Spacing.sm, bottom = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.2.sp, fontWeight = FontWeight.SemiBold),
            color = DaybookColors.TextMuted
        )
        Spacer(Modifier.width(Spacing.sm))
        Text(
            "$count",
            style = DaybookText.Metadata,
            color = DaybookColors.TextPrimary,
            modifier = Modifier
                .clip(CircleShape)
                .background(DaybookColors.SurfaceElevated)
                .border(1.dp, DaybookColors.Border, CircleShape)
                .padding(horizontal = 8.dp, vertical = 1.dp)
        )
    }
}

@Composable
private fun ReminderCard(
    item: HomeItem,
    tint: CardTint,
    backfillBlocked: Boolean = false,
    modifier: Modifier = Modifier,
    onComplete: () -> Unit,
    onSkip: () -> Unit,
    onSnooze: () -> Unit,
    onReply: (String, com.daybook.app.data.model.RedFlag?, String?, Boolean?) -> Unit,
    onUndo: () -> Unit,
    onOpenEntryEdit: () -> Unit,
    onOpenJournal: () -> Unit,
    onOpenHabitJournalChat: () -> Unit,
    onOpenHabitJournalEdit: () -> Unit,
    // Hydration-as-Intake (2026-09-20): opens HydrationAmountDialog instead of the generic
    // text-reply row below, for a TaskType.HYDRATION item only.
    onOpenHydrationDialog: () -> Unit = {},
    onOpen: () -> Unit
) {
    val haptics = com.daybook.app.ui.theme.rememberDaybookHaptics()
    var sheetOpen by remember { mutableStateOf(false) }
    // Journal Mode: a resolved intake / journal text reply is editable (not undoable). Its status
    // tap and the sheet's "Edit" row open the entry editor; journal vs intake picks the route.
    // Journal-as-habit round: a resolved Journal-HABIT row is editable too (B8) — `isLoggedText`
    // stays FoodMed-only (it drives the generic `onOpenEntryEdit` respond-form route, which a habit
    // has no equivalent of); `isEditableHabitJournal` is its habit-side counterpart.
    val isLoggedText = !item.isHabit && item.statusLabel == LOGGED_LABEL && item.occurrenceId != null
    val isEditableHabitJournal = item.isHabit && item.isHabitJournal && item.statusLabel == LOGGED_LABEL && item.occurrenceId != null
    val editEntry: () -> Unit = {
        when {
            item.isJournal -> onOpenJournal()
            isEditableHabitJournal -> onOpenHabitJournalEdit()
            else -> onOpenEntryEdit()
        }
    }
    var replyOpen by remember(item.id) { mutableStateOf(false) }
    var draft by remember(item.id) { mutableStateOf("") }
    // v0.5.4: FOOD-only trigger-flag capture on the inline reply, pre-filled from the reminder's
    // defaults so a known-trigger reminder starts flagged.
    var flagDraft by remember(item.id) {
        mutableStateOf(item.defaultRedFlag ?: com.daybook.app.data.model.RedFlag.NONE)
    }
    var suspectedDraft by remember(item.id) { mutableStateOf(item.defaultSuspectedFood.orEmpty()) }
    // v0.5.2 build 8: FOOD-only "outside food" marker on the inline reply, pre-filled from the default.
    var outsideDraft by remember(item.id) { mutableStateOf(item.defaultOutsideFood == true) }

    // v0.5.3 Phase 5 (§5.4) — no size animation on the SoftCard root (it fought animateItem on
    // the same LazyColumn node). v0.5.3 Phase 7 (#38) — the inline reply now animates via
    // AnimatedVisibility below rather than animateContentSize on an inner Column.
    // Keyboard-cover bug — focusing a field in the inline reply reveals the WHOLE card (send
    // button, trigger-flag row, suspected-food field) above the keyboard, not just the field.
    var replyHasFocus by remember(item.id) { mutableStateOf(false) }
    val card = CardTints.Neutral
    SoftCard(
        tint = card,
        onClick = onOpen,
        modifier = modifier
            .fillMaxWidth()
            .bringIntoViewWhileImeOpens(replyOpen && replyHasFocus)
            .onFocusChanged { replyHasFocus = it.hasFocus }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon = Icons.getIcon(item.iconKey), tint = tint, contentDescription = item.title)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, style = DaybookText.CardTitle, color = card.onFill, maxLines = 1, overflow = TextOverflow.Ellipsis)
                item.subtitle?.let {
                    Text(it, style = DaybookText.CardSubtitle, color = card.onFillMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                // UX overhaul item 7 — one lightened meta line: time, then any recorded FOOD
                // detail (red-flag / suspected food / outside food) folded in and truncated.
                // No action is removed; this is spacing / hierarchy only.
                val loggedFlag = item.loggedRedFlag?.takeIf { it != com.daybook.app.data.model.RedFlag.NONE }
                val flagDot = when (loggedFlag) {
                    com.daybook.app.data.model.RedFlag.RED -> DaybookColors.Danger
                    com.daybook.app.data.model.RedFlag.MAYBE -> DaybookColors.Warning
                    else -> null
                }
                val metaExtra = buildList {
                    loggedFlag?.let {
                        add(if (it == com.daybook.app.data.model.RedFlag.RED) "Red flag" else "Possible trigger")
                    }
                    item.loggedSuspectedFood?.let { add(it) }
                    if (item.loggedOutsideFood == true) add("Outside food")
                }
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Icon(
                        DaybookIcons.AlarmClock,
                        contentDescription = null,
                        tint = card.onFillMuted,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(Spacing.xs))
                    if (flagDot != null) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(flagDot))
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        (listOf(item.scheduledTime) + metaExtra).joinToString(" · "),
                        style = DaybookText.Metadata,
                        color = card.onFillMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(Spacing.sm))
            when {
                backfillBlocked -> {
                    Text(
                        "Loading this month…",
                        style = DaybookText.Metadata,
                        color = card.onFillMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 110.dp)
                    )
                }
                item.statusLabel != null -> {
                    // Journal Mode: a Logged text reply is editable (tap → entry editor); habits
                    // (Done/Skipped) and a skipped intake/journal keep undo-to-pending.
                    // Journal-as-habit round: a resolved Journal-habit row is editable too (B8).
                    val editable = isLoggedText || isEditableHabitJournal
                    val undoable = !editable && item.occurrenceId != null && item.statusLabel != MISSED_LABEL
                    val interactive = editable || undoable
                    // v0.5.3 Phase 4 (§4.3) — the interactive status reads through TextLink (44dp
                    // tap target, Role.Button); the inert case stays a plain Text.
                    if (interactive) {
                        TextLink(
                            item.statusLabel,
                            onClick = { if (editable) editEntry() else onUndo() },
                            color = if (item.statusLabel == MISSED_LABEL) card.onFillMuted else tint.accentAsText()
                        )
                    } else {
                        Text(
                            item.statusLabel,
                            style = DaybookText.ButtonLabel,
                            color = if (item.statusLabel == MISSED_LABEL) card.onFillMuted else tint.accentAsText()
                        )
                    }
                    // Without this the resolved card renders no "…" trigger at all, so the sheet's
                    // "Undo" / "Edit" row (below) could never be opened.
                    if (interactive) {
                        Spacer(Modifier.width(6.dp))
                        CircleIconButton(icon = MI.Filled.MoreVert, contentDescription = "More", onClick = { sheetOpen = true }, size = IconButtonSize.Sm.dp)
                    }
                }
                item.canComplete -> {
                    CircleIconButton(
                        icon = MI.Filled.Check,
                        contentDescription = "Complete",
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onComplete()
                        },
                        style = CircleStyle.Success,
                        size = IconButtonSize.Md.dp
                    )
                    Spacer(Modifier.width(6.dp))
                    CircleIconButton(icon = MI.Filled.MoreVert, contentDescription = "More", onClick = { sheetOpen = true }, size = IconButtonSize.Sm.dp)
                }
                item.isJournal && item.canReply -> {
                    CircleIconButton(icon = DaybookIcons.Comment, contentDescription = "Write entry", onClick = onOpenJournal, style = CircleStyle.Tonal, size = IconButtonSize.Md.dp)
                    Spacer(Modifier.width(6.dp))
                    CircleIconButton(icon = MI.Filled.MoreVert, contentDescription = "More", onClick = { sheetOpen = true }, size = IconButtonSize.Sm.dp)
                }
                // Journal-as-habit round: the habit-side counterpart of the FoodMed branch above —
                // a PENDING Journal-habit slot's trailing action opens the chat, not Complete/Skip.
                item.isHabitJournal && item.canReply -> {
                    CircleIconButton(icon = DaybookIcons.Comment, contentDescription = "Write entry", onClick = onOpenHabitJournalChat, style = CircleStyle.Tonal, size = IconButtonSize.Md.dp)
                    Spacer(Modifier.width(6.dp))
                    CircleIconButton(icon = MI.Filled.MoreVert, contentDescription = "More", onClick = { sheetOpen = true }, size = IconButtonSize.Sm.dp)
                }
                // Hydration-as-Intake (2026-09-20): a PENDING HYDRATION reminder's trailing action
                // opens HydrationAmountDialog, never the generic inline text-reply row below.
                item.taskType == com.daybook.app.data.model.TaskType.HYDRATION && item.canReply -> {
                    CircleIconButton(
                        icon = Icons.getIcon(Icons.WATER),
                        contentDescription = "Log water",
                        onClick = onOpenHydrationDialog,
                        style = CircleStyle.Tonal,
                        size = IconButtonSize.Md.dp
                    )
                    Spacer(Modifier.width(6.dp))
                    CircleIconButton(icon = MI.Filled.MoreVert, contentDescription = "More", onClick = { sheetOpen = true }, size = IconButtonSize.Sm.dp)
                }
                item.canReply -> {
                    CircleIconButton(
                        icon = DaybookIcons.Send,
                        contentDescription = "Reply",
                        onClick = { replyOpen = !replyOpen },
                        style = CircleStyle.Tonal,
                        size = IconButtonSize.Md.dp
                    )
                    Spacer(Modifier.width(6.dp))
                    CircleIconButton(icon = MI.Filled.MoreVert, contentDescription = "More", onClick = { sheetOpen = true }, size = IconButtonSize.Sm.dp)
                }
                item.isFuture -> {
                    Text(
                        "Upcoming",
                        style = DaybookText.Metadata,
                        color = card.onFillMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 110.dp)
                    )
                }
            }
        }

        // v0.5.3 Phase 7 (#38) — one expand/collapse mechanism across the app: AnimatedVisibility
        // + expand/shrinkVertically for anything that shows/hides (matches AdvancedSection in
        // Forms.kt). `animateContentSize` is now reserved for content that resizes in place
        // without a visibility toggle. This also gives the inline reply a collapse animation it
        // previously lacked (the `if` removed it instantly).
        val rm = LocalReduceMotion.current
        AnimatedVisibility(
            visible = replyOpen && item.canReply && !item.isJournal && !item.isHabitJournal && !backfillBlocked &&
                item.taskType != com.daybook.app.data.model.TaskType.HYDRATION,
            enter = if (rm) fadeIn() else fadeIn(Motion.fast()) + expandVertically(Motion.softSpring()),
            exit = if (rm) fadeOut() else fadeOut(Motion.fast()) + shrinkVertically(Motion.softSpring())
        ) {
            Column(Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // v0.5.3 Phase 5 (§5.4 / backlog #26) — the tint-aware DaybookTextField, not a
                    // hand-rolled Box + BasicTextField.
                    DaybookTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        label = null,
                        placeholder = NotificationUtils.resolvePrompt(item.promptMessage),
                        singleLine = true,
                        tint = card,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(Spacing.sm))
                    CircleIconButton(
                        icon = DaybookIcons.Send,
                        contentDescription = "Log",
                        onClick = {
                            if (draft.isNotBlank()) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onReply(
                                    draft.trim(),
                                    if (item.isFood) flagDraft else null,
                                    if (item.isFood) suspectedDraft.trim().takeIf { it.isNotEmpty() } else null,
                                    if (item.isFood) outsideDraft else null
                                )
                                draft = ""; replyOpen = false
                            }
                        },
                        style = CircleStyle.Tonal,
                        size = IconButtonSize.Md.dp
                    )
                }

                // v0.5.4: Crohn's trigger flag + suspected-food, inline, FOOD reminders only.
                if (item.isFood) {
                    Spacer(Modifier.height(10.dp))
                    // v0.5.3 Phase 5 (§5.9) — small "Trigger flag" label, matching RespondScreen.
                    Text("Trigger flag", style = DaybookText.Metadata, color = card.onFillMuted)
                    Spacer(Modifier.height(6.dp))
                    RedFlagPicker(selected = flagDraft, onSelect = { flagDraft = it })
                    Spacer(Modifier.height(Spacing.sm))
                    DaybookTextField(
                        value = suspectedDraft,
                        onValueChange = { suspectedDraft = it },
                        label = null,
                        placeholder = "Suspected trigger food (optional)",
                        singleLine = true,
                        tint = card
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    DaybookChip(
                        label = "Outside food",
                        selected = outsideDraft,
                        onClick = { outsideDraft = !outsideDraft }
                    )
                }
            }
        }
    }

    BottomSheetMenu(
        visible = sheetOpen,
        onDismiss = { sheetOpen = false },
        // ROUND 0 (Z3): the decision of WHICH actions appear is pulled out into the pure,
        // unit-tested `sheetActionsFor` below — this `when` only maps its labels back onto the
        // icon + onClick each one already had. Previously `isLoggedText || isEditableHabitJournal`
        // was an `else if` against the Undo branch, so a LOGGED intake row got "Edit" and nothing
        // else — there was no way back to not-logged from any screen. Edit and Undo are different
        // actions; `sheetActionsFor` offers both independently.
        actions = sheetActionsFor(
            isLoggedText = isLoggedText,
            isEditableHabitJournal = isEditableHabitJournal,
            statusLabel = item.statusLabel,
            hasOccurrence = item.occurrenceId != null
        ).map { label ->
            when (label) {
                "Edit" -> SheetAction(MI.Filled.Edit, "Edit", onClick = editEntry)
                "Undo" -> SheetAction(DaybookIcons.Unarchive, "Undo", onClick = onUndo)
                "Snooze" -> SheetAction(DaybookIcons.Clock, "Snooze", onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSnooze()
                })
                else -> SheetAction(MI.Filled.Close, "Skip", onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSkip()
                })
            }
        }
    )
}

/**
 * ROUND 0 (Z3): the Today card overflow sheet's action list, extracted as a pure function so it
 * is unit-testable without composing [ReminderCard] — the repo's own house style (§10) for a
 * decision like this. Mirrors the `if`/`if` (not `if`/`else if`) in the [BottomSheetMenu] call
 * above exactly: "Edit" and "Undo" are independent — a resolved, editable row (a logged intake
 * entry, or a logged Journal-as-habit row) can offer both, not just one. "Snooze"/"Skip" act only
 * on a still-pending slot.
 */
internal fun sheetActionsFor(
    isLoggedText: Boolean,
    isEditableHabitJournal: Boolean,
    statusLabel: String?,
    hasOccurrence: Boolean
): List<String> = buildList {
    if (isLoggedText || isEditableHabitJournal) add("Edit")
    if (statusLabel != null && statusLabel != MISSED_LABEL && hasOccurrence) add("Undo")
    if (statusLabel == null) {
        add("Snooze")
        add("Skip")
    }
}
