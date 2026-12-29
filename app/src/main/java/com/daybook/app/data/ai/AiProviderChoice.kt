package com.daybook.app.data.ai

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Which AI provider each feature uses. Not secret (no keys here), so plain prefs.
 *
 * - [defaultProvider]: set in Settings > AI providers ("Default provider and model").
 * - [lastChoice]/[remember]: the provider last picked in a feature's picker, by feature id.
 * - [resolve]: last choice for the feature if it still has a key, else the default if it has a
 *   key, else the first provider with a key (null when no key exists at all).
 *
 * Providers WITHOUT a key stay selectable in the UI (see AiProviderPicker); only calling needs a key.
 */
@Singleton
class AiProviderChoice @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("daybook_ai_choice", Context.MODE_PRIVATE)

    private val _default = MutableStateFlow(read(KEY_DEFAULT))
    val defaultProvider: StateFlow<AiProviderId?> = _default.asStateFlow()

    fun setDefault(id: AiProviderId?) {
        runCatching { prefs.edit().apply { if (id == null) remove(KEY_DEFAULT) else putString(KEY_DEFAULT, id.name) }.apply() }
        _default.value = id
    }

    /** "Show free models only" in model pickers. Default ON. */
    private val _freeOnly = MutableStateFlow(runCatching { prefs.getBoolean(KEY_FREE_ONLY, true) }.getOrDefault(true))
    val freeOnly: StateFlow<Boolean> = _freeOnly.asStateFlow()
    fun setFreeOnly(v: Boolean) {
        runCatching { prefs.edit().putBoolean(KEY_FREE_ONLY, v).apply() }
        _freeOnly.value = v
    }

    fun lastChoice(feature: String): AiProviderId? = read("last_$feature")

    fun remember(feature: String, id: AiProviderId) {
        runCatching { prefs.edit().putString("last_$feature", id.name).apply() }
    }

    fun resolve(feature: String, states: Map<AiProviderId, AiProviderState>): AiProviderId? =
        pick(lastChoice(feature), _default.value, states)

    private fun read(key: String): AiProviderId? =
        AiProviderId.fromNameOrNull(runCatching { prefs.getString(key, null) }.getOrNull())

    companion object {
        const val FEATURE_DAILY_REPORT = "daily_report"
        const val FEATURE_ROUTINE_BUILDER = "routine_builder"
        const val FEATURE_STRETCH_BUILDER = "stretch_builder"
        const val FEATURE_LIBRARY_AUDIT = "library_audit"

        private const val KEY_DEFAULT = "default_provider"
        private const val KEY_FREE_ONLY = "free_only"

        /**
         * Models to list for a picker. With [freeOnly] only models the provider flags free are shown
         * (all models when the provider gives no free signal at all); the [selected] model always
         * stays listed so it can be kept.
         */
        fun visibleModels(models: List<AiModel>, freeOnly: Boolean, selected: String): List<AiModel> {
            if (!freeOnly) return models
            val free = models.filter { it.free == true }
            if (free.isEmpty()) return models
            val keep = models.firstOrNull { it.id == selected && it.free != true }
            return if (keep != null) listOf(keep) + free else free
        }

        /** Pure selection rule, unit-testable. */
        fun pick(last: AiProviderId?, default: AiProviderId?, states: Map<AiProviderId, AiProviderState>): AiProviderId? {
            fun ok(p: AiProviderId?) = p != null && states[p]?.hasKey == true
            return when {
                ok(last) -> last
                ok(default) -> default
                else -> AiProviderId.entries.firstOrNull { ok(it) }
            }
        }
    }
}
