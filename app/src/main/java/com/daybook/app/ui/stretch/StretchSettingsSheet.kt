package com.daybook.app.ui.stretch

import android.content.Intent
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.daybook.app.stretch.android.StretchSettings
import com.daybook.app.ui.components.GhostButton
import com.daybook.app.ui.components.SectionHeader
import com.daybook.app.ui.components.clickableImpl
import com.daybook.app.ui.theme.AppShapes
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.workout.beast.over
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.theme.Spacing

/**
 * Pure helper: unique BCP-47 tags from a voice list, sorted by display name. JVM-testable via
 * [languageTagsOf] with plain strings (the sheet maps `Voice.locale.toLanguageTag()` into it).
 */
internal fun languageTagsOf(voiceLocaleTags: List<String>): List<String> =
    voiceLocaleTags.filter { it.isNotBlank() }.distinct().sorted()

/**
 * Voice / language / speech-rate sheet (device-local, StretchSettingsStore). The voice list is
 * read from a short-lived TextToSpeech instance created only while the sheet is open and shut
 * down when it closes, so there is no idle TTS binding.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StretchSettingsSheet(
    visible: Boolean,
    settings: StretchSettings,
    onChange: ((StretchSettings) -> StretchSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    val context = LocalContext.current
    val accent = LocalAccent.current
    var voices by remember { mutableStateOf<List<Voice>?>(null) }
    var ttsFailed by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        var tts: TextToSpeech? = null
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                voices = runCatching { tts?.voices?.toList().orEmpty().filter { !it.features.contains("notInstalled") } }
                    .getOrDefault(emptyList())
                    .sortedBy { it.locale.displayName + it.name }
            } else ttsFailed = true
        }
        onDispose { runCatching { tts?.shutdown() } }
    }

    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = com.daybook.app.ui.workout.beast.LocalBeastSurface.current.cardBottom,
        shape = AppShapes.sheet,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screenH)
                .navigationBarsPadding()
        ) {
            Text("Stretch voice", style = androidx.compose.material3.MaterialTheme.typography.headlineSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold), color = com.daybook.app.ui.workout.beast.LocalBeastSurface.current.text)
            Spacer(Modifier.height(4.dp))
            Text(
                "Spoken stretch names use Android text-to-speech. Beeps follow media volume.",
                style = DaybookText.Caption, color = DaybookColors.TextMuted
            )
            Spacer(Modifier.height(16.dp))

            com.daybook.app.ui.workout.beast.BeastSectionLabel("Speech rate")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Slider(
                    value = settings.speechRate,
                    onValueChange = { v -> onChange { it.copy(speechRate = (Math.round(v * 20f) / 20f)) } },
                    valueRange = StretchSettings.MIN_RATE..StretchSettings.MAX_RATE,
                    modifier = Modifier.weight(1f)
                )
                Text("${"%.2f".format(settings.speechRate)}x", style = DaybookText.CardSubtitle, color = DaybookColors.TextPrimary)
            }
            Spacer(Modifier.height(8.dp))

            val list = voices
            when {
                ttsFailed || (list != null && list.isEmpty()) -> {
                    Text(
                        "No text-to-speech voice is installed. Routines still run with beeps and on-screen names.",
                        style = DaybookText.CardSubtitle, color = DaybookColors.Danger
                    )
                    Spacer(Modifier.height(8.dp))
                    GhostButton(
                        text = "Install voice data",
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                list == null -> Text("Loading voices...", style = DaybookText.Caption, color = DaybookColors.TextMuted)
                else -> {
                    com.daybook.app.ui.workout.beast.BeastSectionLabel("Language")
                    val tags = languageTagsOf(list.map { it.locale.toLanguageTag() })
                    ChoiceRow("Device default", settings.languageTag == null, accent) {
                        onChange { it.copy(languageTag = null, voiceName = null) }
                    }
                    tags.forEach { tag ->
                        ChoiceRow(java.util.Locale.forLanguageTag(tag).displayName, settings.languageTag == tag, accent) {
                            onChange { it.copy(languageTag = tag, voiceName = null) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    com.daybook.app.ui.workout.beast.BeastSectionLabel("Voice")
                    ChoiceRow("Engine default", settings.voiceName == null, accent) {
                        onChange { it.copy(voiceName = null) }
                    }
                    val shown = list.filter { settings.languageTag == null || it.locale.toLanguageTag() == settings.languageTag }
                    shown.forEach { v ->
                        ChoiceRow("${v.locale.displayName} · ${v.name}", settings.voiceName == v.name, accent) {
                            onChange { it.copy(voiceName = v.name, languageTag = v.locale.toLanguageTag()) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, accent: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    val ink = com.daybook.app.ui.workout.beast.readableOn(
        accent.copy(alpha = 0.18f).over(DaybookColors.Surface), accent, DaybookColors.TextPrimary
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .androidx_clip14()
            .background(if (selected) accent.copy(alpha = 0.18f) else androidx.compose.ui.graphics.Color.Transparent)
            .clickableImpl(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) { onClick() }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label, style = DaybookText.CardSubtitle,
            color = if (selected) ink else DaybookColors.TextPrimary, fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.ExtraBold else null,
            modifier = Modifier.weight(1f), maxLines = 2
        )
        if (selected) Text("Selected", style = DaybookText.Caption, color = ink)
    }
}

private fun Modifier.androidx_clip14(): Modifier =
    this.then(Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp)))
