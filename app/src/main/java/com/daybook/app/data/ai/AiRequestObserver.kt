package com.daybook.app.data.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Why an AI request failed, derived from the provider's plain-language failure sentence. */
enum class AiFailureKind(val retryable: Boolean, val label: String) {
    OFFLINE(true, "network"),
    TIMEOUT(true, "timeout"),
    RATE_LIMIT(true, "rate limit"),
    SERVER(true, "server busy"),
    AUTH(false, "invalid key"),
    MODEL(false, "unknown model"),
    BAD_RESPONSE(false, "bad response"),
    UNKNOWN(false, "error")
}

/** Maps a provider failure message to a kind. [elapsedMs] separates a slow timeout from no network. */
fun classifyAiFailure(message: String, elapsedMs: Long = 0): AiFailureKind {
    val m = message.lowercase()
    return when {
        "rejected" in m -> AiFailureKind.AUTH
        "didn't recognise that model" in m -> AiFailureKind.MODEL
        "rate-limiting" in m -> AiFailureKind.RATE_LIMIT
        "having trouble" in m || "(http 5" in m -> AiFailureKind.SERVER
        "couldn't reach" in m -> if (elapsedMs >= 20_000) AiFailureKind.TIMEOUT else AiFailureKind.OFFLINE
        "empty response" in m || "could not be understood" in m || "reply" in m && "understood" in m -> AiFailureKind.BAD_RESPONSE
        else -> AiFailureKind.UNKNOWN
    }
}

enum class AiStage { IDLE, PREPARING, CONTACTING, WAITING, RETRYING, READING, FIXING, BUILDING }

/** Observable, honest progress of one request (including its automatic retries). */
data class AiWorkState(
    val stage: AiStage = AiStage.IDLE,
    val providerLabel: String = "",
    val startedAtMs: Long = 0,
    val stageSinceMs: Long = 0,
    val attempt: Int = 1,
    val maxAttempts: Int = AiRequestObserver.MAX_ATTEMPTS,
    /** Wall-clock time of the next automatic retry (valid while [stage] is RETRYING). */
    val retryAtMs: Long = 0,
    val retryReason: AiFailureKind? = null,
    /** Technical trail of the last failure, shown under "Details". */
    val lastDetail: String = ""
)

/**
 * Tracks progress of AI calls and wraps a provider with a bounded retry (exponential backoff, only
 * for transient failures: offline, timeout, 429, 5xx). One observer per ViewModel.
 */
class AiRequestObserver {
    private val _state = MutableStateFlow(AiWorkState())
    val state: StateFlow<AiWorkState> = _state.asStateFlow()

    private var calls = 0

    fun begin(providerLabel: String) {
        calls = 0
        val now = System.currentTimeMillis()
        _state.value = AiWorkState(AiStage.PREPARING, providerLabel, now, now)
    }

    fun setStage(stage: AiStage) {
        _state.value = _state.value.copy(stage = stage, stageSinceMs = System.currentTimeMillis())
    }

    fun finish() { _state.value = _state.value.copy(stage = AiStage.IDLE) }

    fun wrap(delegate: AiProvider): AiProvider = Observed(delegate)

    private inner class Observed(private val d: AiProvider) : AiProvider {
        override val id: String get() = d.id
        override suspend fun complete(apiKey: String, model: String, prompt: String): AiResult =
            attempt { d.complete(apiKey, model, prompt) }

        override suspend fun chat(apiKey: String, model: String, messages: List<AiChatMessage>): AiResult =
            attempt { d.chat(apiKey, model, messages) }

        override suspend fun listModels(apiKey: String): AiModelListResult = d.listModels(apiKey)

        private suspend fun attempt(call: suspend () -> AiResult): AiResult {
            val extraCall = calls++ > 0
            var n = 1
            while (true) {
                val t0 = System.currentTimeMillis()
                _state.value = _state.value.copy(
                    stage = if (extraCall && n == 1) AiStage.FIXING else AiStage.CONTACTING,
                    stageSinceMs = t0, attempt = n, retryAtMs = 0, retryReason = null
                )
                val r = try { call() } catch (e: CancellationException) { throw e }
                when (r) {
                    is AiResult.Success -> {
                        setStage(AiStage.READING)
                        return r
                    }
                    is AiResult.Failure -> {
                        val elapsed = System.currentTimeMillis() - t0
                        val kind = classifyAiFailure(r.message, elapsed)
                        _state.value = _state.value.copy(
                            lastDetail = "Attempt $n of $MAX_ATTEMPTS: ${kind.name} after ${elapsed}ms - ${r.message}"
                        )
                        if (!kind.retryable || n >= MAX_ATTEMPTS) return r
                        val wait = BACKOFF_MS * (1L shl (n - 1))
                        val now = System.currentTimeMillis()
                        _state.value = _state.value.copy(
                            stage = AiStage.RETRYING, stageSinceMs = now,
                            attempt = n + 1, retryAtMs = now + wait, retryReason = kind
                        )
                        delay(wait)
                        n++
                    }
                }
            }
        }
    }

    companion object {
        const val MAX_ATTEMPTS = 3
        const val BACKOFF_MS = 2_000L
    }
}
