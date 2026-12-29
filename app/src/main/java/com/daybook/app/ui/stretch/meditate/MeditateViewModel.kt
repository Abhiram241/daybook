package com.daybook.app.ui.stretch.meditate

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daybook.app.data.meditate.MeditatePrefs
import com.daybook.app.data.meditate.MeditateSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MeditateViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: MeditatePrefs,
    private val session: MeditateSession,
) : ViewModel() {
    val settings: StateFlow<MeditateSettings> = prefs.settings
    val history: StateFlow<List<Long>> = prefs.history
    val ui: StateFlow<MeditateUi> = session.state

    private val player = MeditateTonePlayer(context)
    private var previewJob: Job? = null
    private val _previewing = MutableStateFlow<String?>(null)
    /** The tone source currently being previewed, or null. */
    val previewing: StateFlow<String?> = _previewing

    fun update(t: (MeditateSettings) -> MeditateSettings) = prefs.update(t)

    /** Returns false if Android refused to start the service. */
    fun start(): Boolean {
        stopPreview()
        session.reset()
        return MeditateService.start(context, prefs.settings.value.minutes)
    }

    fun command(action: String) = MeditateService.command(context, action)
    fun dismissDone() = session.reset()

    fun togglePreview(source: String) {
        if (_previewing.value == source) { stopPreview(); return }
        stopPreview()
        _previewing.value = source
        val s = prefs.settings.value.copy(toneSource = source, repeatCount = 1)
        previewJob = viewModelScope.launch {
            try { player.playEnd(s) } finally { if (_previewing.value == source) _previewing.value = null }
        }
    }

    fun stopPreview() {
        previewJob?.cancel()
        _previewing.value = null
    }

    override fun onCleared() {
        previewJob?.cancel()
        super.onCleared()
    }
}
