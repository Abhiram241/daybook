package com.daybook.app.data.ai.routine

import com.daybook.app.data.ai.AiChatMessage
import com.daybook.app.data.ai.AiChatRole
import com.daybook.app.data.ai.AiProvider
import com.daybook.app.data.ai.AiResult
import com.daybook.app.data.workout.WeightUnit

/** One visible turn of the builder chat (the system prompt and retry exchanges are never kept). */
data class ChatTurn(val role: AiChatRole, val content: String)

sealed interface EngineResult {
    data class Questions(val questions: List<String>, val rawReply: String) : EngineResult
    data class Routine(val routine: ValidRoutine, val rawReply: String) : EngineResult
    data class Failure(val message: String) : EngineResult
}

/** Plan §5 — one model turn with bounded retry that feeds validation errors back. */
class AiRoutineEngine(
    private val provider: AiProvider,
    private val maxRetries: Int = RoutineLimits.MAX_RETRIES,
    /** true: build a routine from a brief (goal/equipment/time/...) instead of converting pasted text. */
    private val generate: Boolean = false
) {
    suspend fun run(
        apiKey: String,
        model: String,
        history: List<ChatTurn>,
        catalogNames: List<String>,
        unit: WeightUnit
    ): EngineResult {
        val pasted = history.firstOrNull { it.role == AiChatRole.USER }?.content.orEmpty()
        val rounds = history.count {
            it.role == AiChatRole.ASSISTANT && RoutineValidator.parse(it.content, unit) is ParsedReply.Question
        }
        val allowQuestions = !generate && rounds < RoutineLimits.MAX_QUESTION_ROUNDS
        val names = RoutinePromptBuilder.selectCatalogNames(catalogNames, pasted)
        val system = if (generate) RoutineAiPrompts.generateSystem(names, unit)
        else RoutinePromptBuilder.systemPrompt(names, unit, allowQuestions)
        val messages = ArrayList<AiChatMessage>()
        messages += AiChatMessage(AiChatRole.SYSTEM, system)
        history.forEach { messages += AiChatMessage(it.role, it.content) }

        for (attempt in 0..maxRetries) {
            val raw = when (val r = provider.chat(apiKey, model, messages)) {
                is AiResult.Failure -> return EngineResult.Failure(r.message)
                is AiResult.Success -> r.text
            }
            val errors: List<String> = when (val parsed = RoutineValidator.parse(raw, unit)) {
                is ParsedReply.Routine -> return EngineResult.Routine(parsed.routine, raw)
                is ParsedReply.Question ->
                    if (allowQuestions) return EngineResult.Questions(parsed.questions, raw)
                    else listOf("Do not ask questions. Reply with the routine JSON using your best assumptions.")
                is ParsedReply.Invalid -> parsed.errors
            }
            messages += AiChatMessage(AiChatRole.ASSISTANT, raw.ifBlank { "(empty)" })
            messages += AiChatMessage(AiChatRole.USER, RoutinePromptBuilder.retryMessage(errors))
        }
        return EngineResult.Failure("The AI reply could not be understood. Try again, or reword your routine.")
    }
}
