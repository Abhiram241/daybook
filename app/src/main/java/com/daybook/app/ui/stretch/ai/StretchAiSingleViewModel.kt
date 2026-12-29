package com.daybook.app.ui.stretch.ai

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.daybook.app.data.ai.AiFailureKind
import com.daybook.app.data.ai.AiKeyStore
import com.daybook.app.data.ai.AiProviderId
import com.daybook.app.data.ai.AiProviderChoice
import com.daybook.app.data.ai.AiProviderState
import com.daybook.app.data.ai.AiProviderRegistry
import com.daybook.app.data.ai.AiRequestObserver
import com.daybook.app.data.ai.AiWorkState
import com.daybook.app.data.ai.classifyAiFailure
import com.daybook.app.data.ai.routine.StretchAiOneShot
import com.daybook.app.data.ai.routine.StretchAiPrompts
import com.daybook.app.data.ai.routine.StretchAiRepository
import com.daybook.app.data.ai.routine.ValidStretch
import com.daybook.app.data.model.Stretch
import com.daybook.app.stretch.StretchLimits
import com.daybook.app.util.safeLaunch
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class StretchSingleState(
    val loaded: Boolean = false,
    /** Non-null = "Improve this stretch" on that library item; null = "Generate stretch". */
    val current: Stretch? = null,
    val phase: EditPhase = EditPhase.INPUT,
    val name: String = "",
    val instruction: String = "",
    val providers: List<AiProviderId> = emptyList(),
    val states: Map<AiProviderId, AiProviderState> = emptyMap(),
    val selectedProvider: AiProviderId? = null,
    val model: String = "",
    val noticeAcknowledged: Boolean = false,
    val result: ValidStretch? = null,
    val error: String? = null,
    val errorKind: AiFailureKind? = null,
    val errorDetail: String? = null,
    val saving: Boolean = false,
    val done: Boolean = false
)

/** "Improve this stretch" (better cue + hold) and "Generate stretch" (one new library item by name). */
@HiltViewModel
class StretchAiSingleViewModel @Inject constructor(
    private val keyStore: AiKeyStore,
    private val choice: AiProviderChoice,
    private val repository: StretchAiRepository,
    private val savedState: SavedStateHandle,
    @ApplicationContext context: Context
) : ViewModel() {

    private val stretchId: String? = savedState.get<String>("stretchId")?.takeIf { it.isNotBlank() }
    private val prefs = context.getSharedPreferences("daybook_ai_routine", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(
        StretchSingleState(
            loaded = stretchId == null,
            name = savedState.get<String>(KEY_NAME).orEmpty(),
            noticeAcknowledged = runCatching { prefs.getBoolean("notice_ack", false) }.getOrDefault(false)
        )
    )
    val state: StateFlow<StretchSingleState> = _state.asStateFlow()
    private val observer = AiRequestObserver()
    val work: StateFlow<AiWorkState> = observer.state
    private var job: Job? = null

    init {
        if (stretchId != null) safeLaunch {
            val s = repository.getStretch(stretchId)
            _state.update { if (s == null) it.copy(loaded = true, done = true) else it.copy(loaded = true, current = s, name = s.name) }
        }
        safeLaunch {
            keyStore.states.collect { states ->
                val avail = AiProviderId.entries.filter { states[it]?.hasKey == true }
                _state.update { s ->
                    val chosen = s.selectedProvider ?: choice.resolve(AiProviderChoice.FEATURE_STRETCH_BUILDER, states)
                    s.copy(providers = avail, states = states, selectedProvider = chosen, model = chosen?.let { states[it]?.model }.orEmpty())
                }
            }
        }
    }

    fun setName(t: String) { savedState[KEY_NAME] = t.take(StretchLimits.NAME_MAX); _state.update { it.copy(name = t.take(StretchLimits.NAME_MAX)) } }
    fun setInstruction(t: String) = _state.update { it.copy(instruction = t.take(300)) }
    fun selectProvider(id: AiProviderId) {
        choice.remember(AiProviderChoice.FEATURE_STRETCH_BUILDER, id)
        _state.update { it.copy(selectedProvider = id, model = keyStore.states.value[id]?.model.orEmpty()) }
    }
    fun acknowledgeNotice() {
        runCatching { prefs.edit().putBoolean("notice_ack", true).apply() }
        _state.update { it.copy(noticeAcknowledged = true) }
    }

    fun canStart(s: StretchSingleState = _state.value) =
        s.loaded && s.noticeAcknowledged && s.selectedProvider != null && s.states[s.selectedProvider]?.hasKey == true && s.model.isNotBlank() &&
            (s.current != null || s.name.isNotBlank())

    fun start() {
        val s = _state.value
        if (!canStart(s)) return
        val provider = s.selectedProvider ?: return
        val apiKey = keyStore.states.value[provider]?.apiKey?.takeIf { it.isNotBlank() } ?: run {
            _state.update { it.copy(error = "No API key is saved for ${provider.label}. Add one in Settings, then try again.", errorKind = AiFailureKind.AUTH, errorDetail = null) }
            return
        }
        observer.begin(provider.label)
        _state.update { it.copy(phase = EditPhase.WORKING, error = null, errorKind = null, errorDetail = null) }
        job?.cancel()
        job = safeLaunch {
            val library = repository.loadStretches()
            val out = StretchAiOneShot.run(
                observer.wrap(AiProviderRegistry.forId(provider)), apiKey, s.model,
                StretchAiPrompts.singleSystem(library.map { it.name }, improving = s.current != null),
                StretchAiPrompts.singleUser(s.name, s.current, s.instruction)
            )
            val w = observer.state.value
            observer.finish()
            when (out) {
                is StretchAiOneShot.Outcome.Ok -> _state.update {
                    // Improving keeps the stretch's own name unless the user retyped it.
                    val r = if (s.current != null) out.stretch.copy(name = s.current.name) else out.stretch
                    it.copy(phase = EditPhase.DIFF, result = r)
                }
                is StretchAiOneShot.Outcome.Failed -> _state.update {
                    it.copy(
                        phase = EditPhase.INPUT, error = out.message,
                        errorKind = classifyAiFailure(out.message, System.currentTimeMillis() - w.startedAtMs),
                        errorDetail = "Provider: ${provider.label}\nModel: ${s.model}\nMessage: ${out.message}" +
                            w.lastDetail.takeIf { d -> d.isNotBlank() }?.let { d -> "\n$d" }.orEmpty()
                    )
                }
            }
        }
    }

    fun cancel() {
        job?.cancel(); observer.finish()
        _state.update { it.copy(phase = EditPhase.INPUT, error = null, errorKind = null, errorDetail = null) }
    }
    fun dismissError() = _state.update { it.copy(error = null, errorKind = null, errorDetail = null) }
    fun discard() = _state.update { it.copy(phase = EditPhase.INPUT, result = null, error = null) }

    private fun editResult(f: (ValidStretch) -> ValidStretch) = _state.update { s -> s.result?.let { s.copy(result = f(it)) } ?: s }
    fun setResultName(n: String) = editResult { it.copy(name = n.take(StretchLimits.NAME_MAX)) }
    fun setResultNotes(n: String) = editResult { it.copy(notes = n.take(StretchLimits.NOTES_MAX).ifBlank { null }) }
    fun setResultRepeats(n: String) = editResult { it.copy(repeats = n.take(StretchLimits.REPEATS_MAX).ifBlank { null }) }
    fun nudgeHold(delta: Int) = editResult { it.copy(durationSeconds = StretchLimits.clampDuration(it.durationSeconds + delta)) }

    fun save() {
        val r = _state.value.result ?: return
        if (r.name.isBlank() || _state.value.saving) return
        _state.update { it.copy(saving = true, error = null) }
        safeLaunch(onError = { _state.update { s -> s.copy(saving = false, error = "Could not save the stretch. Nothing was changed.") } }) {
            repository.saveSingle(stretchId, r)
            _state.update { it.copy(saving = false, done = true) }
        }
    }

    private companion object {
        const val KEY_NAME = "ai_stretch_one_name"
        const val KEY_PROVIDER = "ai_stretch_one_provider"
    }
}
