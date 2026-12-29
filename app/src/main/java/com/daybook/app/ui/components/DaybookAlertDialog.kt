package com.daybook.app.ui.components

import com.daybook.app.ui.theme.sheetColor
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.daybook.app.ui.theme.AppShapes
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.LocalAccent

/**
 * v0.5.3 Phase 0 (§2.10 / backlog #15) — the shared confirm/alert wrapper. `containerColor =
 * Surface`, `shape = AppShapes.dialog`, title on [DaybookText.DialogTitle], text-button content
 * colour = accent (or [DaybookColors.Danger] when [destructive]). Phase 4 re-points
 * `ConfirmDeleteDialog`, MainActivity's rationale + exact-alarm dialogs, `ConflictDialog`,
 * `DeleteAccountDialog` and `PinDialog` onto it.
 *
 * UX overhaul item 2 — [textContentColor] defaults to full-contrast [DaybookColors.TextPrimary]
 * (not M3's low-contrast `onSurfaceVariant`); `tonalElevation = 0.dp` so no elevated tonal wash
 * sits behind the app's own painted [DaybookColors.Surface]. Both are theme-aware once item 4
 * routes `DaybookColors` through `LocalDaybookColors`.
 */
@Composable
fun DaybookAlertDialog(
    onDismissRequest: () -> Unit,
    title: String,
    text: @Composable () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String? = null,
    onDismiss: (() -> Unit)? = null,
    destructive: Boolean = false,
    textContentColor: Color = DaybookColors.TextPrimary
) {
    val confirmColor = if (destructive) DaybookColors.Danger else com.daybook.app.ui.theme.T.accentText
    AlertDialog(
        onDismissRequest = onDismissRequest,
        containerColor = com.daybook.app.ui.theme.glassFill(com.daybook.app.ui.theme.T.sheetColor, com.daybook.app.ui.theme.GlassArea.Sheets, blurred = com.daybook.app.ui.theme.GlassBlurSupported),
        tonalElevation = 0.dp,
        textContentColor = textContentColor,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
        title = { Text(title, style = DaybookText.DialogTitle, color = DaybookColors.TextPrimary) },
        text = { com.daybook.app.ui.theme.GlassWindowBlur(); text() },
        confirmButton = {
            // Filled pill confirm: accent (or danger) fill, on-colour label.
            androidx.compose.material3.Button(
                onClick = onConfirm,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = if (destructive) DaybookColors.Danger else com.daybook.app.ui.theme.T.accent,
                    contentColor = if (destructive) com.daybook.app.ui.theme.onAccentInk(DaybookColors.Danger) else com.daybook.app.ui.theme.T.onAccent
                ),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 22.dp, vertical = 10.dp)
            ) { Text(confirmLabel, style = androidx.compose.material3.MaterialTheme.typography.labelLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)) }
        },
        dismissButton = dismissLabel?.let { label ->
            {
                androidx.compose.material3.FilledTonalButton(
                    onClick = { (onDismiss ?: onDismissRequest)() },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                    colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                        containerColor = DaybookColors.SurfaceElevated,
                        contentColor = DaybookColors.TextPrimary
                    ),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 22.dp, vertical = 10.dp)
                ) { Text(label, style = androidx.compose.material3.MaterialTheme.typography.labelLarge) }
            }
        }
    )
}
