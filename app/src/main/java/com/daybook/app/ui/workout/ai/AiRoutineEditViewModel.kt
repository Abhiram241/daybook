package com.daybook.app.ui.workout.ai

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.daybook.app.data.AppSettingsRepository
import com.daybook.app.data.RoutineExerciseDraft
import com.daybook.app.data.WorkoutRepository
import com.daybook.app.data.ai.AiFailureKind
import com.daybook.app.data.ai.AiProviderId
import com.daybook.app.data.ai.AiProviderRegistry
import com.daybook.app.data.ai.AiRequestObserver
import com.daybook.app.data.ai.AiStage
import com.daybook.app.data.ai.AiWorkState
import com.daybook.app.data.ai.classifyAiFailure
import com.daybook.app.data.ai.routine.AiRoutineRepository
import com.daybook.app.data.ai.routine.CatalogEntry
import com.daybook.app.data.ai.routine.DiffStatus
import com.daybook.app.data.ai.routine.EditResult
import com.daybook.app.data.ai.routine.PreviewItem
import com.daybook.app.data.ai.routine.RoutineAiAccess
import com.daybook.app.data.ai.routine.RoutineAiEditor
import com.daybook.app.data.ai.routine.RoutineDiff
import com.daybook.app.data.ai.routine.RoutinePreview
import com.daybook.app.data.ai.routine.RoutineResolver
import com.daybook.app.data.ai.routine.ValidRoutine
import com.daybook.app.data.workout.WeightUnit
import com.daybook.app.data.workout.kgToLb
import com.daybook.app.data.workout.parseWeightUnit
import com.daybook.app.util.safeLaunch
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

enum class EditPhase { LOADING, INPUT, WORKING, DIFF, APPLIED, MISSING }

data class EditUiState(
    val phase: EditPhase = EditPhase.LOADING,
    val before: RoutinePreview? = null,
    val instruction: String = "",
    val providers: List<AiProviderId> = emptyList(),
    val providerStates: Map<AiProviderId, com.daybook.app.data.ai.AiProviderState> = emptyMap(),
    val selectedProvider: AiProviderId? = null,
    val model: String = "",
    val noticeAcknowledged: Boolean = false,
    val weightUnit: WeightUnit = WeightUnit.KG,
    val proposal: RoutinePreview? = null,
    val diff: RoutineDiff? = null,
    /** The instructions applied so far to reach [proposal] (shown as a trail). */
    val trail: List<String> = emptyList(),
    val error: String? = null,
    val errorKind: AiFailureKind? = null,
    val errorDetail: String? = null,
    val applying: Boolean = false,
    val undone: Boolean = false
)

/** "Edit with AI" for an existing Beast routine: instruction -> AI -> diff preview -> Apply (same id) / Discard / Refine. */
@HiltViewModel
class AiRoutineEditViewModel @Inject constructor(
    private val access: RoutineAiAccess,
    private val choice: com.daybook.app.data.ai.AiProviderChoice,
    private val workout: WorkoutRepository,
    private val aiRepo: AiRoutineRepository,
    settings: AppSettingsRepository,
    savedState: SavedStateHandle
) : ViewModel() {

    private val routineId: String? = savedState["routineId"]
    private val _state = MutableStateFlow(EditUiState(noticeAcknowledged = access.noticeAcknowledged()))
    val state: StateFlow<EditUiState> = _state.asStateFlow()
    private val observer = AiRequestObserver()
    val work: StateFlow<AiWorkState> = observer.state

    private var catalog: List<CatalogEntry> = emptyList()
    private var originalName = ""
    private var originalNotes: String? = null
    private var originalDrafts: List<RoutineExerciseDraft> = emptyList()
    private var job: Job? = null
    private var lastInstruction = ""

    init {
        safeLaunch {
            access.states.collect {
                val avail = access.available()
                _state.update { s ->
                    val chosen = s.selectedProvider ?: choice.resolve(com.daybook.app.data.ai.AiProviderChoice.FEATURE_ROUTINE_BUILDER, access.states.value)
                    s.copy(providers = avail, providerStates = access.states.value, selectedProvider = chosen, model = chosen?.let { p -> access.states.value[p]?.model }.orEmpty())
                }
            }
        }
        safeLaunch {
            settings.observeSettings().collect { st -> _state.update { it.copy(weightUnit = parseWeightUnit(st.weightUnit)) } }
        }
        safeLaunch { load() }
    }

    private suspend fun load() {
        val id = routineId
        val r = id?.let { workout.observeRoutine(it).first() }
        if (id == null || r == null) { _state.update { it.copy(phase = EditPhase.MISSING) }; return }
        val rows = workout.observeRoutineExercises(id).first().sortedBy { it.orderIndex }
        originalName = r.name
        originalNotes = r.notes
        originalDrafts = rows.map {
            RoutineExerciseDraft(
                id = it.id, exerciseId = it.exerciseId, targetSets = it.targetSets, targetReps = it.targetReps,
                targetWeightKg = it.targetWeightKg, targetDurationSeconds = it.targetDurationSeconds,
                targetDistanceMeters = it.targetDistanceMeters, restSeconds = it.restSeconds, notes = it.notes
            )
        }
        catalog = aiRepo.loadCatalog()
        val items = originalDrafts.map { d ->
            val ex = workout.resolveExercise(d.exerciseId)
            RoutineResolver.shape(
                PreviewItem(
                    key = d.id, name = ex?.name ?: "Unknown exercise", existingId = d.exerciseId, newSpec = null,
                    trackingMode = ex?.trackingMode ?: "WEIGHT_REPS", sets = d.targetSets ?: 3, reps = d.targetReps,
                    weightKg = d.targetWeightKg, durationSeconds = d.targetDurationSeconds,
                    distanceMeters = d.targetDistanceMeters, restSeconds = d.restSeconds, notes = d.notes
                )
            )
        }
        _state.update { it.copy(phase = EditPhase.INPUT, before = RoutinePreview(r.name, r.notes, items)) }
    }

    fun setInstruction(t: String) = _state.update { it.copy(instruction = t.take(600)) }
    fun selectProvider(p: AiProviderId) {
        choice.remember(com.daybook.app.data.ai.AiProviderChoice.FEATURE_ROUTINE_BUILDER, p)
        _state.update { it.copy(selectedProvider = p, model = access.states.value[p]?.model.orEmpty()) }
    }
    fun acknowledgeNotice() { access.acknowledge(); _state.update { it.copy(noticeAcknowledged = true) } }

    fun canSubmit(s: EditUiState = _state.value) =
        s.noticeAcknowledged && s.selectedProvider != null && s.selectedProvider in s.providers && s.model.isNotBlank() && s.instruction.isNotBlank() && s.before != null

    /** First instruction, or a refinement of the current proposal (diff stays against the saved routine). */
    fun submit() {
        val s = _state.value
        if (!canSubmit(s)) return
        run(s.instruction.trim(), base = s.proposal ?: s.before!!)
    }

    fun retryLast() { val s = _state.value; if (lastInstruction.isNotBlank()) run(lastInstruction, base = s.proposal ?: s.before ?: return) }

    private fun run(instruction: String, base: RoutinePreview) {
        val s = _state.value
        val creds = access.credentials(s.selectedProvider) ?: return
        val before = s.before ?: return
        lastInstruction = instruction
        observer.begin(creds.provider.label)
        val returnTo = if (s.proposal != null) EditPhase.DIFF else EditPhase.INPUT
        _state.update { it.copy(phase = EditPhase.WORKING, error = null, errorKind = null, errorDetail = null) }
        job?.cancel()
        job = safeLaunch {
            val editor = RoutineAiEditor(observer.wrap(AiProviderRegistry.forId(creds.provider)))
            when (val r = editor.edit(creds.apiKey, creds.model, base, instruction, catalog.map { it.name }, s.weightUnit)) {
                is EditResult.Failure -> {
                    val w = observer.state.value
                    observer.finish()
                    _state.update {
                        it.copy(
                            phase = returnTo, error = r.message,
                            errorKind = classifyAiFailure(r.message, System.currentTimeMillis() - w.startedAtMs),
                            errorDetail = "Provider: ${creds.provider.label}\nModel: ${creds.model}\nMessage: ${r.message}" +
                                w.lastDetail.takeIf { d -> d.isNotBlank() }?.let { d -> "\n$d" }.orEmpty()
                        )
                    }
                }
                is EditResult.Proposal -> {
                    observer.setStage(AiStage.BUILDING); delay(240); observer.finish()
                    val proposal = RoutineResolver.resolve(r.routine.keepName(before), catalog)
                    val diff = RoutineDiff.compute(before, proposal) { kg -> weightText(kg, s.weightUnit) }
                    _state.update {
                        it.copy(
                            phase = EditPhase.DIFF, proposal = proposal, diff = diff, instruction = "",
                            trail = it.trail + instruction
                        )
                    }
                }
            }
        }
    }

    fun cancel() {
        job?.cancel(); observer.finish()
        _state.update { it.copy(phase = if (it.proposal != null) EditPhase.DIFF else EditPhase.INPUT) }
    }

    fun dismissError() = _state.update { it.copy(error = null, errorKind = null, errorDetail = null) }

    /** Drop the proposal and go back to typing a fresh instruction against the saved routine. */
    fun discardProposal() = _state.update {
        it.copy(phase = EditPhase.INPUT, proposal = null, diff = null, trail = emptyList(), instruction = "", error = null)
    }

    /** Keep the proposal, type another instruction on top of it. */
    fun refine() = _state.update { it.copy(phase = EditPhase.INPUT, instruction = "", error = null) }

    fun apply() {
        val s = _state.value
        val proposal = s.proposal ?: return
        val diff = s.diff ?: return
        val id = routineId ?: return
        if (s.applying || !proposal.canSave) return
        _state.update { it.copy(applying = true, error = null) }
        val kept = diff.rows.filter { it.status == DiffStatus.UNCHANGED || it.status == DiffStatus.MOVED }
            .mapNotNull { row -> originalDrafts.firstOrNull { it.id == row.beforeKey }?.let { row.item.key to it } }.toMap()
        // Changed rows keep their original row id too (so per-row history links survive).
        val reuseId = diff.rows.mapNotNull { r -> r.beforeKey?.let { r.item.key to it } }.toMap()
        safeLaunch(onError = { _state.update { st -> st.copy(applying = false, error = "Could not update the routine. Nothing was changed.", errorKind = null) } }) {
            aiRepo.applyToRoutine(id, proposal.toSavePlan()) { slot ->
                kept[slot.item.key] ?: reuseId[slot.item.key]?.let { rid ->
                    // changed row: new numbers, same row id
                    slot.existingId?.let { ex ->
                        RoutineExerciseDraft(
                            id = rid, exerciseId = ex, targetSets = slot.item.sets, targetReps = slot.item.reps,
                            targetWeightKg = slot.item.weightKg, targetDurationSeconds = slot.item.durationSeconds,
                            targetDistanceMeters = slot.item.distanceMeters, restSeconds = slot.item.restSeconds, notes = slot.item.notes
                        )
                    }
                }
            }
            _state.update { it.copy(applying = false, phase = EditPhase.APPLIED, undone = false) }
        }
    }

    fun undo() {
        val id = routineId ?: return
        safeLaunch {
            aiRepo.restore(id, originalName, originalNotes, originalDrafts)
            _state.update { it.copy(undone = true) }
        }
    }

    /** Edit again after Apply or Undo, against the routine as it now is. */
    fun startOver() {
        _state.update { it.copy(phase = EditPhase.LOADING, proposal = null, diff = null, trail = emptyList(), instruction = "") }
        safeLaunch { load() }
    }

    private fun ValidRoutine.keepName(before: RoutinePreview) =
        if (name == "AI routine") copy(name = before.name) else this

    private fun weightText(kg: Float, unit: WeightUnit): String =
        if (unit == WeightUnit.LB) RoutineDiff.fmt(kgToLb(kg)) + " lb" else RoutineDiff.fmt(kg) + " kg"
}
