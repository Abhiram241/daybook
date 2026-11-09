package com.daybook.app.stretch.android

import com.daybook.app.stretch.engine.PauseReason
import com.daybook.app.stretch.engine.StretchEvent

/** Pure mapping from Android audio signals to engine events (framework constants inlined). */
object AudioEventMapping {
    const val FOCUS_GAIN = 1
    const val FOCUS_LOSS_TRANSIENT = -2
    const val FOCUS_LOSS = -1
    const val FOCUS_LOSS_TRANSIENT_CAN_DUCK = -3

    const val MODE_RINGTONE = 1
    const val MODE_IN_CALL = 2
    const val MODE_IN_COMMUNICATION = 3

    /** null = ignore (another app ducking us is harmless for short cues). */
    fun forFocusChange(change: Int): StretchEvent? = when (change) {
        FOCUS_GAIN -> StretchEvent.AudioFocusGained
        FOCUS_LOSS_TRANSIENT -> StretchEvent.Pause(PauseReason.AUDIO_TRANSIENT)
        FOCUS_LOSS -> StretchEvent.Pause(PauseReason.AUDIO_LOST)
        else -> null
    }

    /** Phone call / VoIP / ringing detected from AudioManager.mode (no READ_PHONE_STATE needed). */
    fun isCallMode(audioMode: Int): Boolean =
        audioMode == MODE_IN_CALL || audioMode == MODE_IN_COMMUNICATION || audioMode == MODE_RINGTONE

    fun forBecomingNoisy(): StretchEvent = StretchEvent.Pause(PauseReason.NOISY)
    fun forCall(): StretchEvent = StretchEvent.Pause(PauseReason.CALL)
    /** Focus request denied: stay paused until the user resumes. */
    fun forFocusRequestFailed(): StretchEvent = StretchEvent.Pause(PauseReason.AUDIO_LOST)
}
