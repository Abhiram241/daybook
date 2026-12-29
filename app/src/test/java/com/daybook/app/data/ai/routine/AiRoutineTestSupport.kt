package com.daybook.app.data.ai.routine

import com.daybook.app.data.ai.AiChatMessage
import com.daybook.app.data.ai.AiModelListResult
import com.daybook.app.data.ai.AiProvider
import com.daybook.app.data.ai.AiResult

/** Scripted provider: returns queued replies in order and records every chat() call. */
class FakeAiProvider(private val replies: MutableList<AiResult>) : AiProvider {
    override val id = "fake"
    val calls = mutableListOf<List<AiChatMessage>>()
    constructor(vararg texts: String) : this(texts.map<String, AiResult> { AiResult.Success(it) }.toMutableList())
    override suspend fun complete(apiKey: String, model: String, prompt: String): AiResult = AiResult.Failure("unused")
    override suspend fun listModels(apiKey: String): AiModelListResult = AiModelListResult.Failure("unused")
    override suspend fun chat(apiKey: String, model: String, messages: List<AiChatMessage>): AiResult {
        calls += messages.toList()
        return if (replies.isEmpty()) AiResult.Failure("no more replies") else replies.removeAt(0)
    }
}

class FakeWriter : RoutineWriter {
    val saved = mutableListOf<SavePlan>()
    override suspend fun save(plan: SavePlan): String { saved += plan; return "routine-1" }
}

val testCatalog = listOf(
    CatalogEntry("builtin:bench-press-barbell", "Bench Press (Barbell)", "BARBELL", "WEIGHT_REPS"),
    CatalogEntry("builtin:push-up", "Push Up", "NONE", "REPS_ONLY"),
    CatalogEntry("builtin:plank", "Plank", "NONE", "DURATION"),
    CatalogEntry("builtin:lateral-raise", "Lateral Raise (Dumbbell)", "DUMBBELL", "WEIGHT_REPS")
)

const val ROUTINE_JSON = """{"type":"routine","name":"Push","exercises":[{"name":"Bench Press","sets":4,"reps":8,"weight":60}]}"""
