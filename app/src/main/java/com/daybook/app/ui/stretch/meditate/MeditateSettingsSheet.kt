package com.daybook.app.ui.stretch.meditate

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daybook.app.ui.theme.AppShapes
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.theme.Spacing
import com.daybook.app.ui.workout.beast.BeastSectionLabel
import com.daybook.app.ui.workout.beast.LocalBeastSurface

/** End-tone sheet: tone picker (built-in / ringtone / file) with preview, fade-in, volume cap, repeats, vibration. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeditateSettingsSheet(visible: Boolean, viewModel: MeditateViewModel, onDismiss: () -> Unit) {
    if (!visible) return
    val context = LocalContext.current
    val s by viewModel.settings.collectAsStateWithLifecycle()
    val previewing by viewModel.previewing.collectAsStateWithLifecycle()
    val surf = LocalBeastSurface.current
    val accent = LocalAccent.current

    val ringtoneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        @Suppress("DEPRECATION")
        val uri = r.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI) ?: return@rememberLauncherForActivityResult
        val title = runCatching { RingtoneManager.getRingtone(context, uri)?.getTitle(context) }.getOrNull() ?: "Phone sound"
        viewModel.update { it.copy(toneSource = "ringtone:$uri", toneLabel = title) }
    }
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val name = runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (c.moveToFirst() && i >= 0) c.getString(i) else null
            }
        }.getOrNull() ?: "Custom file"
        viewModel.update { it.copy(toneSource = "file:$uri", toneLabel = name) }
    }

    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { viewModel.stopPreview(); onDismiss() },
        sheetState = state,
        containerColor = surf.cardBottom,
        shape = AppShapes.sheet,
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 640.dp).verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screenH).navigationBarsPadding()
        ) {
            Text("End tone", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold), color = surf.text)
            Text(
                "Starts almost silent and swells smoothly. It never begins at full volume.",
                style = DaybookText.Caption, color = surf.muted
            )
            Spacer(Modifier.height(16.dp))

            BeastSectionLabel("Tone")
            MeditateTones.ALL.forEach { t ->
                val src = "builtin:${t.id}"
                ToneRow(t.label, t.blurb, s.toneSource == src, previewing == src,
                    onSelect = { viewModel.update { it.copy(toneSource = src, toneLabel = t.label) } },
                    onPreview = { viewModel.togglePreview(src) })
            }
            val isRing = s.toneSource.startsWith("ringtone:")
            val isFile = s.toneSource.startsWith("file:")
            ToneRow(
                "Phone sound…", if (isRing) s.toneLabel else "Pick a ringtone or notification sound",
                isRing, previewing == s.toneSource && isRing,
                onSelect = {
                    val i = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "End tone")
                    if (isRing) i.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(s.toneSource.removePrefix("ringtone:")))
                    runCatching { ringtoneLauncher.launch(i) }
                },
                onPreview = if (isRing) ({ viewModel.togglePreview(s.toneSource) }) else null,
            )
            ToneRow(
                "Custom file…", if (isFile) s.toneLabel else "Choose an audio file",
                isFile, previewing == s.toneSource && isFile,
                onSelect = { runCatching { fileLauncher.launch(arrayOf("audio/*")) } },
                onPreview = if (isFile) ({ viewModel.togglePreview(s.toneSource) }) else null,
            )

            Spacer(Modifier.height(16.dp))
            BeastSectionLabel("Loudness")
            SliderRow("Volume cap", "${s.volumePercent}%", s.volumePercent.toFloat(), 5f..100f) { v ->
                viewModel.update { it.copy(volumePercent = v.toInt()) }
            }
            SliderRow("Fade-in", "${s.fadeSeconds} s", s.fadeSeconds.toFloat(), MeditateLogic.MIN_FADE_SEC.toFloat()..MeditateLogic.MAX_FADE_SEC.toFloat()) { v ->
                viewModel.update { it.copy(fadeSeconds = v.toInt()) }
            }
            Text(
                "Volume is relative to your phone's ${if (s.playInSilent) "alarm" else "media"} volume.",
                style = DaybookText.Caption, color = surf.faint
            )

            Spacer(Modifier.height(16.dp))
            BeastSectionLabel("Playback")
            ChipsRow("Repeat", listOf(1, 2, 3, 4, 5), s.repeatCount, { "${it}x" }) { v -> viewModel.update { it.copy(repeatCount = v) } }
            if (s.repeatCount > 1) {
                SliderRow("Gap between repeats", "${s.repeatGapSeconds} s", s.repeatGapSeconds.toFloat(), 1f..60f) { v ->
                    viewModel.update { it.copy(repeatGapSeconds = v.toInt()) }
                }
            }
            SliderRow("Auto-stop after", "${s.autoStopSeconds} s", s.autoStopSeconds.toFloat(), 10f..300f) { v ->
                viewModel.update { it.copy(autoStopSeconds = v.toInt()) }
            }
            ToggleRow("Gentle vibration", "A soft pulse that grows with the tone", s.vibrate) { v -> viewModel.update { it.copy(vibrate = v) } }
            ToggleRow("Play even in silent mode", "Uses the alarm volume. Off respects Do Not Disturb.", s.playInSilent) { v ->
                viewModel.update { it.copy(playInSilent = v) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SliderRow(title: String, value: String, v: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    val surf = LocalBeastSurface.current
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = DaybookText.CardSubtitle, color = surf.text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(value, style = DaybookText.CardSubtitle, color = surf.muted)
        }
        Slider(value = v, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun ToneRow(
    title: String, subtitle: String, selected: Boolean, previewing: Boolean,
    onSelect: () -> Unit, onPreview: (() -> Unit)?,
) {
    val surf = LocalBeastSurface.current
    val accent = LocalAccent.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(AppShapes.card)
            .background(if (selected) accent.copy(alpha = 0.18f) else Color.Transparent)
            .clickable { onSelect() }.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = DaybookText.CardSubtitle, color = surf.text, fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold, maxLines = 1)
            Text(subtitle, style = DaybookText.Caption, color = surf.muted, maxLines = 1)
        }
        if (onPreview != null) {
            Text(
                if (previewing) "Stop" else "Preview", style = DaybookText.CardSubtitle, color = accent, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(AppShapes.pill).clickable { onPreview() }.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}
