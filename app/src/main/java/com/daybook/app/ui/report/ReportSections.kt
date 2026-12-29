package com.daybook.app.ui.report

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daybook.app.data.DailyReportData
import com.daybook.app.data.HealthSectionData
import com.daybook.app.data.IntakeEntryRow
import com.daybook.app.data.TodoEntryRow
import com.daybook.app.data.WorkoutSectionData
import com.daybook.app.data.model.HabitType
import com.daybook.app.data.model.TaskType
import com.daybook.app.data.workout.WeightUnit
import com.daybook.app.data.workout.formatWeight
import com.daybook.app.ui.components.AnimatedCounter
import com.daybook.app.ui.components.SettingsCard
import com.daybook.app.ui.components.SettingsIconTile
import com.daybook.app.ui.components.SettingsSectionLabel
import com.daybook.app.ui.components.SkeletonBox
import com.daybook.app.ui.components.animatedProgress
import com.daybook.app.ui.components.rememberReducedMotion
import com.daybook.app.ui.components.staggeredEnter
import com.daybook.app.ui.icons.DaybookIcons
import com.daybook.app.ui.icons.ModeIcons
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.Spacing
import com.daybook.app.ui.theme.T
import com.daybook.app.util.formatHealthCalories
import com.daybook.app.util.formatHealthCount
import com.daybook.app.util.formatHealthDuration
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val HeroDate: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM")

/** Habit completion stats for the hero ring: only check-style habits count, streak rows are separate. */
internal data class HabitStats(val done: Int, val total: Int, val bestStreak: Int) {
    val fraction: Float get() = if (total == 0) 0f else done.toFloat() / total
}

internal fun habitStats(rows: List<TodoEntryRow>): HabitStats {
    val checks = rows.filter { it.habitType != HabitType.STREAK }
    val best = rows.filter { it.habitType == HabitType.STREAK }.maxOfOrNull { it.streakDays ?: 0 } ?: 0
    return HabitStats(checks.count { it.done }, checks.size, best)
}

/** One-line headline built from the static report data (no network). */
internal fun reportHeadline(report: DailyReportData, stats: HabitStats): String {
    val parts = mutableListOf<String>()
    if (stats.total > 0) parts += "${stats.done} of ${stats.total} habits done"
    report.workout?.takeIf { !it.isEmpty }?.let { w ->
        val n = w.sessions.size + w.stretches.size
        parts += if (n == 1) "1 workout" else "$n workouts"
    }
    report.health?.day?.steps?.let { parts += "${formatHealthCount(it)} steps" }
    if (report.intake.isNotEmpty()) parts += "${report.intake.size} logged"
    return if (parts.isEmpty()) "A quiet day" else parts.take(3).joinToString(" · ")
}

private fun scoreWord(f: Float, total: Int): String = when {
    total == 0 -> "No habits scheduled"
    f >= 1f -> "Perfect day"
    f >= 0.75f -> "Strong day"
    f >= 0.4f -> "Making progress"
    f > 0f -> "Just getting started"
    else -> "Not started yet"
}

@Composable
private fun Ring(progress: Float, size: androidx.compose.ui.unit.Dp, stroke: androidx.compose.ui.unit.Dp, color: Color, content: @Composable () -> Unit) {
    val shown = animatedProgress(progress.coerceIn(0f, 1f), "reportRing")
    val track = T.surface3
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.size(size)) {
            val s = stroke.toPx()
            val inset = s / 2f
            val arc = androidx.compose.ui.geometry.Size(this.size.width - s, this.size.height - s)
            val tl = androidx.compose.ui.geometry.Offset(inset, inset)
            val cap = androidx.compose.ui.graphics.drawscope.Stroke(s, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawArc(track, 0f, 360f, false, tl, arc, style = cap)
            if (shown > 0.001f) drawArc(color, -90f, 360f * shown, false, tl, arc, style = cap)
        }
        content()
    }
}

@Composable
private fun Pill(text: String, icon: ImageVector, tint: Color) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(tint.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = DaybookColors.TextPrimary, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(5.dp))
        Text(text, style = DaybookText.Caption.copy(fontWeight = FontWeight.SemiBold), color = DaybookColors.TextPrimary)
    }
}

@Composable
private fun ArrowButton(icon: ImageVector, desc: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(T.surface2)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = if (enabled) DaybookColors.TextPrimary else DaybookColors.TextFaint, modifier = Modifier.size(18.dp))
    }
}

/** Hero summary: date arrows, big completion ring with animated percent, headline and pills. */
@Composable
internal fun ReportHero(
    report: DailyReportData?,
    date: LocalDate,
    today: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val stats = remember(report) { report?.let { habitStats(it.todo) } ?: HabitStats(0, 0, 0) }
    val accent = T.accent
    SettingsCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(Spacing.cardInner)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ArrowButton(ModeIcons.ChevronLeft.current(), "Previous day", true) { onSelectDate(date.minusDays(1)) }
                Text(
                    if (date == today) "Today" else date.format(HeroDate),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = DaybookColors.TextPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                ArrowButton(ModeIcons.ChevronRight.current(), "Next day", date < today) { onSelectDate(date.plusDays(1)) }
            }
            Spacer(Modifier.height(Spacing.lg))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ring(stats.fraction, 116.dp, 12.dp, accent) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (stats.total > 0) {
                            AnimatedCounter(
                                value = (stats.fraction * 100).toInt(),
                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                color = DaybookColors.TextPrimary,
                                format = { "$it%" }
                            )
                            Text("habits", style = DaybookText.Caption, color = DaybookColors.TextMuted)
                        } else {
                            Icon(ModeIcons.Calendar.current(), null, tint = DaybookColors.TextMuted, modifier = Modifier.size(30.dp))
                        }
                    }
                }
                Spacer(Modifier.width(Spacing.lg))
                Column(Modifier.weight(1f)) {
                    Text(
                        scoreWord(stats.fraction, stats.total),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = DaybookColors.TextPrimary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        report?.let { reportHeadline(it, stats) } ?: "Loading your day…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = DaybookColors.TextMuted
                    )
                    if (stats.bestStreak > 0) {
                        Spacer(Modifier.height(Spacing.sm))
                        Pill("${stats.bestStreak}-day streak", ModeIcons.Flame.current(), DaybookColors.Warning)
                    }
                }
            }
        }
    }
}

/** Loading placeholder for the report body. */
@Composable
internal fun ReportSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.listGap)) {
        repeat(3) { com.daybook.app.ui.components.SkeletonCard(lines = 3) }
    }
}

@Composable
internal fun ReportSection(
    index: Int,
    title: String,
    icon: ImageVector,
    trailing: String? = null,
    content: @Composable () -> Unit
) {
    Column(Modifier.staggeredEnter(index)) {
        SettingsSectionLabel(title)
        SettingsCard {
            Column(Modifier.fillMaxWidth().padding(Spacing.cardInner)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SettingsIconTile(icon)
                    Spacer(Modifier.width(Spacing.iconGap))
                    Text(title, style = DaybookText.CardTitle, color = DaybookColors.TextPrimary, modifier = Modifier.weight(1f))
                    if (trailing != null) {
                        Text(trailing, style = DaybookText.Caption.copy(fontWeight = FontWeight.SemiBold), color = DaybookColors.TextMuted)
                    }
                }
                Spacer(Modifier.height(Spacing.md))
                content()
            }
        }
    }
}

@Composable
private fun ThinBar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    val p = animatedProgress(fraction.coerceIn(0f, 1f), "bar")
    Box(modifier.height(6.dp).clip(RoundedCornerShape(3.dp)).background(T.surface3)) {
        Box(Modifier.fillMaxWidth(p).height(6.dp).clip(RoundedCornerShape(3.dp)).background(color))
    }
}

/** Habits: mini ring + progress, then per-habit rows with check state and streak. */
@Composable
internal fun HabitsBody(rows: List<TodoEntryRow>) {
    val stats = remember(rows) { habitStats(rows) }
    var expandedId by remember { mutableStateOf<String?>(null) }
    if (stats.total > 0) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ring(stats.fraction, 44.dp, 6.dp, DaybookColors.Success) {
                Text("${stats.done}", style = DaybookText.Caption.copy(fontWeight = FontWeight.Bold), color = DaybookColors.TextPrimary)
            }
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Text("${stats.done} of ${stats.total} completed", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = DaybookColors.TextPrimary)
                Spacer(Modifier.height(6.dp))
                ThinBar(stats.fraction, DaybookColors.Success)
            }
        }
        Spacer(Modifier.height(Spacing.sm))
    }
    rows.forEachIndexed { i, row ->
        if (i > 0) HorizontalDivider(color = DaybookColors.Hairline, thickness = 1.dp)
        val canExpand = row.habitType == HabitType.JOURNAL && row.qaPairs.isNotEmpty()
        val expanded = canExpand && expandedId == row.id
        Column(
            Modifier.fillMaxWidth()
                .let { if (canExpand) it.clickable { expandedId = if (expanded) null else row.id } else it }
                .padding(vertical = 10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                StatusDot(row.done, row.statusLabel, row.habitType == HabitType.STREAK)
                Spacer(Modifier.width(Spacing.md))
                Column(Modifier.weight(1f)) {
                    Text(row.label, style = MaterialTheme.typography.bodyMedium, color = DaybookColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(row.timeLabel, style = DaybookText.Caption, color = DaybookColors.TextMuted)
                }
                if (row.habitType == HabitType.STREAK) {
                    val d = row.streakDays ?: 0
                    Pill("$d day" + if (d == 1) "" else "s", ModeIcons.Flame.current(), DaybookColors.Warning)
                } else if (!row.done) {
                    Text(row.statusLabel, style = DaybookText.Caption, color = DaybookColors.TextMuted)
                }
            }
            Expand(expanded) {
                Column(Modifier.padding(top = 8.dp, start = 36.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.qaPairs.forEach { (q, a) ->
                        Text(q, style = DaybookText.Caption, color = DaybookColors.TextMuted)
                        Text(a, style = MaterialTheme.typography.bodyMedium, color = DaybookColors.TextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusDot(ok: Boolean, label: String, streak: Boolean) {
    val tint = when {
        streak -> DaybookColors.Warning
        ok -> DaybookColors.Success
        else -> DaybookColors.TextMuted
    }
    Box(
        Modifier.size(24.dp).clip(CircleShape).background(tint.copy(alpha = if (ok || streak) 0.2f else 0.12f))
            .semantics { contentDescription = if (ok) "Done" else label },
        contentAlignment = Alignment.Center
    ) {
        val icon = when {
            streak -> ModeIcons.Flame.current()
            ok -> ModeIcons.Check.current()
            else -> ModeIcons.Close.current()
        }
        Icon(icon, null, tint = if (ok || streak) DaybookColors.TextPrimary else DaybookColors.TextMuted, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun Expand(visible: Boolean, content: @Composable () -> Unit) {
    val rm = rememberReducedMotion()
    AnimatedVisibility(
        visible = visible,
        enter = if (rm) fadeIn(tween(0)) else fadeIn(tween(160)) + expandVertically(),
        exit = if (rm) fadeOut(tween(0)) else fadeOut(tween(120)) + shrinkVertically()
    ) { content() }
}

/** Intake: vertical timeline (food, meds, water) with time, tick/miss and flags; hydration progress. */
@Composable
internal fun IntakeBody(rows: List<IntakeEntryRow>, hydrationMl: Float?) {
    var expandedId by remember { mutableStateOf<String?>(null) }
    hydrationMl?.let { ml ->
        val goal = 2000f
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(DaybookIcons.WaterDrop, null, tint = DaybookColors.TextPrimary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(Spacing.sm))
            Column(Modifier.weight(1f)) {
                Row {
                    Text("Hydration", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = DaybookColors.TextPrimary, modifier = Modifier.weight(1f))
                    Text("${ml.toInt()} ml", style = DaybookText.Caption, color = DaybookColors.TextMuted)
                }
                Spacer(Modifier.height(6.dp))
                ThinBar(ml / goal, T.accent2)
            }
        }
        Spacer(Modifier.height(Spacing.sm))
    }
    rows.forEachIndexed { i, row ->
        val missed = row.statusLabel.equals("Missed", true) || row.statusLabel.equals("Skipped", true)
        val expanded = expandedId == row.id
        val icon = when (row.taskType) {
            TaskType.MED -> DaybookIcons.Medication
            TaskType.HYDRATION -> DaybookIcons.WaterDrop
            TaskType.JOURNAL -> DaybookIcons.MenuBook
            else -> DaybookIcons.Restaurant
        }
        Row(Modifier.fillMaxWidth().clickable { expandedId = if (expanded) null else row.id }) {
            // Timeline rail.
            Column(Modifier.width(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.width(2.dp).height(if (i == 0) 8.dp else 10.dp).background(if (i == 0) Color.Transparent else T.surface3))
                Box(
                    Modifier.size(24.dp).clip(CircleShape)
                        .background((if (missed) DaybookColors.Danger else DaybookColors.Success).copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (missed) ModeIcons.Close.current() else ModeIcons.Check.current(), null,
                        tint = DaybookColors.TextPrimary, modifier = Modifier.size(14.dp)
                    )
                }
                if (i < rows.lastIndex) Box(Modifier.width(2.dp).height(if (expanded) 60.dp else 26.dp).background(T.surface3))
            }
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f).padding(top = 8.dp, bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = DaybookColors.TextMuted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(row.label, style = MaterialTheme.typography.bodyMedium, color = DaybookColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(Spacing.sm))
                    Text(row.timeLabel, style = DaybookText.Caption, color = DaybookColors.TextMuted)
                }
                if (row.flagLabel != null || row.outsideFood) {
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.flagLabel?.let { Pill(it, DaybookIcons.Flame, DaybookColors.Warning) }
                        if (row.outsideFood) Pill("Outside food", DaybookIcons.Restaurant, T.surface3)
                    }
                }
                Expand(expanded) {
                    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (row.responseText.isNotBlank()) Text(row.responseText, style = MaterialTheme.typography.bodyMedium, color = DaybookColors.TextPrimary)
                        row.description?.let { Text("Note: $it", style = DaybookText.Caption, color = DaybookColors.TextMuted) }
                        row.suspectedFood?.let { Text("Suspected trigger: $it", style = DaybookText.Caption, color = DaybookColors.Warning) }
                        row.qaPairs.forEach { (q, a) ->
                            Text(q, style = DaybookText.Caption, color = DaybookColors.TextMuted)
                            Text(a, style = MaterialTheme.typography.bodyMedium, color = DaybookColors.TextPrimary)
                        }
                        if (row.responseText.isBlank() && row.description == null && row.qaPairs.isEmpty()) {
                            Text("No further detail logged.", style = DaybookText.Caption, color = DaybookColors.TextMuted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, icon: ImageVector, fraction: Float?, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(T.surface2).padding(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = T.accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, style = DaybookText.Caption, color = DaybookColors.TextMuted)
        }
        Text(value, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DaybookColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (fraction != null) ThinBar(fraction, T.accent)
    }
}

/** Health vitals as 2-column mini tiles, with progress bars where a goal makes sense. */
@Composable
internal fun HealthBody(health: HealthSectionData) {
    val d = health.day
    val tiles = buildList<@Composable (Modifier) -> Unit> {
        d?.steps?.let { s -> add { m -> StatTile("Steps", formatHealthCount(s), ModeIcons.Bolt.current(), s / 10000f, m) } }
        (d?.activeCalories ?: d?.totalCalories)?.let { c -> add { m -> StatTile("Calories", formatHealthCalories(c), ModeIcons.Flame.current(), null, m) } }
        health.sleepEntries.forEach { e ->
            e.row.sleepMinutes?.let { mins -> add { m -> StatTile("Sleep ${e.label}", formatHealthDuration(mins), DaybookIcons.Bedtime, mins / 480f, m) } }
        }
        if (d != null && (d.avgHeartRate != null || d.maxHeartRate != null)) {
            val range = if (d.minHeartRate != null && d.maxHeartRate != null) "${d.minHeartRate}-${d.maxHeartRate} bpm" else null
            add { m -> StatTile("Heart rate", d.avgHeartRate?.let { "$it avg" } ?: (range ?: "–"), ModeIcons.HeartPulse.current(), d.avgHeartRate?.let { it / 200f }, m) }
        }
        d?.spo2Percent?.let { v -> add { m -> StatTile("SpO2", "${v.toInt()}%", ModeIcons.HeartPulse.current(), v / 100f, m) } }
        d?.weightKg?.let { w -> add { m -> StatTile("Weight", formatWeight(w, WeightUnit.KG), ModeIcons.Barbell.current(), null, m) } }
    }
    tiles.chunked(2).forEachIndexed { i, pair ->
        if (i > 0) Spacer(Modifier.height(Spacing.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            pair.forEach { t -> t(Modifier.weight(1f)) }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    if (health.sessions.isNotEmpty()) {
        if (tiles.isNotEmpty()) Spacer(Modifier.height(Spacing.sm))
        Text("Tracked sessions: ${health.sessions.size}", style = DaybookText.Caption, color = DaybookColors.TextMuted)
    }
}

@Composable
private fun Divider8() {
    Spacer(Modifier.height(Spacing.sm))
    HorizontalDivider(color = DaybookColors.Hairline, thickness = 1.dp)
    Spacer(Modifier.height(Spacing.sm))
}

/** Workout/Beast: stat chips (volume, duration, sets) per session plus exercise lines. */
@Composable
internal fun WorkoutBody(workout: WorkoutSectionData) {
    workout.stretches.forEachIndexed { i, run ->
        if (i > 0) Divider8()
        Text(run.routineName, style = MaterialTheme.typography.bodyLarge, color = DaybookColors.TextPrimary)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill(if (run.completed) "Completed" else "Partly", ModeIcons.Check.current(), if (run.completed) DaybookColors.Success else DaybookColors.Warning)
            Pill("${run.activeMinutes} min", ModeIcons.Timer.current(), T.surface3)
            Pill("${run.completedStretches}/${run.totalStretches}", ModeIcons.Stretch.current(), T.surface3)
        }
    }
    if (workout.stretches.isNotEmpty() && workout.sessions.isNotEmpty()) Divider8()
    workout.sessions.forEachIndexed { i, session ->
        if (i > 0) Divider8()
        Text(session.title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = DaybookColors.TextPrimary)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            session.durationMinutes?.let { Pill("$it min", ModeIcons.Timer.current(), T.surface3) }
            Pill(formatWeight(session.totalVolumeKg, WeightUnit.KG), ModeIcons.Dumbbell.current(), T.accent)
            Pill("${session.setCount} sets", ModeIcons.Check.current(), T.surface3)
        }
        session.exercises.forEach { ex ->
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(ex.name, style = MaterialTheme.typography.bodyMedium, color = DaybookColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    ex.bestSetLabel ?: "${ex.setCount} sets",
                    style = DaybookText.Caption, color = DaybookColors.TextMuted, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.widthIn(max = 130.dp)
                )
            }
        }
    }
}

/** Highlights and needs-attention chips derived from the report data. */
internal fun reportChips(report: DailyReportData): Pair<List<String>, List<String>> {
    val good = mutableListOf<String>()
    val warn = mutableListOf<String>()
    val stats = habitStats(report.todo)
    if (stats.total > 0 && stats.done == stats.total) good += "All habits done"
    val missed = report.todo.count { !it.done && it.habitType != HabitType.STREAK && it.statusLabel == "Missed" }
    if (missed > 0) warn += "$missed missed habit" + if (missed == 1) "" else "s"
    if (stats.bestStreak >= 3) good += "${stats.bestStreak}-day streak"
    report.workout?.takeIf { it.sessions.isNotEmpty() }?.let { good += "Trained today" }
    report.health?.day?.let { d ->
        if ((d.steps ?: 0) >= 10000) good += "10k steps"
        d.sleepMinutes?.let { if (it < 360) warn += "Short sleep" else if (it >= 420) good += "Well rested" }
        d.hydrationMl?.let { if (it < 1000f) warn += "Low hydration" }
    }
    report.intake.count { it.flagLabel != null }.let { if (it > 0) warn += "$it flagged intake" }
    return good to warn
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun HighlightsBody(good: List<String>, warn: List<String>) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.chipGap),
        verticalArrangement = Arrangement.spacedBy(Spacing.chipGap)
    ) {
        good.forEach { Pill(it, ModeIcons.Check.current(), DaybookColors.Success) }
        warn.forEach { Pill(it, ModeIcons.Bolt.current(), DaybookColors.Warning) }
    }
}

/** Plain-text export of the static report for the share sheet. */
internal fun reportShareText(report: DailyReportData, date: LocalDate): String = buildString {
    val stats = habitStats(report.todo)
    appendLine("Daybook report · ${date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy"))}")
    appendLine(reportHeadline(report, stats))
    if (report.todo.isNotEmpty()) {
        appendLine().appendLine("Habits")
        report.todo.forEach { appendLine("- ${it.label}: ${if (it.habitType == HabitType.STREAK) "${it.streakDays ?: 0} day streak" else it.statusLabel}") }
    }
    if (report.intake.isNotEmpty()) {
        appendLine().appendLine("Intake")
        report.intake.forEach { appendLine("- ${it.timeLabel} ${it.label}") }
    }
    report.workout?.sessions?.takeIf { it.isNotEmpty() }?.let { s ->
        appendLine().appendLine("Workouts")
        s.forEach { appendLine("- ${it.title}: ${it.setCount} sets") }
    }
    report.aiSummary?.let { appendLine().appendLine("AI insight").appendLine(it.summaryText) }
}

@Composable
internal fun ShareReportButton(report: DailyReportData?, date: LocalDate) {
    val ctx = LocalContext.current
    if (report == null || report.isEmpty) return
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(T.surface2)
            .clickable {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, reportShareText(report, date))
                }
                ctx.startActivity(Intent.createChooser(send, "Share report"))
            }
            .padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(DaybookIcons.Send, null, tint = DaybookColors.TextPrimary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(Spacing.sm))
        Text("Share report", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = DaybookColors.TextPrimary)
    }
}

/** Skeleton lines shown while the AI insight is generating. */
@Composable
internal fun InsightSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SkeletonBox(Modifier.fillMaxWidth(0.5f).height(14.dp))
        SkeletonBox(Modifier.fillMaxWidth().height(12.dp))
        SkeletonBox(Modifier.fillMaxWidth().height(12.dp))
        SkeletonBox(Modifier.fillMaxWidth(0.75f).height(12.dp))
    }
}

@Composable
internal fun ReportFooterSpacer() = Spacer(Modifier.height(Spacing.sm))
