package com.daybook.app.ui.theme

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.daybook.app.ui.components.GhostButton
import com.daybook.app.ui.components.PrimaryButton
import com.daybook.app.ui.components.ThemePicker

/**
 * The one-time "Pick a look" sheet for users who haven't seen it (tube's theme picker).
 *
 * The caller (MainActivity) persists `theme_onboarding_seen = true` BEFORE composing this, so no
 * path out of the sheet needs to write it again and process death mid-sheet cannot re-show it.
 * [onApply] receives the chosen theme; [onDismiss] covers Skip, swipe-down, scrim tap and back
 * and changes nothing (the user stays on the default theme).
 *
 * Picking a card only highlights it (previews are the cards' own colours); the theme is written
 * on Apply.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeOnboardingSheet(
    onApply: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var choice by remember { mutableStateOf<String?>(null) }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = DaybookColors.Bg
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = Spacing.screenH)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Pick a look", style = androidx.compose.material3.MaterialTheme.typography.headlineSmall, color = DaybookColors.TextPrimary)
            Text(
                "Choose a theme for Daybook: a style and its colours. You can change it any time in Settings > Appearance.",
                style = DaybookText.CardSubtitle,
                color = DaybookColors.TextMuted
            )
            ThemePicker(
                selected = choice,
                onSelectTheme = { choice = it },
                mode = AppMode.Daybook
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GhostButton(text = "Skip", onClick = onDismiss, modifier = Modifier.weight(1f))
                PrimaryButton(
                    text = "Apply",
                    onClick = { choice?.let(onApply) },
                    enabled = choice != null,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
