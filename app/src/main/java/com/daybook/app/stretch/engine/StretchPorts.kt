package com.daybook.app.stretch.engine

/**
 * Side-effect ports. Android adapters (S3) implement these; none may block. Adapters report back
 * (speech done, focus change, call, noisy) by calling StretchEngine.send.
 */
interface SpeechPort {
    /** Speak [text]; later report StretchEvent.SpeechDone(token) / SpeechFailed(token). */
    fun speak(text: String, token: Int)
    fun cancel()
}

interface BeeperPort {
    fun beep(kind: BeepKind)
    /** Free the tone generator. */
    fun release()
}

interface AudioFocusPort {
    fun request()
    fun abandon()
}

interface WakeLockPort {
    fun acquire(timeoutMs: Long)
    fun release()
}

interface NotifierPort {
    fun onState(state: StretchState)
    /** Routine ended: stop the foreground service. */
    fun onStopped()
}

interface RunRecorderPort {
    fun record(result: RunResult)
}

data class StretchPorts(
    val speech: SpeechPort,
    val beeper: BeeperPort,
    val focus: AudioFocusPort,
    val wakeLock: WakeLockPort,
    val notifier: NotifierPort,
    val recorder: RunRecorderPort,
)
