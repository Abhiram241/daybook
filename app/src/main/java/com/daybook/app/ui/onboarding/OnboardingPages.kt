package com.daybook.app.ui.onboarding

import android.app.AlarmManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.daybook.app.data.health.HealthPermissions
import com.daybook.app.ui.components.*
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.icons.Icons
import com.daybook.app.ui.icons.ModeIcons
import com.daybook.app.ui.theme.CardTints
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.theme.Spacing
import com.daybook.app.ui.theme.T
import kotlinx.coroutines.delay

// ---------------------------------------------------------------------------------------------
// Notification buttons explainer
// ---------------------------------------------------------------------------------------------

private data class ButtonInfo(val icon: ImageVector, val title: String, val what: String)

@Composable
private fun buttonInfos(): List<ButtonInfo> = listOf(
    ButtonInfo(ModeIcons.Bell.current(), "Tap the notification", "Opens that item in Daybook so you can add details."),
    ButtonInfo(ModeIcons.Check.current(), "Done / Complete", "Marks a habit done right away, without opening the app."),
    ButtonInfo(DaybookIcons.Send, "Reply", "For meals and meds: type or tap what you had. It is logged with your words."),
    ButtonInfo(ModeIcons.Close.current(), "Skip", "Counts as a skip, not a miss, and the log stays honest."),
    ButtonInfo(DaybookIcons.AlarmClock, "Snooze", "Asks again after your snooze interval (Settings > Notifications, 10 min by default)."),
    ButtonInfo(ModeIcons.Shield.current(), "Notification break", "In Settings: pause every reminder for a few days. Skipped ones are recorded, then it resumes by itself.")
)

/** Realistic notification card, a one-line explanation per action, and a tiny tap-to-try demo. */
@Composable
internal fun NotificationButtonsStep(items: List<OnbItem>, onReply: (String, OnbStatus) -> Unit) {
    var sample by remember { mutableStateOf<OnbStatus?>(null) }
    val target = items.firstOrNull { it.status == OnbStatus.PENDING }
    val allHandled = items.isNotEmpty() && target == null
    var feedback by remember { mutableStateOf<String?>(null) }
    val isIntake = target?.kind == OnbKind.INTAKE
    fun act(status: OnbStatus, text: String) {
        if (target != null) onReply(target.id, status) else sample = status
        feedback = text
    }

    Text("Your notification buttons", style = DaybookText.ScreenTitle, color = DaybookColors.TextPrimary)
    Text(
        "Every reminder has buttons, so you can answer without opening the app. Tap them below to see what each does. Nothing real is sent.",
        style = MaterialTheme.typography.bodyLarge,
        color = DaybookColors.TextMuted
    )

    val showMock = target != null || (items.isEmpty() && sample == null)
    AnimatedContent(targetState = showMock, label = "mockNotif") { visible ->
        if (visible) {
            val title = target?.title ?: "Morning meds"
            val body = if (target == null || isIntake) "What did you have?" else "Time to complete this habit"
            SoftCard(tint = CardTints.Neutral, modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(18.dp).clip(RoundedCornerShape(5.dp)).background(LocalAccent.current),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(ModeIcons.Bell.bold, null, tint = DaybookColors.OnAccent, modifier = Modifier.size(12.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("Daybook  |  now", style = DaybookText.Caption, color = DaybookColors.TextMuted)
                }
                Spacer(Modifier.height(6.dp))
                Text(title, style = DaybookText.CardTitle, color = DaybookColors.TextPrimary)
                Text(body, style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted)
                Spacer(Modifier.height(Spacing.sm))
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (target == null || !isIntake) NotifAction("Complete") {
                        act(OnbStatus.DONE, "Complete: the habit is marked done and the reminder disappears. The app never opened.")
                    }
                    if (target == null || isIntake) NotifAction("Reply") {
                        act(OnbStatus.DONE, "Reply: you typed or tapped what you had, and it was logged with your words.")
                    }
                    NotifAction("Skip") {
                        act(OnbStatus.SKIPPED, "Skip: counted as a skip, not a miss.")
                    }
                    NotifAction("Snooze") {
                        act(OnbStatus.SNOOZED, "Snooze: it comes back after your snooze interval.")
                    }
                }
            }
        } else {
            SoftCard(tint = CardTints.Neutral, modifier = Modifier.fillMaxWidth()) {
                Text("All handled", style = DaybookText.CardTitle, color = DaybookColors.TextPrimary)
                Spacer(Modifier.height(Spacing.sm))
                TextLink("Try again", onClick = {
                    items.forEach { onReply(it.id, OnbStatus.PENDING) }
                    sample = null; feedback = null
                })
            }
        }
    }
    AnimatedVisibility(
        feedback != null && (allHandled || items.isNotEmpty() || sample != null || showMock),
        enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()
    ) {
        Text(feedback.orEmpty(), style = DaybookText.CardSubtitle, color = T.accentText)
    }
    if (items.isNotEmpty()) MiniToday(items)

    Text("WHAT EACH BUTTON DOES", style = DaybookText.Caption, color = DaybookColors.TextMuted)
    SoftCard(tint = CardTints.Neutral, modifier = Modifier.fillMaxWidth(), contentPadding = Spacing.md) {
        buttonInfos().forEachIndexed { i, b ->
            if (i > 0) Spacer(Modifier.height(Spacing.md))
            Row(verticalAlignment = Alignment.Top) {
                IconTile(b.icon, CardTints.byIndex(i + 1), size = 36.dp)
                Spacer(Modifier.width(Spacing.md))
                Column(Modifier.weight(1f)) {
                    Text(b.title, style = DaybookText.CardTitle, color = DaybookColors.TextPrimary)
                    Text(b.what, style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted)
                }
            }
        }
    }
}

@Composable
private fun NotifAction(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label.uppercase(), style = DaybookText.Caption, color = T.accentText)
    }
}

// ---------------------------------------------------------------------------------------------
// Discover pages
// ---------------------------------------------------------------------------------------------

@Composable
private fun FeaturePage(
    title: String,
    subtitle: String,
    bullets: List<String>,
    illustration: @Composable () -> Unit,
    extra: (@Composable ColumnScope.() -> Unit)? = null
) {
    Text(title, style = DaybookText.ScreenTitle, color = DaybookColors.TextPrimary)
    Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = DaybookColors.TextMuted)
    SoftCard(tint = CardTints.Neutral, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { illustration() }
    }
    Text("WHAT YOU GET", style = DaybookText.Caption, color = DaybookColors.TextMuted)
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        bullets.forEach { b ->
            Row(verticalAlignment = Alignment.Top) {
                Icon(ModeIcons.Check.current(), null, tint = T.accentText, modifier = Modifier.padding(top = 2.dp).size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(b, style = MaterialTheme.typography.bodyLarge, color = DaybookColors.TextPrimary)
            }
        }
    }
    extra?.let { Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm), content = it) }
}

@Composable
internal fun BeastPage() {
    FeaturePage(
        title = "Beast Mode",
        subtitle = "An optional, bold workout side of Daybook with its own look.",
        bullets = listOf(
            "Workouts and routines, with a live session and a rest timer between sets.",
            "Personal records, stretch routines and a Health tab with your trends.",
            "Flip between Daybook and Beast any time with the switch at the top right."
        ),
        illustration = { ModeSwitchDemo() }
    )
}

@Composable
private fun ModeSwitchDemo() {
    val reduce = rememberReducedMotion()
    var beast by remember { mutableStateOf(false) }
    LaunchedEffect(reduce) {
        if (!reduce) while (true) { delay(1800); beast = !beast }
    }
    val off by animateDpAsState(if (beast) 104.dp else 0.dp, spring(dampingRatio = 0.75f), label = "pillX")
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Box(
            Modifier.width(212.dp).height(40.dp).clip(CircleShape)
                .background(DaybookColors.SurfaceElevated)
                .clickable { beast = !beast }
        ) {
            Box(Modifier.offset(x = off + 4.dp, y = 4.dp).size(width = 100.dp, height = 32.dp).clip(CircleShape).background(LocalAccent.current))
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Text("Daybook", style = DaybookText.CardSubtitle, color = if (!beast) DaybookColors.OnAccent else DaybookColors.TextMuted)
                }
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(ModeIcons.Bolt.bold, null, tint = if (beast) DaybookColors.OnAccent else DaybookColors.TextMuted, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Beast", style = DaybookText.CardSubtitle, color = if (beast) DaybookColors.OnAccent else DaybookColors.TextMuted)
                    }
                }
            }
        }
        AnimatedContent(beast, label = "modeTiles") { b ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                val tiles: List<Pair<ImageVector, String>> = if (b) listOf(
                    ModeIcons.Dumbbell.bold to "Routines", ModeIcons.Timer.bold to "Rest timer",
                    ModeIcons.Trophy.bold to "PRs", ModeIcons.Stretch.bold to "Stretch"
                ) else listOf(
                    ModeIcons.Check.outline to "Habits", ModeIcons.Bell.outline to "Reminders",
                    ModeIcons.Calendar.outline to "Today", DaybookIcons.BarChart to "Reports"
                )
                tiles.forEachIndexed { i, (ic, label) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        IconTile(ic, CardTints.byIndex(i + if (b) 3 else 0), size = 44.dp)
                        Spacer(Modifier.height(4.dp))
                        Text(label, style = DaybookText.Caption, color = DaybookColors.TextMuted, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Shared launcher for the existing Health Connect permission flow; returns (launch, grantedAny). */
@Composable
internal fun rememberHealthConnectConnect(): Pair<() -> Unit, Boolean> {
    var granted by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(HealthPermissions.requestPermissionsContract()) { res ->
        if (res.isNotEmpty()) granted = true
    }
    return Pair({ runCatching { launcher.launch(HealthPermissions.initialRequestSet()) }; Unit }, granted)
}

@Composable
internal fun HealthPage() {
    val (connect, granted) = rememberHealthConnectConnect()
    FeaturePage(
        title = "Health Connect",
        subtitle = "Optional. Bring steps, sleep, heart rate and water into Daybook.",
        bullets = listOf(
            "Reads steps, sleep, heart rate and hydration, and only the types you allow.",
            "Shows up on Today, in your Reports and on the Beast Health tab.",
            "Stays on your device. You choose each type in Health Connect and can revoke it any time."
        ),
        illustration = { HealthMock() },
        extra = {
            PrimaryButton(
                text = if (granted) "Connected" else "Connect Health Connect",
                onClick = connect,
                enabled = !granted,
                modifier = Modifier.fillMaxWidth()
            )
        }
    )
}

@Composable
private fun HealthMock() {
    val reduce = rememberReducedMotion()
    val p = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduce) p.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm), modifier = Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            MetricTile(Modifier.weight(1f), DaybookIcons.DirectionsRun, "Steps", "${(8420 * p.value).toInt()}", 0)
            MetricTile(Modifier.weight(1f), DaybookIcons.Bedtime, "Sleep", "7h 20m", 1)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            MetricTile(Modifier.weight(1f), ModeIcons.HeartPulse.current(), "Heart", "${(62 * p.value).toInt()} bpm", 5)
            MetricTile(Modifier.weight(1f), DaybookIcons.WaterDrop, "Water", "1.8 L", 4)
        }
        Text("Sample values", style = DaybookText.Caption, color = DaybookColors.TextMuted, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun MetricTile(modifier: Modifier, icon: ImageVector, label: String, value: String, tintIdx: Int) {
    val tint = CardTints.byIndex(tintIdx)
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(tint.fill).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTile(icon, tint, size = 34.dp)
        Spacer(Modifier.width(8.dp))
        Column {
            Text(label, style = DaybookText.Caption, color = tint.onFillMuted)
            Text(value, style = DaybookText.CardTitle, color = tint.onFill, maxLines = 1)
        }
    }
}

@Composable
internal fun ReportsPage() {
    FeaturePage(
        title = "Reports and insights",
        subtitle = "One daily report that shows how your day actually went.",
        bullets = listOf(
            "A completion ring, a habits and intake timeline, hydration and workouts.",
            "Health vitals next to your logs, plus an optional AI summary of the day.",
            "Streaks that show what you keep up, without guilt for the days you skip."
        ),
        illustration = { ReportMock() }
    )
}

@Composable
private fun ReportMock() {
    val reduce = rememberReducedMotion()
    val progress by animateFloatAsState(0.78f, if (reduce) tween(0) else tween(1100, easing = FastOutSlowInEasing), label = "ring")
    val accent = LocalAccent.current
    val track = DaybookColors.SurfaceElevated
    var started by remember { mutableStateOf(reduce) }
    LaunchedEffect(Unit) { started = true }
    val shown = if (started) progress else 0f
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
        Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 11.dp.toPx()
                val inset = w / 2
                val s = Size(size.width - w, size.height - w)
                drawArc(track, 0f, 360f, false, Offset(inset, inset), s, style = Stroke(w))
                drawArc(accent, -90f, 360f * shown, false, Offset(inset, inset), s, style = Stroke(w, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${(shown * 100).toInt()}%", style = DaybookText.CardTitle, color = DaybookColors.TextPrimary)
                Text("done", style = DaybookText.Caption, color = DaybookColors.TextMuted)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
                listOf(0.5f, 0.8f, 0.4f, 0.9f, 0.7f, 1f, 0.6f).forEachIndexed { i, h ->
                    val hh by animateDpAsState(if (started) (8 + 32 * h).dp else 8.dp, tween(if (reduce) 0 else 500, delayMillis = if (reduce) 0 else i * 60), label = "bar")
                    Box(Modifier.width(14.dp).height(hh).clip(RoundedCornerShape(4.dp)).background(accent.copy(alpha = 0.35f + 0.65f * h)))
                }
            }
            Text("7 day streak  |  1.8 L water", style = DaybookText.Caption, color = DaybookColors.TextMuted)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(ModeIcons.Sparkles.current(), null, tint = T.accentText, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("AI summary", style = DaybookText.Caption, color = T.accentText)
            }
        }
    }
}

private const val KEY_URL = "https://aistudio.google.com/apikey"
private const val VIDEO_URL = "https://youtu.be/JdKcFCLotZY?si=C_eUIMVcNVAzlzy9"

@Composable
internal fun AiPage(onOpenAiProviders: (() -> Unit)?) {
    val uri = LocalUriHandler.current
    FeaturePage(
        title = "AI help",
        subtitle = "Optional. Daybook never needs AI, and nothing is sent until you add a key.",
        bullets = listOf(
            "Builds and edits workout routines and stretches, and audits your exercise library.",
            "Writes a short summary of your daily report.",
            "Bring your own key: a free Gemini key from Google AI Studio is enough."
        ),
        illustration = { AiMock() },
        extra = {
            PrimaryButton(
                text = "Get a free key",
                onClick = { runCatching { uri.openUri(KEY_URL) } },
                modifier = Modifier.fillMaxWidth()
            )
            SoftCard(tint = CardTints.Neutral, modifier = Modifier.fillMaxWidth(), onClick = { runCatching { uri.openUri(VIDEO_URL) } }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(ModeIcons.Sparkles.current(), CardTints.byIndex(2), size = 36.dp)
                    Spacer(Modifier.width(Spacing.md))
                    Column(Modifier.weight(1f)) {
                        Text("Video guide", style = DaybookText.CardTitle, color = DaybookColors.TextPrimary)
                        Text("How to get and add your key, step by step.", style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted)
                    }
                    Icon(ModeIcons.ChevronRight.current(), null, tint = DaybookColors.TextMuted, modifier = Modifier.size(20.dp))
                }
            }
            if (onOpenAiProviders != null) {
                GhostButton(text = "Add key in AI providers", onClick = onOpenAiProviders, modifier = Modifier.fillMaxWidth())
            } else {
                Text(
                    "After setup, add your key in Settings > AI providers.",
                    style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted
                )
            }
            Text(
                "Privacy: your key stays on this device. When you use an AI feature, only that request's text goes to the provider you chose.",
                style = DaybookText.Caption, color = DaybookColors.TextMuted
            )
        }
    )
}

@Composable
private fun AiMock() {
    val reduce = rememberReducedMotion()
    var step by remember { mutableIntStateOf(if (reduce) 3 else 0) }
    LaunchedEffect(reduce) { if (!reduce) { while (step < 3) { delay(700); step++ } } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        AnimatedVisibility(step >= 1, enter = fadeIn() + expandVertically()) {
            Box(Modifier.align(Alignment.End).clip(RoundedCornerShape(16.dp)).background(LocalAccent.current).padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text("Build me a 3-day push routine", style = DaybookText.CardSubtitle, color = DaybookColors.OnAccent)
            }
        }
        AnimatedVisibility(step >= 2, enter = fadeIn() + expandVertically()) {
            Row(
                Modifier.clip(RoundedCornerShape(16.dp)).background(DaybookColors.SurfaceElevated).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(ModeIcons.Sparkles.current(), null, tint = T.accentText, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Done: bench, overhead press, dips...", style = DaybookText.CardSubtitle, color = DaybookColors.TextPrimary)
            }
        }
        Spacer(Modifier.height(if (step < 1) 56.dp else 0.dp))
    }
}

// ---------------------------------------------------------------------------------------------
// Permissions
// ---------------------------------------------------------------------------------------------

private data class PermState(val notifications: Boolean, val exact: Boolean, val battery: Boolean)

private fun readPermState(ctx: Context): PermState {
    val notif = runCatching { NotificationManagerCompat.from(ctx).areNotificationsEnabled() }.getOrDefault(false)
    val exact = Build.VERSION.SDK_INT < 31 || runCatching {
        (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
    }.getOrDefault(false)
    val battery = runCatching {
        (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(ctx.packageName)
    }.getOrDefault(false)
    return PermState(notif, exact, battery)
}

private enum class PermChip(val label: String) { Allowed("Allowed"), NotAllowed("Not allowed"), Optional("Optional") }

@Composable
private fun PermRow(
    icon: ImageVector, title: String, why: String, chip: PermChip,
    actionLabel: String, actionEnabled: Boolean, onAction: () -> Unit, tintIdx: Int
) {
    val tint = CardTints.byIndex(tintIdx)
    Column(Modifier.fillMaxWidth().padding(Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, tint, size = 40.dp)
            Spacer(Modifier.width(Spacing.md))
            Text(title, style = DaybookText.CardTitle, color = DaybookColors.TextPrimary, modifier = Modifier.weight(1f))
            val dot = when (chip) {
                PermChip.Allowed -> DaybookColors.Success
                PermChip.NotAllowed -> DaybookColors.Warning
                PermChip.Optional -> DaybookColors.TextMuted
            }
            Row(
                Modifier.clip(CircleShape).border(1.dp, dot.copy(alpha = 0.6f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
                Spacer(Modifier.width(6.dp))
                Text(chip.label, style = DaybookText.Caption, color = DaybookColors.TextPrimary)
            }
        }
        Text(why, style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted)
        if (actionEnabled) {
            GhostButton(text = actionLabel, onClick = onAction, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** Final step: each permission with the reason for it, its live state and an action. */
@Composable
internal fun PermissionsStep(
    onAllowNotifications: () -> Unit,
    onAllowExactAlarms: () -> Unit,
    onAllowBattery: () -> Unit
) {
    val ctx = LocalContext.current
    var perms by remember { mutableStateOf(readPermState(ctx)) }
    LaunchedEffect(Unit) { while (true) { perms = readPermState(ctx); delay(800) } }
    val (connectHealth, hcGranted) = rememberHealthConnectConnect()

    Text("Almost there", style = DaybookText.ScreenTitle, color = DaybookColors.TextPrimary)
    Text(
        "Reminders only work well with these. Here is why Daybook asks for each.",
        style = MaterialTheme.typography.bodyLarge,
        color = DaybookColors.TextMuted
    )
    SoftCard(tint = CardTints.Neutral, modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
        PermRow(
            ModeIcons.Bell.current(), "Notifications",
            "So reminders can reach you. Without it nothing alerts you.",
            if (perms.notifications) PermChip.Allowed else PermChip.NotAllowed,
            "Allow notifications", !perms.notifications, onAllowNotifications, 0
        )
        HorizontalRule()
        PermRow(
            DaybookIcons.AlarmClock, "Exact alarms",
            "So a 2:40 reminder fires at 2:40, not minutes late.",
            if (perms.exact) PermChip.Allowed else PermChip.NotAllowed,
            "Allow exact alarms", !perms.exact, onAllowExactAlarms, 1
        )
        HorizontalRule()
        PermRow(
            ModeIcons.Bolt.current(), "Battery: unrestricted",
            "So Android does not delay or kill reminders while the phone sleeps.",
            if (perms.battery) PermChip.Allowed else PermChip.NotAllowed,
            "Set unrestricted", !perms.battery, onAllowBattery, 2
        )
        HorizontalRule()
        PermRow(
            ModeIcons.HeartPulse.current(), "Health Connect",
            "Read steps, sleep, heart rate and hydration to enrich reports and Beast mode. Stays on your device, and you choose each type.",
            if (hcGranted) PermChip.Allowed else PermChip.Optional,
            "Connect Health Connect", !hcGranted, connectHealth, 5
        )
    }
    Text(
        "You can change these any time in Settings.",
        style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun HorizontalRule() {
    Box(Modifier.fillMaxWidth().padding(horizontal = Spacing.md).height(1.dp).background(DaybookColors.Hairline))
}
