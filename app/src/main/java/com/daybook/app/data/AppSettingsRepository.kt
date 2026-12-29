package com.daybook.app.data

import android.content.Context
import com.daybook.app.data.local.AppDatabase
import com.daybook.app.data.model.AppSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppSettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: AppDatabase
) {
    /** Fresh-install row (no existing settings): the default theme, popup already "seen". */
    private fun freshInstallSettings() = AppSettings(
        themeId = com.daybook.app.ui.theme.DAYBOOK_DEFAULT_THEME_ID,
        beastThemeId = com.daybook.app.ui.theme.BEAST_DEFAULT_THEME_ID,
        themeOnboardingSeen = true
    )

    suspend fun getSettings(): AppSettings {
        return database.appSettingsDao().getSettings() ?: freshInstallSettings().also { save(it) }
    }

    suspend fun save(settings: AppSettings) {
        database.appSettingsDao().insert(settings)
    }

    private suspend fun ensureRow() {
        database.appSettingsDao().insertIfAbsent(freshInstallSettings())
    }

    // Targeted single-column writes — see AppSettingsDao (REV-25 / REV-04).
    suspend fun setUserName(name: String) { ensureRow(); database.appSettingsDao().updateUserName(name) }
    suspend fun setAccentColor(key: String) { ensureRow(); database.appSettingsDao().updateAccentColor(key) }
    suspend fun setOnboardingCompleted(done: Boolean) { ensureRow(); database.appSettingsDao().updateOnboardingCompleted(done) }
    // v0.5.1 §M: setBackupReminderEnabled removed with the monthly-backup-reminder feature.
    // v0.5.2 D2: setLastBackupExportAt removed — the column was write-only; dropped by MIGRATION_11_12.
    suspend fun setNotifPermissionAsked(asked: Boolean) { ensureRow(); database.appSettingsDao().updateNotifPermissionAsked(asked) }
    suspend fun setProfilePhotoPath(path: String?) { ensureRow(); database.appSettingsDao().updateProfilePhotoPath(path) }
    suspend fun setFontChoice(key: String) { ensureRow(); database.appSettingsDao().updateFontChoice(key) }
    suspend fun setHabitCheckinTime(hhmm: String) { ensureRow(); database.appSettingsDao().updateHabitCheckinTime(hhmm) }
    suspend fun setCheckForUpdatesEnabled(enabled: Boolean) { ensureRow(); database.appSettingsDao().updateCheckForUpdatesEnabled(enabled) }

    // --------------------------------------------------------------- Customization round (DB v16)
    suspend fun setWeekStart(v: String) { ensureRow(); database.appSettingsDao().updateWeekStart(v) }
    suspend fun setClock24h(v: Boolean) { ensureRow(); database.appSettingsDao().updateClock24h(v) }
    suspend fun setCalendarDefaultExpanded(v: Boolean) { ensureRow(); database.appSettingsDao().updateCalendarDefaultExpanded(v) }
    suspend fun setGreetingTone(v: String) { ensureRow(); database.appSettingsDao().updateGreetingTone(v) }
    suspend fun setGreetingTimeWord(v: Boolean) { ensureRow(); database.appSettingsDao().updateGreetingTimeWord(v) }
    suspend fun setHeroStyle(v: String) { ensureRow(); database.appSettingsDao().updateHeroStyle(v) }
    suspend fun setHabitSort(v: String) { ensureRow(); database.appSettingsDao().updateHabitSort(v) }
    suspend fun setIntakeSort(v: String) { ensureRow(); database.appSettingsDao().updateIntakeSort(v) }
    suspend fun setHabitShowArchived(v: Boolean) { ensureRow(); database.appSettingsDao().updateHabitShowArchived(v) }
    suspend fun setIntakeShowArchived(v: Boolean) { ensureRow(); database.appSettingsDao().updateIntakeShowArchived(v) }
    suspend fun setHomeHideResolved(v: Boolean) { ensureRow(); database.appSettingsDao().updateHomeHideResolved(v) }
    suspend fun setReduceMotion(v: Boolean) { ensureRow(); database.appSettingsDao().updateReduceMotion(v) }
    suspend fun setQuietHoursEnabled(v: Boolean) { ensureRow(); database.appSettingsDao().updateQuietHoursEnabled(v) }
    suspend fun setQuietStart(v: String) { ensureRow(); database.appSettingsDao().updateQuietStart(v) }
    suspend fun setQuietEnd(v: String) { ensureRow(); database.appSettingsDao().updateQuietEnd(v) }
    suspend fun setStreakMode(v: String) { ensureRow(); database.appSettingsDao().updateStreakMode(v) }
    suspend fun setShowStreaks(v: Boolean) { ensureRow(); database.appSettingsDao().updateShowStreaks(v) }
    suspend fun setStreakRestDays(v: String) { ensureRow(); database.appSettingsDao().updateStreakRestDays(v) }
    suspend fun setDefaultLandingTab(v: String) { ensureRow(); database.appSettingsDao().updateDefaultLandingTab(v) }
    suspend fun setNavTabs(v: String) { ensureRow(); database.appSettingsDao().updateNavTabs(v) }
    suspend fun setDefaultSnoozeMinutes(v: Int) { ensureRow(); database.appSettingsDao().updateDefaultSnoozeMinutes(v) }

    // DB v20 (UX overhaul item 4). Writes Room, then mirrors to SharedPreferences so
    // MainActivity can read the theme synchronously before setContent (zero flash).
    suspend fun setThemeMode(v: String) {
        ensureRow()
        database.appSettingsDao().updateThemeMode(v)
        ThemePrefs.write(context, v)
    }

    /** Synchronous, non-suspending read of the theme-mode SharedPreferences mirror. Used as the
     *  StateFlow initial value so the very first composition is already the right theme. */
    fun readThemeModeMirror(): String = ThemePrefs.read(context)

    // DB v21 (UX refinement round). Same Room-then-mirror pattern as setThemeMode.
    suspend fun setDarkStyle(v: String) {
        ensureRow()
        database.appSettingsDao().updateDarkStyle(v)
        ThemePrefs.writeDarkStyle(context, v)
    }

    suspend fun setLightStyle(v: String) {
        ensureRow()
        database.appSettingsDao().updateLightStyle(v)
        ThemePrefs.writeLightStyle(context, v)
    }

    suspend fun setCornerScale(v: Float) {
        ensureRow()
        database.appSettingsDao().updateCornerScale(v)
        ThemePrefs.writeCornerScale(context, v)
    }

    /**
     * Build 43 — the fresh-install theme defaults changed (Light/Sepia/0.75×), so the mirror's
     * "nothing written yet" fallback no longer matches an upgrader's untouched Room row (still
     * DARK/PAPER/1.0). Re-mirror the Room row whenever it's observed so the pre-setContent window
     * background matches from the next cold start on. No-op writes when already in sync.
     */
    fun syncThemeMirrors(s: AppSettings) {
        if (ThemePrefs.read(context) != s.themeMode) ThemePrefs.write(context, s.themeMode)
        if (ThemePrefs.readDarkStyle(context) != s.darkStyle) ThemePrefs.writeDarkStyle(context, s.darkStyle)
        if (ThemePrefs.readLightStyle(context) != s.lightStyle) ThemePrefs.writeLightStyle(context, s.lightStyle)
        if (ThemePrefs.readCornerScale(context) != s.cornerScale) ThemePrefs.writeCornerScale(context, s.cornerScale)
    }

    fun readDarkStyleMirror(): String = ThemePrefs.readDarkStyle(context)
    fun readLightStyleMirror(): String = ThemePrefs.readLightStyle(context)
    fun readCornerScaleMirror(): Float = ThemePrefs.readCornerScale(context)

    // --------------------------------------------------------------------------- Round A (DB v22)
    suspend fun setWeightUnit(v: String) { ensureRow(); database.appSettingsDao().updateWeightUnit(v) }
    suspend fun setWorkoutAccentColor(v: String) { ensureRow(); database.appSettingsDao().updateWorkoutAccentColor(v) }
    suspend fun setRestTimerDefaultSeconds(v: Int) { ensureRow(); database.appSettingsDao().updateRestTimerDefaultSeconds(v) }
    suspend fun setWorkoutHintState(v: Int) { ensureRow(); database.appSettingsDao().updateWorkoutHintState(v) }
    suspend fun setWorkoutTodayCardEnabled(v: Boolean) { ensureRow(); database.appSettingsDao().updateWorkoutTodayCardEnabled(v) }
    suspend fun setDefaultExerciseGroup(v: String?) { ensureRow(); database.appSettingsDao().updateDefaultExerciseGroup(v) }

    // --------------------------------------------------------------------------- Round B (DB v24)
    suspend fun setHealthTabLastMode(v: Int) { ensureRow(); database.appSettingsDao().updateHealthTabLastMode(v) }

    // ------------------------------------------------------------ DAILY_REPORT_REDESIGN_PLAN.md (DB v27)
    suspend fun setAiMetaPrompt(v: String) { ensureRow(); database.appSettingsDao().updateAiMetaPrompt(v) }
    suspend fun setAiReportCategories(v: String) { ensureRow(); database.appSettingsDao().updateAiReportCategories(v) }
    suspend fun setAiChatCategories(v: String) { ensureRow(); database.appSettingsDao().updateAiChatCategories(v) }
    /** §7.4's "Reset to today" action writes both columns together, atomically. */
    suspend fun setChatRange(start: String, end: String) {
        ensureRow()
        database.appSettingsDao().updateAiChatRange(start, end)
    }

    // ------------------------------------------------- AI_CHAT..._PLAN.md §1 (DB v29)
    suspend fun setAiChatMetaPrompt(v: String) { ensureRow(); database.appSettingsDao().updateAiChatMetaPrompt(v) }

    suspend fun setHealthHiddenCards(v: String) { ensureRow(); database.appSettingsDao().updateHealthHiddenCards(v) }

    // Hydration habit (DB v31). Turning it on stamps today as the start date so earlier days never
    // count as missed; turning it off keeps the stamp (re-enabling re-stamps).
    suspend fun setHydrationEnabled(enabled: Boolean) {
        ensureRow()
        val since = if (enabled) java.time.LocalDate.now().toString() else getSettings().hydrationEnabledSince
        database.appSettingsDao().updateHydrationEnabled(enabled, since)
    }
    suspend fun setHydrationGoalMl(ml: Int) { ensureRow(); database.appSettingsDao().updateHydrationGoalMl(ml) }
    suspend fun setHydrationUnit(unit: String) { ensureRow(); database.appSettingsDao().updateHydrationUnit(unit) }

    // Item 2 (DB v32).
    suspend fun setExerciseDetailsPromptDismissed(v: Boolean) {
        ensureRow(); database.appSettingsDao().updateExerciseDetailsPromptDismissed(v)
    }

    // Build 50 item 2 (DB v33) — rest timer alert tone.
    suspend fun setRestTimerSoundUri(v: String?) {
        ensureRow(); database.appSettingsDao().updateRestTimerSoundUri(v)
    }

    // Owner feedback round 2 (2026-09-20) (DB v35) — one setting per data point, used by
    // HealthSourcePriority/HealthConnectReader instead of naively summing every contributing app's
    // records. Null = "auto".
    suspend fun setActivitySourceBackfillDone(v: Boolean) { ensureRow(); database.appSettingsDao().updateActivitySourceBackfillDone(v) }

    // Owner feedback round 3 (2026-09-20) (DB v36) — ranked ordered list per metric. An empty list
    // stores null (= pure Auto, same semantics as today's null preference).
    suspend fun setHealthSourceStepsRanked(ranked: List<String>) { ensureRow(); database.appSettingsDao().updateHealthSourceStepsRanked(ranked.takeIf { it.isNotEmpty() }?.joinToString(",")) }
    suspend fun setHealthSourceDistanceRanked(ranked: List<String>) { ensureRow(); database.appSettingsDao().updateHealthSourceDistanceRanked(ranked.takeIf { it.isNotEmpty() }?.joinToString(",")) }
    suspend fun setHealthSourceCaloriesRanked(ranked: List<String>) { ensureRow(); database.appSettingsDao().updateHealthSourceCaloriesRanked(ranked.takeIf { it.isNotEmpty() }?.joinToString(",")) }
    suspend fun setHealthSourceHeartRateRanked(ranked: List<String>) { ensureRow(); database.appSettingsDao().updateHealthSourceHeartRateRanked(ranked.takeIf { it.isNotEmpty() }?.joinToString(",")) }
    suspend fun setHealthSourceSpo2Ranked(ranked: List<String>) { ensureRow(); database.appSettingsDao().updateHealthSourceSpo2Ranked(ranked.takeIf { it.isNotEmpty() }?.joinToString(",")) }
    suspend fun setHealthSourceHydrationRanked(ranked: List<String>) { ensureRow(); database.appSettingsDao().updateHealthSourceHydrationRanked(ranked.takeIf { it.isNotEmpty() }?.joinToString(",")) }
    suspend fun setHealthSourceWeightRanked(ranked: List<String>) { ensureRow(); database.appSettingsDao().updateHealthSourceWeightRanked(ranked.takeIf { it.isNotEmpty() }?.joinToString(",")) }
    suspend fun setHealthSourceNutritionRanked(ranked: List<String>) { ensureRow(); database.appSettingsDao().updateHealthSourceNutritionRanked(ranked.takeIf { it.isNotEmpty() }?.joinToString(",")) }

    // Owner feedback round 3 (2026-09-20) (DB v37) — Hydration-as-Intake.
    suspend fun setHydrationReminderTime(hhmm: String) { ensureRow(); database.appSettingsDao().updateHydrationReminderTime(hhmm) }
    suspend fun setHydrationTaskId(id: String?) { ensureRow(); database.appSettingsDao().updateHydrationTaskId(id) }

    // Cooldown / notification break (DB v39, started column v40).
    //
    // Starting and ending a break is NOT done here: it must also sweep the elapsed slots to
    // SKIPPED and re-arm every alarm, so it lives in OccurrenceScheduler.startBreak / endBreak.

    /**
     * True while a break is active. Re-emits `false` by itself when the end time is reached, so
     * the Home banner and the Settings card flip without any other database write.
     */
    fun isCooldownActive(): Flow<Boolean> =
        cooldownUntilActive().map { it > 0L }.distinctUntilChanged()

    /**
     * The end time of the active break, or 0 when none is active. Emits 0 at the end time
     * (virtual-time testable through [nowProvider]).
     */
    fun cooldownUntilActive(nowProvider: () -> Long = System::currentTimeMillis): Flow<Long> =
        activeUntilFlow(observeSettings().map { it.cooldownUntilEpoch }, nowProvider)
    // Theme redesign (DB v39). Pass [com.daybook.app.ui.theme.ThemeId.name].
    suspend fun setThemeId(id: String) { ensureRow(); database.appSettingsDao().updateThemeId(id) }
    /** Beast Mode's own palette id (independent of [setThemeId], which is Daybook mode's). */
    suspend fun setBeastThemeId(id: String) { ensureRow(); database.appSettingsDao().updateBeastThemeId(id) }

    /** Per-mode palette id, canonicalised. Beast falls back to the Daybook palette until it is chosen. */
    fun observeThemeId(mode: com.daybook.app.ui.theme.AppMode): Flow<String> = observeSettings()
        .map { com.daybook.app.ui.theme.canonicalThemeId(
            if (mode == com.daybook.app.ui.theme.AppMode.Beast) it.beastThemeId.takeUnless { b -> b.isBlank() || b == "FOLLOW" } ?: it.themeId else it.themeId
        ) }
        .distinctUntilChanged()

    suspend fun setThemeId(mode: com.daybook.app.ui.theme.AppMode, id: String) =
        if (mode == com.daybook.app.ui.theme.AppMode.Beast) setBeastThemeId(id) else setThemeId(id)
    suspend fun setThemeOnboardingSeen(v: Boolean) { ensureRow(); database.appSettingsDao().updateThemeOnboardingSeen(v) }
    suspend fun setHydrationMovedHintSeen(v: Boolean) { ensureRow(); database.appSettingsDao().updateHydrationMovedHintSeen(v) }

    /** Reactive settings stream — re-emits whenever the single settings row changes. */
    fun observeSettings(): Flow<AppSettings> =
        database.appSettingsDao().observeSettings().map { it ?: freshInstallSettings() }
}
