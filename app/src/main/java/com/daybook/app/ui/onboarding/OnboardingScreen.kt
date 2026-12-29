package com.daybook.app.ui.onboarding

import android.app.AlarmManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daybook.app.ui.TimePickerDialog
import com.daybook.app.ui.components.*
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.icons.Icons
import com.daybook.app.ui.icons.ModeIcons
import com.daybook.app.ui.theme.AppMode
import com.daybook.app.ui.theme.AppModeState
import com.daybook.app.ui.theme.AppShapes
import com.daybook.app.ui.theme.CardTints
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.theme.Spacing
import com.daybook.app.ui.theme.T
import com.daybook.app.ui.theme.themedScreenBg
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * First-run interactive flow. Three modes, all via [OnboardingViewModel]:
 *  - first run: really creates the habit / intake item, persists name + completed flag at the end;
 *  - review ("Replay the tour"): same screens, items live in an in-memory demo list only;
 *  - preview (full flow from Settings): like review plus the name step; nothing is persisted.
 * Back goes to the previous screen (system Back too). Skip asks for confirmation in first run and
 * simply closes in review/preview. The `onAllow*` callbacks fire the app's permission request paths.
 */
@Composable
fun OnboardingScreen(
    viewModel: OnboardingViewModel = hiltViewModel(),
    onExitReview: () -> Unit = {},
    @Suppress("UNUSED_PARAMETER") onOpenAddHabit: () -> Unit = {},
    onAllowNotifications: () -> Unit = {},
    onAllowExactAlarms: () -> Unit = {},
    onAllowBattery: () -> Unit = {},
    /** Opens Settings > AI providers; null (first run) shows a "find it in Settings" hint instead. */
    onOpenAiProviders: (() -> Unit)? = null
) {
    val steps by viewModel.steps.collectAsStateWithLifecycle()
    val currentStep by viewModel.currentStep.collectAsStateWithLifecycle()
    val nameInput by viewModel.nameInput.collectAsStateWithLifecycle()
    val reviewMode by viewModel.reviewMode.collectAsStateWithLifecycle()
    val previewMode by viewModel.previewMode.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    var confirmSkip by remember { mutableStateOf(false) }

    val step = steps.getOrNull(currentStep)
    if (step == null) {
        Box(Modifier.fillMaxSize().themedScreenBg())
        return
    }
    val nonPersisting = reviewMode || previewMode
    val isLast = isLastWizardStep(currentStep, steps.size)
    val nextEnabled = step != WizardStep.NameAsk || nameInput.isNotBlank()

    val exit: () -> Unit = {
        viewModel.restorePreviewTheme()
        onExitReview()
    }
    val primaryLabel = when {
        step == WizardStep.FirstHabit && items.none { it.kind == OnbKind.HABIT } -> "Skip for now"
        step == WizardStep.FirstIntake && items.none { it.kind == OnbKind.INTAKE } -> "Skip for now"
        isLast && nonPersisting -> "Done"
        isLast -> "Finish"
        step == WizardStep.Look -> "Looks good"
        isDiscoverStep(step) -> "Next"
        else -> "Continue"
    }
    val onPrimary: () -> Unit = { if (nonPersisting && isLast) exit() else viewModel.next() }
    val onSkip: () -> Unit = { if (nonPersisting) exit() else confirmSkip = true }

    BackHandler(enabled = currentStep > 0 || nonPersisting) {
        if (currentStep > 0) viewModel.back() else exit()
    }

    if (confirmSkip) {
        DaybookAlertDialog(
            onDismissRequest = { confirmSkip = false },
            title = "Skip setup?",
            text = { Text("Anything you already added is kept. You can replay this from Settings > About.") },
            confirmLabel = "Skip",
            onConfirm = { confirmSkip = false; viewModel.skip() },
            dismissLabel = "Keep going"
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .themedScreenBg()
            .statusBarsPadding()
    ) {
        ProgressHeader(
            index = currentStep,
            total = steps.size,
            canGoBack = currentStep > 0,
            onBack = viewModel::back,
            onSkip = onSkip,
            skipLabel = if (nonPersisting) "Close" else "Skip",
            badge = when { previewMode -> "Preview"; reviewMode -> "Replay"; else -> null }
        )
        val reduceMotion = rememberReducedMotion()
        AnimatedContent(
            targetState = step,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    val dir = if (steps.indexOf(targetState) >= steps.indexOf(initialState)) 1 else -1
                    (slideInHorizontally(tween(320)) { dir * it / 5 } + fadeIn(tween(280, delayMillis = 60))) togetherWith
                        (slideOutHorizontally(tween(220)) { -dir * it / 6 } + fadeOut(tween(160)))
                }
            },
            label = "onboardingStep"
        ) { shown ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.screenH, vertical = Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.lg)
            ) {
                when (shown) {
                    WizardStep.NameAsk -> NameAskStep(nameInput, viewModel::onNameInputChange) {
                        if (nameInput.isNotBlank()) viewModel.next()
                    }
                    WizardStep.Look -> LookStep(viewModel)
                    WizardStep.FirstHabit -> HabitStep(items) { title, time, sug ->
                        viewModel.addHabit(title, time, sug?.iconKey ?: Icons.TASK)
                    }
                    WizardStep.FirstIntake -> IntakeStep(items) { title, time, kind, sug ->
                        viewModel.addIntake(title, time, sug?.iconKey ?: kind.defaultIcon, kind.taskType)
                    }
                    WizardStep.NotificationButtons -> NotificationButtonsStep(items, viewModel::reply)
                    WizardStep.DiscoverBeast -> BeastPage()
                    WizardStep.DiscoverHealth -> HealthPage()
                    WizardStep.DiscoverReports -> ReportsPage()
                    WizardStep.DiscoverAi -> AiPage(onOpenAiProviders)
                    WizardStep.Permissions -> PermissionsStep(onAllowNotifications, onAllowExactAlarms, onAllowBattery)
                }
                errorMessage?.let { Text(it, style = DaybookText.CardSubtitle, color = DaybookColors.Danger) }
            }
        }

        StickySaveBar {
            PrimaryButton(
                text = primaryLabel,
                onClick = onPrimary,
                enabled = nextEnabled,
                modifier = Modifier.fillMaxWidth()
            )
            if (isDiscoverStep(step)) {
                TextLink(
                    "Skip the rest of the tour",
                    onClick = viewModel::skipTour,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            } else {
                Spacer(Modifier.height(Spacing.sm))
            }
        }
    }
}

/** Back, animated progress dots, optional badge and Skip. */
@Composable
private fun ProgressHeader(
    index: Int,
    total: Int,
    canGoBack: Boolean,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    skipLabel: String,
    badge: String?
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.screenH)
            .padding(top = Spacing.sm)
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(64.dp), contentAlignment = Alignment.CenterStart) {
                if (canGoBack) TextLink("Back", onClick = onBack)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(total) { i ->
                        val c by animateColorAsState(
                            if (i <= index) LocalAccent.current else DaybookColors.SurfaceElevated, label = "segC"
                        )
                        Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(c))
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("${index + 1} of $total", style = DaybookText.Caption, color = DaybookColors.TextMuted)
            }
            Box(Modifier.width(64.dp), contentAlignment = Alignment.CenterEnd) {
                TextLink(skipLabel, onClick = onSkip)
            }
        }
        if (badge != null) {
            Text(
                badge.uppercase(),
                style = DaybookText.CardSubtitle,
                color = T.accentText,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}

@Composable
private fun NameAskStep(name: String, onNameChange: (String) -> Unit, onDone: () -> Unit) {
    Column {
        BigHeadline("Welcome to Daybook", style = DaybookText.Hero)
        Text(
            "Reminders that ask what you actually ate, took, and did, and keep the log for you. " +
                "Let's set up in under a minute by doing a few real things.",
            style = MaterialTheme.typography.bodyLarge,
            color = DaybookColors.TextMuted
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text("What should we call you?", style = DaybookText.CardTitle, color = DaybookColors.TextPrimary)
        DaybookTextField(
            value = name,
            onValueChange = onNameChange,
            label = "Your name",
            placeholder = "e.g. Alex",
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
        )
        Text(
            "Used in the Today greeting. Change it any time in Settings.",
            style = DaybookText.CardSubtitle,
            color = DaybookColors.TextMuted
        )
    }
}

/** Theme + Daybook/Beast flavour. The wizard itself restyles live as you pick. */
@Composable
private fun LookStep(viewModel: OnboardingViewModel) {
    val daybookId by viewModel.themeId.collectAsStateWithLifecycle()
    val beastId by viewModel.beastThemeId.collectAsStateWithLifecycle()
    var flavour by remember { mutableStateOf(AppMode.Daybook) }
    val persisting = !viewModel.reviewMode.value && !viewModel.previewMode.value
    LaunchedEffect(persisting) { if (persisting) viewModel.setThemeOnboardingSeen(true) }
    DisposableEffect(flavour) {
        AppModeState.override = flavour
        onDispose { AppModeState.override = null }
    }
    Text("Pick your look", style = DaybookText.ScreenTitle, color = DaybookColors.TextPrimary)
    Text(
        "Tap a theme to try it right now. Daybook is the calm everyday look; Beast is the bold workout look. " +
            "Each keeps its own theme, and Beast is optional.",
        style = MaterialTheme.typography.bodyLarge,
        color = DaybookColors.TextMuted
    )
    SegmentedControl(
        options = listOf(SegmentSpec("daybook", "Daybook"), SegmentSpec("beast", "Beast", ModeIcons.Bolt.current())),
        selectedKey = if (flavour == AppMode.Beast) "beast" else "daybook",
        onSelect = { flavour = if (it == "beast") AppMode.Beast else AppMode.Daybook },
        modifier = Modifier.fillMaxWidth()
    )
    ThemePicker(
        selected = if (flavour == AppMode.Beast) beastId else daybookId,
        onSelectTheme = { viewModel.setThemeId(flavour, it) },
        mode = flavour
    )
}

private val DefaultIntakeTime: LocalTime = LocalTime.of(8, 0)

/** Habit step: the reminder time is OPTIONAL and starts empty ("Any time today"). */
@Composable
private fun HabitStep(items: List<OnbItem>, onAdd: (String, LocalTime?, OnbSuggestion?) -> Unit) {
    var text by remember { mutableStateOf("") }
    var time by remember { mutableStateOf<LocalTime?>(null) }
    var chosen by remember { mutableStateOf<OnbSuggestion?>(null) }
    var pickTime by remember { mutableStateOf(false) }

    Text("Make your first habit", style = DaybookText.ScreenTitle, color = DaybookColors.TextPrimary)
    Text(
        "Pick a suggestion or type your own. A reminder time is optional: without one it simply shows on Today as Anytime.",
        style = MaterialTheme.typography.bodyLarge, color = DaybookColors.TextMuted
    )
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HabitSuggestions.forEach { s ->
            DaybookChip(label = s.label, selected = chosen == s, onClick = { chosen = s; text = s.label })
        }
    }
    DaybookTextField(
        value = text,
        onValueChange = { text = it; if (chosen?.label != it) chosen = null },
        label = null, placeholder = "e.g. Drink water",
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
    )
    Text("Reminder time (optional)", style = DaybookText.CardTitle, color = DaybookColors.TextPrimary)
    TimeChipRow(time = time, emptyLabel = "Any time today", onPick = { pickTime = true }, onClear = { time = null })
    PrimaryButton(
        text = "Add habit",
        onClick = { onAdd(text, time, chosen); text = ""; chosen = null; time = null },
        enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth()
    )
    if (pickTime) {
        TimePickerDialog(initial = time ?: LocalTime.of(9, 0), onDismiss = { pickTime = false }, onConfirm = { time = it; pickTime = false })
    }
    MiniToday(items)
}

/** Time chip that reads as optional: shows [emptyLabel] when unset, else the time with an X to clear. */
@Composable
private fun TimeChipRow(time: LocalTime?, emptyLabel: String, onPick: () -> Unit, onClear: (() -> Unit)?) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(DaybookColors.SurfaceElevated)
            .clickable(onClick = onPick)
            .padding(start = 16.dp, end = if (time != null && onClear != null) 6.dp else 16.dp)
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(DaybookIcons.Clock, null, tint = LocalAccent.current, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            time?.let(::formatTime) ?: emptyLabel,
            style = DaybookText.CardTitle,
            color = if (time != null) DaybookColors.TextPrimary else DaybookColors.TextMuted
        )
        if (time != null && onClear != null) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClear),
                contentAlignment = Alignment.Center
            ) {
                Icon(ModeIcons.Close.current(), "Clear reminder time", tint = DaybookColors.TextMuted, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** Intake step: Food / Medicine / Supplement selector drives the chips, hint and stored type. */
@Composable
private fun IntakeStep(items: List<OnbItem>, onAdd: (String, LocalTime, IntakeKind, OnbSuggestion?) -> Unit) {
    var kind by remember { mutableStateOf(IntakeKind.FOOD) }
    var text by remember { mutableStateOf("") }
    var time by remember { mutableStateOf(intakeSuggestions(IntakeKind.FOOD).first().time) }
    var chosen by remember { mutableStateOf<OnbSuggestion?>(null) }
    var pickTime by remember { mutableStateOf(false) }

    Text("Track meals, meds & supplements", style = DaybookText.ScreenTitle, color = DaybookColors.TextPrimary)
    Text(
        "Daybook reminds you at the right time and keeps a log.",
        style = MaterialTheme.typography.bodyLarge, color = DaybookColors.TextMuted
    )
    SegmentedControl(
        options = IntakeKind.entries.map { SegmentSpec(it.name, it.label) },
        selectedKey = kind.name,
        onSelect = { k ->
            kind = IntakeKind.valueOf(k); text = ""; chosen = null
            time = intakeSuggestions(kind).first().time
        },
        modifier = Modifier.fillMaxWidth()
    )
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        intakeSuggestions(kind).forEach { s ->
            DaybookChip(label = s.label, selected = chosen == s, onClick = { chosen = s; text = s.label; time = s.time })
        }
    }
    DaybookTextField(
        value = text,
        onValueChange = { text = it; if (chosen?.label != it) chosen = null },
        label = null, placeholder = kind.hint,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
    )
    Text("Reminder time", style = DaybookText.CardTitle, color = DaybookColors.TextPrimary)
    TimeChipRow(time = time, emptyLabel = formatTime(DefaultIntakeTime), onPick = { pickTime = true }, onClear = null)
    PrimaryButton(
        text = "Add reminder",
        onClick = { onAdd(text, time, kind, chosen); text = ""; chosen = null },
        enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth()
    )
    if (pickTime) {
        TimePickerDialog(initial = time, onDismiss = { pickTime = false }, onConfirm = { time = it; pickTime = false })
    }
    MiniToday(items)
}

/** Live mini "Today" card list: rows animate in as items are created and react to replies. */
@Composable
internal fun MiniToday(items: List<OnbItem>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text("TODAY", style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted)
        if (items.isEmpty()) {
            SoftCard(tint = CardTints.Neutral, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Nothing yet. Items you add appear here.",
                    style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted
                )
            }
        }
        items.forEach { item -> key(item.id) { MiniTodayRow(item) } }
    }
}

@Composable
private fun MiniTodayRow(item: OnbItem) {
    val reduce = rememberReducedMotion()
    var shown by remember { mutableStateOf(reduce) }
    LaunchedEffect(Unit) { shown = true }
    AnimatedVisibility(
        visible = shown,
        enter = if (reduce) fadeIn(tween(0)) else
            expandVertically(spring(dampingRatio = 0.7f)) + fadeIn() + scaleIn(spring(dampingRatio = 0.55f), initialScale = 0.85f)
    ) {
        val tint = CardTints.byIndex(item.kind.ordinal + 2)
        SoftCard(tint = tint, modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(Icons.getIcon(item.iconKey), tint, size = 40.dp)
                Spacer(Modifier.width(Spacing.md))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.title,
                        style = DaybookText.CardTitle,
                        color = if (item.status == OnbStatus.PENDING) tint.onFill else tint.onFillMuted,
                        textDecoration = if (item.status == OnbStatus.DONE) TextDecoration.LineThrough else null
                    )
                    Text(
                        (item.time?.let(::formatTime) ?: "Anytime") + if (item.kind == OnbKind.INTAKE) " | intake" else " | habit",
                        style = DaybookText.CardSubtitle,
                        color = tint.onFillMuted
                    )
                }
                val statusText = when (item.status) {
                    OnbStatus.PENDING -> null
                    OnbStatus.DONE -> "Done"
                    OnbStatus.SKIPPED -> "Skipped"
                    OnbStatus.SNOOZED -> "Snoozed"
                }
                if (item.status == OnbStatus.DONE) {
                    Icon(ModeIcons.Check.current(), null, tint = tint.accent, modifier = Modifier.size(22.dp))
                } else if (statusText != null) {
                    Text(statusText, style = DaybookText.CardSubtitle, color = tint.accent)
                }
            }
        }
    }
}

private fun formatTime(t: LocalTime): String =
    t.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
