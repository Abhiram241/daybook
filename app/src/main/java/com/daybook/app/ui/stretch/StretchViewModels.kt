package com.daybook.app.ui.stretch

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daybook.app.data.StretchRepository
import com.daybook.app.data.StretchSlotInput
import com.daybook.app.data.model.Stretch
import com.daybook.app.data.model.StretchRoutine
import com.daybook.app.stretch.StretchLimits
import com.daybook.app.stretch.android.StretchSession
import com.daybook.app.stretch.android.StretchSettings
import com.daybook.app.stretch.android.StretchSettingsStore
import com.daybook.app.stretch.engine.RoutinePlan
import com.daybook.app.stretch.engine.StretchEvent
import com.daybook.app.stretch.engine.StretchState
import com.daybook.app.util.safeLaunch
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/** The Stretches tab: routines, library, start, and the speech settings. */
@HiltViewModel
class StretchesViewModel @Inject constructor(
    private val repo: StretchRepository,
    private val session: StretchSession,
    private val settingsStore: StretchSettingsStore,
) : ViewModel() {

    val routines: StateFlow<List<StretchRoutine>> = repo.observeRoutines()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val stretches: StateFlow<List<Stretch>> = repo.observeStretches()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    /** First image file per stretch id (library thumbnails); re-read when images or stretches change. */
    val thumbnails: StateFlow<Map<String, java.io.File>> =
        kotlinx.coroutines.flow.combine(repo.images.version, repo.observeStretches()) { _, list ->
            list.mapNotNull { s -> repo.images.first(s.id)?.let { s.id to it } }.toMap()
        }.flowOn(kotlinx.coroutines.Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val runState: StateFlow<StretchState> = session.state
    val settings: StateFlow<StretchSettings> = settingsStore.settings

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val _messageToken = MutableStateFlow(0)
    val messageToken: StateFlow<Int> = _messageToken.asStateFlow()

    init {
        // Idempotent (flag + INSERT OR IGNORE), safe on every tab entry.
        safeLaunch { repo.ensureStarters(); repo.ensureLibrary() }
    }

    /** Resolves a routine into a plan (null: empty or all slots dangling) on a fresh run id. */
    suspend fun planFor(routineId: String): RoutinePlan? =
        repo.getRoutineDetail(routineId)?.let { StretchLogic.buildPlan(it, UUID.randomUUID().toString()) }

    fun toast(text: String) {
        _message.value = text
        _messageToken.update { it + 1 }
    }

    fun deleteRoutine(id: String) { safeLaunch { repo.deleteRoutine(id) } }
    fun deleteStretch(id: String) { safeLaunch { repo.deleteStretch(id) } }
    fun updateSettings(transform: (StretchSettings) -> StretchSettings) = settingsStore.update(transform)
    val runSession: StretchSession get() = session
}

/** Create or edit one library stretch. `stretchId == null` -> create. */
@HiltViewModel
class StretchEditViewModel @Inject constructor(
    private val repo: StretchRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    data class State(
        val isEdit: Boolean = false,
        val loaded: Boolean = true,
        val name: String = "",
        val duration: String = "30",
        val repeats: String = "",
        val notes: String = "",
        val error: StretchLogic.StretchFormError? = null,
        val busy: Boolean = false,
        val done: Boolean = false,
    )

    private val stretchId: String? = savedStateHandle["stretchId"]
    /** Id of the library stretch being edited, null when creating. */
    val editingId: String? get() = stretchId
    private val _state = MutableStateFlow(State(isEdit = stretchId != null, loaded = stretchId == null))
    val state: StateFlow<State> = _state.asStateFlow()

    init {
        if (stretchId != null) safeLaunch {
            val s = repo.getStretch(stretchId)
            if (s == null) _state.update { it.copy(loaded = true, done = true) }
            else _state.update {
                it.copy(
                    loaded = true, name = s.name, duration = StretchLogic.durationFieldText(s.durationSeconds),
                    repeats = s.repeats.orEmpty(), notes = s.notes.orEmpty(),
                )
            }
        }
    }

    fun setName(v: String) = _state.update { it.copy(name = v.take(StretchLimits.NAME_MAX), error = null) }
    fun setDuration(v: String) = _state.update { it.copy(duration = v.take(8), error = null) }
    fun setRepeats(v: String) = _state.update { it.copy(repeats = v.take(StretchLimits.REPEATS_MAX)) }
    fun setNotes(v: String) = _state.update { it.copy(notes = v.take(StretchLimits.NOTES_MAX)) }

    fun save() {
        val st = _state.value
        if (st.busy) return
        val (ok, err) = StretchLogic.validateStretch(st.name, st.duration, st.repeats, st.notes)
        if (ok == null) { _state.update { it.copy(error = err) }; return }
        _state.update { it.copy(busy = true) }
        safeLaunch(onError = { _state.update { s -> s.copy(busy = false) } }) {
            if (stretchId != null) repo.updateStretch(stretchId, ok.name, ok.durationSec, ok.repeats, ok.notes)
            else repo.createStretch(ok.name, ok.durationSec, ok.repeats, ok.notes)
            _state.update { it.copy(busy = false, done = true) }
        }
    }
}

/** Routine editor: name, default prep, ordered slots with per-slot prep override, create-on-the-go. */
@HiltViewModel
class StretchRoutineEditViewModel @Inject constructor(
    private val repo: StretchRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    /** One slot in the editor. [key] is a stable list key; [overrideText] blank = use routine default. */
    data class SlotDraft(val key: String, val stretchId: String, val overrideText: String = "")

    data class State(
        val isEdit: Boolean = false,
        val name: String = "",
        val prepText: String = StretchRoutine.DEFAULT_PREP_SECONDS.toString(),
        val slots: List<SlotDraft> = emptyList(),
        val error: String? = null,
        val busy: Boolean = false,
        val done: Boolean = false,
        /** Error inside the create-stretch sheet. */
        val createError: StretchLogic.StretchFormError? = null,
        /** Bumped each time a stretch was created and added, so the sheet can close. */
        val createdToken: Int = 0,
    )

    private val routineId: String? = savedStateHandle["routineId"]
    /** Id of the routine being edited, null when creating. */
    val editingId: String? get() = routineId
    private val _state = MutableStateFlow(State(isEdit = routineId != null))
    val state: StateFlow<State> = _state.asStateFlow()

    val library: StateFlow<List<Stretch>> = repo.observeStretches()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        if (routineId != null) safeLaunch {
            val d = repo.getRoutineDetail(routineId)
            if (d == null) _state.update { it.copy(done = true) }
            else _state.update {
                it.copy(
                    name = d.routine.name, prepText = d.routine.prepSeconds.toString(),
                    slots = d.slots.map { s ->
                        SlotDraft(s.item.id, s.item.stretchId, s.item.prepOverrideSeconds?.toString().orEmpty())
                    },
                )
            }
        }
    }

    fun setName(v: String) = _state.update { it.copy(name = v.take(StretchLimits.NAME_MAX), error = null) }
    fun setPrep(v: String) = _state.update { it.copy(prepText = v.filter(Char::isDigit).take(3), error = null) }
    fun setOverride(key: String, v: String) = _state.update { st ->
        st.copy(slots = st.slots.map { if (it.key == key) it.copy(overrideText = v.filter(Char::isDigit).take(3)) else it }, error = null)
    }

    fun addExisting(stretchId: String) = _state.update { st ->
        if (st.slots.size >= StretchLimits.MAX_ITEMS_PER_ROUTINE) st.copy(error = "A routine holds at most ${StretchLimits.MAX_ITEMS_PER_ROUTINE} stretches")
        else st.copy(slots = st.slots + SlotDraft(UUID.randomUUID().toString(), stretchId))
    }

    fun move(from: Int, to: Int) = _state.update { it.copy(slots = StretchLogic.moved(it.slots, from, to)) }
    fun remove(key: String) = _state.update { st -> st.copy(slots = st.slots.filterNot { it.key == key }) }
    fun clearCreateError() = _state.update { it.copy(createError = null) }

    /** Create a stretch inside the editor: saved to the reusable library AND appended as a slot. */
    fun createAndAdd(name: String, duration: String, repeats: String, notes: String) {
        val (ok, err) = StretchLogic.validateStretch(name, duration, repeats, notes)
        if (ok == null) { _state.update { it.copy(createError = err) }; return }
        safeLaunch(onError = { t -> _state.update { it.copy(error = t.message ?: "Could not create stretch") } }) {
            val s = repo.createStretch(ok.name, ok.durationSec, ok.repeats, ok.notes)
            _state.update {
                it.copy(createError = null, createdToken = it.createdToken + 1).let { n ->
                    if (n.slots.size >= StretchLimits.MAX_ITEMS_PER_ROUTINE) n
                    else n.copy(slots = n.slots + SlotDraft(UUID.randomUUID().toString(), s.id))
                }
            }
        }
    }

    fun save() {
        val st = _state.value
        if (st.busy) return
        if (st.name.isBlank()) { _state.update { it.copy(error = "Give the routine a name") }; return }
        val prep = StretchLogic.parsePrep(st.prepText)
            ?: run { _state.update { it.copy(error = "Prep wait must be 0 to ${StretchLimits.MAX_PREP_SECONDS} seconds") }; return }
        val inputs = ArrayList<StretchSlotInput>(st.slots.size)
        for (slot in st.slots) {
            val ov = if (slot.overrideText.isBlank()) null
            else StretchLogic.parsePrep(slot.overrideText)
                ?: run { _state.update { it.copy(error = "A prep override must be 0 to ${StretchLimits.MAX_PREP_SECONDS} seconds") }; return }
            inputs += StretchSlotInput(slot.stretchId, ov)
        }
        _state.update { it.copy(busy = true, error = null) }
        safeLaunch(onError = { t -> _state.update { it.copy(busy = false, error = t.message ?: "Could not save") } }) {
            repo.saveRoutine(routineId, st.name, prep, inputs)
            _state.update { it.copy(busy = false, done = true) }
        }
    }
}

/** Runner + completion: thin view of the process-wide session. */
@HiltViewModel
class StretchRunnerViewModel @Inject constructor(
    private val session: StretchSession,
) : ViewModel() {
    val state: StateFlow<StretchState> = session.state
    fun send(event: StretchEvent) = session.send(event)
}
