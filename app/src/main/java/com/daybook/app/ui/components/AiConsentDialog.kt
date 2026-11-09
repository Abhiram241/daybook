package com.daybook.app.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.daybook.app.ui.theme.DaybookColors

/** SEC-007: shared consent dialog shown once before any data is sent to a third-party AI provider. */
@Composable
fun AiConsentDialog(
    providerLabel: String?,
    onAccept: () -> Unit,
    onCancel: () -> Unit
) {
    val who = providerLabel ?: "your chosen AI provider"
    DaybookAlertDialog(
        onDismissRequest = onCancel,
        title = "Send data to $who?",
        text = {
            Text(
                "When you generate a summary or send a chat message, Daybook sends your logged " +
                    "data (workouts, health, intake, to-dos, and journal/notes, minus anything " +
                    "you excluded from AI) to $who using your own API key. The provider's terms " +
                    "and privacy policy apply. Nothing is sent until you generate or send.",
                style = MaterialTheme.typography.bodyMedium,
                color = DaybookColors.TextMuted
            )
        },
        confirmLabel = "I agree",
        onConfirm = onAccept,
        dismissLabel = "Cancel",
        onDismiss = onCancel,
        destructive = false
    )
}
