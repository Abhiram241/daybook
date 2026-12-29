package com.daybook.app.ui.stretch.meditate

import android.app.Activity
import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daybook.app.data.meditate.MeditateSettings
import com.daybook.app.ui.components.rememberReducedMotion
import com.daybook.app.ui.theme.AppShapes
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.workout.beast.BeastAccentCard
import com.daybook.app.ui.workout.beast.BeastChip
import com.daybook.app.ui.workout.beast.BeastPrimaryButton
import com.daybook.app.ui.workout.beast.BeastSectionLabel
import com.daybook.app.ui.workout.beast.LocalBeastSurface
import java.util.TimeZone

/** Today / this-week counts for the hero stat tiles (also used by the tab header). */
@Composable
fun rememberMeditateCounts(viewModel: MeditateViewModel): Pair<Int, Int> {
    val history by viewModel.history.collectAsStateWithLifecycle()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    // ui in the key so a just-finished session re-reads promptly
    return remember(history, ui.phase) {
        MeditateLogic.counts(history, System.currentTimeMillis(), TimeZone.getDefault().getOffset(System.currentTimeMillis()).toLong())
    }
}

/** Meditate mode of the Stretches tab: set a duration, sit silently, a gentle tone ends it. */
@Composable
fun MeditateContent(
    contentPadding: PaddingValues,
    showToneSheet: Boolean,
    onToneSheet: (Boolean) -> Unit,
    viewModel: MeditateViewModel,
) {
    val context = LocalContext.current
    val s by viewModel.settings.collectAsStateWithLifecycle()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val (today, week) = rememberMeditateCounts(viewModel)
    val surf = LocalBeastSurface.current
    val sessionActive = ui.phase == MeditatePhase.PREP || ui.phase == MeditatePhase.RUNNING || ui.phase == MeditatePhase.PAUSED

    // Keep the screen awake for the whole session (view flag == FLAG_KEEP_SCREEN_ON).
    val view = LocalView.current
    DisposableEffect(sessionActive) {
        view.keepScreenOn = sessionActive
        onDispose { view.keepScreenOn = false }
    }

    var dimShown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(ui.phase) {
        if (ui.phase == MeditatePhase.RUNNING && s.dimMode) dimShown = true
        if (!sessionActive) dimShown = false
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(contentPadding).padding(horizontal = 16.dp),
    ) {
        when (ui.phase) {
            MeditatePhase.IDLE -> IdleSetup(s, viewModel, today, week, onToneSheet) {
                if (!viewModel.start()) Toast.makeText(context, "Android would not start the timer. Open the app and try again.", Toast.LENGTH_LONG).show()
            }
            else -> ActiveSession(ui, s, viewModel, onDim = { dimShown = true })
        }
        Spacer(Modifier.height(24.dp))
    }

    if (dimShown && sessionActive) DimOverlay(ui) { dimShown = false }
    MeditateSettingsSheet(visible = showToneSheet, viewModel = viewModel, onDismiss = { onToneSheet(false) })
}

@Composable
private fun IdleSetup(
    s: MeditateSettings, vm: MeditateViewModel, today: Int, week: Int,
    onToneSheet: (Boolean) -> Unit, onStart: () -> Unit,
) {
    val surf = LocalBeastSurface.current
    val accent = LocalAccent.current
    Spacer(Modifier.height(4.dp))
    // Dial preview of the chosen length
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TimerRing(fraction = 1f, breathing = false, modifier = Modifier.fillMaxWidth(0.7f)) {
            Text(MeditateLogic.clampMinutes(s.minutes).toString(), style = DaybookText.CardTitle.copy(fontSize = 72.sp, fontWeight = FontWeight.Black), color = surf.text)
            Text("minutes", style = DaybookText.Caption, color = surf.muted)
        }
    }
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MeditateLogic.QUICK_MINUTES.forEach { m ->
            BeastChip("$m", selected = s.minutes == m, onClick = { vm.update { it.copy(minutes = m) } })
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StepButton("-", "Shorter by one minute") { vm.update { it.copy(minutes = MeditateLogic.clampMinutes(it.minutes - 1)) } }
        Slider(
            value = s.minutes.toFloat(),
            onValueChange = { v -> vm.update { it.copy(minutes = MeditateLogic.clampMinutes(Math.round(v))) } },
            valueRange = MeditateLogic.MIN_MINUTES.toFloat()..MeditateLogic.MAX_MINUTES.toFloat(),
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp).semantics { contentDescription = "Custom duration, ${s.minutes} minutes" },
        )
        StepButton("+", "Longer by one minute") { vm.update { it.copy(minutes = MeditateLogic.clampMinutes(it.minutes + 1)) } }
    }
    Text(MeditateLogic.durationLabel(s.minutes), style = DaybookText.CardSubtitle, color = surf.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())

    Spacer(Modifier.height(16.dp))
    BeastPrimaryButton(text = "Start", onClick = onStart, modifier = Modifier.fillMaxWidth(), minHeight = 60.dp)
    Spacer(Modifier.height(20.dp))

    BeastSectionLabel("Session")
    BeastAccentCard(hue = accent, modifier = Modifier.fillMaxWidth()) {
        ToggleRow("Starting bell", "A soft bell when the timer begins", s.startBell) { v -> vm.update { it.copy(startBell = v) } }
        ChipsRow("Prep seconds", listOf(0, 5, 10), s.prepSeconds, { if (it == 0) "None" else "$it s" }) { v -> vm.update { it.copy(prepSeconds = v) } }
        ChipsRow("Interval bells", listOf(0, 5, 10, 15, 20), s.intervalMinutes, { if (it == 0) "Off" else "${it}m" }) { v -> vm.update { it.copy(intervalMinutes = v) } }
        ToggleRow("Dim screen", "Near-black display while you sit", s.dimMode) { v -> vm.update { it.copy(dimMode = v) } }
    }
    Spacer(Modifier.height(16.dp))
    BeastSectionLabel("End tone")
    BeastAccentCard(hue = accent, onClick = { onToneSheet(true) }, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(s.toneLabel, style = DaybookText.CardTitle.copy(fontWeight = FontWeight.ExtraBold), color = surf.text, maxLines = 1)
                Text("${s.volumePercent}% volume · ${s.fadeSeconds} s fade-in", style = DaybookText.Caption, color = surf.muted)
            }
            Text("Customize", style = DaybookText.CardSubtitle, color = accent, fontWeight = FontWeight.Bold)
        }
    }
    Spacer(Modifier.height(16.dp))
    BeastSectionLabel("Practice")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile("Today", today.toString(), Modifier.weight(1f))
        StatTile("This week", week.toString(), Modifier.weight(1f))
    }
}

@Composable
private fun ActiveSession(ui: MeditateUi, s: MeditateSettings, vm: MeditateViewModel, onDim: () -> Unit) {
    val surf = LocalBeastSurface.current
    val accent = LocalAccent.current
    val running = ui.phase == MeditatePhase.RUNNING
    val prep = ui.phase == MeditatePhase.PREP
    val done = ui.phase == MeditatePhase.DONE
    val total = if (prep) (s.prepSeconds * 1000L) else ui.totalSec * 1000L
    val fraction by animateFloatAsState(
        if (done) 0f else MeditateLogic.remainingFraction(ui.remainingMs, total), tween(900), label = "meditateFraction"
    )
    val label = when (ui.phase) {
        MeditatePhase.PREP -> "Get comfortable"
        MeditatePhase.RUNNING -> "Be still"
        MeditatePhase.PAUSED -> "Paused"
        else -> if (ui.toneSounding) "Session complete" else "Well done"
    }
    Spacer(Modifier.height(8.dp))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TimerRing(fraction = fraction, breathing = running || prep, modifier = Modifier.fillMaxWidth(0.82f)) {
            Text(label.uppercase(), style = DaybookText.Caption.copy(letterSpacing = 1.6.sp), color = surf.muted)
            Text(
                if (done) MeditateLogic.durationLabel(ui.totalSec / 60) else MeditateLogic.clock(ui.remainingMs),
                style = DaybookText.CardTitle.copy(fontSize = if (done) 40.sp else 64.sp, fontWeight = FontWeight.Black),
                color = surf.text,
                modifier = Modifier.semantics { contentDescription = "Time left ${MeditateLogic.clock(ui.remainingMs)}" },
            )
        }
    }
    Spacer(Modifier.height(24.dp))
    when {
        done -> {
            if (ui.toneSounding) BeastPrimaryButton("Stop tone", { vm.command(MeditateService.ACTION_STOP_TONE) }, Modifier.fillMaxWidth())
            else BeastPrimaryButton("Done", { vm.dismissDone() }, Modifier.fillMaxWidth())
        }
        else -> {
            if (!prep) BeastPrimaryButton(
                if (running) "Pause" else "Resume",
                { vm.command(if (running) MeditateService.ACTION_PAUSE else MeditateService.ACTION_RESUME) },
                Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                if (!prep) OutlineAction("+1 min", Modifier.weight(1f)) { vm.command(MeditateService.ACTION_ADD_MINUTE) }
                if (running) OutlineAction("Dim", Modifier.weight(1f), onDim)
                OutlineAction("End early", Modifier.weight(1f)) { vm.command(MeditateService.ACTION_END) }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Silent timer. A soft tone sounds when time is up, even with the screen off.",
                style = DaybookText.Caption, color = surf.faint, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Ring with an animated sweep; the breathing pulse is skipped when reduced motion is on. */
@Composable
private fun TimerRing(fraction: Float, breathing: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val accent = LocalAccent.current
    val surf = LocalBeastSurface.current
    val reduce = rememberReducedMotion()
    val pulse = if (breathing && !reduce) {
        val t = rememberInfiniteTransition(label = "breath")
        val v by t.animateFloat(
            0.97f, 1.03f,
            infiniteRepeatable(tween(4200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathScale"
        )
        v
    } else 1f
    Box(modifier.aspectRatio(1f).scale(pulse), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(10.dp)) {
            val w = 18.dp.toPx()
            val inset = w / 2
            val sz = Size(size.width - w, size.height - w)
            drawCircle(accent.copy(alpha = 0.08f), radius = size.minDimension / 2)
            drawArc(surf.cardRaised, 0f, 360f, false, Offset(inset, inset), sz, style = Stroke(w, cap = StrokeCap.Round))
            if (fraction > 0f) drawArc(accent, -90f, 360f * fraction, false, Offset(inset, inset), sz, style = Stroke(w, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { content() }
    }
}

@Composable
private fun DimOverlay(ui: MeditateUi, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        DisposableEffect(view) {
            val window = (view.parent as? DialogWindowProvider)?.window
            val old = window?.attributes?.screenBrightness
            window?.attributes = window?.attributes?.also { it.screenBrightness = 0.01f }
            view.keepScreenOn = true
            onDispose { window?.attributes = window?.attributes?.also { it.screenBrightness = old ?: -1f } }
        }
        Box(
            Modifier.fillMaxSize().background(Color.Black).clickable(onClickLabel = "Leave dim mode") { onDismiss() },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(MeditateLogic.clock(ui.remainingMs), style = DaybookText.CardTitle.copy(fontSize = 48.sp, fontWeight = FontWeight.Light), color = Color(0xFF4A4A4A))
                Spacer(Modifier.height(8.dp))
                Text("Tap to wake", style = DaybookText.Caption, color = Color(0xFF333333))
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier) {
    val surf = LocalBeastSurface.current
    Column(
        modifier.clip(AppShapes.card).background(surf.cardBottom).padding(16.dp),
    ) {
        Text(value, style = DaybookText.CardTitle.copy(fontSize = 32.sp, fontWeight = FontWeight.Black), color = surf.text)
        Text(label, style = DaybookText.Caption, color = surf.muted)
    }
}

@Composable
private fun StepButton(symbol: String, description: String, onClick: () -> Unit) {
    val surf = LocalBeastSurface.current
    Box(
        Modifier.size(44.dp).clip(AppShapes.pill).background(surf.cardRaised)
            .clickable(onClickLabel = description) { onClick() }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Text(symbol, style = DaybookText.CardTitle.copy(fontSize = 22.sp, fontWeight = FontWeight.Black), color = surf.text) }
}

@Composable
private fun OutlineAction(text: String, modifier: Modifier, onClick: () -> Unit) {
    val surf = LocalBeastSurface.current
    Box(
        modifier.height(48.dp).clip(AppShapes.pill).background(surf.cardRaised).clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) { Text(text, style = DaybookText.CardSubtitle, color = surf.text, fontWeight = FontWeight.Bold) }
}

@Composable
internal fun ToggleRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val surf = LocalBeastSurface.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = DaybookText.CardSubtitle, color = surf.text, fontWeight = FontWeight.Bold)
            if (subtitle != null) Text(subtitle, style = DaybookText.Caption, color = surf.muted)
        }
        Switch(checked = checked, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = LocalAccent.current))
    }
}

@Composable
internal fun ChipsRow(title: String, values: List<Int>, selected: Int, label: (Int) -> String, onSelect: (Int) -> Unit) {
    val surf = LocalBeastSurface.current
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(title, style = DaybookText.CardSubtitle, color = surf.text, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            values.forEach { v -> BeastChip(label(v), selected = v == selected, onClick = { onSelect(v) }) }
        }
    }
}
