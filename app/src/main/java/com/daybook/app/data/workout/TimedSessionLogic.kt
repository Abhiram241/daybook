package com.daybook.app.data.workout

/**
 * Pure logic for timed (DURATION) workouts: live +/-10s clock adjustment, the whole-session
 * remaining-time estimate, and the exercise-list state. No Android, no clock reads (callers pass
 * `now`), so everything here is JVM-unit-testable (`TimedSessionLogicTest`).
 */

/** Step of the +/- buttons on a running clock (exercise or rest). */
const val TIMER_STEP_SECONDS = 10

/** Long-press step on the same buttons. */
const val TIMER_LONG_STEP_SECONDS = 30

/** Result of [adjustTimer]. [finished] is true when the new end is "now" (i.e. subtracted to zero). */
data class TimerAdjustment(val endsAtMillis: Long, val totalSeconds: Int, val finished: Boolean)

/**
 * Moves a running countdown's end time by [deltaSeconds] (negative subtracts). The end is clamped
 * to [nowMillis] so the remaining time is never negative; clamping to now means the timer is
 * finished and completes through its normal path. [totalSeconds] (the ring's denominator) follows
 * the delta so the arc stays sensible, never below the new remaining time and never negative.
 */
fun adjustTimer(endsAtMillis: Long, totalSeconds: Int, deltaSeconds: Int, nowMillis: Long): TimerAdjustment {
    val newEnds = (endsAtMillis + deltaSeconds * 1000L).coerceAtLeast(nowMillis)
    val remaining = remainingSecondsCeil(newEnds, nowMillis).toInt()
    val newTotal = (totalSeconds + deltaSeconds).coerceAtLeast(remaining).coerceAtLeast(0)
    return TimerAdjustment(newEnds, newTotal, finished = newEnds <= nowMillis)
}

/** Whole seconds left until [endsAtMillis], rounded up (so "0:01" shows until the very end), never negative. */
fun remainingSecondsCeil(endsAtMillis: Long, nowMillis: Long): Long =
    ((endsAtMillis - nowMillis + 999L) / 1000L).coerceAtLeast(0L)

/** Only DURATION blocks carry a per-set time target that can run as a countdown. */
fun isTimedTrackingMode(trackingMode: String): Boolean = trackingMode == "DURATION"

data class TimedSetPlan(val setId: String, val completed: Boolean, val targetSeconds: Int?)

data class TimedBlockPlan(
    val blockId: String,
    val trackingMode: String,
    val restSeconds: Int?,
    val sets: List<TimedSetPlan>
)

/**
 * Total time still needed for the session's timed work, in seconds:
 * - the running set contributes its live [runningRemainingSeconds] (so +/-10s is reflected);
 * - every other not-yet-done set of a DURATION block contributes its target; a set with no target
 *   (null or <= 0) contributes NOTHING, neither time nor rest (documented default: 0);
 * - the block's rest is planned after each counted set except the very last one in the session
 *   (no rest after the final set); a null/0 rest is 0;
 * - [restRemainingSeconds] (a rest currently counting down) is added while any timed work remains.
 * Non-DURATION blocks contribute nothing. Result is never negative.
 */
fun remainingSessionSeconds(
    blocks: List<TimedBlockPlan>,
    runningSetId: String?,
    runningRemainingSeconds: Long,
    restRemainingSeconds: Long?
): Long {
    var work = 0L
    var rests = 0L
    var count = 0
    var lastRest = 0L
    for (block in blocks) {
        if (!isTimedTrackingMode(block.trackingMode)) continue
        val rest = (block.restSeconds ?: 0).coerceAtLeast(0).toLong()
        for (set in block.sets) {
            if (set.completed) continue
            val seconds = if (set.setId == runningSetId) {
                runningRemainingSeconds.coerceAtLeast(0L)
            } else {
                (set.targetSeconds ?: 0).coerceAtLeast(0).toLong()
            }
            if (seconds <= 0L && set.setId != runningSetId) continue
            work += seconds
            rests += rest
            lastRest = rest
            count++
        }
    }
    if (count == 0) return 0L
    val total = work + (rests - lastRest) + (restRemainingSeconds ?: 0L).coerceAtLeast(0L)
    return total.coerceAtLeast(0L)
}

/** True when the session has any DURATION block (decides whether the remaining-time strip shows). */
fun hasTimedBlocks(blocks: List<TimedBlockPlan>): Boolean = blocks.any { isTimedTrackingMode(it.trackingMode) }

enum class ExerciseProgress { DONE, CURRENT, UPCOMING }

/**
 * Exercise-list state per block, in order. DONE = has sets and all are completed. CURRENT = the
 * block holding the running set ([runningIndex]) or, with nothing running, the first block that is
 * not done. Everything else is UPCOMING.
 */
fun exerciseProgress(setCompletions: List<List<Boolean>>, runningIndex: Int?): List<ExerciseProgress> {
    val done = setCompletions.map { it.isNotEmpty() && it.all { c -> c } }
    val current = runningIndex?.takeIf { it in done.indices } ?: done.indexOfFirst { !it }
    return done.mapIndexed { i, d ->
        when {
            d && i != current -> ExerciseProgress.DONE
            i == current -> ExerciseProgress.CURRENT
            else -> ExerciseProgress.UPCOMING
        }
    }
}

/** Short target label for the exercise list: "3 × 30s" (DURATION, equal targets), "3 sets", "No sets". */
fun exerciseTargetLabel(trackingMode: String, setTargets: List<Int?>): String {
    if (setTargets.isEmpty()) return "No sets"
    if (isTimedTrackingMode(trackingMode)) {
        val distinct = setTargets.filterNotNull().filter { it > 0 }.distinct()
        if (distinct.size == 1 && setTargets.all { it == distinct[0] }) {
            return "${setTargets.size} × ${distinct[0]}s"
        }
    }
    return if (setTargets.size == 1) "1 set" else "${setTargets.size} sets"
}
