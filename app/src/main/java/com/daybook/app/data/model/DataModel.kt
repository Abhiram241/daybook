package com.daybook.app.data.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.daybook.app.ui.theme.AccentColor
import com.daybook.app.ui.theme.FontChoice
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
@Entity(tableName = "habits")
data class Habit(
    @PrimaryKey @ColumnInfo(name = "id") val id: String = UUID.randomUUID().toString(),
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "description", defaultValue = "") val description: String = "",
    @ColumnInfo(name = "color_tag") val colorTag: ColorTag = ColorTag.AUTO,
    // v0.5.1 §J: aligned to the form default ("task"). This is a Kotlin-side default only — the
    // column carries no schema `defaultValue`, so nothing about Room's identity hash changes.
    @ColumnInfo(name = "icon_key") val iconKey: String = "task",
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "times_json") val timesJson: String = "",
    @ColumnInfo(name = "active_days_json") val activeDaysJson: String = "",
    @ColumnInfo(name = "is_archived") val isArchived: Boolean = false,
    @ColumnInfo(name = "snooze_interval_minutes") val snoozeIntervalMinutes: Int = 10,
    @ColumnInfo(name = "notification_id") val notificationId: Int = 0,
    // v0.5.2: INDIVIDUAL (today's behaviour — own reminder per time) vs BATCH (surfaced by the
    // single app-wide check-in notification). At the END so no positional call site breaks.
    @ColumnInfo(name = "type", defaultValue = "INDIVIDUAL") val type: HabitType = HabitType.INDIVIDUAL,
    // v0.5.5: "Ongoing" habit (enum value STREAK) — a passive running day-count. Epoch millis the
    // count started, or null when not started. Nullable, no schema `defaultValue` (mirrors
    // `custom_category` / `local_date` / `qa_json`). Appended so no positional call site breaks.
    @ColumnInfo(name = "streak_started_at") val streakStartedAt: Long? = null,
    // v0.5.5: longest run remembered across "Mark as broken". `defaultValue = "0"` matches
    // MIGRATION_14_15's `DEFAULT 0` (mirrors `notif_permission_asked` / `type`).
    @ColumnInfo(name = "streak_longest", defaultValue = "0") val streakLongest: Int = 0,
    // Customization round (rec 8): per-habit custom notification text shown instead of the default
    // "Time to complete this habit". Nullable, NO schema default (mirrors `custom_category`). Synced
    // via HabitDef.promptMessage with @EncodeDefault(NEVER).
    @ColumnInfo(name = "prompt_message") val promptMessage: String? = null,
    // Customization round (rec 8 / HA1): per-habit "why this matters" note. Nullable, no schema
    // default. Synced via HabitDef.motivation with @EncodeDefault(NEVER).
    @ColumnInfo(name = "motivation") val motivation: String? = null,
    // Journal-as-habit round (DB v17): per-habit ordered question list, JSON array of strings.
    // Empty-string default (not nullable) mirrors `timesJson`/`activeDaysJson` — "no questions
    // configured yet" for a non-Journal habit is indistinguishable from "". Appended so no
    // positional call site breaks. Synced via HabitDef.journalQuestions with @EncodeDefault(NEVER).
    @ColumnInfo(name = "journal_questions_json", defaultValue = "") val journalQuestionsJson: String = "",
    // Theme redesign (DB v42, MIGRATION_41_42): "All day" habit with no reminder time (shows on
    // Today only). `defaultValue = "0"` matches the migration's `DEFAULT 0`. Synced via
    // HabitDef.isUntimed with @EncodeDefault(NEVER).
    @ColumnInfo(name = "is_untimed", defaultValue = "0") val isUntimed: Boolean = false
)

@Serializable
@Entity(tableName = "habit_occurrences",
    // v0.5.3 Phase 2 (A1): `scheduled_for` is not a leading column of the unique index, so the
    // Home day query, the 800-day streak windows, `deleteInRange` and batch check-in all fell to a
    // full scan + temp B-tree. A leading `scheduled_for` index + a `(status, scheduled_for)`
    // composite for the observeNextPending* queries fix that. Unique `(habit_id, scheduled_for)` kept.
    indices = [
        Index(value = ["habit_id", "scheduled_for"], unique = true),
        Index(value = ["scheduled_for"]),
        Index(value = ["status", "scheduled_for"]),
        // v40 (perf): month-clear queries range-scan local_date instead of substr() full scans.
        Index(value = ["local_date"])
    ])
data class HabitOccurrence(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "habit_id") val habitId: String,
    @ColumnInfo(name = "scheduled_for") val scheduledFor: Long,
    @ColumnInfo(name = "status") val status: Occurrence.Status = Occurrence.Status.PENDING,
    @ColumnInfo(name = "snooze_count") val snoozeCount: Int = 0,
    @ColumnInfo(name = "responded_at") val respondedAt: Long? = null,
    @ColumnInfo(name = "notification_id") val notificationId: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    // v0.5.3 Phase 2 (S17): the local calendar date ("yyyy-MM-dd") this slot belongs to, written at
    // insert time so a later device-zone change cannot re-bucket history. Kotlin default null;
    // column added by MIGRATION_12_13 with no schema DEFAULT (mirrors the `custom_category` precedent).
    @ColumnInfo(name = "local_date") val localDate: String? = null,
    // Journal-as-habit round (DB v17): the ordered [{"q":…,"a":…}] snapshot for a JOURNAL habit's
    // answered day. Null for INDIVIDUAL/BATCH/STREAK and for pre-this-round rows. Nullable, no
    // schema default, mirrors [FoodMedOccurrence.qaJson] exactly. Appended so no positional call
    // site breaks.
    @ColumnInfo(name = "qa_json") val qaJson: String? = null
)

@Serializable
@Entity(
    tableName = "habit_events",
    // v0.5.2 D6: the detail-screen activity query and `hasShownEvent` (once per reminder per
    // syncAll) both filter on occurrence_id — unindexed it is a full table scan + sort every time.
    // v0.5.3 Phase 2 (A4): a denormalised `item_id` (the habit id) + `(item_id, timestamp)` index
    // makes the Detail "Activity" query a straight indexed LIMIT with no join to habit_occurrences.
    indices = [
        Index(value = ["occurrence_id"]),
        Index(value = ["item_id", "timestamp"]),
        // v40 (perf).
        Index(value = ["timestamp"])
    ]
)
data class HabitEvent(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "occurrence_id") val occurrenceId: String,
    @ColumnInfo(name = "action") val action: Event.Action,
    @ColumnInfo(name = "timestamp") val timestamp: Long = System.currentTimeMillis(),
    // v0.5.3 Phase 2 (A4): the owning habit id, denormalised off the occurrence. Kotlin default
    // null; column added by MIGRATION_12_13 with no schema DEFAULT. Orphaned (evicted-occurrence)
    // rows keep null — they were already invisible to every query.
    @ColumnInfo(name = "item_id") val itemId: String? = null
)

@Serializable
@Entity(tableName = "food_med_tasks")
data class FoodMedTask(
    @PrimaryKey @ColumnInfo(name = "id") val id: String = UUID.randomUUID().toString(),
    @ColumnInfo(name = "label") val label: String,
    @ColumnInfo(name = "type") val type: TaskType = TaskType.FOOD,
    @ColumnInfo(name = "color_tag") val colorTag: ColorTag = ColorTag.AUTO,
    @ColumnInfo(name = "icon_key") val iconKey: String = "restaurant",
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "times_json") val timesJson: String = "",
    @ColumnInfo(name = "active_days_json") val activeDaysJson: String = "",
    @ColumnInfo(name = "is_archived") val isArchived: Boolean = false,
    @ColumnInfo(name = "snooze_interval_minutes") val snoozeIntervalMinutes: Int = 10,
    @ColumnInfo(name = "notification_id") val notificationId: Int = 0,
    /** v0.5.2: the saved category name for a CUSTOM/JOURNAL task. Nullable, no schema default. */
    @ColumnInfo(name = "custom_category") val customCategory: String? = null,
    /** v0.5.3: the per-reminder inline/notification prompt shown instead of the default
     *  "What did you have?". Nullable, no schema default (mirrors custom_category). */
    @ColumnInfo(name = "prompt_message") val promptMessage: String? = null,
    /** v0.5.4 (Crohn's food diary): default trigger marker pre-filled every time this FOOD
     *  reminder is logged. Null / NONE = unflagged. Only meaningful when [type] == FOOD. */
    @ColumnInfo(name = "default_red_flag") val defaultRedFlag: RedFlag? = null,
    /** v0.5.4: default "suspected trigger food" text pre-filled on the log screen for this
     *  FOOD reminder. Nullable, no schema default. */
    @ColumnInfo(name = "default_suspected_food") val defaultSuspectedFood: String? = null,
    /** v0.5.2 build 8 (outside food): default "eaten out / not home-prepared" marker pre-filled
     *  every time this FOOD reminder is logged. Null / false = not outside food. FOOD [type] only. */
    @ColumnInfo(name = "default_outside_food") val defaultOutsideFood: Boolean? = null,
    /** Customization round (SD-6): per-intake "why this matters" note, mirroring the habit side.
     *  Nullable, no schema default. Synced via IntakeReminderDef.motivation with @EncodeDefault(NEVER). */
    @ColumnInfo(name = "motivation") val motivation: String? = null
)

@Serializable
@Entity(tableName = "food_med_occurrences",
    // v0.5.3 Phase 2 (A1) — see [HabitOccurrence]. Unique `(task_id, scheduled_for)` kept.
    indices = [
        Index(value = ["task_id", "scheduled_for"], unique = true),
        Index(value = ["scheduled_for"]),
        Index(value = ["status", "scheduled_for"]),
        // v40 (perf): month-clear queries range-scan local_date instead of substr() full scans.
        Index(value = ["local_date"])
    ])
data class FoodMedOccurrence(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "task_id") val taskId: String,
    @ColumnInfo(name = "scheduled_for") val scheduledFor: Long,
    @ColumnInfo(name = "status") val status: Occurrence.Status = Occurrence.Status.PENDING,
    @ColumnInfo(name = "snooze_count") val snoozeCount: Int = 0,
    @ColumnInfo(name = "response_text") val responseText: String = "",
    @ColumnInfo(name = "responded_at") val respondedAt: Long? = null,
    @ColumnInfo(name = "notification_id") val notificationId: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    /** v0.5.2: the JOURNAL long-form answer. Nullable, no schema default. */
    @ColumnInfo(name = "description") val description: String? = null,
    /** v0.5.4 (Crohn's food diary): per-log trigger marker for this FOOD entry. Null / NONE =
     *  not flagged. Set each time the reminder is answered; independent per day. */
    @ColumnInfo(name = "red_flag") val redFlag: RedFlag? = null,
    /** v0.5.4: free-text suspected trigger food recorded with this specific log entry. */
    @ColumnInfo(name = "suspected_food") val suspectedFood: String? = null,
    /** v0.5.2 build 8: per-log "outside food" marker for this FOOD entry. Null / false = not
     *  outside food. Set each time the reminder is answered; independent per day. */
    @ColumnInfo(name = "outside_food") val outsideFood: Boolean? = null,
    // v0.5.3 Phase 2 (S17): local calendar date ("yyyy-MM-dd") — see [HabitOccurrence.localDate].
    // Appended so no positional call site breaks.
    @ColumnInfo(name = "local_date") val localDate: String? = null,
    /** v0.5.4 Phase 2 (D3): the ordered [{"q":…,"a":…}] snapshot for a JOURNAL entry — the questions
     *  AS ASKED at entry time plus their answers. Null for FOOD/MED/CUSTOM and for pre-v0.5.4 rows.
     *  Appended after `local_date` so no positional call site breaks. */
    @ColumnInfo(name = "qa_json") val qaJson: String? = null
)

@Serializable
@Entity(
    tableName = "food_med_events",
    // v0.5.2 D6 + v0.5.3 Phase 2 (A4) — see HabitEvent.
    indices = [
        Index(value = ["occurrence_id"]),
        Index(value = ["item_id", "timestamp"]),
        // v40 (perf).
        Index(value = ["timestamp"])
    ]
)
data class FoodMedEvent(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "occurrence_id") val occurrenceId: String,
    @ColumnInfo(name = "action") val action: Event.Action,
    @ColumnInfo(name = "timestamp") val timestamp: Long = System.currentTimeMillis(),
    // v0.5.3 Phase 2 (A4): the owning task id, denormalised off the occurrence — see [HabitEvent.itemId].
    @ColumnInfo(name = "item_id") val itemId: String? = null
)

@Serializable
@Entity(tableName = "app_settings")
data class AppSettings(
    @PrimaryKey @ColumnInfo(name = "id") val id: Long = 1,
    @ColumnInfo(name = "default_snooze_minutes") val defaultSnoozeMinutes: Int = 10,
    // v0.5.2 D2: `backup_reminder_enabled` (never written, never read since v0.5.1 §M) and
    // `last_backup_export_at` (write-only, its consumer removed in §M) are dropped by
    // MIGRATION_11_12 — the "next time the schema is bumped for another reason" this comment used
    // to wait for. `default_snooze_minutes` is KEPT: still read at OccurrenceScheduler:311.
    @ColumnInfo(name = "onboarding_completed") val onboardingCompleted: Boolean = false,
    @ColumnInfo(name = "user_name", defaultValue = "") val userName: String = "",
    // Single typed representation of the app accent (was a bare String alongside a dead
    // `color_tag` enum column — REV-34). Room converts via Converters; kotlinx serializes by name.
    @ColumnInfo(name = "accent_color", defaultValue = "LAVENDER") val accentColor: AccentColor = AccentColor.DEFAULT,
    @ColumnInfo(name = "notif_permission_asked", defaultValue = "0") val notifPermissionAsked: Boolean = false,
    /** Absolute path of the copied-in profile photo under filesDir, or null when none is set (L5). */
    @ColumnInfo(name = "profile_photo_path") val profilePhotoPath: String? = null,
    /** App-wide typeface key — see [com.daybook.app.ui.theme.FontChoice]. Plain String, no converter. */
    @ColumnInfo(name = "font_choice", defaultValue = "LITERATA") val fontChoice: String = FontChoice.DEFAULT.storageKey,
    /** v0.5.2: app-wide BATCH habit check-in time, "HH:mm". Device-local — NOT synced, NOT backed up. */
    @ColumnInfo(name = "habit_checkin_time", defaultValue = "21:00") val habitCheckinTime: String = "21:00",

    // ---------------------------------------------------------------------------------------------
    // Customization / Personalization round (v0.5.5, DB v16). Every column below is DEVICE-LOCAL:
    // NOT synced, NOT in BackupModel — following the `habit_checkin_time` precedent. Appended,
    // never reordered. Each @ColumnInfo(defaultValue=…) byte-matches MIGRATION_15_16's SQL DEFAULT.
    // ---------------------------------------------------------------------------------------------
    // rec 1 — week start ("MONDAY"/"SUNDAY"/"SATURDAY"), 24h clock, default calendar view expanded.
    @ColumnInfo(name = "week_start", defaultValue = "MONDAY") val weekStart: String = "MONDAY",
    @ColumnInfo(name = "clock_24h", defaultValue = "0") val clock24h: Boolean = false,
    @ColumnInfo(name = "calendar_default_expanded", defaultValue = "0") val calendarDefaultExpanded: Boolean = false,
    // rec 2 — greeting tone ("WARM"/"PLAIN"/"MINIMAL"), time-of-day word, hero phrasing
    // ("COUNT_LEFT"/"COUNT_TO_GO"/"COUNT_TASKS"/"HIDDEN").
    @ColumnInfo(name = "greeting_tone", defaultValue = "WARM") val greetingTone: String = "WARM",
    @ColumnInfo(name = "greeting_time_word", defaultValue = "1") val greetingTimeWord: Boolean = true,
    @ColumnInfo(name = "hero_style", defaultValue = "COUNT_LEFT") val heroStyle: String = "COUNT_LEFT",
    // rec 3 — remembered list sort ("ADDED"/"NAME"/"NEXT_REMINDER"), show-archived, hide-resolved.
    @ColumnInfo(name = "habit_sort", defaultValue = "ADDED") val habitSort: String = "ADDED",
    @ColumnInfo(name = "intake_sort", defaultValue = "ADDED") val intakeSort: String = "ADDED",
    @ColumnInfo(name = "habit_show_archived", defaultValue = "0") val habitShowArchived: Boolean = false,
    @ColumnInfo(name = "intake_show_archived", defaultValue = "0") val intakeShowArchived: Boolean = false,
    @ColumnInfo(name = "home_hide_resolved", defaultValue = "0") val homeHideResolved: Boolean = false,
    // rec 4 — reduce motion (OR-ed at read time with ANIMATOR_DURATION_SCALE == 0).
    @ColumnInfo(name = "reduce_motion", defaultValue = "0") val reduceMotion: Boolean = false,
    // rec 5 — quiet hours: enable + "HH:mm" start/end (may wrap midnight).
    @ColumnInfo(name = "quiet_hours_enabled", defaultValue = "0") val quietHoursEnabled: Boolean = false,
    @ColumnInfo(name = "quiet_start", defaultValue = "22:00") val quietStart: String = "22:00",
    @ColumnInfo(name = "quiet_end", defaultValue = "07:00") val quietEnd: String = "07:00",
    // rec 6 — streak mode ("STRICT"/"LENIENT"), show-streaks gate, rest days (CSV of DayOfWeek names).
    @ColumnInfo(name = "streak_mode", defaultValue = "STRICT") val streakMode: String = "STRICT",
    @ColumnInfo(name = "show_streaks", defaultValue = "1") val showStreaks: Boolean = true,
    @ColumnInfo(name = "streak_rest_days", defaultValue = "") val streakRestDays: String = "",
    // rec 7 — default landing tab (route id) + ordered CSV of visible bottom-nav route ids.
    @ColumnInfo(name = "default_landing_tab", defaultValue = "home") val defaultLandingTab: String = "home",
    // DAILY_REPORT_PLAN.md §2 — the new "report" (Daily Report) tab is appended last so it's the
    // rightmost tab for free. MIGRATION_25_26 appends ",report" to every existing row's stored
    // value too, so an upgrading install sees the new tab immediately rather than needing to
    // manually re-enable it in Settings.
    @ColumnInfo(name = "nav_tabs", defaultValue = "home,routines,foodmed,report") val navTabs: String = "home,routines,foodmed,report",

    // ---------------------------------------------------------------------------------------------
    // Three-axis accent round (DB v18). Device-local, same treatment as `accent_color` above
    // (never synced, never in BackupModel) — these just split the single accent into 3 independent
    // knobs. Appended, never reordered.
    // ---------------------------------------------------------------------------------------------
    @ColumnInfo(name = "habits_accent_color", defaultValue = "LAVENDER") val habitsAccentColor: AccentColor = AccentColor.DEFAULT,
    @ColumnInfo(name = "intake_accent_color", defaultValue = "LAVENDER") val intakeAccentColor: AccentColor = AccentColor.DEFAULT,

    // DB v19 — gates whether InAppUpdateChecker is called from MainActivity.onResume() at all.
    // Device-local. Auto-flipped to false the first time a tester explicitly cancels the App
    // Distribution "Enable testing features" sign-in prompt; flippable back on in Settings.
    @ColumnInfo(name = "check_for_updates_enabled", defaultValue = "1") val checkForUpdatesEnabled: Boolean = true,

    // DB v20 (UX overhaul item 4) — app theme: "DARK" / "LIGHT" / "SYSTEM". Device-local:
    // NOT synced, NOT in BackupModel, NOT in ContentHash — same treatment as every app_settings
    // column since v16. Default 'DARK' byte-matches MIGRATION_19_20's SQL DEFAULT so every
    // existing and fresh install stays dark until the user opts in. Plain String, no converter
    // (mirrors font_choice). Appended last, never reordered.
    @ColumnInfo(name = "theme_mode", defaultValue = "DARK") val themeMode: String = com.daybook.app.ui.theme.ThemeMode.DEFAULT.storageKey,

    // DB v21 (UX refinement round). Three additive columns — dark/light background style +
    // the global corner-radius multiplier. Device-local: NOT synced, NOT in BackupModel, NOT
    // in ContentHash — same treatment as every app_settings column since v16. Each default
    // byte-matches MIGRATION_20_21's SQL DEFAULT so every existing row reads today's exact
    // look until the user opts in. Appended last, never reordered.
    @ColumnInfo(name = "dark_style", defaultValue = "CHARCOAL")
    val darkStyle: String = com.daybook.app.ui.theme.DarkStyle.DEFAULT.storageKey,
    @ColumnInfo(name = "light_style", defaultValue = "PAPER")
    val lightStyle: String = com.daybook.app.ui.theme.LightStyle.DEFAULT.storageKey,
    @ColumnInfo(name = "corner_scale", defaultValue = "1.0")
    val cornerScale: Float = com.daybook.app.ui.theme.DEFAULT_CORNER_SCALE,

    // ---------------------------------------------------------------------------------------------
    // Round A (DB v22) — Beast Mode / workout mode. Five additive columns, all DEVICE-LOCAL: NOT
    // synced, NOT in BackupModel, NOT in ContentHash — same treatment as every app_settings column
    // since v16. Surfaced on Beast Mode's OWN settings screen (§3.8.2), never Daybook's main
    // settings_* screens. Appended last, never reordered.
    // ---------------------------------------------------------------------------------------------
    /** "KG" / "LB" — storage is always kg; this is a render-time conversion only (§3.8.2). */
    @ColumnInfo(name = "weight_unit", defaultValue = "KG") val weightUnit: String = "KG",
    /** The accent for the whole Beast Mode subtree (§3.8.3). User request — Beast Mode's default
     *  accent is AMBER, not the original CORAL (still a selectable swatch, just no longer the
     *  fresh-install default). */
    @ColumnInfo(name = "workout_accent_color", defaultValue = "AMBER") val workoutAccentColor: String = "AMBER",
    /** Pre-filled into a new exercise block's rest timer. 0 == OFF. */
    @ColumnInfo(name = "rest_timer_default_seconds", defaultValue = "0") val restTimerDefaultSeconds: Int = 0,
    /** The long-press hint's lifecycle: 0 = never shown, 1 = coach-mark dismissed, 2 = gesture
     *  used at least once (§3.6.3). Tri-state, one column, device-local. */
    @ColumnInfo(name = "workout_hint_state", defaultValue = "0") val workoutHintState: Int = 0,
    /** The visible "Beast Mode" row on Today (§3.6.4). Default ON. */
    @ColumnInfo(name = "workout_today_card_enabled", defaultValue = "1") val workoutTodayCardEnabled: Boolean = true,
    /** Feature addition (post-A6, same MIGRATION_21_22) — the Add-Exercise picker's default
     *  active filter chip: a [com.daybook.app.data.workout.MuscleGroup] name, or null for "All".
     *  Nullable, NO schema default (mirrors `profile_photo_path`) — "no preference" must not
     *  collapse into a real MuscleGroup value. Set from Beast Mode's own settings screen. */
    @ColumnInfo(name = "default_exercise_group") val defaultExerciseGroup: String? = null,

    // ---------------------------------------------------------------------------------------------
    // Round B (DB v24, MIGRATION_23_24) — Health Connect. One additive column, DEVICE-LOCAL: NOT
    // synced, NOT in BackupModel, NOT in ContentHash, same treatment as every app_settings column
    // since v16 (§7.2).
    // ---------------------------------------------------------------------------------------------
    /** §7.4's Health tab Day/Range `SegmentedControl` memory. 0 = day view, 1 = aggregate view. */
    @ColumnInfo(name = "health_tab_last_mode", defaultValue = "0") val healthTabLastMode: Int = 0,

    // ---------------------------------------------------------------------------------------------
    // DAILY_REPORT_REDESIGN_PLAN.md §8 (DB v27, MIGRATION_26_27) — five additive columns. Every
    // default byte-matches MIGRATION_26_27's SQL DEFAULT. Appended last, never reordered.
    // User request (Firestore sync for AI meta-prompts + privacy settings): these five ARE now
    // synced, per-user, on the Firestore parent doc's `aiSettings` field (CloudSyncRepository.
    // buildAiSyncSettings/parentData/applyRemoteAiSettings) — no longer device-local. Still NOT in
    // BackupModel/ContentHash: the plain JSON file backup/restore path is untouched by this (see
    // AiSyncModel.kt's KDoc).
    // ---------------------------------------------------------------------------------------------
    /** §2 — free-text instruction prepended to both the one-shot AI Summary prompt and the chat
     *  system prompt. Blank means "no meta-prompt configured" — never sent. */
    @ColumnInfo(name = "ai_meta_prompt", defaultValue = "") val aiMetaPrompt: String = "",
    /** §6 — CSV of [com.daybook.app.data.ReportCategory] names gating what the one-shot AI Summary
     *  prompt includes. Blank/corrupt falls back to "all categories" (see `parseReportCategories`). */
    @ColumnInfo(name = "ai_report_categories", defaultValue = "WORKOUT,HEALTH,INTAKE,TODO")
    val aiReportCategories: String = "WORKOUT,HEALTH,INTAKE,TODO",
    /** §7.1 — ISO `yyyy-MM-dd`, or "" meaning "no custom chat range set" (falls back to whatever
     *  day the Report tab currently has open). */
    @ColumnInfo(name = "ai_chat_range_start", defaultValue = "") val aiChatRangeStart: String = "",
    @ColumnInfo(name = "ai_chat_range_end", defaultValue = "") val aiChatRangeEnd: String = "",
    /** §7.1 — same CSV/enum scheme as [aiReportCategories], but a SEPARATE, independently-stored
     *  toggle set for what Chat's seeded context includes. */
    @ColumnInfo(name = "ai_chat_categories", defaultValue = "WORKOUT,HEALTH,INTAKE,TODO")
    val aiChatCategories: String = "WORKOUT,HEALTH,INTAKE,TODO",

    // ---------------------------------------------------------------------------------------------
    // AI_CHAT_PROMPT_EXCLUSIONS_HEALTH_CARDS_PLAN.md §1 (DB v29, MIGRATION_28_29) — one additive
    // column. Copied from `ai_meta_prompt` at migration time (S3) so Chat keeps behaving exactly as
    // before until the user edits the new Chat box.
    // User request (Firestore sync for AI meta-prompts + privacy settings): now synced, per-user
    // (see the block above) — no longer device-local. Still NOT in BackupModel/ContentHash (the
    // file backup path is untouched).
    // ---------------------------------------------------------------------------------------------
    /** §1 — separate free-text instruction sent ONLY with Chat's system message (never the one-shot
     *  AI Summary, which still uses [aiMetaPrompt]). Blank means "no chat instructions". */
    @ColumnInfo(name = "ai_chat_meta_prompt", defaultValue = "") val aiChatMetaPrompt: String = "",

    // ---------------------------------------------------------------------------------------------
    // User request (Health tab card visibility, DB v30, MIGRATION_29_30) — one additive column.
    // User request (Firestore sync for AI meta-prompts + privacy settings): now synced, per-user,
    // as a plain string list on the parent doc's `healthHiddenCards` field — no longer device-local.
    // Still NOT in BackupModel/ContentHash (the file backup path is untouched).
    // ---------------------------------------------------------------------------------------------
    /** CSV of [com.daybook.app.data.health.HealthCardKind] names the user has chosen to hide from
     *  the Health tab. Blank means "nothing hidden" (every card with data shows). */
    @ColumnInfo(name = "health_hidden_cards", defaultValue = "") val healthHiddenCards: String = "",

    // ---------------------------------------------------------------------------------------------
    // Hydration habit (DB v31, MIGRATION_30_31). Device-local settings, NOT synced (the per-day
    // amounts in `hydration_days` are). Each default byte-matches the migration's SQL DEFAULT.
    // ---------------------------------------------------------------------------------------------
    /** Settings > Reminders & notifications > Hydration — shows the habit on Today. */
    @ColumnInfo(name = "hydration_enabled", defaultValue = "0") val hydrationEnabled: Boolean = false,
    /** Daily goal, always ml. The habit counts as done for a day once that day's amount reaches it. */
    @ColumnInfo(name = "hydration_goal_ml", defaultValue = "2000") val hydrationGoalMl: Int = 2000,
    /** Display unit, "ML" or "L". */
    @ColumnInfo(name = "hydration_unit", defaultValue = "L") val hydrationUnit: String = "L",
    /** "yyyy-MM-dd" the habit was (last) turned on; days before it never count as missed. */
    @ColumnInfo(name = "hydration_enabled_since", defaultValue = "") val hydrationEnabledSince: String = "",
    // ---------------------------------------------------------------------------------------------
    // BEAST_MODE_ROUND_2026-09-16_PLAN.md item 2 (MIGRATION_31_32). DEVICE-LOCAL — not in
    // DATA_TABLES' hand-picked app_settings column set, not in BackupModel, not in ContentHash;
    // identical treatment to every app_settings column since v16 (see that array's own comment in
    // CloudSyncRepository.kt).
    // ---------------------------------------------------------------------------------------------
    /** "Never ask again" on the "some exercises are missing details" popup (Beast Mode Routines
     *  landing). Re-enablable from Beast Mode Settings, which flips this back to false. */
    @ColumnInfo(name = "exercise_details_prompt_dismissed", defaultValue = "0") val exerciseDetailsPromptDismissed: Boolean = false,

    // ---------------------------------------------------------------------------------------------
    // Build 50 (owner review, item 2 — MIGRATION_32_33). DEVICE-LOCAL, same treatment as every
    // app_settings column since v16 (not in DATA_TABLES, not in BackupModel, not in ContentHash).
    // ---------------------------------------------------------------------------------------------
    /** The rest timer's alert tone, as a content `Uri.toString()` chosen from the system ringtone
     *  picker (Beast Mode settings). Null/blank = the system default notification sound. Nullable,
     *  NO schema default (mirrors `profile_photo_path`/`default_exercise_group`) — "never chosen"
     *  must not collapse into any specific tone. */
    @ColumnInfo(name = "rest_timer_sound_uri") val restTimerSoundUri: String? = null,

    // ---------------------------------------------------------------------------------------------
    // [owner feedback, 2026-09-20] (DB v34, MIGRATION_33_34). Four additive columns, DEVICE-LOCAL:
    // NOT synced, NOT in BackupModel, NOT in ContentHash, same treatment as every app_settings
    // column since v16 — a source preference / one-time backfill flag is a per-install choice,
    // not user content to sync.
    // ---------------------------------------------------------------------------------------------
    // ---------------------------------------------------------------------------------------------
    // Owner feedback round 2 (2026-09-20, DB v35, MIGRATION_34_35) — the single combined
    // `health_source_activity` column above (Steps/Distance/Calories/Heart rate/SpO2/Hydration all
    // sharing one preference) is split into one nullable column per data point, so "which app wins"
    // can be chosen independently per metric (e.g. Mi Fitness for Steps, Google Fit for Heart
    // rate). `HealthConnectReader.dayAggregate` now groups the metrics it requests by their
    // *resolved* source preference and issues one Health Connect `aggregate()` call per distinct
    // group — most installs leave everything on Auto (or all on one app), so this is still usually
    // one call; only a owner who deliberately picks a different app per metric pays for more.
    // DEVICE-LOCAL, same treatment as every app_settings column since v16.
    // ---------------------------------------------------------------------------------------------
    /** DEPRECATED (DB v35 split it into one column per data point below) — kept declared, unread by
     *  any code, so Room's schema validation still matches the physical column MIGRATION_33_34
     *  already added (SQLite `ALTER TABLE ... DROP COLUMN` would need a full table rebuild for a
     *  device-local, already-orphaned value that isn't worth that churn). MIGRATION_34_35 copies
     *  whatever was in here into every new per-metric column below, so an existing pick survives
     *  the split instead of silently reverting to Auto. */
    @ColumnInfo(name = "health_source_activity") val healthSourceActivity: String? = null,
    /** Preferred Health Connect source package for Steps. Null = auto (deterministic first-seen
     *  source, not a sum — see `HealthSourcePriority` KDoc). Nullable, NO schema default. */
    @ColumnInfo(name = "health_source_steps") val healthSourceSteps: String? = null,
    /** Preferred source for Distance. Same null=auto contract as [healthSourceSteps]. */
    @ColumnInfo(name = "health_source_distance") val healthSourceDistance: String? = null,
    /** Preferred source for Active + Total Calories. Same contract. */
    @ColumnInfo(name = "health_source_calories") val healthSourceCalories: String? = null,
    /** Preferred source for Heart rate (avg/min/max) and Resting heart rate. Same contract. */
    @ColumnInfo(name = "health_source_heart_rate") val healthSourceHeartRate: String? = null,
    /** Preferred source for SpO2. Same contract. */
    @ColumnInfo(name = "health_source_spo2") val healthSourceSpo2: String? = null,
    /** Preferred source for Hydration. Same contract. */
    @ColumnInfo(name = "health_source_hydration") val healthSourceHydration: String? = null,
    /** Preferred source for Weight readings. Same null=auto contract as [healthSourceSteps]. */
    @ColumnInfo(name = "health_source_weight") val healthSourceWeight: String? = null,
    /** Preferred source for Nutrition (calories/protein/carbs/fat). Same contract. */
    @ColumnInfo(name = "health_source_nutrition") val healthSourceNutrition: String? = null,
    /** One-time gate for [com.daybook.app.data.HealthRepository.backfillActivitySourceApps] — so a
     *  historical day's `activity_source_apps` (added by MIGRATION_32_33, null-by-default for
     *  every pre-existing row) gets backfilled exactly once, never repeated on every app start. */
    @ColumnInfo(name = "activity_source_backfill_done", defaultValue = "0") val activitySourceBackfillDone: Boolean = false,

    // ---------------------------------------------------------------------------------------------
    // Owner feedback round 3 (2026-09-20, DB v36, MIGRATION_35_36) — the single-pick-per-metric
    // health_source_* columns above become ranked, ordered lists (comma-joined package names, rank
    // 0 = most preferred). Old singular columns stay in place, unread from here on. DEVICE-LOCAL.
    // ---------------------------------------------------------------------------------------------
    /** Rank-ordered, comma-joined package list for Steps. Null/blank = pure Auto. */
    @ColumnInfo(name = "health_source_steps_ranked") val healthSourceStepsRanked: String? = null,
    @ColumnInfo(name = "health_source_distance_ranked") val healthSourceDistanceRanked: String? = null,
    @ColumnInfo(name = "health_source_calories_ranked") val healthSourceCaloriesRanked: String? = null,
    @ColumnInfo(name = "health_source_heart_rate_ranked") val healthSourceHeartRateRanked: String? = null,
    @ColumnInfo(name = "health_source_spo2_ranked") val healthSourceSpo2Ranked: String? = null,
    @ColumnInfo(name = "health_source_hydration_ranked") val healthSourceHydrationRanked: String? = null,
    @ColumnInfo(name = "health_source_weight_ranked") val healthSourceWeightRanked: String? = null,
    @ColumnInfo(name = "health_source_nutrition_ranked") val healthSourceNutritionRanked: String? = null,

    // ---------------------------------------------------------------------------------------------
    // Owner feedback round 3 (2026-09-20, DB v37, MIGRATION_36_37) — Hydration-as-Intake.
    // ---------------------------------------------------------------------------------------------
    /** The reminder time ("HH:mm") for the system-managed Hydration Intake reminder. Default 21:00
     *  (device-local wall clock, same convention as habit_checkin_time). */
    @ColumnInfo(name = "hydration_reminder_time", defaultValue = "21:00") val hydrationReminderTime: String = "21:00",
    /** The `food_med_tasks.id` of the system-managed Hydration Intake reminder, once created. Null
     *  before that/if hydration has never been enabled since this round. */
    @ColumnInfo(name = "hydration_task_id") val hydrationTaskId: String? = null,

    // Cooldown / notification break (DB v39). DEVICE-LOCAL: NOT synced, NOT in BackupModel,
    // NOT in ContentHash — same treatment as every app_settings column since v16.
    /** User's chosen break length in days (1–30). Remembered for the slider. Default 7. */
    @ColumnInfo(name = "cooldown_days", defaultValue = "7") val cooldownDays: Int = 7,
    /** Epoch-millis when the current break ends; 0 = no break active. */
    @ColumnInfo(name = "cooldown_until_epoch", defaultValue = "0") val cooldownUntilEpoch: Long = 0L,
    /** v40: epoch-millis when the current break began; 0 = none. Lower bound of the Skipped sweep. */
    @ColumnInfo(name = "cooldown_started_epoch", defaultValue = "0") val cooldownStartedEpoch: Long = 0L,
    // ---------------------------------------------------------------------------------------------
    // Theme redesign (DB v42, MIGRATION_41_42) — DEVICE-LOCAL, not synced / backed up.
    // ---------------------------------------------------------------------------------------------
    /** [com.daybook.app.ui.theme.ThemeId] name. 'LEGACY' = the pre-redesign look (existing users);
     *  fresh installs are written as PARCHMENT by AppSettingsRepository. */
    @ColumnInfo(name = "theme_id", defaultValue = "LEGACY") val themeId: String = "LEGACY",
    /** True once the one-time "pick a theme" popup has been shown (fresh installs start true). */
    @ColumnInfo(name = "theme_onboarding_seen", defaultValue = "0") val themeOnboardingSeen: Boolean = false,
    /** True once the "Hydration moved to Beast Mode settings" hint has been dismissed. */
    @ColumnInfo(name = "hydration_moved_hint_seen", defaultValue = "0") val hydrationMovedHintSeen: Boolean = false,
    // ---------------------------------------------------------------------------------------------
    // Independent per-mode theming (DB v43, MIGRATION_42_43) — DEVICE-LOCAL, not synced / backed up.
    // `theme_id` above is Daybook mode's palette; this is Beast Mode's own. "FOLLOW" = "not chosen":
    // readers fall back to [themeId] (MIGRATION_42_43 copies theme_id in, so upgraders keep today's look).
    // ---------------------------------------------------------------------------------------------
    @ColumnInfo(name = "beast_theme_id", defaultValue = "FOLLOW") val beastThemeId: String = "FOLLOW"
)

/**
 * v40: a per-item multi-day snooze (one habit or one food/med task, hydration included).
 * Device-local, like the global break: NOT in BackupModel, ContentHash, DATA_TABLES or export.
 * [itemType] is [ItemSnooze.TYPE_HABIT] or [ItemSnooze.TYPE_TASK].
 */
@Entity(tableName = "item_snoozes")
data class ItemSnooze(
    @PrimaryKey @ColumnInfo(name = "item_id") val itemId: String,
    @ColumnInfo(name = "item_type") val itemType: String,
    @ColumnInfo(name = "started_epoch") val startedEpoch: Long,
    @ColumnInfo(name = "until_epoch") val untilEpoch: Long
) {
    companion object {
        const val TYPE_HABIT = "HABIT"
        const val TYPE_TASK = "TASK"
    }
}

/**
 * Optional per-card pastel tint override. AUTO = auto-assign by list position.
 * Legacy rows (SIGNAL_TEAL etc.) fall through to AUTO via ColorTag.fromNameOrAuto().
 */
@Serializable enum class ColorTag { AUTO, LAVENDER, PEACH, MINT, BUTTER, SLATE_BLUE, ROSE;
    companion object {
        fun fromNameOrAuto(name: String?): ColorTag =
            name?.let { runCatching { valueOf(it) }.getOrNull() } ?: AUTO
    }
}
// JOURNAL appended, NEVER reordered: Room stores enums by name, but FoodMedForm renders
// TaskType.entries in declaration order and backup code compares by name.
// Journal-as-habit round: JOURNAL is retired as an Intake concept — kept ONLY so an old backup's
// `TaskType.valueOf("JOURNAL")` still decodes losslessly; never reachable from the UI after this
// round (filtered out of every `TaskType.entries` render; a freshly-imported legacy JOURNAL task
// is remapped to CUSTOM by ExportImportRepository — see importAllData).
// HYDRATION appended (round 2026-09-20) — Hydration moves from a Beast-Mode/Home-only synthetic
// construct to a first-class Intake task type. See SOURCE_PRIORITY_AND_HYDRATION_PLAN §2.
@Serializable enum class TaskType { FOOD, MED, CUSTOM, JOURNAL, HYDRATION }

/**
 * v0.5.4 — Crohn's food-diary trigger marker on a FOOD intake. Stored by name (Room) so NEVER
 * reorder. `null` column and [NONE] both mean "not flagged".
 */
@Serializable enum class RedFlag {
    NONE, MAYBE, RED;
    companion object {
        /** Lenient parse for backup/sync import — unknown or blank -> null (unflagged). */
        fun fromNameOrNull(name: String?): RedFlag? =
            name?.let { runCatching { valueOf(it) }.getOrNull() }?.takeIf { it != NONE }
    }
}
@Serializable enum class DayOfWeek { MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY }

/**
 * v0.5.2: INDIVIDUAL = a reminder per configured time; BATCH = one shared daily check-in.
 * v0.5.5: STREAK (user-facing label "Ongoing") = a passive running day-count habit — zero
 * occurrences, zero alarms, zero notifications, nothing on Today. STREAK is APPENDED and must
 * NEVER be reordered: Room stores enums by name and `HabitType.entries` renders in declaration
 * order.
 * Journal-as-habit round: JOURNAL = a scheduled, per-slot habit exactly like INDIVIDUAL (own
 * times/active-days/snooze), but resolving a slot opens a chat-style Q&A flow (an ordered,
 * per-habit configurable question list, `Habit.journalQuestionsJson`) instead of Complete/Skip.
 * Appended, NEVER reordered.
 */
@Serializable enum class HabitType { INDIVIDUAL, BATCH, STREAK, JOURNAL }

/**
 * v0.5.2: a saved, reusable CUSTOM/JOURNAL category name. PRIMARY KEY(name) is what makes the
 * category list self-deduplicating. Exported as Definitions.customCategories; in DATA_TABLES.
 */
@Serializable
@Entity(tableName = "custom_categories")
data class CustomCategory(
    @PrimaryKey @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)

/**
 * v0.5.3: a saved, reusable intake prompt message. PRIMARY KEY(name) self-deduplicates,
 * exactly like [CustomCategory]. Exported as Definitions.customPrompts; feeds DATA_TABLES.
 */
@Serializable
@Entity(tableName = "custom_prompts")
data class CustomPrompt(
    @PrimaryKey @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)

object Occurrence {
    // SNOOZED was never written — snoozing deliberately leaves the row PENDING so the alarm
    // path keeps re-nagging (REV-31). LOGGED is the "answered a food/med prompt" terminal state.
    @Serializable
    enum class Status { PENDING, COMPLETED, SKIPPED, LOGGED }
}

object Event {
    // AUTO_SNOOZED and LOGGED were never written (the re-nag path logs nothing; food/med answers
    // write REPLIED). Dropped in REV-31 — re-add AUTO_SNOOZED only with a per-fire dedupe if the
    // timeline should record ignored re-nags.
    @Serializable
    enum class Action { SHOWN, USER_SNOOZED, COMPLETED, SKIPPED, REPLIED }
}