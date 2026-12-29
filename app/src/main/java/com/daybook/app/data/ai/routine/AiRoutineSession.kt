package com.daybook.app.data.ai.routine

import com.daybook.app.data.ai.AiChatRole
import com.daybook.app.data.workout.WeightUnit

/** Where a confirmed preview is written. Production: [AiRoutineRepository]; tests: a fake. */
interface RoutineWriter {
    /** Writes new exercises + the routine atomically; returns the routine id. */
    suspend fun save(plan: SavePlan): String
}

sealed interface SessionStep {
    data class Asked(val questions: List<String>) : SessionStep
    data class Preview(val preview: RoutinePreview) : SessionStep
    data class Failed(val message: String) : SessionStep
}

/**
 * The conversation state machine behind the screen. Holds NO API key (passed per call) and never
 * touches the writer except in [confirm] (plan: nothing is saved until the user taps Save).
 */
class AiRoutineSession(
    private val engine: AiRoutineEngine,
    private val catalog: List<CatalogEntry>,
    private val unit: WeightUnit
) {
    private val history = ArrayList<ChatTurn>()
    val turns: List<ChatTurn> get() = history.toList()

    /** Send a user message (the pasted routine first, then answers or change requests). */
    suspend fun submit(userText: String, apiKey: String, model: String): SessionStep {
        val text = if (history.isEmpty()) RoutinePromptBuilder.truncatePaste(userText) else RoutinePromptBuilder.truncateAnswer(userText)
        if (text.isBlank()) return SessionStep.Failed("Type something first.")
        val mark = history.size
        history += ChatTurn(AiChatRole.USER, text)
        val result = runCatching { engine.run(apiKey, model, history.toList(), catalog.map { it.name }, unit) }
            .getOrElse { e ->
                if (e is kotlinx.coroutines.CancellationException) { rollback(mark); throw e }
                EngineResult.Failure("Something went wrong talking to the AI. Please try again.")
            }
        return when (result) {
            is EngineResult.Failure -> { rollback(mark); SessionStep.Failed(result.message) }
            is EngineResult.Questions -> {
                history += ChatTurn(AiChatRole.ASSISTANT, result.rawReply)
                SessionStep.Asked(result.questions)
            }
            is EngineResult.Routine -> {
                history += ChatTurn(AiChatRole.ASSISTANT, result.rawReply)
                SessionStep.Preview(RoutineResolver.resolve(result.routine, catalog))
            }
        }
    }

    private fun rollback(mark: Int) { while (history.size > mark) history.removeAt(history.size - 1) }

    /** The only call that writes. */
    suspend fun confirm(writer: RoutineWriter, preview: RoutinePreview): String {
        require(preview.canSave) { "Nothing to save" }
        return writer.save(preview.toSavePlan())
    }

    fun rematch(item: PreviewItem, newName: String): PreviewItem = RoutineResolver.rename(item, newName, catalog)
}
