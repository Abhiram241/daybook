package com.daybook.app.ui.workout.ai

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.daybook.app.data.AppSettingsRepository
import com.daybook.app.data.ai.AiKeyStore
import com.daybook.app.data.ai.AiProviderId
import com.daybook.app.data.ai.AiProviderRegistry
import com.daybook.app.data.ai.AiFailureKind
import com.daybook.app.data.ai.AiRequestObserver
import com.daybook.app.data.ai.AiStage
import com.daybook.app.data.ai.AiWorkState
import com.daybook.app.data.ai.classifyAiFailure
import com.daybook.app.data.ai.routine.AiRoutineEngine
import com.daybook.app.data.ai.routine.AiRoutineRepository
import com.daybook.app.data.ai.routine.AiRoutineSession
import com.daybook.app.data.ai.routine.PreviewItem
import com.daybook.app.data.ai.routine.RoutinePreview
import com.daybook.app.data.ai.routine.RoutineBrief
import com.daybook.app.data.ai.routine.SessionStep
import com.daybook.app.data.workout.WeightUnit
import com.daybook.app.data.workout.parseWeightUnit
import com.daybook.app.util.safeLaunch
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class BuilderPhase { INPUT, WORKING, CHAT, PREVIEW, SAVED }

/** DESCRIBE: goal/equipment/time chips -> AI designs a routine. PASTE: convert text you already have. */
enum class BuilderMode { DESCRIBE, PASTE }

data class ChatLine(val fromUser: Boolean, val text: String)

data class BuilderUiState(
    val phase: BuilderPhase = BuilderPhase.INPUT,
    val input: String = "",
    val mode: BuilderMode = BuilderMode.DESCRIBE,
    val brief: RoutineBrief = RoutineBrief(),
    val answer: String = "",
    val providers: List<AiProviderId> = emptyList(),
    val providerStates: Map<AiProviderId, com.daybook.app.data.ai.AiProviderState> = emptyMap(),
    val selectedProvider: AiProviderId? = null,
    val model: String = "",
    val noticeAcknowledged: Boolean = false,
    val chat: List<ChatLine> = emptyList(),
    val preview: RoutinePreview? = null,
    val weightUnit: WeightUnit = WeightUnit.KG,
    val error: String? = null,
    val errorKind: AiFailureKind? = null,
    val errorDetail: String? = null,
    val saving: Boolean = false
)

/** AI_ROUTINE_BUILDER_PLAN.md §8. Holds no API key in state; the key is read at call time. */
@HiltViewModel
class AiRoutineBuilderViewModel @Inject constructor(
    private val keyStore: AiKeyStore,
    private val choice: com.daybook.app.data.ai.AiProviderChoice,
    private val settings: AppSettingsRepository,
    private val repository: AiRoutineRepository,
    private val savedState: SavedStateHandle,
    @ApplicationContext context: Context
) : ViewModel() {

    private val prefs = context.getSharedPreferences("daybook_ai_routine", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(
        BuilderUiState(
            input = savedState.get<String>(KEY_INPUT).orEmpty(),
            noticeAcknowledged = runCatching { prefs.getBoolean(KEY_NOTICE, false) }.getOrDefault(false)
        )
    )
    val state: StateFlow<BuilderUiState> = _state.asStateFlow()

    private var session: AiRoutineSession? = null
    private var job: Job? = null
    private val observer = AiRequestObserver()
    /** Live progress of the in-flight request (stage, attempt, retry countdown). */
    val work: StateFlow<AiWorkState> = observer.state
    private var lastText = ""
    private var lastFresh = true
    private var generateMode = false
    private var phaseBeforeWork = BuilderPhase.INPUT

    init {
        safeLaunch {
            keyStore.states.collect { states ->
                val avail = AiProviderId.entries.filter { states[it]?.hasKey == true }
                _state.update { s ->
                    val chosen = s.selectedProvider
                        ?: AiProviderId.fromNameOrNull(savedState.get<String>(KEY_PROVIDER))
                        ?: choice.resolve(com.daybook.app.data.ai.AiProviderChoice.FEATURE_ROUTINE_BUILDER, states)
                    s.copy(providers = avail, providerStates = states, selectedProvider = chosen, model = chosen?.let { states[it]?.model }.orEmpty())
                }
            }
        }
        safeLaunch {
            settings.observeSettings().collect { st ->
                _state.update { it.copy(weightUnit = parseWeightUnit(st.weightUnit)) }
            }
        }
    }

    fun setInput(text: String) {
        savedState[KEY_INPUT] = text.take(20_000)
        _state.update { it.copy(input = text.take(20_000)) }
    }

    fun setAnswer(text: String) = _state.update { it.copy(answer = text) }

    fun selectProvider(id: AiProviderId) {
        savedState[KEY_PROVIDER] = id.name
        choice.remember(com.daybook.app.data.ai.AiProviderChoice.FEATURE_ROUTINE_BUILDER, id)
        session = null // a different provider starts a fresh conversation
        _state.update { it.copy(selectedProvider = id, model = keyStore.states.value[id]?.model.orEmpty()) }
    }

    fun acknowledgeNotice() {
        runCatching { prefs.edit().putBoolean(KEY_NOTICE, true).apply() }
        _state.update { it.copy(noticeAcknowledged = true) }
    }

    fun setMode(m: BuilderMode) = _state.update { it.copy(mode = m) }
    fun setBrief(f: (RoutineBrief) -> RoutineBrief) = _state.update { it.copy(brief = f(it.brief)) }

    fun canStart(s: BuilderUiState = _state.value): Boolean =
        s.noticeAcknowledged && s.selectedProvider != null && s.selectedProvider in s.providers && s.model.isNotBlank() &&
            if (s.mode == BuilderMode.DESCRIBE) s.brief.isMeaningful else s.input.isNotBlank()

    fun start() {
        val s = _state.value
        if (!canStart(s)) return
        session = null
        chatLines.clear()
        generateMode = s.mode == BuilderMode.DESCRIBE
        send(if (generateMode) s.brief.toUserMessage() else s.input, fresh = true)
    }

    fun sendAnswer() {
        val text = _state.value.answer
        if (text.isBlank()) return
        send(text, fresh = false)
    }

    /** From the preview: ask for a change ("make it 3 sets") using the same conversation. */
    fun requestChange(text: String) { if (text.isNotBlank()) send(text, fresh = false) }

    fun backToChat() = _state.update { it.copy(phase = BuilderPhase.CHAT, error = null, errorKind = null, errorDetail = null) }

    private val chatLines = ArrayList<ChatLine>()

    private fun send(text: String, fresh: Boolean) {
        val provider = _state.value.selectedProvider ?: return
        val apiKey = keyStore.states.value[provider]?.apiKey ?: return
        val model = _state.value.model
        phaseBeforeWork = if (fresh) BuilderPhase.INPUT else _state.value.phase
        lastText = text; lastFresh = fresh
        observer.begin(provider.label)
        _state.update { it.copy(phase = BuilderPhase.WORKING, error = null, errorKind = null, errorDetail = null) }
        job?.cancel()
        job = safeLaunch {
            val unit = _state.value.weightUnit
            val sess = session ?: AiRoutineSession(
                AiRoutineEngine(observer.wrap(AiProviderRegistry.forId(provider)), generate = generateMode), repository.loadCatalog(), unit
            ).also { session = it }
            when (val step = sess.submit(text, apiKey, model)) {
                is SessionStep.Failed -> {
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
                is SessionStep.Asked -> {
                    observer.setStage(AiStage.BUILDING); kotlinx.coroutines.delay(220); observer.finish()
                    chatLines += ChatLine(true, if (fresh) (if (generateMode) "Your request was sent." else "Your routine was sent.") else text)
                    chatLines += ChatLine(false, step.questions.joinToString("\n") { "- $it" })
                    _state.update { it.copy(phase = BuilderPhase.CHAT, chat = chatLines.toList(), answer = "") }
                }
                is SessionStep.Preview -> {
                    observer.setStage(AiStage.BUILDING); kotlinx.coroutines.delay(260); observer.finish()
                    if (!fresh) chatLines += ChatLine(true, text)
                    chatLines += ChatLine(false, "Routine drafted: ${step.preview.items.size} exercises.")
                    _state.update {
                        it.copy(phase = BuilderPhase.PREVIEW, preview = step.preview, chat = chatLines.toList(), answer = "")
                    }
                }
            }
        }
    }

    /** Cancel an in-flight request; the conversation stays as it was. */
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
        _state.update { it.copy(phase = BuilderPhase.INPUT, chat = emptyList(), preview = null, answer = "", error = null) }
    }

    // ---- preview editing (local only, nothing persisted) ----
    private fun editPreview(f: (RoutinePreview) -> RoutinePreview) =
        _state.update { s -> s.preview?.let { s.copy(preview = f(it)) } ?: s }

    fun setRoutineName(name: String) = editPreview { it.withName(name.take(60)) }
    fun removeItem(key: String) = editPreview { it.removed(key) }
    fun moveItem(key: String, delta: Int) = editPreview { it.moved(key, delta) }
    /** Drag reorder: move the item at [from] to [to]. */
    fun moveItemTo(from: Int, to: Int) = editPreview { p ->
        if (from !in p.items.indices || to !in p.items.indices || from == to) p
        else p.copy(items = p.items.toMutableList().also { it.add(to, it.removeAt(from)) })
    }
    /** Undo for a removal: put [item] back at [index] (no-op if already present). */
    fun insertItem(index: Int, item: PreviewItem) = editPreview { p ->
        if (p.items.any { it.key == item.key }) p
        else p.copy(items = p.items.toMutableList().also { it.add(index.coerceIn(0, it.size), item) })
    }
    fun updateItem(key: String, f: (PreviewItem) -> PreviewItem) = editPreview { it.updated(key) { i -> RoutineShape.shape(f(i)) } }
    fun renameItem(key: String, name: String) {
        val sess = session ?: return
        if (name.isBlank()) return
        editPreview { p -> p.updated(key) { sess.rematch(it, name) } }
    }

    fun save() {
        val sess = session ?: return
        val p = _state.value.preview ?: return
        if (!p.canSave || _state.value.saving) return
        _state.update { it.copy(saving = true, error = null) }
        safeLaunch(onError = { _state.update { s -> s.copy(saving = false, error = "Could not save the routine. Nothing was changed.") } }) {
            sess.confirm(repository, p)
            _state.update { it.copy(saving = false, phase = BuilderPhase.SAVED) }
        }
    }

    private companion object {
        const val KEY_INPUT = "ai_routine_input"
        const val KEY_PROVIDER = "ai_routine_provider"
        const val KEY_NOTICE = "notice_ack"
    }
}

/** Thin alias so the VM does not import the resolver object twice. */
private object RoutineShape {
    fun shape(i: PreviewItem) = com.daybook.app.data.ai.routine.RoutineResolver.shape(i)
}
