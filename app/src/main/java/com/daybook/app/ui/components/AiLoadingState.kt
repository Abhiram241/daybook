package com.daybook.app.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.daybook.app.data.ai.AiFailureKind
import com.daybook.app.data.ai.AiStage
import com.daybook.app.data.ai.AiWorkState
import com.daybook.app.ui.icons.ModeIcons
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.theme.Spacing
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

/** Seconds ahead of which the "taking longer than usual" hint appears. */
private const val SLOW_AFTER_MS = 15_000L

private val PHASES = listOf(AiStage.PREPARING, AiStage.CONTACTING, AiStage.WAITING, AiStage.READING, AiStage.BUILDING)

/** Pulsing orb with orbiting dots. Static under reduced motion. */
@Composable
fun AiOrb(modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    val reduce = rememberReducedMotion()
    val t = rememberInfiniteTransition(label = "aiOrb")
    val pulse by t.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Reverse), label = "pulse"
    )
    val spin by t.animateFloat(
        0f, 360f, infiniteRepeatable(tween(3600, easing = LinearEasing), RepeatMode.Restart), label = "spin"
    )
    val p = if (reduce) 0.5f else pulse
    Box(modifier.size(150.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(150.dp)) {
            val c = center
            val base = size.minDimension / 2f
            // soft halo
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(accent.copy(alpha = 0.30f + 0.15f * p), Color.Transparent), center = c, radius = base
                ),
                radius = base, center = c
            )
            // orb core
            val r = base * (0.40f + 0.06f * p)
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(accent.copy(alpha = 0.95f), accent.copy(alpha = 0.55f)), center = c - Offset(r * 0.25f, r * 0.25f), radius = r * 1.4f
                ),
                radius = r, center = c
            )
            // orbit ring + dots
            val orbit = base * 0.86f
            drawCircle(accent.copy(alpha = 0.18f), radius = orbit, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f))
            val angle0 = if (reduce) 0f else spin
            for (i in 0 until 3) {
                val a = Math.toRadians((angle0 + i * 120f).toDouble())
                val pos = Offset(c.x + orbit * cos(a).toFloat(), c.y + orbit * sin(a).toFloat())
                drawCircle(accent.copy(alpha = 1f - i * 0.25f), radius = 5.5f.dp.toPx() - i * 1.2f.dp.toPx(), center = pos)
            }
        }
        Icon(ModeIcons.Sparkles.bold, null, tint = Color.White, modifier = Modifier.size(34.dp).graphicsLayer {
            val s = 0.92f + 0.12f * p
            scaleX = s; scaleY = s
        })
    }
}

private fun reasonText(k: AiFailureKind?): String = when (k) {
    AiFailureKind.RATE_LIMIT -> "rate limited"
    AiFailureKind.TIMEOUT -> "request timed out"
    AiFailureKind.OFFLINE -> "network problem"
    AiFailureKind.SERVER -> "provider is busy"
    else -> "temporary error"
}

/**
 * Waiting screen: orb, cross-fading real phase text, elapsed counter, retry countdown, slow hint,
 * skeleton cards of the result being built, and an always-working Cancel.
 */
@Composable
fun AiWorkingPanel(
    work: AiWorkState,
    noun: String,
    onCancel: () -> Unit,
    cancelButton: @Composable (() -> Unit) -> Unit = { click -> GhostButton(text = "Cancel", onClick = click, modifier = Modifier.fillMaxWidth()) },
    modifier: Modifier = Modifier
) {
    val reduce = rememberReducedMotion()
    val now by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(250) }
    }
    val started = if (work.startedAtMs == 0L) now else work.startedAtMs
    val elapsedS = ((now - started) / 1000).coerceAtLeast(0)
    // Contacting flips to Waiting once the request is on the wire (connection setup is short).
    val stage = when {
        work.stage == AiStage.CONTACTING && now - work.stageSinceMs > 900 -> AiStage.WAITING
        work.stage == AiStage.IDLE -> AiStage.PREPARING
        else -> work.stage
    }
    val provider = work.providerLabel.ifBlank { "your AI provider" }
    val retrying = stage == AiStage.RETRYING
    val retryIn = ((work.retryAtMs - now + 999) / 1000).coerceAtLeast(0)
    val title = when (stage) {
        AiStage.PREPARING -> "Preparing request"
        AiStage.CONTACTING -> "Contacting $provider"
        AiStage.WAITING -> "Waiting for reply"
        AiStage.RETRYING -> "Retrying (attempt ${work.attempt} of ${work.maxAttempts}) in ${retryIn}s…"
        AiStage.READING -> "Reading the answer"
        AiStage.FIXING -> "Asking for a correction"
        AiStage.BUILDING -> "Building your $noun"
        AiStage.IDLE -> "Preparing request"
    }
    val sub = when {
        retrying -> "Reason: ${reasonText(work.retryReason)}"
        stage == AiStage.WAITING -> "$provider is working on it · ${elapsedS}s"
        stage == AiStage.FIXING -> "The reply needed fixing · ${elapsedS}s"
        else -> "${elapsedS}s elapsed"
    }
    val slow = now - started > SLOW_AFTER_MS && !retrying

    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(Spacing.screenH),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(Spacing.lg))
        AiOrb()
        Spacer(Modifier.height(Spacing.md))
        Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            Crossfade(targetState = title, animationSpec = if (reduce) snap() else tween(280), label = "aiTitle") { txt ->
                Text(
                    txt, style = DaybookText.CardTitle.copy(fontWeight = FontWeight.ExtraBold),
                    color = DaybookColors.TextPrimary, textAlign = TextAlign.Center
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(sub, style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Spacing.md))
        PhaseBar(stage)
        if (slow) {
            Spacer(Modifier.height(Spacing.sm))
            Text(
                "Taking longer than usual… you can keep waiting or cancel.",
                style = DaybookText.Caption, color = DaybookColors.TextMuted, textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(Spacing.lg))
        // The result being built: skeleton cards that fill in as the phase advances.
        val shown = when (stage) { AiStage.READING -> 3; AiStage.BUILDING -> 4; else -> 2 }
        Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(shown) { SkeletonCard(lines = 2) }
        }
        Spacer(Modifier.height(Spacing.lg))
        cancelButton(onCancel)
        Spacer(Modifier.height(Spacing.lg))
    }
}

@Composable
private fun PhaseBar(stage: AiStage) {
    val accent = LocalAccent.current
    val idx = when (stage) {
        AiStage.RETRYING -> 1
        AiStage.FIXING -> 3
        else -> PHASES.indexOf(stage).coerceAtLeast(0)
    }
    Row(Modifier.fillMaxWidth(0.7f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PHASES.forEachIndexed { i, _ ->
            val on = i <= idx
            Box(
                Modifier.weight(1f).height(4.dp).clip(CircleShape)
                    .background(if (on) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
            )
        }
    }
}

/** Human message, headline and next-step for a failure kind. */
private fun headline(kind: AiFailureKind?): String = when (kind) {
    AiFailureKind.OFFLINE -> "No internet connection"
    AiFailureKind.TIMEOUT -> "The request timed out"
    AiFailureKind.RATE_LIMIT -> "Rate limit or quota reached"
    AiFailureKind.SERVER -> "The AI provider is busy"
    AiFailureKind.AUTH -> "Your API key was rejected"
    AiFailureKind.MODEL -> "Model not recognised"
    AiFailureKind.BAD_RESPONSE -> "The AI reply could not be read"
    else -> "Something went wrong"
}

private fun advice(kind: AiFailureKind?, message: String): String = when (kind) {
    AiFailureKind.OFFLINE -> "Check your connection, then try again."
    AiFailureKind.TIMEOUT -> "The provider took too long to answer. Try again, or pick a faster model."
    AiFailureKind.RATE_LIMIT -> "You hit the provider's rate limit or free quota. Wait a bit, or check your plan."
    AiFailureKind.SERVER -> "It is overloaded right now. Try again in a moment."
    AiFailureKind.AUTH -> "Update the key for this provider in AI providers settings."
    AiFailureKind.MODEL -> "Pick another model in AI providers settings."
    AiFailureKind.BAD_RESPONSE -> "Try again, or reword your request."
    else -> message
}

/**
 * Failure card: human headline per cause, Try again (primary), Edit request / Cancel (secondary),
 * and an expandable technical Details section. [kind] null means a non-request error (e.g. save).
 */
@Composable
fun AiErrorCard(
    message: String,
    kind: AiFailureKind?,
    detail: String?,
    onRetry: (() -> Unit)?,
    onEdit: () -> Unit,
    onCancel: () -> Unit,
    onOpenProviders: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val danger = DaybookColors.Danger
    var open by remember { mutableStateOf(false) }
    Column(
        modifier.fillMaxWidth()
            .staggeredEnter(0)
            .clip(RoundedCornerShape(16.dp))
            .background(danger.copy(alpha = 0.10f))
            .padding(Spacing.md)
            .animateContentSize()
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(headline(kind), style = DaybookText.CardTitle.copy(fontWeight = FontWeight.Bold), color = danger)
        Text(advice(kind, message), style = DaybookText.CardSubtitle, color = DaybookColors.TextPrimary)
        if (kind != null && kind != AiFailureKind.UNKNOWN && advice(kind, message) != message) {
            Text(message, style = DaybookText.Caption, color = DaybookColors.TextMuted)
        }
        if ((kind == AiFailureKind.AUTH || kind == AiFailureKind.MODEL) && onOpenProviders != null) {
            TextButton(onClick = onOpenProviders) { Text("Open AI providers settings") }
        }
        if (onRetry != null) {
            Spacer(Modifier.height(2.dp))
            PrimaryButton(text = "Try again", onClick = onRetry, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton(text = "Edit request", onClick = onEdit, modifier = Modifier.weight(1f))
                GhostButton(text = "Cancel", onClick = onCancel, modifier = Modifier.weight(1f))
            }
        } else {
            TextButton(onClick = onEdit) { Text("Dismiss") }
        }
        if (!detail.isNullOrBlank()) {
            Text(
                if (open) "Hide details" else "Details",
                style = DaybookText.Caption.copy(fontWeight = FontWeight.SemiBold),
                color = DaybookColors.TextMuted,
                modifier = Modifier.clickable { open = !open }.padding(vertical = 4.dp)
            )
            if (open) {
                Text(
                    detail, style = DaybookText.Caption, color = DaybookColors.TextMuted,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)).padding(8.dp)
                )
            }
        }
    }
}
