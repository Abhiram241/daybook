package com.daybook.app.ui.stretch.meditate

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

enum class MeditatePhase { IDLE, PREP, RUNNING, PAUSED, DONE }

/** What the UI shows. [remainingMs] is the countdown (prep countdown in PREP). */
data class MeditateUi(
    val phase: MeditatePhase = MeditatePhase.IDLE,
    val totalSec: Int = 0,
    val remainingMs: Long = 0L,
    val toneSounding: Boolean = false,
)

/** Process-wide live state. Written only by [MeditateService]; read by the UI. */
@Singleton
class MeditateSession @Inject constructor() {
    private val _state = MutableStateFlow(MeditateUi())
    val state: StateFlow<MeditateUi> = _state

    internal fun publish(ui: MeditateUi) { _state.value = ui }
    fun reset() { _state.value = MeditateUi() }
}
