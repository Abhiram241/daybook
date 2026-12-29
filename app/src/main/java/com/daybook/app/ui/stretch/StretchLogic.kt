package com.daybook.app.ui.stretch

import com.daybook.app.data.StretchRoutineDetail
import com.daybook.app.stretch.StretchLimits
import com.daybook.app.stretch.engine.PausedKind
import com.daybook.app.stretch.engine.Phase
import com.daybook.app.stretch.engine.RoutinePlan
import com.daybook.app.stretch.engine.StretchState
import com.daybook.app.stretch.engine.StretchStep

/** Pure helpers for the Stretches UI (no Android, no Compose), JVM-tested. */
object StretchLogic {

    /**
     * Parses a duration typed as plain seconds (`45`) or `mm:ss` (`1:30`, `0:05`).
     * Returns seconds within [StretchLimits] or null when invalid (blank, junk, seconds > 59 in
     * mm:ss form, outside 1..3600).
     */
    fun parseDuration(raw: String): Int? {
        val t = raw.trim()
        if (t.isEmpty()) return null
        val total: Long = if (':' in t) {
            val parts = t.split(':')
            if (parts.size != 2) return null
            val (m, s) = parts
            // Seconds must be exactly two digits: "1:5" is ambiguous (1:05 or 1:50), so reject it.
            if (m.isEmpty() || s.length != 2 || m.length > 4) return null
            if (!m.all { it in '0'..'9' } || !s.all { it in '0'..'9' }) return null
            val sec = s.toInt()
            if (sec > 59) return null
            m.toLong() * 60 + sec
        } else {
            if (!t.all { it in '0'..'9' } || t.length > 5) return null
            t.toLong()
        }
        val ok = total in StretchLimits.MIN_DURATION_SECONDS.toLong()..StretchLimits.MAX_DURATION_SECONDS.toLong()
        return if (ok) total.toInt() else null
    }

    /** Parses prep seconds (digits only, 0..MAX_PREP). Null when invalid. */
    fun parsePrep(raw: String): Int? {
        val t = raw.trim()
        if (t.isEmpty() || t.length > 4 || !t.all { it in '0'..'9' }) return null
        return t.toInt().takeIf { it in 0..StretchLimits.MAX_PREP_SECONDS }
    }

    /** `m:ss` clock for countdowns and durations (`0:05`, `1:30`, `60:00`). */
    fun formatClock(totalSeconds: Int): String {
        val s = totalSeconds.coerceAtLeast(0)
        return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
    }

    /** Human label for a duration: `45 s`, `1:30`. */
    fun formatDurationLabel(seconds: Int): String = if (seconds < 60) "$seconds s" else formatClock(seconds)

    /** Seed text for the duration field when editing an existing value. */
    fun durationFieldText(seconds: Int): String = if (seconds < 60) seconds.toString() else formatClock(seconds)

    sealed interface StretchFormError {
        data object NameBlank : StretchFormError
        data object DurationInvalid : StretchFormError
    }

    data class StretchFormResult(
        val name: String,
        val durationSec: Int,
        val repeats: String?,
        val notes: String?,
    )

    /** Validates the stretch form; returns the clean values or the first error. */
    fun validateStretch(
        name: String, durationText: String, repeats: String, notes: String,
    ): Pair<StretchFormResult?, StretchFormError?> {
        if (name.isBlank()) return null to StretchFormError.NameBlank
        val d = parseDuration(durationText) ?: return null to StretchFormError.DurationInvalid
        return StretchFormResult(
            name = name.trim().take(StretchLimits.NAME_MAX),
            durationSec = d,
            repeats = repeats.trim().take(StretchLimits.REPEATS_MAX).ifEmpty { null },
            notes = notes.trim().take(StretchLimits.NOTES_MAX).ifEmpty { null },
        ) to null
    }

    /** Moves the item at [from] to [to]; out-of-range or no-op returns the same list. */
    fun <T> moved(list: List<T>, from: Int, to: Int): List<T> {
        if (from !in list.indices || to !in list.indices || from == to) return list
        val m = list.toMutableList()
        m.add(to, m.removeAt(from))
        return m
    }

    /**
     * Builds the engine plan from a stored routine. Slots whose stretch is missing are skipped
     * (dangling-safe). Null when nothing is playable. Prep: per-item override, else routine default.
     */
    fun buildPlan(detail: StretchRoutineDetail, runId: String): RoutinePlan? {
        val steps = detail.slots.mapNotNull { slot ->
            val s = slot.stretch ?: return@mapNotNull null
            StretchStep(
                id = s.id, name = s.name, durationSec = s.durationSeconds,
                prepSec = slot.prepSeconds(detail.routine),
                repeatsLabel = s.repeats, notes = s.notes,
            )
        }
        if (steps.isEmpty()) return null
        return RoutinePlan(runId = runId, routineId = detail.routine.id, routineName = detail.routine.name, steps = steps)
    }

    enum class RunnerPhase { SPEAKING, PREP, GO }

    /** What the runner shows right now. [countdownSec] is whole seconds, rounded up. */
    data class RunnerDisplay(val phase: RunnerPhase, val countdownSec: Int, val paused: Boolean)

    fun display(state: StretchState.Active, nowMs: Long): RunnerDisplay {
        fun ceilSec(ms: Long) = ((ms.coerceAtLeast(0) + 999) / 1000).toInt()
        return when (val p = state.phase) {
            is Phase.Speaking -> RunnerDisplay(RunnerPhase.SPEAKING, state.step.durationSec, false)
            is Phase.Prep -> RunnerDisplay(RunnerPhase.PREP, ceilSec(p.endsAtMs - nowMs), false)
            is Phase.Timer -> RunnerDisplay(RunnerPhase.GO, ceilSec(p.endsAtMs - nowMs), false)
            is Phase.Paused -> when (p.kind) {
                PausedKind.SPEAKING -> RunnerDisplay(RunnerPhase.SPEAKING, state.step.durationSec, true)
                PausedKind.PREP -> RunnerDisplay(RunnerPhase.PREP, ceilSec(p.remainingMs), true)
                PausedKind.TIMER -> RunnerDisplay(RunnerPhase.GO, ceilSec(p.remainingMs), true)
            }
        }
    }

    /** Next stretch name for the "Up next" line; null on the last stretch. */
    fun upNext(state: StretchState.Active): String? = state.plan.steps.getOrNull(state.index + 1)?.name

    /** Elapsed active time label for the completion screen. */
    fun formatActive(activeMs: Long): String {
        val s = (activeMs / 1000).toInt()
        return if (s < 60) "$s s" else "${s / 60} min ${s % 60} s"
    }

    // ---- whole-routine progress (view only; pure) ------------------------------------------

    private fun ceilSec(ms: Long) = ((ms.coerceAtLeast(0) + 999) / 1000).toInt()

    /** Seconds one step takes start to finish: its prep wait plus its timer. */
    fun stepTotalSec(step: StretchStep): Int = step.prepSec + step.durationSec

    /** Seconds still to run on the CURRENT step (speech time is not counted; it is unpredictable). */
    fun currentStepRemainingSec(state: StretchState.Active, nowMs: Long): Int {
        val step = state.step
        return when (val p = state.phase) {
            is Phase.Speaking -> stepTotalSec(step)
            is Phase.Prep -> ceilSec(p.endsAtMs - nowMs) + step.durationSec
            is Phase.Timer -> ceilSec(p.endsAtMs - nowMs)
            is Phase.Paused -> when (p.kind) {
                PausedKind.SPEAKING -> stepTotalSec(step)
                PausedKind.PREP -> ceilSec(p.remainingMs) + step.durationSec
                PausedKind.TIMER -> ceilSec(p.remainingMs)
            }
        }
    }

    /** Whole-routine time left: current step's remainder plus every later step in full. */
    fun routineRemainingSec(state: StretchState.Active, nowMs: Long): Int =
        currentStepRemainingSec(state, nowMs) +
            state.plan.steps.drop(state.index + 1).sumOf { stepTotalSec(it) }

    /** Whole-routine planned time (prep + timer of every step). */
    fun routineTotalSec(plan: RoutinePlan): Int = plan.steps.sumOf { stepTotalSec(it) }

    /** 0f..1f share of the routine's planned time already behind us. */
    fun routineProgress(state: StretchState.Active, nowMs: Long): Float {
        val total = routineTotalSec(state.plan)
        if (total <= 0) return 0f
        return (1f - routineRemainingSec(state, nowMs).toFloat() / total).coerceIn(0f, 1f)
    }

    enum class RowStatus { DONE, SKIPPED, CURRENT, UPCOMING }

    /** One line of the all-stretches list. [countdownSec] is set only on the CURRENT row. */
    data class StepRow(
        val name: String,
        val durationSec: Int,
        val status: RowStatus,
        val countdownSec: Int? = null,
    )

    fun stepRows(state: StretchState.Active, nowMs: Long): List<StepRow> =
        state.plan.steps.mapIndexed { i, st ->
            when {
                i == state.index -> StepRow(st.name, st.durationSec, RowStatus.CURRENT, display(state, nowMs).countdownSec)
                i in state.completedSteps -> StepRow(st.name, st.durationSec, RowStatus.DONE)
                i < state.index -> StepRow(st.name, st.durationSec, RowStatus.SKIPPED)
                else -> StepRow(st.name, st.durationSec, RowStatus.UPCOMING)
            }
        }
}
