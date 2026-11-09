package com.daybook.app.stretch.engine

/**
 * Pure input and state types for the stretch routine engine. No Room, no Android.
 * All times are monotonic milliseconds supplied by the driver (never wall clock).
 */

/** One stretch to play. [prepSec] is already resolved (per-stretch override or routine default). */
data class StretchStep(
    val id: String,
    val name: String,
    val durationSec: Int,
    val prepSec: Int,
    val repeatsLabel: String? = null,
    val notes: String? = null,
)

/** A routine ready to run. [runId] is generated at start and makes the history insert idempotent. */
data class RoutinePlan(
    val runId: String,
    val routineId: String?,
    val routineName: String,
    val steps: List<StretchStep>,
)

/** Per-stretch override wins over the routine default. */
fun resolvePrepSec(routineDefaultSec: Int, overrideSec: Int?): Int = overrideSec ?: routineDefaultSec

enum class PauseReason { USER, AUDIO_TRANSIENT, AUDIO_LOST, CALL, NOISY }

enum class RunStatus { COMPLETED, PARTIAL, DISCARDED }

enum class BeepKind { START, COUNT, LAST }

enum class PausedKind { SPEAKING, PREP, TIMER }

sealed interface Phase {
    /** Waiting for speech to end; the watchdog forces done at [sinceMs] + 8 s. [token] tags the utterance. */
    data class Speaking(val sinceMs: Long, val token: Int) : Phase
    data class Prep(val endsAtMs: Long) : Phase
    /** [lastBeepRemaining] = the countdown second already beeped (Int.MAX_VALUE = none yet). */
    data class Timer(val endsAtMs: Long, val lastBeepRemaining: Int) : Phase
    /** Frozen phase: remaining time is stored instead of a deadline. */
    data class Paused(
        val kind: PausedKind,
        val remainingMs: Long,
        val lastBeepRemaining: Int,
        val reason: PauseReason,
    ) : Phase
}

sealed interface StretchState {
    data object Idle : StretchState

    data class Active(
        val plan: RoutinePlan,
        val index: Int,
        val phase: Phase,
        val startedAtMs: Long,
        /** Last instant [activeMs] was settled. */
        val lastActiveAtMs: Long,
        /** Active (not paused) milliseconds so far, settled at lastActiveAtMs. */
        val activeMs: Long,
        val completedSteps: Set<Int> = emptySet(),
        val ttsUnavailable: Boolean = false,
        val speechToken: Int = 0,
    ) : StretchState {
        val step: StretchStep get() = plan.steps[index]
        val pausedBy: PauseReason? get() = (phase as? Phase.Paused)?.reason
        val completed: Int get() = completedSteps.size
    }

    data class Finished(
        val plan: RoutinePlan,
        val status: RunStatus,
        val activeMs: Long,
        val completed: Int,
        val total: Int,
    ) : StretchState
}

sealed interface StretchEvent {
    data class Start(val plan: RoutinePlan, val ttsUnavailable: Boolean = false) : StretchEvent
    /** Deadline reached (or a spurious wake): the machine re-evaluates what is due. */
    data object Tick : StretchEvent
    data class SpeechDone(val token: Int) : StretchEvent
    data class SpeechFailed(val token: Int) : StretchEvent
    data object TtsUnavailable : StretchEvent
    data class Pause(val reason: PauseReason) : StretchEvent
    /** Manual resume (any pause reason). */
    data object Resume : StretchEvent
    /** Audio focus returned: resumes only a pause caused by AUDIO_TRANSIENT. */
    data object AudioFocusGained : StretchEvent
    data object Next : StretchEvent
    data object Prev : StretchEvent
    data object Stop : StretchEvent
    /** Leave the Finished screen. */
    data object Dismiss : StretchEvent
}

/** What is recorded to History. [activeMs] excludes paused time. DISCARDED is never emitted as Persist. */
data class RunResult(
    val runId: String,
    val routineId: String?,
    val routineName: String,
    val status: RunStatus,
    val activeMs: Long,
    val completed: Int,
    val total: Int,
    val plannedSeconds: Int,
)

sealed interface Effect {
    data class Speak(val text: String, val token: Int) : Effect
    data object CancelSpeech : Effect
    data class Beep(val kind: BeepKind) : Effect
    data object AcquireFocus : Effect
    /** Abandon audio focus 1.5 s after the last cue unless another cue re-acquires. */
    data object ReleaseFocusLater : Effect
    data object ReleaseFocusNow : Effect
    /** Keep focus (cancel a pending release) while paused for a transient loss; released after a long idle. */
    data object HoldFocus : Effect
    /** Re-arm the wake-lock timeout (no-op when not held). */
    data class ExtendWakeLock(val timeoutMs: Long) : Effect
    data class AcquireWakeLock(val timeoutMs: Long) : Effect
    data object ReleaseWakeLock : Effect
    data object NotifyState : Effect
    data class Persist(val result: RunResult) : Effect
    /** Routine over: tear down service-side resources. */
    data object Stop : Effect
}

data class Transition(val state: StretchState, val effects: List<Effect> = emptyList())
