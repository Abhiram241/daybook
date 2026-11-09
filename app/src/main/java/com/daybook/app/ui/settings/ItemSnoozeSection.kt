package com.daybook.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daybook.app.ui.components.DaybookAlertDialog
import com.daybook.app.ui.components.FormGroup
import com.daybook.app.ui.components.SectionHeader
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.Spacing
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val endFormatter: DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)

/** "Snooze one reminder": silence a single habit or food/med reminder for 1 to 30 days. */
@Composable
fun ItemSnoozeSection(viewModel: ItemSnoozeViewModel = hiltViewModel()) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<SnoozeRow?>(null) }

    Spacer(Modifier.height(Spacing.listGap))
    SectionHeader("Snooze one reminder")
    FormGroup(title = null) {
        Text(
            "Pause a single reminder for 1 to 30 days. Everything else keeps its schedule. " +
                "Reminders during the snooze are recorded as skipped.",
            style = DaybookText.Caption,
            color = DaybookColors.TextMuted,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )
        if (rows.isEmpty()) {
            Text(
                "No reminders yet.",
                style = DaybookText.Caption,
                color = DaybookColors.TextMuted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(row.label, style = DaybookText.CardTitle, color = DaybookColors.TextPrimary, maxLines = 1)
                    if (row.untilEpoch > 0L) {
                        val end = Instant.ofEpochMilli(row.untilEpoch).atZone(ZoneId.systemDefault())
                        Text(
                            "Snoozed until ${endFormatter.format(end)}",
                            style = DaybookText.Caption,
                            color = DaybookColors.TextMuted
                        )
                    }
                }
                if (row.untilEpoch > 0L) {
                    TextButton(onClick = { viewModel.end(row) }) { Text("End snooze") }
                } else {
                    TextButton(onClick = { editing = row }) { Text("Snooze") }
                }
            }
        }
    }

    editing?.let { row ->
        var days by rememberSaveable(row.id) { mutableFloatStateOf(7f) }
        val d = days.toInt()
        DaybookAlertDialog(
            onDismissRequest = { editing = null },
            title = "Snooze ${row.label}",
            text = {
                Column {
                    Text(
                        "$d ${if (d == 1) "day" else "days"}",
                        style = DaybookText.CardTitle,
                        color = DaybookColors.TextPrimary
                    )
                    Slider(
                        value = days,
                        onValueChange = { days = it },
                        valueRange = 1f..30f,
                        steps = 28
                    )
                    Text(
                        "Only this reminder is paused.",
                        style = DaybookText.Caption,
                        color = DaybookColors.TextMuted
                    )
                }
            },
            confirmLabel = "Start snooze",
            onConfirm = { viewModel.start(row, d); editing = null },
            dismissLabel = "Cancel",
            onDismiss = { editing = null }
        )
    }
}
