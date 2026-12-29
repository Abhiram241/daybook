package com.daybook.app.data

import android.content.Context
import com.daybook.app.ui.theme.GlassSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Device-local "Blur & transparency" preferences (Settings > Appearance). Plain `SharedPreferences`
 * (no Room column, no schema change), exposed as a [StateFlow] provided app-wide via `LocalGlass`.
 */
@Singleton
class GlassPrefs @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("glass_prefs", Context.MODE_PRIVATE)
    private val d = GlassSettings()

    private val _settings = MutableStateFlow(
        GlassSettings(
            enabled = prefs.getBoolean("enabled", d.enabled),
            blur = prefs.getFloat("blur", d.blur).coerceIn(0f, 1f),
            transparency = prefs.getFloat("transparency", d.transparency).coerceIn(0f, 1f),
            applyToNav = prefs.getBoolean("nav", d.applyToNav),
            applyToCards = prefs.getBoolean("cards", d.applyToCards),
            applyToSheets = prefs.getBoolean("sheets", d.applyToSheets),
            applyToHeaders = prefs.getBoolean("headers", d.applyToHeaders)
        )
    )
    val settings: StateFlow<GlassSettings> = _settings

    fun update(transform: (GlassSettings) -> GlassSettings) {
        val s = transform(_settings.value)
        prefs.edit()
            .putBoolean("enabled", s.enabled).putFloat("blur", s.blur).putFloat("transparency", s.transparency)
            .putBoolean("nav", s.applyToNav).putBoolean("cards", s.applyToCards)
            .putBoolean("sheets", s.applyToSheets).putBoolean("headers", s.applyToHeaders)
            .apply()
        _settings.value = s
    }

    fun reset() = update { GlassSettings() }
}
