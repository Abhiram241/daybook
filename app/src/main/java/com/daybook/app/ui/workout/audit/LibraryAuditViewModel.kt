package com.daybook.app.ui.workout.audit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daybook.app.data.ai.AiFailureKind
import com.daybook.app.data.ai.AiKeyStore
import com.daybook.app.data.ai.AiProviderChoice
import com.daybook.app.data.ai.AiProviderId
import com.daybook.app.data.ai.AiProviderRegistry
import com.daybook.app.data.ai.AiProviderState
import com.daybook.app.data.ai.AiRequestObserver
import com.daybook.app.data.ai.AiResult
import com.daybook.app.data.ai.AiWorkState
import com.daybook.app.data.ai.classifyAiFailure
import com.daybook.app.data.ai.routine.AiJsonExtractor
import com.daybook.app.data.ai.routine.RoutineAiAccess
import com.daybook.app.data.audit.AuditEntry
import com.daybook.app.data.audit.AuditKind
import com.daybook.app.data.audit.AuditPlan
import com.daybook.app.data.audit.AuditScope
import com.daybook.app.data.audit.DuplicateGroup
import com.daybook.app.data.audit.LibraryAuditLogic
import com.daybook.app.data.audit.LibraryAuditRepository
import com.daybook.app.data.audit.PropertyFix
import com.daybook.app.data.audit.Severity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class AuditPhase { SETUP, SCANNING, REVIEW, APPLYING, DONE }

data class AuditUiState(
    val phase: AuditPhase = AuditPhase.SETUP,
    val scope: AuditScope = AuditScope.BOTH,
    val useAi: Boolean = true,
    val provider: AiProviderId? = null,
    val providerStates: Map<AiProviderId, AiProviderState> = emptyMap(),
    val noticeAcknowledged: Boolean = false,
    val batchLabel: String = "",
    val entries: Map<String, AuditEntry> = emptyMap(),
    val groups: List<DuplicateGroup> = emptyList(),
    val fixes: List<PropertyFix> = emptyList(),
    val keepers: Map<String, String> = emptyMap(),
    val mergeChecked: Set<String> = emptySet(),
    val fixChecked: Set<String> = emptySet(),
    val severity: Severity? = null,
    val query: String = "",
    val warnings: List<String> = emptyList(),
    val error: String? = null,
    val errorKind: AiFailureKind? = null,
    val hasBackup: Boolean = false,
    val summary: String? = null
)

@HiltViewModel
class LibraryAuditViewModel @Inject constructor(
    private val repo: LibraryAuditRepository,
    private val keyStore: AiKeyStore,
    private val choice: AiProviderChoice,
    private val access: RoutineAiAccess
) : ViewModel() {

    private val observer = AiRequestObserver()
    val work: StateFlow<AiWorkState> = observer.state

    private val _state = MutableStateFlow(
        AuditUiState(
            providerStates = keyStore.states.value,
            provider = choice.resolve(AiProviderChoice.FEATURE_LIBRARY_AUDIT, keyStore.states.value)
                ?: choice.lastChoice(AiProviderChoice.FEATURE_LIBRARY_AUDIT) ?: choice.defaultProvider.value,
            noticeAcknowledged = access.noticeAcknowledged(),
            hasBackup = repo.lastBackup() != null
        )
    )
    val state: StateFlow<AuditUiState> = _state.asStateFlow()

    /** One-shot snackbar messages: (text, offersUndo). */
    private val _events = MutableSharedFlow<Pair<String, Boolean>>(extraBufferCapacity = 4)
    val events: SharedFlow<Pair<String, Boolean>> = _events.asSharedFlow()

    private var job: Job? = null

    init {
        viewModelScope.launch {
            keyStore.states.collect { s -> _state.update { it.copy(providerStates = s) } }
        }
    }

    fun setScope(s: AuditScope) = _state.update { it.copy(scope = s) }
    fun setUseAi(v: Boolean) = _state.update { it.copy(useAi = v) }
    fun selectProvider(id: AiProviderId) {
        choice.remember(AiProviderChoice.FEATURE_LIBRARY_AUDIT, id)
        _state.update { it.copy(provider = id) }
    }
    fun acknowledgeNotice() { access.acknowledge(); _state.update { it.copy(noticeAcknowledged = true) } }
    fun setSeverity(s: Severity?) = _state.update { it.copy(severity = s) }
    fun setQuery(q: String) = _state.update { it.copy(query = q) }
    fun dismissError() = _state.update { it.copy(error = null, errorKind = null) }
    fun backToSetup() = _state.update { it.copy(phase = AuditPhase.SETUP, error = null, summary = null) }

    fun cancel() {
        job?.cancel()
        observer.finish()
        _state.update { it.copy(phase = AuditPhase.SETUP) }
    }

    // ------------------------------------------------------------------ scan

    fun scan() {
        val s0 = _state.value
        if (s0.phase == AuditPhase.SCANNING) return
        val aiCreds = if (s0.useAi) {
            val p = s0.provider
            val st = p?.let { s0.providerStates[it] }
            if (p == null || st?.hasKey != true || st.model.isBlank()) {
                _state.update { it.copy(error = "Pick an AI provider with a key and a model, or turn AI off for a local-only scan.", errorKind = null) }
                return
            }
            if (!s0.noticeAcknowledged) return
            Triple(p, st.apiKey.orEmpty(), st.model)
        } else null

        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(phase = AuditPhase.SCANNING, error = null, errorKind = null, warnings = emptyList(), batchLabel = "Reading your library") }
            try {
                val entries = repo.load(s0.scope)
                val byId = entries.associateBy { it.id }
                val localGroups = LibraryAuditLogic.findDuplicateGroups(entries)
                val localFixes = LibraryAuditLogic.localPropertyFixes(entries)
                var aiGroups = emptyList<DuplicateGroup>()
                var aiFixes = emptyList<PropertyFix>()
                val warnings = ArrayList<String>()
                if (aiCreds != null) {
                    val (provider, key, model) = aiCreds
                    val observed = observer.wrap(AiProviderRegistry.forId(provider))
                    observer.begin(provider.label)
                    val kinds = listOf(AuditKind.GYM, AuditKind.STRETCH).filter { k -> entries.any { it.kind == k } }
                    val batches = kinds.flatMap { k -> LibraryAuditLogic.batches(entries.filter { it.kind == k }).map { k to it } }
                    val gAcc = ArrayList<DuplicateGroup>()
                    val fAcc = ArrayList<PropertyFix>()
                    var skipped = 0
                    for ((i, pair) in batches.withIndex()) {
                        val (kind, batch) = pair
                        _state.update { it.copy(batchLabel = "Batch ${i + 1} of ${batches.size}") }
                        val (json, idMap) = LibraryAuditLogic.batchJson(batch)
                        val r = observed.complete(key, model, LibraryAuditLogic.prompt(kind, json))
                        when (r) {
                            is AiResult.Success -> {
                                val obj = AiJsonExtractor.extractObject(r.text)
                                if (obj == null) { skipped++ } else {
                                    val parsed = LibraryAuditLogic.parseAiReply(obj, idMap)
                                    fAcc += parsed.fixes
                                    gAcc += parsed.groups
                                }
                            }
                            is AiResult.Failure -> {
                                val kindF = classifyAiFailure(r.message)
                                if (!kindF.retryable) {
                                    observer.finish()
                                    _state.update { it.copy(phase = AuditPhase.SETUP, error = r.message, errorKind = kindF) }
                                    return@launch
                                }
                                skipped++
                            }
                        }
                    }
                    observer.finish()
                    if (skipped > 0) warnings += "$skipped of ${batches.size} AI batches failed and were skipped. Local checks still ran."
                    aiGroups = gAcc
                    aiFixes = fAcc
                }
                val groups = LibraryAuditLogic.mergeGroups(localGroups + aiGroups, byId)
                val fixes = LibraryAuditLogic.mergeFixes(localFixes, aiFixes)
                _state.update {
                    it.copy(
                        phase = AuditPhase.REVIEW, entries = byId, groups = groups, fixes = fixes,
                        keepers = groups.associate { g -> g.id to g.keeperId },
                        mergeChecked = groups.filter { g -> g.severity == Severity.HIGH }.map { g -> g.id }.toSet(),
                        fixChecked = fixes.map { f -> f.key }.toSet(),
                        severity = null, query = "", warnings = warnings, summary = null
                    )
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                observer.finish()
                _state.update { it.copy(phase = AuditPhase.SETUP, error = "Scan failed: ${t.message ?: "unknown error"}") }
            }
        }
    }

    // ------------------------------------------------------------------ review selection

    fun setKeeper(groupId: String, id: String) = _state.update { it.copy(keepers = it.keepers + (groupId to id)) }
    fun toggleMerge(groupId: String) = _state.update {
        it.copy(mergeChecked = if (groupId in it.mergeChecked) it.mergeChecked - groupId else it.mergeChecked + groupId)
    }
    fun toggleFix(key: String) = _state.update {
        it.copy(fixChecked = if (key in it.fixChecked) it.fixChecked - key else it.fixChecked + key)
    }

    /** Selects or clears everything currently VISIBLE under the severity filter and search. */
    fun selectAllVisible(select: Boolean) = _state.update { s ->
        val gv = visibleGroups(s).map { it.id }.toSet()
        val fv = visibleFixes(s).map { it.key }.toSet()
        s.copy(
            mergeChecked = if (select) s.mergeChecked + gv else s.mergeChecked - gv,
            fixChecked = if (select) s.fixChecked + fv else s.fixChecked - fv
        )
    }

    // ------------------------------------------------------------------ apply / undo

    fun apply() {
        val s = _state.value
        if (s.phase != AuditPhase.REVIEW) return
        val merges = s.groups.filter { it.id in s.mergeChecked }.mapNotNull { g ->
            val keeper = s.keepers[g.id] ?: g.keeperId
            val remove = g.memberIds.filter { it != keeper }
            if (remove.isEmpty()) null else AuditPlan.MergeOp(g.kind, keeper, remove)
        }
        val fixes = s.fixes.filter { it.key in s.fixChecked }
        if (merges.isEmpty() && fixes.isEmpty()) {
            _events.tryEmit("Nothing selected." to false)
            return
        }
        _state.update { it.copy(phase = AuditPhase.APPLYING, error = null) }
        viewModelScope.launch {
            try {
                val r = repo.apply(AuditPlan(merges, fixes))
                val parts = buildList {
                    if (r.merged > 0) add("merged ${r.merged} duplicate${if (r.merged == 1) "" else "s"}")
                    if (r.fixed > 0) add("fixed ${r.fixed} propert${if (r.fixed == 1) "y" else "ies"}")
                    if (r.repointed > 0) add("re-pointed ${r.repointed} reference${if (r.repointed == 1) "" else "s"}")
                    if (r.skippedBuiltin > 0) add("kept ${r.skippedBuiltin} built-in")
                }
                val text = "Audit applied: " + parts.joinToString(", ") + "."
                _state.update { it.copy(phase = AuditPhase.DONE, summary = text, hasBackup = true, groups = emptyList(), fixes = emptyList()) }
                _events.tryEmit(text to true)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                _state.update { it.copy(phase = AuditPhase.REVIEW, error = "Nothing was changed: ${t.message ?: "apply failed"}") }
            }
        }
    }

    fun undo() {
        viewModelScope.launch {
            try {
                val n = repo.restore()
                if (n < 0) { _events.tryEmit("No audit backup found." to false); return@launch }
                _state.update { it.copy(phase = AuditPhase.SETUP, summary = null, groups = emptyList(), fixes = emptyList()) }
                _events.tryEmit("Restored the last audit backup ($n rows)." to false)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                _events.tryEmit("Restore failed: ${t.message}" to false)
            }
        }
    }

    // ------------------------------------------------------------------ filtering (shared with UI)

    companion object {
        fun visibleGroups(s: AuditUiState): List<DuplicateGroup> {
            val q = s.query.trim().lowercase()
            return s.groups.filter { g ->
                (s.severity == null || g.severity == s.severity) &&
                    (q.isEmpty() || g.memberIds.any { s.entries[it]?.name?.lowercase()?.contains(q) == true })
            }
        }

        fun visibleFixes(s: AuditUiState): List<PropertyFix> {
            val q = s.query.trim().lowercase()
            return s.fixes.filter { f ->
                (s.severity == null || f.severity == s.severity) &&
                    (q.isEmpty() || f.targetName.lowercase().contains(q) || f.after.lowercase().contains(q))
            }
        }
    }
}
