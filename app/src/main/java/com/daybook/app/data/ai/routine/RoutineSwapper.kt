package com.daybook.app.data.ai.routine

import com.daybook.app.data.ai.AiProviderRegistry
import com.daybook.app.data.ai.AiRequestObserver
import javax.inject.Inject
import javax.inject.Singleton

data class SwapSuggestion(val name: String, val reason: String?, val match: CatalogEntry?)

sealed interface SwapOutcome {
    data class Found(val items: List<SwapSuggestion>) : SwapOutcome
    data class Failure(val message: String) : SwapOutcome
    data object NoKey : SwapOutcome
    data object NeedsNotice : SwapOutcome
}

/** "Suggest swap" for one exercise: same-muscle alternatives, matched to the library where possible. */
@Singleton
class RoutineSwapper @Inject constructor(
    private val access: RoutineAiAccess,
    private val repository: AiRoutineRepository
) {
    fun noticeAcknowledged() = access.noticeAcknowledged()
    fun acknowledge() = access.acknowledge()
    fun hasKey() = access.credentials(null) != null

    suspend fun suggest(
        exerciseId: String, exerciseName: String, muscle: String, equipment: String,
        inRoutine: List<String>, note: String = ""
    ): SwapOutcome {
        val creds = access.credentials(null) ?: return SwapOutcome.NoKey
        if (!access.noticeAcknowledged()) return SwapOutcome.NeedsNotice
        val catalog = repository.loadCatalog()
        val observer = AiRequestObserver()
        observer.begin(creds.provider.label)
        val editor = RoutineAiEditor(observer.wrap(AiProviderRegistry.forId(creds.provider)))
        return when (val r = editor.alternatives(creds.apiKey, creds.model, exerciseName, muscle, equipment, inRoutine, note, catalog.map { it.name })) {
            is AlternativesResult.Failure -> SwapOutcome.Failure(r.message)
            is AlternativesResult.Found -> {
                val mapped = r.items.map { SwapSuggestion(it.name, it.reason, RoutineResolver.matchName(it.name, catalog)) }
                    .filter { it.match?.id != exerciseId }
                    .distinctBy { it.match?.id ?: it.name.lowercase() }
                if (mapped.isEmpty()) SwapOutcome.Failure("No different alternatives came back. Try again.") else SwapOutcome.Found(mapped)
            }
        }
    }
}
