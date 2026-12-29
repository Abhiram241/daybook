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
import com.daybook.app.data.ai.AiStage
import com.daybook.app.data.ai.AiWorkState
import com.daybook.app.data.ai.classifyAiFailure
import com.daybook.app.data.ai.routine.StretchAiJson
import com.daybook.app.data.ai.routine.StretchAiMode
import com.daybook.app.data.ai.routine.StretchAiRepository
import com.daybook.app.data.ai.routine.StretchAiSession
import com.daybook.app.data.ai.routine.StretchChange
import com.daybook.app.data.ai.routine.StretchDiff
import com.daybook.app.data.ai.routine.StretchPreview
import com.daybook.app.data.ai.routine.StretchSnapshot
import com.daybook.app.data.ai.routine.StretchStep
import com.daybook.app.data.ai.routine.ValidStretch
import com.daybook.app.util.safeLaunch
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class EditPhase { INPUT, WORKING, DIFF, APPLIED }

data class StretchEditAiState(
    val loaded: Boolean = false,
    val missing: Boolean = false,
    val routineName: String = "",
    val phase: EditPhase = EditPhase.INPUT,
    val instruction: String = "",
    val refine: String = "",
    val providers: List<AiProviderId> = emptyList(),
    val states: Map<AiProviderId, AiProviderState> = emptyMap(),
    val selectedProvider: AiProviderId? = null,
    val model: String = "",
    val noticeAcknowledged: Boolean = false,
    val preview: StretchPreview? = null,
    val changes: List<StretchChange> = emptyList(),
    val error: String? = null,
    val errorKind: AiFailureKind? = null,
    val errorDetail: String? = null,
    val applying: Boolean = false,
    val undone: Boolean = false,
    val undoToken: Int = 0
)

/** "Edit with AI" for one existing routine: instruction -> modified routine -> diff -> Apply (same id) / Discard / Refine. */
@HiltViewModel
class StretchAiEditViewModel @Inject constructor(
    private val keyStore: AiKeyStore,
    private val choice: AiProviderChoice,
    private val repository: StretchAiRepository,
    private val savedState: SavedStateHandle,
    @ApplicationContext context: Context
) : ViewModel() {

    private val routineId: String = savedState.get<String>("routineId").orEmpty()
    private val prefs = context.getSharedPreferences("daybook_ai_routine", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(
        StretchEditAiState(
            instruction = savedState.get<String>(KEY_INSTR).orEmpty(),
            noticeAcknowledged = runCatching { prefs.getBoolean("notice_ack", false) }.getOrDefault(false)
        )
    )
    val state: StateFlow<StretchEditAiState> = _state.asStateFlow()

    private val observer = AiRequestObserver()
    val work: StateFlow<AiWorkState> = observer.state
    private var job: Job? = null
    private var session: StretchAiSession? = null
    private var before: StretchSnapshot? = null
    private var lastText = ""
    private var lastFresh = true
    private var undo: StretchAiRepository.Undo? = null

    init {
        safeLaunch {
            val d = repository.loadRoutine(routineId)
            if (d == null) _state.update { it.copy(loaded = true, missing = true) }
            else {
                before = StretchSnapshot(
                    d.routine.name, d.routine.prepSeconds,
                    d.slots.mapNotNull { sl ->
                        sl.stretch?.let { ValidStretch(it.name, it.durationSeconds, it.repeats, it.notes, sl.item.prepOverrideSeconds) }
                    }
                )
                _state.update { it.copy(loaded = true, routineName = d.routine.name) }
            }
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

    fun setInstruction(t: String) {
        savedState[KEY_INSTR] = t.take(500)
        _state.update { it.copy(instruction = t.take(500)) }
    }
    fun setRefine(t: String) = _state.update { it.copy(refine = t.take(500)) }
    fun selectProvider(id: AiProviderId) {
        choice.remember(AiProviderChoice.FEATURE_STRETCH_BUILDER, id)
        session = null
        _state.update { it.copy(selectedProvider = id, model = keyStore.states.value[id]?.model.orEmpty()) }
    }
    fun acknowledgeNotice() {
        runCatching { prefs.edit().putBoolean("notice_ack", true).apply() }
        _state.update { it.copy(noticeAcknowledged = true) }
    }

    fun canStart(s: StretchEditAiState = _state.value) =
        s.loaded && !s.missing && s.noticeAcknowledged && s.selectedProvider != null && s.states[s.selectedProvider]?.hasKey == true && s.model.isNotBlank() && s.instruction.isNotBlank()

    fun start() {
        val s = _state.value
        if (!canStart(s)) return
        session = null
        send(s.instruction, fresh = true)
    }

    fun sendRefine() {
        val t = _state.value.refine
        if (t.isNotBlank()) send(t, fresh = false)
    }

    private fun send(text: String, fresh: Boolean) {
        val provider = _state.value.selectedProvider ?: return
        val apiKey = keyStore.states.value[provider]?.apiKey?.takeIf { it.isNotBlank() } ?: run {
            _state.update { it.copy(error = "No API key is saved for ${provider.label}. Add one in Settings, then try again.", errorKind = AiFailureKind.AUTH, errorDetail = null) }
            return
        }
        val model = _state.value.model
        val snap = before ?: return
        lastText = text; lastFresh = fresh
        val back = if (fresh) EditPhase.INPUT else EditPhase.DIFF
        observer.begin(provider.label)
        _state.update { it.copy(phase = EditPhase.WORKING, error = null, errorKind = null, errorDetail = null) }
        job?.cancel()
        job = safeLaunch {
            val sess = session ?: StretchAiSession(
                observer.wrap(AiProviderRegistry.forId(provider)), repository.loadStretches(), mode = StretchAiMode.EDIT
            ).also { session = it }
            val user = if (fresh) StretchAiJson.editRequest(StretchAiJson.routine(snap.name, snap.prepSeconds, snap.items), text) else text
            val failMsg: String? = when (val step = sess.submit(user, apiKey, model)) {
                is StretchStep.Failed -> step.message
                is StretchStep.Asked -> "The AI asked instead of editing: " + step.questions.joinToString(" ") + " Add that detail and try again."
                is StretchStep.Previews -> "The AI returned several routines instead of one edited routine. Try rewording the change."
                is StretchStep.Preview -> {
                    observer.setStage(AiStage.BUILDING); kotlinx.coroutines.delay(220); observer.finish()
                    val changes = StretchDiff.compute(snap, StretchDiff.snapshot(step.preview))
                    _state.update { it.copy(phase = EditPhase.DIFF, preview = step.preview, changes = changes, refine = "") }
                    null
                }
            }
            if (failMsg != null) {
                val w = observer.state.value
                observer.finish()
                _state.update {
                    it.copy(
                        phase = back, error = failMsg,
                        errorKind = classifyAiFailure(failMsg, System.currentTimeMillis() - w.startedAtMs),
                        errorDetail = "Provider: ${provider.label}\nModel: $model\nMessage: $failMsg" +
                            w.lastDetail.takeIf { d -> d.isNotBlank() }?.let { d -> "\n$d" }.orEmpty()
                    )
                }
            }
        }
    }

    fun cancel() {
        job?.cancel(); observer.finish()
        _state.update { it.copy(phase = if (it.preview != null) EditPhase.DIFF else EditPhase.INPUT, error = null, errorKind = null, errorDetail = null) }
    }
    fun retryLast() { if (lastText.isNotBlank()) send(lastText, lastFresh) }
    fun dismissError() = _state.update { it.copy(error = null, errorKind = null, errorDetail = null) }

    /** Discard the draft and go back to the instruction box (current routine untouched). */
    fun discard() {
        job?.cancel(); session = null
        _state.update { it.copy(phase = EditPhase.INPUT, preview = null, changes = emptyList(), refine = "", error = null) }
    }

    fun apply() {
        val sess = session ?: return
        val p = _state.value.preview ?: return
        if (!p.canSave || _state.value.applying) return
        _state.update { it.copy(applying = true, error = null) }
        safeLaunch(onError = { _state.update { s -> s.copy(applying = false, error = "Could not apply the changes. Nothing was changed.") } }) {
            undo = repository.applyEdit(routineId, sess.planFor(p))
            _state.update { it.copy(applying = false, phase = EditPhase.APPLIED, undone = false, undoToken = it.undoToken + 1) }
        }
    }

    fun undoApply() {
        val u = undo ?: return
        safeLaunch(onError = { _state.update { s -> s.copy(error = "Could not undo. Edit the routine by hand.") } }) {
            repository.undo(u)
            undo = null
            _state.update { it.copy(undone = true) }
        }
    }

    private companion object {
        const val KEY_INSTR = "ai_stretch_edit_instruction"
        const val KEY_PROVIDER = "ai_stretch_edit_provider"
    }
}
