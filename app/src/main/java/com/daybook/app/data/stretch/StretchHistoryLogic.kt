package com.daybook.app.data.stretch

import com.daybook.app.data.model.StretchRun
import com.daybook.app.stretch.engine.RunResult
import com.daybook.app.stretch.engine.RunStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * S6: pure helpers for stretch History rows, the daily report and the Room sink. No Android types
 * so all of it is JVM-testable.
 */

/** Runs shorter than this many active seconds are never recorded (plan: nothing under 10 s). */
const val STRETCH_MIN_RECORD_SECONDS = 10

/** Maps an engine [RunResult] to the Room row. Idempotent: the id is the run id. */
fun RunResult.toStretchRun(nowMs: Long, zone: ZoneId): StretchRun {
    val ended = nowMs
    val started = nowMs - activeMs.coerceAtLeast(0L)
    return StretchRun(
        id = runId,
        localDate = Instant.ofEpochMilli(ended).atZone(zone).toLocalDate().toString(),
        startedAt = started,
        endedAt = ended,
        routineId = routineId,
        routineName = routineName,
        status = if (status == RunStatus.COMPLETED) StretchRun.STATUS_COMPLETED else StretchRun.STATUS_PARTIAL,
        totalStretches = total,
        completedStretches = completed.coerceIn(0, total.coerceAtLeast(0)),
        plannedSeconds = plannedSeconds,
        activeSeconds = (activeMs / 1000L).toInt().coerceAtLeast(0),
        createdAt = nowMs
    )
}

/** True when the result should be written: COMPLETED or PARTIAL with at least 10 s active (floor applies to every result). */
fun RunResult.shouldRecord(): Boolean =
    (status == RunStatus.COMPLETED || status == RunStatus.PARTIAL) && activeMs >= STRETCH_MIN_RECORD_SECONDS * 1000L

fun StretchRun.isCompleted(): Boolean = status == StretchRun.STATUS_COMPLETED

fun stretchStatusLabel(run: StretchRun): String = if (run.isCompleted()) "Completed" else "Partly completed"

/** "45 s", "5 min", "12 min 30 s". */
fun formatStretchElapsed(activeSeconds: Int): String {
    val s = activeSeconds.coerceAtLeast(0)
    if (s < 60) return "$s s"
    val m = s / 60
    val r = s % 60
    return if (r == 0) "$m min" else "$m min $r s"
}

/** "3/5 stretches" */
fun stretchProgressLabel(run: StretchRun): String = "${run.completedStretches}/${run.totalStretches} stretches"

/** One History row subtitle: "Completed · 5 min · 3/3 stretches". */
fun stretchRunSummaryLine(run: StretchRun): String =
    listOf(stretchStatusLabel(run), formatStretchElapsed(run.activeSeconds), stretchProgressLabel(run))
        .joinToString(" · ")

fun stretchRunTitle(run: StretchRun): String = run.routineName.trim().ifBlank { "Stretching" }

/**
 * Merges the date-bucket labels of workouts and stretch runs into one newest-first order. Each
 * input is (label, newest local date in that bucket); a label present in both keeps the later date.
 * Date buckets are contiguous ranges, so sorting by newest date reproduces the right order.
 */
fun mergeSectionLabels(workout: List<Pair<String, String>>, stretch: List<Pair<String, String>>): List<String> {
    val newest = LinkedHashMap<String, String>()
    (workout + stretch).forEach { (label, date) ->
        val prev = newest[label]
        if (prev == null || date > prev) newest[label] = date
    }
    return newest.entries.sortedByDescending { it.value }.map { it.key }
}

// ------------------------------------------------------------------ daily report

/** What the daily report / AI prompt knows about a run. Deliberately NO notes or ids. */
data class StretchRunSummary(
    val routineName: String,
    val completed: Boolean,
    val activeMinutes: Int,
    val completedStretches: Int,
    val totalStretches: Int
)

fun StretchRun.toReportSummary(): StretchRunSummary = StretchRunSummary(
    routineName = stretchRunTitle(this),
    completed = isCompleted(),
    activeMinutes = (activeSeconds / 60).coerceAtLeast(if (activeSeconds > 0) 1 else 0),
    completedStretches = completedStretches,
    totalStretches = totalStretches
)

/** Routine name safe for one prompt line: control chars and line breaks become spaces, capped at 80. */
fun sanitizeForPrompt(raw: String): String =
    raw.map { if (it.isISOControl() || it == '\u2028' || it == '\u2029') ' ' else it }
        .joinToString("").replace(Regex("\\s+"), " ").trim().take(80)

/** Prompt line for one run (no trailing newline). */
fun StretchRunSummary.promptLine(): String =
    "- Stretching: ${sanitizeForPrompt(routineName).ifBlank { "Stretching" }}, ${if (completed) "completed" else "partly completed"}, " +
        "$activeMinutes min, $completedStretches of $totalStretches stretches"

fun List<StretchRun>.forDate(date: LocalDate): List<StretchRun> =
    filter { it.localDate == date.toString() }.sortedBy { it.startedAt }
