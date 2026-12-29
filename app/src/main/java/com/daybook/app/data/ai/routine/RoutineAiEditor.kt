package com.daybook.app.data.ai.routine

import com.daybook.app.data.ai.AiChatMessage
import com.daybook.app.data.ai.AiChatRole
import com.daybook.app.data.ai.AiProvider
import com.daybook.app.data.ai.AiResult
import com.daybook.app.data.workout.WeightUnit
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

sealed interface EditResult {
    data class Proposal(val routine: ValidRoutine, val raw: String) : EditResult
    data class Failure(val message: String) : EditResult
}

data class Alternative(val name: String, val reason: String?)

sealed interface AlternativesResult {
    data class Found(val items: List<Alternative>) : AlternativesResult
    data class Failure(val message: String) : AlternativesResult
}

/**
 * Edits an existing routine (and suggests exercise swaps) with bounded repair retries that feed
 * validation errors back to the model. Stateless: a "refine" passes the proposed routine as [current].
 */
class RoutineAiEditor(
    private val provider: AiProvider,
    private val maxRetries: Int = RoutineLimits.MAX_RETRIES
) {
    suspend fun edit(
        apiKey: String, model: String, current: RoutinePreview, instruction: String,
        catalogNames: List<String>, unit: WeightUnit
    ): EditResult {
        if (instruction.isBlank()) return EditResult.Failure("Type an instruction first.")
        val names = RoutinePromptBuilder.selectCatalogNames(catalogNames, instruction + " " + current.items.joinToString(" ") { it.name })
        val messages = arrayListOf(
            AiChatMessage(AiChatRole.SYSTEM, RoutineAiPrompts.editSystem(names, unit)),
            AiChatMessage(AiChatRole.USER, RoutineAiPrompts.editUser(current, instruction, unit))
        )
        for (attempt in 0..maxRetries) {
            val raw = when (val r = provider.chat(apiKey, model, messages)) {
                is AiResult.Failure -> return EditResult.Failure(r.message)
                is AiResult.Success -> r.text
            }
            val errors: List<String> = when (val parsed = RoutineValidator.parse(raw, unit)) {
                is ParsedReply.Routine -> return EditResult.Proposal(parsed.routine, raw)
                is ParsedReply.Question -> listOf("Do not ask questions. Reply with the full updated routine JSON using your best assumption.")
                is ParsedReply.Invalid -> parsed.errors
            }
            messages += AiChatMessage(AiChatRole.ASSISTANT, raw.ifBlank { "(empty)" })
            messages += AiChatMessage(AiChatRole.USER, RoutineAiPrompts.retryMessage(errors))
        }
        return EditResult.Failure("The AI reply could not be understood. Try again, or reword your instruction.")
    }

    suspend fun alternatives(
        apiKey: String, model: String, exerciseName: String, muscle: String, equipment: String,
        inRoutine: List<String>, note: String, catalogNames: List<String>
    ): AlternativesResult {
        val names = RoutinePromptBuilder.selectCatalogNames(catalogNames, "$exerciseName $muscle $note")
        val messages = arrayListOf(
            AiChatMessage(AiChatRole.SYSTEM, RoutineAiPrompts.swapSystem(names)),
            AiChatMessage(AiChatRole.USER, RoutineAiPrompts.swapUser(exerciseName, muscle, equipment, inRoutine, note))
        )
        for (attempt in 0..maxRetries) {
            val raw = when (val r = provider.chat(apiKey, model, messages)) {
                is AiResult.Failure -> return AlternativesResult.Failure(r.message)
                is AiResult.Success -> r.text
            }
            val parsed = AlternativesParser.parse(raw, exclude = inRoutine + exerciseName)
            if (parsed.isNotEmpty()) return AlternativesResult.Found(parsed)
            messages += AiChatMessage(AiChatRole.ASSISTANT, raw.ifBlank { "(empty)" })
            messages += AiChatMessage(
                AiChatRole.USER,
                RoutineAiPrompts.retryMessage(listOf("Need an \"alternatives\" array with at least one exercise name, none of them already in the routine."))
            )
        }
        return AlternativesResult.Failure("The AI reply could not be understood. Try again.")
    }
}

object AlternativesParser {
    /** Accepts {"alternatives":[{"name","reason"}|"name"]} or a bare array under any of a few keys. */
    fun parse(text: String, exclude: List<String> = emptyList()): List<Alternative> {
        val obj = AiJsonExtractor.extractObject(text) ?: return emptyList()
        val arr = (obj["alternatives"] ?: obj["exercises"] ?: obj["suggestions"]) as? JsonArray ?: return emptyList()
        val skip = exclude.map { com.daybook.app.data.workout.normaliseForSearch(it) }.toSet()
        val seen = HashSet<String>()
        return arr.mapNotNull { el ->
            val (name, reason) = when (el) {
                is JsonPrimitive -> el.content to null
                is JsonObject -> (el["name"] as? JsonPrimitive)?.content to (el["reason"] as? JsonPrimitive)?.content
                else -> null to null
            }
            val n = name?.replace(Regex("\\s+"), " ")?.trim()?.take(RoutineLimits.NAME_MAX)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val key = com.daybook.app.data.workout.normaliseForSearch(n)
            if (key in skip || !seen.add(key)) null
            else Alternative(n, reason?.trim()?.take(120)?.takeIf { it.isNotEmpty() })
        }.take(8)
    }
}
