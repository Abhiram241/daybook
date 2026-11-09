package com.daybook.app.stretch.android

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.daybook.app.stretch.engine.RoutinePlan
import com.daybook.app.stretch.engine.StretchEngine
import com.daybook.app.stretch.engine.StretchEvent
import com.daybook.app.stretch.engine.StretchPorts
import com.daybook.app.stretch.engine.StretchState
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Process-wide holder shared by UI and [StretchService]. Owns the engine and every Android
 * adapter, but only WHILE a routine runs: idle = no engine, no TTS, no focus, no wake lock,
 * no receiver, no coroutine. The final Finished state survives release so the completion screen
 * can read it until the UI sends Dismiss.
 */
@Singleton
class StretchSession @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsStore: StretchSettingsStore,
    private val sink: StretchRunSink,
) {
    private val _state = MutableStateFlow<StretchState>(StretchState.Idle)
    val state: StateFlow<StretchState> = _state

    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    private var pending: RoutinePlan? = null
    private var run: Run? = null

    private class Run(
        val engine: StretchEngine,
        val scope: CoroutineScope,
        val speaker: TtsSpeaker,
        val beeper: ToneBeeper,
        val focus: AudioFocusController,
        val wake: WakeLockController,
        val notifier: StretchNotifier,
        val noisy: BecomingNoisyWatcher,
    )

    val isRunning: Boolean get() = synchronized(lock) { run != null } && _state.value is StretchState.Active

    /** UI calls this right before [StretchService.start]. */
    fun prepare(plan: RoutinePlan) = synchronized(lock) { pending = plan }

    fun takePending(): RoutinePlan? = synchronized(lock) { pending.also { pending = null } }

    /** Called by the service (main thread). [onEnded] runs when the engine says the routine is over. */
    fun startRun(plan: RoutinePlan, onEnded: () -> Unit): Boolean {
        synchronized(lock) { if (run != null) return false }
        var engineRef: StretchEngine? = null
        val send: (StretchEvent) -> Unit = { engineRef?.send(it) }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val speaker = TtsSpeaker(context, settingsStore.settings.value, send)
        val beeper = ToneBeeper()
        val focus = AudioFocusController(context, send)
        val wake = WakeLockController(context)
        val notifier = StretchNotifier(context) { main.post(onEnded) }
        val noisy = BecomingNoisyWatcher(context, send)
        val engine = StretchEngine(
            clock = { SystemClock.elapsedRealtime() },
            scope = scope,
            ports = StretchPorts(speaker, beeper, focus, wake, notifier, SinkRunRecorder(sink)),
        )
        engineRef = engine
        synchronized(lock) { run = Run(engine, scope, speaker, beeper, focus, wake, notifier, noisy) }
        scope.launch { engine.state.collect { _state.value = it } }
        noisy.register()
        engine.send(StretchEvent.Start(plan))
        return true
    }

    fun send(event: StretchEvent) {
        val r = synchronized(lock) { run }
        if (r != null) {
            r.engine.send(event)
        } else if (event == StretchEvent.Dismiss && _state.value is StretchState.Finished) {
            _state.value = StretchState.Idle
        }
    }

    /**
     * The single teardown path: records a partial run if one is active, then frees wake lock,
     * focus, TTS, tones, receiver and notification. Idempotent.
     */
    fun releaseRun() {
        val r = synchronized(lock) { run.also { run = null }; } ?: return
        runCatching { if (r.engine.state.value is StretchState.Active) r.engine.send(StretchEvent.Stop) }
        val last = r.engine.state.value
        _state.value = if (last is StretchState.Active) StretchState.Idle else last
        runCatching { r.engine.shutdown() }
        runCatching { r.noisy.unregister() }
        r.speaker.release()
        r.beeper.release()
        r.focus.release()
        r.wake.release()
        r.notifier.cancel()
        r.scope.cancel()
    }
}
