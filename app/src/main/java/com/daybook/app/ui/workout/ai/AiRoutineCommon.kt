package com.daybook.app.ui.workout.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.daybook.app.data.ai.AiProviderId
import com.daybook.app.ui.components.GhostButton
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.workout.beast.BeastAccentCard
import com.daybook.app.ui.workout.beast.BeastChip
import com.daybook.app.ui.workout.beast.BeastChipBar
import com.daybook.app.ui.workout.beast.BeastTints

/** Wrapping row of selectable chips. Multi-select is up to the caller via [selected]/[onToggle]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ChipFlow(
    options: List<Pair<T, String>>,
    selected: (T) -> Boolean,
    onToggle: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (k, label) -> BeastChip(label = label, selected = selected(k), onClick = { onToggle(k) }) }
    }
}

/** Shared AI provider picker: lists ALL providers with model + key badge. */
@Composable
fun ProviderDropdown(
    states: Map<AiProviderId, com.daybook.app.data.ai.AiProviderState>,
    selected: AiProviderId?,
    onSelect: (AiProviderId) -> Unit,
    onOpenAiProviders: () -> Unit
) {
    com.daybook.app.ui.components.AiProviderPicker(states, selected, onSelect, onOpenAiProviders)
}

/** Provider chips + model line (or a hint to set one). */
@Composable
fun ProviderPicker(
    providers: List<AiProviderId>,
    selected: AiProviderId?,
    model: String,
    onSelect: (AiProviderId) -> Unit,
    onOpenAiProviders: () -> Unit
) {
    Column {
        Text("Provider", style = DaybookText.CardTitle, color = DaybookColors.TextPrimary)
        Spacer(Modifier.height(6.dp))
        if (providers.size > 1) {
            BeastChipBar(options = providers.map { it to it.label.substringBefore(" (") }, selectedKey = selected, onSelect = onSelect)
            Spacer(Modifier.height(6.dp))
        }
        if (model.isBlank()) {
            Text("No model is set for this provider.", style = DaybookText.Caption, color = DaybookColors.Danger)
            TextButton(onClick = onOpenAiProviders) { Text("Set a model in Settings") }
        } else {
            Text(
                (selected?.label?.substringBefore(" (")?.plus(" - ") ?: "") + model,
                style = DaybookText.Caption, color = DaybookColors.TextMuted
            )
        }
    }
}

@Composable
fun PrivacyNote(providerLabel: String?, acknowledged: Boolean, onAck: () -> Unit, what: String) {
    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(!acknowledged) }
    BeastAccentCard(hue = BeastTints.SlateBlue.accent, modifier = Modifier.fillMaxWidth(), onClick = { open = !open }, contentPadding = 14.dp) {
        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Info, null, Modifier.padding(end = 10.dp))
            Text(
                if (acknowledged) "Sent to ${providerLabel ?: "your AI provider"} with your key" else "Privacy: tap to read, then accept",
                Modifier.weight(1f), style = DaybookText.CardSubtitle
            )
        }
        androidx.compose.animation.AnimatedVisibility(visible = open || !acknowledged) {
            Column {
                Spacer(Modifier.height(6.dp))
                Text(
                    "$what and the names of exercises in your library are sent to ${providerLabel ?: "your AI provider"} " +
                        "using your own API key. Nothing else leaves your device.",
                    style = DaybookText.Caption, color = DaybookColors.TextMuted
                )
                if (!acknowledged) {
                    Spacer(Modifier.height(8.dp))
                    GhostButton(text = "Got it", onClick = onAck, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
