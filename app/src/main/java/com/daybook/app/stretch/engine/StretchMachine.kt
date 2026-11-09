package com.daybook.app.stretch.engine

/**
 * Pure state machine for a stretch routine. Time enters ONLY through the nowMs argument.
 *
 * Sequence per stretch: speak name, wait speech done (8 s watchdog), prep wait, START beep,
 * timer with beeps at remaining 4,3,2,1 (only values strictly below the duration, 1 = LAST),
 * next stretch. After the last stretch: Finished, no extra speech.
 */
object StretchMachine {
    const val SPEECH_WATCHDOG_MS = 8_000L
    const val PARTIAL_MIN_ACTIVE_MS = 10_000L
    const val WAKE_LOCK_EXTRA_MS = 5 * 60_000L
    const val FOCUS_RELEASE_DELAY_MS = 1_500L
    /** Longest focus is held while paused for a transient audio loss, waiting for the interrupter to end. */
    const val FOCUS_HOLD_PAUSED_MS = 10 * 60_000L
    const val MIN_DURATION_SEC = 1
    const val MAX_DURATION_SEC = 3600
    const val MAX_PREP_SEC = 600

    fun reduce(s: StretchState, e: StretchEvent, nowMs: Long): Transition = when (e) {
        is StretchEvent.Start -> if (s is StretchState.Active) Transition(s) else start(e, nowMs)
        is StretchEvent.Dismiss ->
            if (s is StretchState.Finished) Transition(StretchState.Idle, listOf(Effect.NotifyState)) else Transition(s)
        else -> if (s is StretchState.Active) active(s, e, nowMs) else Transition(s)
    }

    /** Next instant the driver must call Tick, or null when nothing is pending (paused, idle, finished). */
    fun nextDeadlineMs(s: StretchState): Long? {
        if (s !is StretchState.Active) return null
        return when (val p = s.phase) {
            is Phase.Speaking -> p.sinceMs + SPEECH_WATCHDOG_MS
            is Phase.Prep -> p.endsAtMs
            is Phase.Timer -> {
                val r = nextBeepRemaining(s.step.durationSec, p.lastBeepRemaining)
                if (r >= 1) p.endsAtMs - r * 1000L else p.endsAtMs
            }
            is Phase.Paused -> null
        }
    }

    fun wakeLockTimeoutMs(plan: RoutinePlan): Long =
        plan.steps.sumOf { (it.durationSec + it.prepSec) * 1000L + SPEECH_WATCHDOG_MS } + WAKE_LOCK_EXTRA_MS

    // ---- internals ----

    private fun start(e: StretchEvent.Start, now: Long): Transition {
        val plan = e.plan.copy(
            steps = e.plan.steps.map {
                it.copy(
                    durationSec = it.durationSec.coerceIn(MIN_DURATION_SEC, MAX_DURATION_SEC),
                    prepSec = it.prepSec.coerceIn(0, MAX_PREP_SEC),
                )
            },
        )
        if (plan.steps.isEmpty()) {
            return Transition(
                StretchState.Finished(plan, RunStatus.DISCARDED, 0, 0, 0),
                listOf(Effect.NotifyState, Effect.Stop),
            )
        }
        val a = StretchState.Active(
            plan = plan, index = 0, phase = Phase.Prep(now), startedAtMs = now, lastActiveAtMs = now,
            activeMs = 0, ttsUnavailable = e.ttsUnavailable,
        )
        return enterStep(a, 0, now, listOf(Effect.AcquireWakeLock(wakeLockTimeoutMs(plan))))
    }

    private fun active(a: StretchState.Active, e: StretchEvent, now: Long): Transition {
        val paused = a.phase as? Phase.Paused
        return when (e) {
            is StretchEvent.Tick -> tick(settle(a, now), now)
            is StretchEvent.SpeechDone -> speechEnded(a, e.token, now)
            is StretchEvent.SpeechFailed -> speechEnded(a, e.token, now)
            is StretchEvent.TtsUnavailable -> {
                val flagged = a.copy(ttsUnavailable = true)
                if (a.phase is Phase.Speaking) enterPrep(settle(flagged, now), now, listOf(Effect.CancelSpeech))
                else Transition(flagged)
            }
            is StretchEvent.Pause -> pause(a, e.reason, now)
            is StretchEvent.Resume -> if (paused != null) resume(a, paused, now) else Transition(a)
            is StretchEvent.AudioFocusGained ->
                if (paused != null && paused.reason == PauseReason.AUDIO_TRANSIENT) resume(a, paused, now) else Transition(a)
            is StretchEvent.Next -> {
                val settled = settle(a, now)
                when {
                    a.index + 1 >= a.plan.steps.size -> finish(settled, stopStatus(settled), restartPrefix(a))
                    paused != null && paused.reason != PauseReason.USER ->
                        stepWhilePaused(settled, a.index + 1, now, paused.reason)
                    else -> enterStep(settled, a.index + 1, now, restartPrefix(a) + extendWake(a))
                }
            }
            is StretchEvent.Prev -> {
                val settled = settle(a, now)
                val target = maxOf(0, a.index - 1)
                if (paused != null && paused.reason != PauseReason.USER) stepWhilePaused(settled, target, now, paused.reason)
                else enterStep(settled, target, now, restartPrefix(a) + extendWake(a))
            }
            is StretchEvent.Stop -> {
                val settled = settle(a, now)
                finish(settled, stopStatus(settled), emptyList())
            }
            is StretchEvent.Start, is StretchEvent.Dismiss -> Transition(a)
        }
    }

    /** Re-budget the wake lock on every manual step change so Prev loops cannot outlive it. */
    private fun extendWake(a: StretchState.Active): List<Effect> =
        if (a.phase is Phase.Paused) emptyList() else listOf(Effect.ExtendWakeLock(wakeLockTimeoutMs(a.plan)))

    /** Stop / Next-past-the-last: PARTIAL only with at least 10 s of real activity, else DISCARDED. */
    private fun stopStatus(settled: StretchState.Active): RunStatus =
        if (settled.activeMs >= PARTIAL_MIN_ACTIVE_MS) RunStatus.PARTIAL else RunStatus.DISCARDED

    /**
     * Next/Prev during a CALL / NOISY / AUDIO pause: move to the stretch but stay paused (no speech,
     * no beep, no wake lock) so a notification tap cannot restart audio into a call.
     */
    private fun stepWhilePaused(a: StretchState.Active, index: Int, now: Long, reason: PauseReason): Transition {
        val step = a.plan.steps[index]
        val frozen = if (a.ttsUnavailable || step.name.isBlank()) {
            if (step.prepSec > 0) Phase.Paused(PausedKind.PREP, step.prepSec * 1000L, Int.MAX_VALUE, reason)
            else Phase.Paused(PausedKind.TIMER, step.durationSec * 1000L, Int.MAX_VALUE, reason)
        } else Phase.Paused(PausedKind.SPEAKING, 0, Int.MAX_VALUE, reason)
        return Transition(a.copy(index = index, lastActiveAtMs = now, phase = frozen), listOf(Effect.NotifyState))
    }

    /** Effects needed before re-entering a stretch: undo a paused wake-lock release, drop pending speech. */
    private fun restartPrefix(a: StretchState.Active): List<Effect> = buildList {
        if (a.phase is Phase.Paused) add(Effect.AcquireWakeLock(wakeLockTimeoutMs(a.plan)))
        if (a.phase is Phase.Speaking) add(Effect.CancelSpeech)
    }

    /** Accumulate active time (not while paused) and move the settle marker. */
    private fun settle(a: StretchState.Active, now: Long): StretchState.Active =
        if (a.phase is Phase.Paused) a.copy(lastActiveAtMs = now)
        else a.copy(activeMs = a.activeMs + (now - a.lastActiveAtMs).coerceAtLeast(0), lastActiveAtMs = now)

    private fun enterStep(a: StretchState.Active, index: Int, now: Long, prefix: List<Effect>): Transition {
        val step = a.plan.steps[index]
        val base = a.copy(index = index, lastActiveAtMs = now)
        if (base.ttsUnavailable || step.name.isBlank()) return enterPrep(base, now, prefix)
        val token = base.speechToken + 1
        return Transition(
            base.copy(phase = Phase.Speaking(now, token), speechToken = token),
            prefix + listOf(Effect.AcquireFocus, Effect.Speak(step.name, token), Effect.NotifyState),
        )
    }

    private fun speechEnded(a: StretchState.Active, token: Int, now: Long): Transition {
        val sp = a.phase as? Phase.Speaking ?: return Transition(a)
        if (sp.token != token) return Transition(a) // stale callback from a cancelled utterance
        return enterPrep(settle(a, now), now, emptyList())
    }

    private fun enterPrep(a: StretchState.Active, now: Long, prefix: List<Effect>): Transition {
        val prepMs = a.step.prepSec * 1000L
        if (prepMs <= 0) return startTimer(a, now, prefix)
        return Transition(a.copy(phase = Phase.Prep(now + prepMs)), prefix + listOf(Effect.ReleaseFocusLater, Effect.NotifyState))
    }

    private fun startTimer(a: StretchState.Active, now: Long, prefix: List<Effect>): Transition = Transition(
        a.copy(phase = Phase.Timer(now + a.step.durationSec * 1000L, Int.MAX_VALUE)),
        prefix + listOf(Effect.AcquireFocus, Effect.Beep(BeepKind.START), Effect.ReleaseFocusLater, Effect.NotifyState),
    )

    /** Largest countdown second still to beep, 0 when none: min(4, duration-1, lastBeep-1). */
    private fun nextBeepRemaining(durationSec: Int, lastBeep: Int): Int {
        val r = minOf(4, durationSec - 1, lastBeep - 1)
        return if (r >= 1) r else 0
    }

    private fun tick(a: StretchState.Active, now: Long): Transition {
        when (val p = a.phase) {
            is Phase.Paused -> return Transition(a)
            is Phase.Speaking ->
                return if (now >= p.sinceMs + SPEECH_WATCHDOG_MS) enterPrep(a, now, listOf(Effect.CancelSpeech)) else Transition(a)
            is Phase.Prep -> return if (now >= p.endsAtMs) startTimer(a, now, emptyList()) else Transition(a)
            is Phase.Timer -> {
                val rem = p.endsAtMs - now
                if (rem <= 0) return advance(a, now)
                // Only the CURRENT remaining second may beep; missed seconds are dropped (no burst).
                val r = ((rem + 999) / 1000).toInt()
                val due = r in 1..4 && r < a.step.durationSec && r < p.lastBeepRemaining
                if (!due) return Transition(a)
                val kind = if (r == 1) BeepKind.LAST else BeepKind.COUNT
                return Transition(
                    a.copy(phase = p.copy(lastBeepRemaining = r)),
                    listOf(Effect.AcquireFocus, Effect.Beep(kind), Effect.ReleaseFocusLater),
                )
            }
        }
    }

    private fun advance(a: StretchState.Active, now: Long): Transition {
        val done = a.copy(completedSteps = a.completedSteps + a.index)
        return if (a.index + 1 < a.plan.steps.size) enterStep(done, a.index + 1, now, emptyList())
        else finish(done, if (done.completed >= done.plan.steps.size) RunStatus.COMPLETED else stopStatus(done), emptyList())
    }

    private fun pause(a: StretchState.Active, reason: PauseReason, now: Long): Transition {
        val existing = a.phase as? Phase.Paused
        if (existing != null) {
            // A stronger reason replaces a transient audio pause so focus gain cannot auto-resume it.
            return if (existing.reason == PauseReason.AUDIO_TRANSIENT && reason != PauseReason.AUDIO_TRANSIENT) {
                Transition(a.copy(phase = existing.copy(reason = reason)), listOf(Effect.ReleaseFocusLater, Effect.NotifyState))
            } else Transition(a)
        }
        val settled = settle(a, now)
        val frozen = when (val p = a.phase) {
            is Phase.Speaking -> Phase.Paused(PausedKind.SPEAKING, 0, Int.MAX_VALUE, reason)
            is Phase.Prep -> Phase.Paused(PausedKind.PREP, (p.endsAtMs - now).coerceAtLeast(0), Int.MAX_VALUE, reason)
            is Phase.Timer -> Phase.Paused(PausedKind.TIMER, (p.endsAtMs - now).coerceAtLeast(0), p.lastBeepRemaining, reason)
            is Phase.Paused -> p
        }
        val fx = buildList {
            if (a.phase is Phase.Speaking) add(Effect.CancelSpeech)
            // Transient loss: keep (bounded) focus so the interrupter's end reaches us as
            // AudioFocusGained. Every other reason releases focus shortly.
            add(if (reason == PauseReason.AUDIO_TRANSIENT) Effect.HoldFocus else Effect.ReleaseFocusLater)
            add(Effect.ReleaseWakeLock)
            add(Effect.NotifyState)
        }
        return Transition(settled.copy(phase = frozen), fx)
    }

    private fun resume(a: StretchState.Active, p: Phase.Paused, now: Long): Transition {
        val base = a.copy(lastActiveAtMs = now)
        val wake = Effect.AcquireWakeLock(wakeLockTimeoutMs(a.plan))
        return when (p.kind) {
            PausedKind.SPEAKING -> if (base.ttsUnavailable || a.step.name.isBlank()) {
                enterPrep(base, now, listOf(wake))
            } else {
                val token = base.speechToken + 1 // re-speak from the start; old utterance becomes stale
                Transition(
                    base.copy(phase = Phase.Speaking(now, token), speechToken = token),
                    listOf(wake, Effect.AcquireFocus, Effect.Speak(a.step.name, token), Effect.NotifyState),
                )
            }
            PausedKind.PREP -> Transition(
                base.copy(phase = Phase.Prep(now + p.remainingMs)),
                listOf(wake, Effect.ReleaseFocusLater, Effect.NotifyState),
            )
            PausedKind.TIMER -> Transition(
                base.copy(phase = Phase.Timer(now + p.remainingMs, p.lastBeepRemaining)),
                listOf(wake, Effect.ReleaseFocusLater, Effect.NotifyState),
            )
        }
    }

    private fun finish(a: StretchState.Active, status: RunStatus, prefix: List<Effect>): Transition {
        val total = a.plan.steps.size
        val fin = StretchState.Finished(a.plan, status, a.activeMs, a.completed, total)
        val fx = buildList {
            addAll(prefix.filterNot { it is Effect.AcquireWakeLock })
            if (a.phase is Phase.Speaking && Effect.CancelSpeech !in this) add(Effect.CancelSpeech)
            if (status != RunStatus.DISCARDED) {
                add(
                    Effect.Persist(
                        RunResult(
                            a.plan.runId, a.plan.routineId, a.plan.routineName, status, a.activeMs, a.completed, total,
                            a.plan.steps.sumOf { it.durationSec },
                        ),
                    ),
                )
            }
            add(Effect.ReleaseFocusNow)
            add(Effect.ReleaseWakeLock)
            add(Effect.NotifyState)
            add(Effect.Stop)
        }
        return Transition(fin, fx)
    }
}
