package com.daybook.app.stretch.android

import com.daybook.app.stretch.engine.PauseReason
import com.daybook.app.stretch.engine.Phase
import com.daybook.app.stretch.engine.StretchEvent
import com.daybook.app.stretch.engine.StretchState

enum class NotifAction(val intentAction: String, val label: String) {
    PAUSE("com.daybook.app.stretch.action.PAUSE", "Pause"),
    RESUME("com.daybook.app.stretch.action.RESUME", "Resume"),
    PREV("com.daybook.app.stretch.action.PREV", "Previous"),
    NEXT("com.daybook.app.stretch.action.NEXT", "Next"),
    STOP("com.daybook.app.stretch.action.STOP", "Stop"),
}

/** Everything the notification shows, derived purely from engine state. */
data class StretchNotifModel(
    val title: String,
    val text: String,
    val subText: String,
    val actions: List<NotifAction>,
    /** Remaining ms of the current prep/timer, or null (no chronometer while speaking/paused). */
    val countdownRemainingMs: Long?,
)

object StretchNotificationModel {
    const val ACTION_START = "com.daybook.app.stretch.action.START"

    /** null when there is nothing to show (Idle/Finished). */
    fun from(state: StretchState, nowMs: Long): StretchNotifModel? {
        val a = state as? StretchState.Active ?: return null
        val paused = a.phase is Phase.Paused
        val position = "Stretch ${a.index + 1}/${a.plan.steps.size}: ${a.step.name}"
        val sub = when (val p = a.phase) {
            is Phase.Speaking -> "Listen"
            is Phase.Prep -> "Get ready"
            is Phase.Timer -> "Go"
            is Phase.Paused -> when (p.reason) {
                PauseReason.USER -> "Paused"
                PauseReason.AUDIO_TRANSIENT, PauseReason.AUDIO_LOST -> "Paused (audio interrupted)"
                PauseReason.CALL -> "Paused (call)"
                PauseReason.NOISY -> "Paused (headphones unplugged)"
            }
        }
        val countdown = when (val p = a.phase) {
            is Phase.Prep -> (p.endsAtMs - nowMs).coerceAtLeast(0)
            is Phase.Timer -> (p.endsAtMs - nowMs).coerceAtLeast(0)
            else -> null
        }
        return StretchNotifModel(
            title = a.plan.routineName,
            text = position,
            subText = sub,
            actions = actionsFor(paused),
            countdownRemainingMs = countdown,
        )
    }

    fun actionsFor(paused: Boolean): List<NotifAction> =
        listOf(if (paused) NotifAction.RESUME else NotifAction.PAUSE, NotifAction.PREV, NotifAction.NEXT, NotifAction.STOP)

    /** Intent action delivered to the service -> engine event; null for unknown actions. */
    fun eventFor(intentAction: String?): StretchEvent? = when (intentAction) {
        NotifAction.PAUSE.intentAction -> StretchEvent.Pause(PauseReason.USER)
        NotifAction.RESUME.intentAction -> StretchEvent.Resume
        NotifAction.PREV.intentAction -> StretchEvent.Prev
        NotifAction.NEXT.intentAction -> StretchEvent.Next
        NotifAction.STOP.intentAction -> StretchEvent.Stop
        else -> null
    }
}
