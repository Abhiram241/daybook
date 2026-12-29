package com.daybook.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.daybook.app.data.ai.AiProviderId
import com.daybook.app.data.ai.AiProviderState
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.LocalAccent

/**
 * Shared AI provider dropdown. Lists EVERY provider (not only those with a saved key), each with
 * its model and a "Key set" / "No key" badge; a provider without a key shows an "Add key" shortcut
 * instead of being selectable. Stateless: the caller owns [selected].
 *
 * Wiring (ViewModel): inject `AiProviderChoice`, start with
 * `choice.resolve(feature, keyStore.states.value)`, call `choice.remember(feature, id)` in the
 * onSelect handler. Screen: `AiProviderPicker(states, selected, onSelect = vm::selectProvider,
 * onAddKey = onOpenAiProviders)`.
 */
@Composable
fun AiProviderPicker(
    states: Map<AiProviderId, AiProviderState>,
    selected: AiProviderId?,
    onSelect: (AiProviderId) -> Unit,
    onAddKey: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "AI provider",
    enabled: Boolean = true
) {
    var open by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    val sel = selected?.let { states[it] }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = DaybookText.Caption, color = DaybookColors.TextMuted)
        Box {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = DaybookColors.Surface,
                border = BorderStroke(1.dp, DaybookColors.Border),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .clickable(enabled = enabled, role = Role.DropdownList) { open = true }
                    .semantics { contentDescription = "$label: ${selected?.label ?: "none"}. Tap to change." }
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            selected?.label ?: "Choose a provider",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = DaybookColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            sel?.model?.takeIf { it.isNotBlank() } ?: selected?.let { "No model set" }.orEmpty(),
                            style = DaybookText.Caption, color = DaybookColors.TextMuted,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (selected != null) KeyBadge(sel?.hasKey == true)
                    Icon(com.daybook.app.ui.icons.ModeIcons.ChevronDown.current(), null, tint = DaybookColors.TextMuted, modifier = Modifier.padding(start = 6.dp))
                }
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                AiProviderId.entries.forEach { id ->
                    val st = states[id]
                    val has = st?.hasKey == true
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    id.label,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (id == selected) FontWeight.Bold else FontWeight.Normal
                                    ),
                                    color = if (id == selected) accent else DaybookColors.TextPrimary
                                )
                                Text(
                                    st?.model?.takeIf { it.isNotBlank() } ?: "No model set",
                                    style = DaybookText.Caption, color = DaybookColors.TextMuted
                                )
                            }
                        },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                KeyBadge(has)
                                if (!has) {
                                    Text(
                                        "Add key", style = DaybookText.Caption.copy(fontWeight = FontWeight.Bold), color = accent,
                                        modifier = Modifier.clickable { open = false; onAddKey() }.padding(4.dp)
                                    )
                                }
                            }
                        },
                        onClick = {
                            open = false
                            if (has) onSelect(id) else onAddKey()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyBadge(hasKey: Boolean) {
    val c = if (hasKey) DaybookColors.Success else DaybookColors.Warning
    Text(
        if (hasKey) "Key set" else "No key",
        style = DaybookText.Caption.copy(fontWeight = FontWeight.Bold), color = c,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}
