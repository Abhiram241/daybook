package com.daybook.app.stretch.android

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Device-local speech settings for stretch routines. Lives in its own prefs file
 * ([StretchSettingsStore.FILE]) which is deliberately NOT listed in backup_rules /
 * data_extraction_rules (include-only lists) and is never synced.
 */
data class StretchSettings(
    /** TextToSpeech Voice.name, or null for the engine default. */
    val voiceName: String? = null,
    /** BCP-47 language tag, or null for the device locale. */
    val languageTag: String? = null,
    val speechRate: Float = DEFAULT_RATE,
) {
    fun coerced(): StretchSettings = copy(
        voiceName = voiceName?.takeIf { it.isNotBlank() },
        languageTag = languageTag?.takeIf { it.isNotBlank() },
        speechRate = if (speechRate.isNaN()) DEFAULT_RATE else speechRate.coerceIn(MIN_RATE, MAX_RATE),
    )

    companion object {
        const val DEFAULT_RATE = 1.0f
        const val MIN_RATE = 0.5f
        const val MAX_RATE = 2.0f
    }
}

@Singleton
class StretchSettingsStore @Inject constructor(@ApplicationContext context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<StretchSettings> = _settings

    private fun read(): StretchSettings = StretchSettings(
        voiceName = prefs.getString(KEY_VOICE, null),
        languageTag = prefs.getString(KEY_LANG, null),
        speechRate = prefs.getFloat(KEY_RATE, StretchSettings.DEFAULT_RATE),
    ).coerced()

    fun update(transform: (StretchSettings) -> StretchSettings) {
        val next = transform(_settings.value).coerced()
        prefs.edit()
            .putString(KEY_VOICE, next.voiceName)
            .putString(KEY_LANG, next.languageTag)
            .putFloat(KEY_RATE, next.speechRate)
            .apply()
        _settings.value = next
    }

    companion object {
        const val FILE = "stretch_settings"
        private const val KEY_VOICE = "voice_name"
        private const val KEY_LANG = "language_tag"
        private const val KEY_RATE = "speech_rate"
    }
}
