package com.daybook.app.ui.stretch.ai

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.daybook.app.data.ai.AiKeyStore
import com.daybook.app.data.ai.AiProviderId
import com.daybook.app.data.ai.AiProviderChoice
import com.daybook.app.data.ai.AiProviderState
import com.daybook.app.data.ai.AiProviderRegistry
import com.daybook.app.data.ai.AiFailureKind
import com.daybook.app.data.ai.AiRequestObserver
import com.daybook.app.data.ai.AiStage
import com.daybook.app.data.ai.AiWorkState
import com.daybook.app.data.ai.classifyAiFailure
import com.daybook.app.data.ai.routine.StretchAiMode
import com.daybook.app.data.ai.routine.StretchGoalRequest
import com.daybook.app.data.ai.routine.StretchAiRepository
import com.daybook.app.data.ai.routine.StretchAiSession
import com.daybook.app.data.ai.routine.StretchPreview
import com.daybook.app.data.ai.routine.StretchPreviewItem
import com.daybook.app.data.ai.routine.StretchStep
import com.daybook.app.stretch.StretchLimits
import com.daybook.app.ui.workout.ai.BuilderPhase
import com.daybook.app.ui.workout.ai.ChatLine
import com.daybook.app.util.safeLaunch
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class StretchBuilderUiState(
    val phase: BuilderPhase = BuilderPhase.INPUT,
    /** true = "Describe your goal" form (AI designs the routine); false = paste an existing routine. */
    val goalMode: Boolean = true,
    val goal: String = "",
    val minutes: Int = 10,
    val focus: Set<String> = emptySet(),
    val intensity: String = "Medium",
    val hold: String = "",
    val notes: String = "",
    val input: String = "",
    val answer: String = "",
    val providers: List<AiProviderId> = emptyList(),
    val states: Map<AiProviderId, AiProviderState> = emptyMap(),
    val selectedProvider: AiProviderId? = null,
    val model: String = "",
    val noticeAcknowledged: Boolean = false,
    val chat: List<ChatLine> = emptyList(),
    /** Drafted routines (one, or several for a weekly plan); [active] is the one being edited. */
    val previews: List<StretchPreview> = emptyList(),
    val active: Int = 0,
    val exercises: String = "",
    /** 0 = Auto (the AI reads the count from the text). */
    val routineCount: Int = 0,
    val error: String? = null,
    val errorKind: AiFailureKind? = null,
    val errorDetail: String? = null,
    val saving: Boolean = false
) {
    val preview: StretchPreview? get() = previews.getOrNull(active)
}

/** Stretch twin of AiRoutineBuilderViewModel. Holds no API key in state; read at call time. */
@HiltViewModel
class StretchAiBuilderViewModel @Inject constructor(
    private val keyStore: AiKeyStore,
    private val choice: AiProviderChoice,
    private val repository: StretchAiRepository,
    private val savedState: SavedStateHandle,
    @ApplicationContext context: Context
) : ViewModel() {

    private val prefs = context.getSharedPreferences("daybook_ai_routine", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(
        StretchBuilderUiState(
            input = savedState.get<String>(KEY_INPUT).orEmpty(),
            noticeAcknowledged = runCatching { prefs.getBoolean(KEY_NOTICE, false) }.getOrDefault(false)
        )
    )
    val state: StateFlow<StretchBuilderUiState> = _state.asStateFlow()

    private var session: StretchAiSession? = null
    private var job: Job? = null
    private val observer = AiRequestObserver()
    /** Live progress of the in-flight request (stage, attempt, retry countdown). */
    val work: StateFlow<AiWorkState> = observer.state
    private var lastText = ""
    private var lastFresh = true
    private var phaseBeforeWork = BuilderPhase.INPUT
    private val chatLines = ArrayList<ChatLine>()

    init {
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

    fun setInput(text: String) {
        savedState[KEY_INPUT] = text.take(20_000)
        _state.update { it.copy(input = text.take(20_000)) }
    }

    fun setGoalMode(on: Boolean) = _state.update { it.copy(goalMode = on) }
    fun setGoal(t: String) = _state.update { it.copy(goal = t.take(300)) }
    fun setHold(h: String) = _state.update { it.copy(hold = h) }
    fun setNotes(t: String) = _state.update { it.copy(notes = t.take(1000)) }
    fun setExercises(t: String) = _state.update { it.copy(exercises = t.take(800)) }
    fun setRoutineCount(n: Int) = _state.update { it.copy(routineCount = n.coerceIn(0, com.daybook.app.data.ai.routine.StretchAiLimits.MAX_ROUTINES)) }
    fun selectRoutine(i: Int) = _state.update { it.copy(active = i.coerceIn(0, (it.previews.size - 1).coerceAtLeast(0))) }
    fun removeRoutine(i: Int) = _state.update { s ->
        if (s.previews.size <= 1 || i !in s.previews.indices) s
        else s.previews.toMutableList().also { it.removeAt(i) }.let { l -> s.copy(previews = l, active = s.active.coerceAtMost(l.size - 1)) }
    }
    fun setMinutes(m: Int) = _state.update { it.copy(minutes = m.coerceIn(StretchGoalRequest.MINUTES_MIN, StretchGoalRequest.MINUTES_MAX)) }
    fun setIntensity(i: String) = _state.update { it.copy(intensity = i) }
    fun toggleFocus(f: String) = _state.update { it.copy(focus = if (f in it.focus) it.focus - f else it.focus + f) }

    private fun request(s: StretchBuilderUiState) = StretchGoalRequest(s.goal, s.minutes, s.focus.toList(), s.intensity, s.hold, s.notes, s.exercises, s.routineCount)

    fun setAnswer(text: String) = _state.update { it.copy(answer = text) }

    fun selectProvider(id: AiProviderId) {
        choice.remember(AiProviderChoice.FEATURE_STRETCH_BUILDER, id)
        session = null
        _state.update { it.copy(selectedProvider = id, model = keyStore.states.value[id]?.model.orEmpty()) }
    }

    fun acknowledgeNotice() {
        runCatching { prefs.edit().putBoolean(KEY_NOTICE, true).apply() }
        _state.update { it.copy(noticeAcknowledged = true) }
    }

    fun canStart(s: StretchBuilderUiState = _state.value): Boolean =
        s.noticeAcknowledged && s.selectedProvider != null && s.states[s.selectedProvider]?.hasKey == true && s.model.isNotBlank() &&
            (if (s.goalMode) request(s).valid else s.input.isNotBlank())

    fun start() {
        val s = _state.value
        if (!canStart(s)) return
        session = null
        chatLines.clear()
        send(if (s.goalMode) request(s).compose() else s.input, fresh = true)
    }

    fun sendAnswer() {
        val text = _state.value.answer
        if (text.isNotBlank()) send(text, fresh = false)
    }

    fun requestChange(text: String) { if (text.isNotBlank()) send(text, fresh = false) }

    private fun send(text: String, fresh: Boolean) {
        val provider = _state.value.selectedProvider ?: return
        val apiKey = keyStore.states.value[provider]?.apiKey?.takeIf { it.isNotBlank() }
            ?: return missingKey(provider.label)
        val model = _state.value.model
        phaseBeforeWork = if (fresh) BuilderPhase.INPUT else _state.value.phase
        lastText = text; lastFresh = fresh
        observer.begin(provider.label)
        _state.update { it.copy(phase = BuilderPhase.WORKING, error = null, errorKind = null, errorDetail = null) }
        job?.cancel()
        job = safeLaunch {
            val sess = session ?: StretchAiSession(
                observer.wrap(AiProviderRegistry.forId(provider)), repository.loadStretches(),
                mode = if (_state.value.goalMode) StretchAiMode.GENERATE else StretchAiMode.PASTE
            ).also { session = it }
            when (val step = sess.submit(text, apiKey, model)) {
                is StretchStep.Failed -> {
                    val w = observer.state.value
                    observer.finish()
                    _state.update {
                        it.copy(
                            phase = phaseBeforeWork, error = step.message,
                            errorKind = classifyAiFailure(step.message, System.currentTimeMillis() - w.startedAtMs),
                            errorDetail = detailFor(provider.label, model, step.message, w)
                        )
                    }
                }
                is StretchStep.Asked -> {
                    observer.setStage(AiStage.BUILDING); kotlinx.coroutines.delay(220); observer.finish()
                    chatLines += ChatLine(true, if (fresh) if (_state.value.goalMode) "Goal sent: ${_state.value.goal}" else "Your routine was sent." else text)
                    chatLines += ChatLine(false, step.questions.joinToString("\n") { "- $it" })
                    _state.update { it.copy(phase = BuilderPhase.CHAT, chat = chatLines.toList(), answer = "") }
                }
                is StretchStep.Preview -> showPreviews(listOf(step.preview), fresh, text)
                is StretchStep.Previews -> showPreviews(step.previews, fresh, text)
            }
        }
    }

    private suspend fun showPreviews(list: List<StretchPreview>, fresh: Boolean, text: String) {
        observer.setStage(AiStage.BUILDING); kotlinx.coroutines.delay(260); observer.finish()
        if (!fresh) chatLines += ChatLine(true, text)
        chatLines += ChatLine(false, if (list.size == 1) "Routine drafted: ${list[0].items.size} stretches." else "${list.size} routines drafted.")
        _state.update { it.copy(phase = BuilderPhase.PREVIEW, previews = list, active = 0, chat = chatLines.toList(), answer = "") }
    }

    private fun missingKey(label: String) = _state.update {
        it.copy(error = "No API key is saved for $label. Add one in Settings, then try again.", errorKind = AiFailureKind.AUTH, errorDetail = null)
    }

    fun cancel() {
        job?.cancel()
        observer.finish()
        _state.update { it.copy(phase = phaseBeforeWork, error = null, errorKind = null, errorDetail = null) }
    }

    /** Re-send the last request after a failure. */
    fun retryLast() { if (lastText.isNotBlank()) send(lastText, lastFresh) }

    /** Hide the failure card and keep the request text to edit. */
    fun dismissError() = _state.update { it.copy(error = null, errorKind = null, errorDetail = null) }

    private fun detailFor(provider: String, model: String, msg: String, w: AiWorkState) =
        "Provider: $provider\nModel: $model\nMessage: $msg" + w.lastDetail.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty()

    fun reset() {
        job?.cancel()
        session = null
        chatLines.clear()
        _state.update { it.copy(phase = BuilderPhase.INPUT, chat = emptyList(), previews = emptyList(), active = 0, answer = "", error = null) }
    }

    // ---- preview editing (local only) ----
    private fun editPreview(f: (StretchPreview) -> StretchPreview) =
        _state.update { s ->
            s.previews.getOrNull(s.active)?.let { p -> s.copy(previews = s.previews.toMutableList().also { it[s.active] = f(p) }) } ?: s
        }

    fun setRoutineName(name: String) = editPreview { it.withName(name.take(StretchLimits.NAME_MAX)) }
    fun setPrep(seconds: Int) = editPreview { it.copy(prepSeconds = StretchLimits.clampPrep(seconds)) }
    fun removeItem(key: String) = editPreview { it.removed(key) }
    fun moveItem(key: String, delta: Int) = editPreview { it.moved(key, delta) }
    fun moveItemTo(from: Int, to: Int) = editPreview { it.movedTo(from, to) }
    /** Undo for a removal: put [item] back at [index] (no-op if already present). */
    fun insertItem(index: Int, item: StretchPreviewItem) = editPreview { p ->
        if (p.items.any { it.key == item.key }) p
        else p.copy(items = p.items.toMutableList().also { it.add(index.coerceIn(0, it.size), item) })
    }
    fun setDuration(key: String, seconds: Int) = editPreview { it.withHold(key, seconds) }
    fun nudgeHold(key: String, delta: Int) = editPreview { p ->
        val cur = p.items.firstOrNull { it.key == key }?.stretch?.durationSeconds ?: return@editPreview p
        p.withHold(key, cur + delta)
    }
    fun renameItem(key: String, name: String) {
        val sess = session ?: return
        if (name.isBlank()) return
        editPreview { p -> p.updated(key) { sess.rematch(it, name) } }
    }

    fun save() {
        val sess = session ?: return
        val all = _state.value.previews.filter { it.canSave }
        if (all.isEmpty() || _state.value.saving) return
        _state.update { it.copy(saving = true, error = null) }
        safeLaunch(onError = { _state.update { s -> s.copy(saving = false, error = "Could not save the routine. Nothing was changed.") } }) {
            if (all.size == 1) sess.confirm(repository, all[0]) else sess.confirmAll(repository, all)
            _state.update { it.copy(saving = false, phase = BuilderPhase.SAVED) }
        }
    }

    private companion object {
        const val KEY_INPUT = "ai_stretch_input"
        const val KEY_PROVIDER = "ai_stretch_provider"
        const val KEY_NOTICE = "notice_ack"
    }
}
