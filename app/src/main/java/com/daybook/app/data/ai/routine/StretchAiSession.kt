package com.daybook.app.data.ai.routine

import com.daybook.app.data.ai.AiChatMessage
import com.daybook.app.data.ai.AiChatRole
import com.daybook.app.data.ai.AiProvider
import com.daybook.app.data.ai.AiResult
import com.daybook.app.data.model.Stretch

/** Where a confirmed stretch preview is written. Production: [StretchAiRepository]; tests: a fake. */
interface StretchWriter {
    suspend fun save(plan: StretchSavePlan): String
    /** Saves several routines in ONE transaction; a new stretch used by several is created once. */
    suspend fun saveAll(plans: List<StretchSavePlan>): List<String>
}

sealed interface StretchStep {
    data class Asked(val questions: List<String>) : StretchStep
    data class Preview(val preview: StretchPreview) : StretchStep
    data class Previews(val previews: List<StretchPreview>) : StretchStep
    data class Failed(val message: String) : StretchStep
}

/** What the model is asked to do; picks the system prompt and the library merge rules. */
enum class StretchAiMode { PASTE, GENERATE, EDIT }

/**
 * Conversation state machine for the stretch builder: one model turn with bounded retry, ask-back
 * rounds, resolve against the existing library. Holds NO API key; writes only in [confirm].
 */
class StretchAiSession(
    private val provider: AiProvider,
    private val existing: List<Stretch>,
    private val maxRetries: Int = RoutineLimits.MAX_RETRIES,
    private val mode: StretchAiMode = StretchAiMode.PASTE
) {
    private val mergeMode = when (mode) {
        StretchAiMode.PASTE -> StretchMergeMode.LEGACY
        StretchAiMode.GENERATE -> StretchMergeMode.GENERATE
        StretchAiMode.EDIT -> StretchMergeMode.EDIT
    }
    private val history = ArrayList<ChatTurn>()

    suspend fun submit(userText: String, apiKey: String, model: String): StretchStep {
        val text = when {
            history.isEmpty() && mode == StretchAiMode.EDIT -> userText.trim().take(40_000) // routine JSON + instruction
            history.isEmpty() -> RoutinePromptBuilder.truncatePaste(userText)
            else -> RoutinePromptBuilder.truncateAnswer(userText)
        }
        if (text.isBlank()) return StretchStep.Failed("Type something first.")
        val mark = history.size
        history += ChatTurn(AiChatRole.USER, text)
        val step = runCatching { run(apiKey, model) }.getOrElse { e ->
            if (e is kotlinx.coroutines.CancellationException) { rollback(mark); throw e }
            StretchStep.Failed("Something went wrong talking to the AI. Please try again.")
        }
        if (step is StretchStep.Failed) rollback(mark)
        return step
    }

    private suspend fun run(apiKey: String, model: String): StretchStep {
        val rounds = history.count { it.role == AiChatRole.ASSISTANT && StretchAiValidator.parse(it.content) is StretchParsedReply.Question }
        val allowQuestions = rounds < RoutineLimits.MAX_QUESTION_ROUNDS
        val messages = ArrayList<AiChatMessage>()
        messages += AiChatMessage(AiChatRole.SYSTEM, StretchAiPrompts.system(mode, existing.map { it.name }, allowQuestions))
        history.forEach { messages += AiChatMessage(it.role, it.content) }
        for (attempt in 0..maxRetries) {
            val raw = when (val r = provider.chat(apiKey, model, messages)) {
                is AiResult.Failure -> return StretchStep.Failed(r.message)
                is AiResult.Success -> r.text
            }
            val errors: List<String> = when (val parsed = StretchAiValidator.parse(raw)) {
                is StretchParsedReply.Routine -> {
                    history += ChatTurn(AiChatRole.ASSISTANT, raw)
                    return StretchStep.Preview(StretchAiResolver.resolve(parsed.routine, existing, parsed.warnings, mergeMode))
                }
                is StretchParsedReply.Routines -> {
                    history += ChatTurn(AiChatRole.ASSISTANT, raw)
                    return StretchStep.Previews(parsed.routines.map { StretchAiResolver.resolve(it.routine, existing, it.warnings, mergeMode) })
                }
                is StretchParsedReply.Question ->
                    if (allowQuestions) {
                        history += ChatTurn(AiChatRole.ASSISTANT, raw)
                        return StretchStep.Asked(parsed.questions)
                    } else listOf("Do not ask questions. Reply with the routine JSON using your best assumptions.")
                is StretchParsedReply.Invalid -> parsed.errors
            }
            messages += AiChatMessage(AiChatRole.ASSISTANT, raw.ifBlank { "(empty)" })
            messages += AiChatMessage(AiChatRole.USER, StretchPromptBuilder.retryMessage(errors))
        }
        return StretchStep.Failed("The AI reply could not be understood. Try again, or reword your routine.")
    }

    private fun rollback(mark: Int) { while (history.size > mark) history.removeAt(history.size - 1) }

    suspend fun confirm(writer: StretchWriter, preview: StretchPreview): String {
        require(preview.canSave) { "Nothing to save" }
        return writer.save(StretchAiResolver.toSavePlan(preview, existing))
    }

    suspend fun confirmAll(writer: StretchWriter, previews: List<StretchPreview>): List<String> {
        val ok = previews.filter { it.canSave }
        require(ok.isNotEmpty()) { "Nothing to save" }
        return writer.saveAll(ok.map { StretchAiResolver.toSavePlan(it, existing) })
    }

    /** Plan for [preview] without writing, for writers that need extra context (edit-in-place). */
    fun planFor(preview: StretchPreview): StretchSavePlan = StretchAiResolver.toSavePlan(preview, existing)

    fun rematch(item: StretchPreviewItem, newName: String) = StretchAiResolver.rematch(item, newName, existing, mergeMode)
}
