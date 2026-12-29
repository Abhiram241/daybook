package com.daybook.app.data.meditate

import android.content.Context
import com.daybook.app.ui.stretch.meditate.MeditateLogic
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Where the end tone comes from. Persisted as a string: "builtin:<id>", "ringtone:<uri>", "file:<uri>". */
data class MeditateSettings(
    val minutes: Int = 10,
    val startBell: Boolean = true,
    val prepSeconds: Int = 5,
    val intervalMinutes: Int = 0, // 0 = off
    val dimMode: Boolean = false,
    val toneSource: String = "builtin:bowl",
    val volumePercent: Int = 60,
    val fadeSeconds: Int = 8,
    val repeatCount: Int = 1,
    val repeatGapSeconds: Int = 6,
    val vibrate: Boolean = false,
    val autoStopSeconds: Int = 60,
    val playInSilent: Boolean = false,
    val toneLabel: String = "Singing bowl",
)

/** Device-local Meditate preferences + a small completed-session log. SharedPreferences only: no Room change. */
@Singleton
class MeditatePrefs @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<MeditateSettings> = _settings

    private val _history = MutableStateFlow(readHistory())
    /** Epoch millis of each completed session (capped). */
    val history: StateFlow<List<Long>> = _history

    private fun read() = MeditateSettings(
        minutes = MeditateLogic.clampMinutes(prefs.getInt("minutes", 10)),
        startBell = prefs.getBoolean("startBell", true),
        prepSeconds = prefs.getInt("prep", 5).coerceIn(0, 10),
        intervalMinutes = prefs.getInt("interval", 0).coerceIn(0, 120),
        dimMode = prefs.getBoolean("dim", false),
        toneSource = prefs.getString("tone", "builtin:bowl") ?: "builtin:bowl",
        volumePercent = prefs.getInt("volume", 60).coerceIn(5, 100),
        fadeSeconds = prefs.getInt("fade", 8).coerceIn(MeditateLogic.MIN_FADE_SEC, MeditateLogic.MAX_FADE_SEC),
        repeatCount = prefs.getInt("repeat", 1).coerceIn(1, 5),
        repeatGapSeconds = prefs.getInt("gap", 6).coerceIn(1, 60),
        vibrate = prefs.getBoolean("vibrate", false),
        autoStopSeconds = prefs.getInt("autostop", 60).coerceIn(5, 600),
        playInSilent = prefs.getBoolean("silent", false),
        toneLabel = prefs.getString("toneLabel", "Singing bowl") ?: "Singing bowl",
    )

    fun update(transform: (MeditateSettings) -> MeditateSettings) {
        val s = transform(_settings.value)
        prefs.edit()
            .putInt("minutes", s.minutes).putBoolean("startBell", s.startBell).putInt("prep", s.prepSeconds)
            .putInt("interval", s.intervalMinutes).putBoolean("dim", s.dimMode).putString("tone", s.toneSource)
            .putInt("volume", s.volumePercent).putInt("fade", s.fadeSeconds).putInt("repeat", s.repeatCount)
            .putInt("gap", s.repeatGapSeconds).putBoolean("vibrate", s.vibrate).putInt("autostop", s.autoStopSeconds)
            .putBoolean("silent", s.playInSilent).putString("toneLabel", s.toneLabel)
            .apply()
        _settings.value = s
    }

    fun load(): MeditateSettings = read()

    private fun readHistory(): List<Long> =
        (prefs.getString("history", "") ?: "").split(',').mapNotNull { it.toLongOrNull() }

    fun recordCompleted(at: Long = System.currentTimeMillis()) {
        val list = (readHistory() + at).takeLast(MAX_HISTORY)
        prefs.edit().putString("history", list.joinToString(",")).apply()
        _history.value = list
    }

    // --- crash/process-death recovery of the live session ---
    class Saved(val phase: String, val totalSec: Int, val endAtWall: Long, val pausedRemainingMs: Long)

    fun saveSession(phase: String, totalSec: Int, endAtWall: Long, pausedRemainingMs: Long) {
        prefs.edit().putString("s_phase", phase).putInt("s_total", totalSec)
            .putLong("s_end", endAtWall).putLong("s_paused", pausedRemainingMs).apply()
    }

    fun clearSession() { prefs.edit().remove("s_phase").apply() }

    fun savedSession(): Saved? {
        val p = prefs.getString("s_phase", null) ?: return null
        return Saved(p, prefs.getInt("s_total", 0), prefs.getLong("s_end", 0L), prefs.getLong("s_paused", 0L))
    }

    companion object {
        private const val FILE = "meditate_prefs"
        private const val MAX_HISTORY = 400
    }
}
