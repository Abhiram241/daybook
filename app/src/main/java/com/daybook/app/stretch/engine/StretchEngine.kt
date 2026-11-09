package com.daybook.app.stretch.engine

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Drives [StretchMachine] over [StretchPorts]. Events are serialised (re-entrant safe); the loop
 * sleeps until the next machine deadline (no 1 Hz ticker) and does nothing while paused or idle.
 * [clock] must be monotonic milliseconds.
 */
class StretchEngine(
    private val clock: () -> Long,
    private val scope: CoroutineScope,
    private val ports: StretchPorts,
    /** Called synchronously, in order, on every state change (lets the session mirror without lag). */
    private val onState: (StretchState) -> Unit = {},
) {
    private val processLock = Any()
    private val _state = MutableStateFlow<StretchState>(StretchState.Idle)
    val state: StateFlow<StretchState> = _state

    private val lock = Any()
    private val queue = ArrayDeque<StretchEvent>()
    private var draining = false
    private var timerJob: Job? = null
    private var focusJob: Job? = null
    private var focusHeld = false
    private var wakeHeld = false
    private var closed = false

    init {
        scope.coroutineContext[Job]?.invokeOnCompletion { cleanup() }
    }

    fun send(event: StretchEvent) {
        synchronized(lock) {
            if (closed) return
            queue.addLast(event)
            if (draining) return
            draining = true
        }
        while (true) {
            val next = synchronized(lock) { queue.removeFirstOrNull().also { if (it == null) draining = false } } ?: return
            process(next)
        }
    }

    /** Release everything immediately (service onDestroy / task removal). Idempotent. */
    fun shutdown() = cleanup()

    /**
     * Process a Stop synchronously (waits for an in-flight event on another thread), so the final
     * Persist is never dropped by a following [shutdown]. No-op unless a routine is Active.
     */
    fun stopNow() {
        synchronized(processLock) {
            if (!synchronized(lock) { closed } && _state.value is StretchState.Active) process(StretchEvent.Stop)
        }
    }

    private fun process(event: StretchEvent) = synchronized(processLock) {
        val t = StretchMachine.reduce(_state.value, event, clock())
        _state.value = t.state
        runCatching { onState(t.state) }
        t.effects.forEach { run(it, t.state) }
        rearm(t.state)
    }

    private fun rearm(state: StretchState) {
        timerJob?.cancel()
        timerJob = null
        val deadline = StretchMachine.nextDeadlineMs(state) ?: return
        timerJob = scope.launch {
            delay((deadline - clock()).coerceAtLeast(1))
            send(StretchEvent.Tick)
        }
    }

    private fun run(effect: Effect, state: StretchState) {
        runCatching {
            when (effect) {
                is Effect.Speak -> ports.speech.speak(effect.text, effect.token)
                Effect.CancelSpeech -> ports.speech.cancel()
                is Effect.Beep -> ports.beeper.beep(effect.kind)
                Effect.AcquireFocus -> {
                    focusJob?.cancel()
                    if (!focusHeld) { focusHeld = true; ports.focus.request() }
                }
                Effect.ReleaseFocusLater -> {
                    focusJob?.cancel()
                    focusJob = scope.launch {
                        delay(StretchMachine.FOCUS_RELEASE_DELAY_MS)
                        releaseFocus()
                    }
                }
                Effect.ReleaseFocusNow -> { focusJob?.cancel(); releaseFocus() }
                Effect.HoldFocus -> {
                    focusJob?.cancel()
                    if (focusHeld) {
                        focusJob = scope.launch {
                            delay(StretchMachine.FOCUS_HOLD_PAUSED_MS)
                            releaseFocus()
                        }
                    }
                }
                is Effect.ExtendWakeLock -> if (wakeHeld) ports.wakeLock.acquire(effect.timeoutMs)
                is Effect.AcquireWakeLock -> if (!wakeHeld) { wakeHeld = true; ports.wakeLock.acquire(effect.timeoutMs) }
                Effect.ReleaseWakeLock -> releaseWake()
                Effect.NotifyState -> ports.notifier.onState(state)
                is Effect.Persist -> ports.recorder.record(effect.result)
                Effect.Stop -> {
                    timerJob?.cancel()
                    ports.beeper.release()
                    ports.notifier.onStopped()
                }
            }
        }
    }

    private fun releaseFocus() {
        if (focusHeld) { focusHeld = false; runCatching { ports.focus.abandon() } }
    }

    private fun releaseWake() {
        if (wakeHeld) { wakeHeld = false; runCatching { ports.wakeLock.release() } }
    }

    private fun cleanup() {
        synchronized(lock) { closed = true; queue.clear() }
        timerJob?.cancel()
        focusJob?.cancel()
        runCatching { ports.speech.cancel() }
        runCatching { ports.beeper.release() }
        releaseFocus()
        releaseWake()
    }
}
