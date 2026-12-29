package com.daybook.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.daybook.app.R
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import kotlinx.coroutines.delay

/**
 * Branded neutral screen for every unsettled launch-gate branch (auth Loading, onboarding flag
 * null). Paints the persisted theme's background (DaybookColors.Bg is seeded from the synchronous
 * prefs mirror), so splash -> loading -> app has no colour flicker. The mark breathes softly; the
 * status line only fades in when waiting longer than [statusDelayMillis], so fast launches never
 * flash text. Pulse is static under reduced motion.
 */
@Composable
fun AppLoadingScreen(
    status: String,
    modifier: Modifier = Modifier,
    statusDelayMillis: Long = 700L
) {
    val reduced = rememberReducedMotion()
    var showStatus by remember { mutableStateOf(false) }
    LaunchedEffect(status) {
        showStatus = false
        delay(statusDelayMillis)
        showStatus = true
    }
    val pulse = if (reduced) {
        1f
    } else {
        val t = rememberInfiniteTransition(label = "loadingPulse")
        val v by t.animateFloat(
            initialValue = 0.96f, targetValue = 1.04f,
            animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "pulseScale"
        )
        v
    }
    val glow = if (reduced) {
        0.5f
    } else {
        val t = rememberInfiniteTransition(label = "loadingGlow")
        val v by t.animateFloat(
            initialValue = 0.25f, targetValue = 0.75f,
            animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "glowAlpha"
        )
        v
    }

    Box(
        modifier
            .fillMaxSize()
            .background(DaybookColors.Bg)
            .semantics { contentDescription = "Daybook is loading" },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(132.dp).scale(pulse).alpha(glow * 0.35f)
                        .clip(CircleShape).background(Color(0xFFFF6B2B))
                )
                Box(
                    Modifier.size(104.dp).scale(pulse).clip(CircleShape).background(Color(0xFFFBF6EE)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_splash_mark),
                        contentDescription = null,
                        modifier = Modifier.size(104.dp)
                    )
                }
            }
            Box(Modifier.height(20.dp))
            Text(
                "Daybook",
                style = DaybookText.SectionTitle.copy(fontWeight = FontWeight.SemiBold),
                color = DaybookColors.TextPrimary
            )
            Box(Modifier.height(10.dp))
            // Reserve the line's height so the mark never shifts when the status fades in.
            Box(Modifier.height(20.dp), contentAlignment = Alignment.Center) {
                androidx.compose.animation.AnimatedVisibility(visible = showStatus, enter = fadeIn(tween(250)), exit = fadeOut(tween(150))) {
                    Text(status, style = DaybookText.CardSubtitle, color = DaybookColors.TextMuted)
                }
            }
        }
    }
}
