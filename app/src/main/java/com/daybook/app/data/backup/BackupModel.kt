@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.daybook.app.data.backup

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Serializable

/**
 * Daybook backup format **v2** (L4) — a clean break from the v1 "export bundle", which was a raw
 * dump of every Room row (including device-local notification ids, autoincrement event rowids and
 * the settings row with the user's name).
 *
 * v2 is day-partitioned and self-describing:
 *  - `definitions` holds the habits and intake reminders exactly once, in domain terms
 *    ("HH:mm" times, 1..7 weekdays) rather than the internal comma-joined `*_json` columns;
 *  - `days` is the history, one entry per local calendar date, sorted oldest → newest, each fully
 *    self-contained. A per-day / per-week / per-month rollup is a fold over `days` — no Room
 *    access, no cross-referencing beyond the definition ids.
 *
 * `meta` deliberately carries **no** username, device id or internal counters: a backup is data,
 * not an identity, and restore never validates who made it.
 *
 * v1 files are rejected on import (see ExportImportRepository); there is no upgrade path.
 */
@Serializable
data class DaybookBackup(
    val meta: BackupMeta,
    val definitions: Definitions,
    /** Sorted ascending by `date`. */
    val days: List<DayEntry>,
    /**
     * Item 12 (BEAST_MODE_ROUND_2026-09-16_PLAN.md, open question 2 — owner's decision: phone-
     * only, NOT in cloud sync, but included in the manual "Export my data" file). `@EncodeDefault
     * (NEVER)` so every existing file, and every cloud-sync/month-doc export (which must NEVER
     * carry these — a single photo can approach a whole month document's 1 MB hard limit), stays
     * byte-identical: this field is populated ONLY by `ExportImportRepository.exportAllData()`,
     * the one function behind the user-initiated "Share backup" button — `CloudSyncRepository`
     * calls `exportBackup()` directly and never sees this populated. See
     * `WorkoutSessionPhoto`'s KDoc for the full "why not sync" reasoning.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val workoutPhotos: List<WorkoutPhotoBlob> = emptyList(),
    /** Stretch library images: manual full export only, like [workoutPhotos]. Never in cloud sync. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val stretchImages: List<StretchImageBlob> = emptyList()
)

/** One stretch image (already downscaled), base64, for the manual export file only. */
@Serializable
data class StretchImageBlob(val stretchId: String, val base64: String)

/** Item 12 — one photo, base64-encoded, for the manual export file only (see [DaybookBackup
 *  .workoutPhotos]'s KDoc). Never round-trips through cloud sync. */
@Serializable
data class WorkoutPhotoBlob(
    val id: String,
    val sessionId: String,
    val orderIndex: Int,
    /** ISO-8601 UTC. */
    val createdAt: String,
    /** The JPEG bytes `WorkoutPhotoStore` already downscaled to ~150-300 KB, base64-encoded. */
    val base64Jpeg: String
)

@Serializable
data class BackupMeta(
    /** 2 = this format. 1 = the legacy bundle, which this app refuses. */
    val formatVersion: Int = FORMAT_VERSION,
    /** ISO-8601 UTC, e.g. "2026-08-29T14:03:11Z". */
    val exportedAt: String,
    val appVersionName: String,
    /**
     * v0.5.3 Phase 6 (D2): the local-date span this file covers, "yyyy-MM-dd", or **null** on a
     * full export. Optional-with-default so every existing v2 file and every already-synced cloud
     * month doc still parse unchanged. Deliberately NOT part of [com.daybook.app.data.sync.ContentHash]
     * (it hashes `definitions + days` only), so a range field cannot destabilise the sync loop.
     * A restore branches on `rangeStart != null` to pick the non-destructive merge path.
     */
    val rangeStart: String? = null,
    val rangeEnd: String? = null,
    /**
     * Round B (§7.5.1) — the split export/import discriminator. Always present (never
     * `@EncodeDefault(NEVER)`) so it's readable at import time before anything else is parsed.
     * Safe to add unconditionally: `ContentHash` hashes `definitions + days` ONLY, never `meta`
     * (§0's existing rule), so this field cannot destabilise a single existing `contentHash` or
     * `definitionsHash` value. Every file exported before this round has no `kind` field at all —
     * `ignoreUnknownKeys` / this field's default both make it decode as [KIND_DAYBOOK].
     */
    val kind: String = KIND_DAYBOOK
) {
    companion object {
        const val FORMAT_VERSION = 2
        const val KIND_DAYBOOK = "daybook"
        const val KIND_BEAST_MODE = "beast_mode"
    }
}

@Serializable
data class Definitions(
    val habits: List<HabitDef> = emptyList(),
    val intakeReminders: List<IntakeReminderDef> = emptyList(),
    /** v0.5.2: saved reusable CUSTOM/JOURNAL category names. Optional-with-default so old backups
     *  and already-synced cloud month docs deserialize unchanged. */
    val customCategories: List<String> = emptyList(),
    /** v0.5.3: saved reusable intake prompt messages. Optional-with-default (same reason). */
    val customPrompts: List<String> = emptyList(),
    // Journal-as-habit round: the GLOBAL journal-question set is retired — replaced entirely by
    // the per-habit HabitDef.journalQuestions below. No migration-forward of old content (user's
    // explicit "fresh start" decision); an old backup's `journalQuestions` key is simply ignored
    // on decode (ignoreUnknownKeys = true).

    /** A4 (§4.2) — the user's CUSTOM exercises only, never the built-in RepDB catalog.
     *  `@EncodeDefault(NEVER)` so a user who never opens Workout mode sees ZERO change to
     *  `definitionsHash` — same technique as `journalQuestions` / `streakLongest`. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val customExercises: List<ExerciseDef> = emptyList(),

    /** A4 (§4.2) — Routines are DEFINITIONS, like habits and custom exercises: no local_date, so
     *  they do NOT belong in [DayEntry] and are NOT month-partitioned. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val routines: List<RoutineDef> = emptyList(),

    /** v41 (Stretches) - the stretch library. `@EncodeDefault(NEVER)`: empty lists leave the
     *  definitions hash byte-identical to before this build. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val stretches: List<StretchDef> = emptyList(),
    /** v41 - stretch routines, items nested (replaced wholesale with their routine). */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val stretchRoutines: List<StretchRoutineDef> = emptyList(),
    /** v41 - delete markers for the S5 sync merge. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val deletedStretchIds: List<Tombstone> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val deletedStretchRoutineIds: List<Tombstone> = emptyList()
)

@Serializable
data class StretchDef(
    val id: String,
    val name: String,
    val durationSeconds: Int,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val repeats: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val notes: String? = null,
    val isStarter: Boolean = false,
    val createdAt: Long,        // epoch ms (lossless; S5 merge compares updatedAt)
    val updatedAt: Long
)

@Serializable
data class StretchRoutineDef(
    val id: String,
    val name: String,
    val prepSeconds: Int = 5,
    val createdAt: Long,
    val updatedAt: Long,
    val items: List<StretchRoutineItemDef> = emptyList()
)

@Serializable
data class StretchRoutineItemDef(
    val id: String,
    val stretchId: String,
    val orderIndex: Int,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val prepOverrideSeconds: Int? = null
)

@Serializable
data class Tombstone(val id: String, val deletedAt: Long)

/** v41 - one stretch routine run, nested in the [DayEntry] of its local date. */
@Serializable
data class StretchRunLog(
    val id: String,
    val startedAt: Long,
    val endedAt: Long,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val routineId: String? = null,
    val routineName: String,
    val status: String,
    val totalStretches: Int,
    val completedStretches: Int,
    val plannedSeconds: Int,
    val activeSeconds: Int,
    val createdAt: Long
)

@Serializable
data class ExerciseDef(
    val id: String,
    val name: String,
    val primaryMuscle: String,
    val equipment: String,
    val trackingMode: String,
    val createdAt: String,      // ISO-8601 UTC
    val archived: Boolean = false,
    val source: String = "USER",
    @EncodeDefault(EncodeDefault.Mode.NEVER) val notes: String? = null
)

@Serializable
data class RoutineDef(
    val id: String,
    val name: String,
    val orderIndex: Int,
    val createdAt: String,      // ISO-8601 UTC
    val updatedAt: String,      // ISO-8601 UTC
    val archived: Boolean = false,
    val source: String = "USER",
    @EncodeDefault(EncodeDefault.Mode.NEVER) val notes: String? = null,
    // Nested, not a second top-level list keyed by routineId — a child list beside its parent can
    // be imported half-way, and a routine with orphaned rows renders wrong.
    val exercises: List<RoutineExerciseDef> = emptyList()
)

@Serializable
data class RoutineExerciseDef(
    val id: String,
    val exerciseId: String,
    val orderIndex: Int,
    // Every target NULLABLE, omitted by explicitNulls = false.
    val targetSets: Int? = null,
    val targetReps: Int? = null,
    val targetWeightKg: Float? = null,
    val targetDurationSeconds: Int? = null,
    val targetDistanceMeters: Float? = null,
    val restSeconds: Int? = null,
    val notes: String? = null
)

@Serializable
data class HabitDef(
    val id: String,
    val name: String,
    val iconKey: String,
    val colorTag: String,
    /** "HH:mm", sorted ascending. */
    val times: List<String> = emptyList(),
    /** 1=Mon … 7=Sun, sorted. Empty means every day. */
    val activeDays: List<Int> = emptyList(),
    val snoozeMinutes: Int = 10,
    /** ISO-8601 UTC. */
    val createdAt: String,
    val archived: Boolean = false,
    /** v0.5.2: INDIVIDUAL / BATCH / STREAK. Optional-with-default. */
    val type: String = "INDIVIDUAL",
    /** v0.5.5: "Ongoing" (STREAK) habit — epoch millis the running count started, or null when not
     *  started. `@EncodeDefault(NEVER)` so a null (the default) is ABSENT in the canonical bytes. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val streakStartedAt: Long? = null,
    /** v0.5.5: longest run remembered across "Mark as broken". `@EncodeDefault(NEVER)` so 0 (the
     *  default) is ABSENT even though `ContentHash` / `JsonUtils` set `encodeDefaults = true` — a
     *  user with zero Ongoing habits sees ZERO change to `definitionsHash` (mirrors
     *  `Definitions.journalQuestions`). */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val streakLongest: Int = 0,
    /** Customization round (rec 8 / IJ3): per-habit custom notification text. `@EncodeDefault(NEVER)`
     *  so a null (the default) is ABSENT in the canonical bytes — a user who sets none sees a
     *  byte-identical `definitionsHash` (mirrors `streakLongest` / `journalQuestions`). */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val promptMessage: String? = null,
    /** Customization round (rec 8 / HA1): per-habit "why this matters" note. `@EncodeDefault(NEVER)`. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val motivation: String? = null,
    /** Journal-as-habit round: the per-habit ordered question set, texts only. Optional-with-default;
     *  `@EncodeDefault(NEVER)` so an EMPTY list is ABSENT — a user with no Journal habits sees a
     *  byte-identical definitionsHash (mirrors the old, now-removed `Definitions.journalQuestions`
     *  / `streakLongest`). */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val journalQuestions: List<String> = emptyList(),
    /** Theme redesign: "All day" habit with no reminder time. `@EncodeDefault(NEVER)` so false
     *  (the default) is ABSENT — old clients/backups parse, and a user with no untimed habits sees
     *  a byte-identical definitionsHash. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val isUntimed: Boolean = false
)

@Serializable
data class IntakeReminderDef(
    val id: String,
    val name: String,
    /** FOOD / MED / CUSTOM / JOURNAL. */
    val type: String,
    val iconKey: String,
    val colorTag: String,
    val times: List<String> = emptyList(),
    val activeDays: List<Int> = emptyList(),
    val snoozeMinutes: Int = 10,
    val createdAt: String,
    val archived: Boolean = false,
    /** v0.5.2: the saved category name for a CUSTOM/JOURNAL reminder. Optional-with-default. */
    val customCategory: String? = null,
    /** v0.5.3: the per-reminder custom prompt message. Optional-with-default. */
    val promptMessage: String? = null,
    /** v0.5.4: FOOD reminder's default trigger flag ("MAYBE"/"RED"); null = none. Optional. */
    val defaultRedFlag: String? = null,
    /** v0.5.4: FOOD reminder's default suspected trigger food. Optional-with-default. */
    val defaultSuspectedFood: String? = null,
    /** v0.5.2 build 8: FOOD reminder's default "outside food" marker; null/false = no. Optional. */
    val defaultOutsideFood: Boolean? = null,
    /** Customization round (SD-6): per-intake "why this matters" note. `@EncodeDefault(NEVER)` so a
     *  null default is ABSENT in the canonical bytes. The pre-existing [promptMessage] field is
     *  deliberately left as-is (it has shipped since v0.5.3; "fixing" it now would churn). */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val motivation: String? = null
)

@Serializable
data class DayEntry(
    /** Local calendar date, "yyyy-MM-dd". */
    val date: String,
    /** Sorted by `scheduledTime`. */
    val habitLogs: List<HabitLog> = emptyList(),
    /** Sorted by `scheduledTime`. */
    val intakeLogs: List<IntakeLog> = emptyList(),
    /** A4 (§4.2) — that local date's workout sessions. `@EncodeDefault(NEVER)` so a non-workout
     *  day's `contentHash` is byte-identical before/after this build. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val workouts: List<WorkoutLog> = emptyList(),

    /** Round B (§7.5.0) — that local date's Health Connect data, if any. `@EncodeDefault(NEVER)`
     *  (and simply `null` by default, so `explicitNulls = false` already omits it) so a day with
     *  no health data is byte-identical to before this build. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val health: HealthDayLog? = null,

    /** DAILY_REPORT_PLAN.md §3.6 — that local date's cached AI summary, if one was ever generated.
     *  `@EncodeDefault(NEVER)` so a day with no summary is byte-identical to before this build,
     *  same rule as [health]. The API key used to generate it never travels here (§3.2/§3.6). */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val aiSummary: DailyReportAiSummaryLog? = null,

    /** Hydration habit (DB v31) — that local date's logged water, in ml. `@EncodeDefault(NEVER)` +
     *  null default so a day without it is byte-identical to before this build (same rule as
     *  [aiSummary]); an older client simply ignores the key. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val hydrationMl: Int? = null,

    /** v41 (Stretches) - that local date's routine runs. `@EncodeDefault(NEVER)`: a day without
     *  runs is byte-identical to before this build. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val stretchRuns: List<StretchRunLog> = emptyList()
)

/** DAILY_REPORT_PLAN.md §3.6 — one cached AI summary per day; regenerating replaces it in place,
 *  never a history of regenerations. */
@Serializable
data class DailyReportAiSummaryLog(
    val provider: String,
    val model: String,
    val summaryText: String,
    val generatedAt: Long,
    /** BEAST_HEALTH_REPORT_AUDIT.md M4 — null for a summary generated before this field existed
     *  (or restored from an older export), same "unknown, so don't claim it's fresh" meaning as
     *  the Room column it mirrors. */
    val settingsFingerprint: String? = null
)

@Serializable
data class HealthDayLog(
    val steps: Int? = null, val distanceMeters: Float? = null,
    val activeCalories: Float? = null, val totalCalories: Float? = null,
    val restingHeartRate: Int? = null, val avgHeartRate: Int? = null,
    val minHeartRate: Int? = null, val maxHeartRate: Int? = null,
    val sleepMinutes: Int? = null, val sleepDeepMinutes: Int? = null,
    val sleepLightMinutes: Int? = null, val sleepRemMinutes: Int? = null,
    val sleepAwakeMinutes: Int? = null,
    val sleepStartMillis: Long? = null, val sleepEndMillis: Long? = null,
    val spo2Percent: Float? = null,
    /** HEALTH_VITALS_RICHNESS_PLAN.md §5 — `@EncodeDefault(NEVER)` so a day predating this round
     *  (or with no SpO2 reading at all) stays byte-identical: absent, not `null`. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val spo2MinPercent: Float? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val spo2MaxPercent: Float? = null,
    val weightKg: Float? = null,
    val hydrationMl: Float? = null,
    val nutritionCalories: Float? = null, val nutritionProteinGrams: Float? = null,
    val nutritionCarbsGrams: Float? = null, val nutritionFatGrams: Float? = null,
    val nutritionSourceApp: String? = null,
    /** Build 50 — see `HealthDay.activitySourceApps`'s KDoc. `@EncodeDefault(NEVER)` so a day
     *  predating this round (or synced from a build that doesn't have it yet) stays byte-identical. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val activitySourceApps: String? = null,
    val sessions: List<HealthSessionLog> = emptyList(),
    /** HEALTH_VITALS_RICHNESS_PLAN.md §5 — empty == omitted, same explicitNulls=false
     *  hash-neutrality rule as every other list field on this model. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val weightReadings: List<HealthWeightReadingLog> = emptyList()
)

@Serializable
data class HealthSessionLog(
    val id: String, val exerciseType: Int, val title: String? = null,
    val startMillis: Long, val endMillis: Long, val durationMinutes: Int,
    val activeCalories: Float? = null, val distanceMeters: Float? = null,
    val avgHeartRate: Int? = null, val sourceApp: String? = null
)

/** HEALTH_VITALS_RICHNESS_PLAN.md §5 — one raw weight reading. */
@Serializable
data class HealthWeightReadingLog(
    val atMillis: Long, val weightKg: Float, val sourceApp: String? = null
)

@Serializable
data class WorkoutLog(
    val id: String,
    val startedAt: String,                 // ISO-8601 UTC
    val endedAt: String? = null,
    val title: String? = null,
    val notes: String? = null,
    val status: String = "COMPLETED",
    val source: String = "MANUAL",
    // NULLABLE, so explicitNulls = false omits it entirely for every session that did not come
    // from a routine. A dangling id (the routine was deleted) round-trips untouched.
    val routineId: String? = null,
    // Sets nest inside their exercise block rather than sitting flat on the session, mirroring the
    // workout_exercises table — a block's note, rest timer and superset id round-trip without
    // being repeated on every set.
    val exercises: List<WorkoutExerciseLog> = emptyList()
)

@Serializable
data class WorkoutExerciseLog(
    val id: String,
    val exerciseId: String,
    val orderIndex: Int,
    val notes: String? = null,
    val supersetId: String? = null,
    val restSeconds: Int? = null,
    val sets: List<WorkoutSetLog> = emptyList()
)

@Serializable
data class WorkoutSetLog(
    val id: String,
    val setNumber: Int,
    val reps: Int? = null,
    val weightKg: Float? = null,
    val durationSeconds: Int? = null,
    val distanceMeters: Float? = null,
    val rpe: Int? = null,
    val setType: String = "NORMAL",
    val notes: String? = null,
    val completedAt: String? = null
)

@Serializable
data class HabitLog(
    val habitId: String,
    /** "HH:mm" local. */
    val scheduledTime: String,
    /** done / skipped / missed. */
    val status: String,
    /** ISO-8601 UTC; null when missed. */
    val resolvedAt: String? = null,
    /** Journal-as-habit round: the ordered [{"q":…,"a":…}] snapshot for a JOURNAL habit's answered
     *  day; null for INDIVIDUAL/BATCH/STREAK. Optional-with-default — its default is null, and with
     *  `explicitNulls = false` a null field is already omitted from the canonical bytes without
     *  `@EncodeDefault`, following `IntakeLog.qaJson`'s exact precedent (NOT `HabitDef.streakLongest`'s
     *  — that annotation is only for a non-null default). */
    val qaJson: String? = null
)

@Serializable
data class IntakeLog(
    val reminderId: String,
    /** "HH:mm" local. */
    val scheduledTime: String,
    /** logged / skipped / missed. */
    val status: String,
    /** The free-text food/med answer; null when there wasn't one. */
    val answer: String? = null,
    /** ISO-8601 UTC; null when missed. */
    val resolvedAt: String? = null,
    /** v0.5.2: the JOURNAL long-form entry; null for FOOD/MED/CUSTOM. Optional-with-default. */
    val description: String? = null,
    /** v0.5.4: per-log Crohn's trigger flag ("MAYBE"/"RED"); null = unflagged. Optional. */
    val redFlag: String? = null,
    /** v0.5.4: per-log suspected trigger food, free text; null = none. Optional-with-default. */
    val suspectedFood: String? = null,
    /** v0.5.2 build 8: per-log "outside food" marker; null/false = no. Optional-with-default. */
    val outsideFood: Boolean? = null,
    /** v0.5.4 Journal v2 (D3): the ordered `[{"q":…,"a":…}]` snapshot; null for FOOD/MED/CUSTOM and
     *  pre-v0.5.4. Optional-with-default so `explicitNulls=false` emits it as ABSENT — a non-journal
     *  month's `contentHash` is byte-identical before/after this build. */
    val qaJson: String? = null
)

/** Status vocabulary, kept out of the wire model so both sides agree on the exact strings. */
object BackupStatus {
    const val DONE = "done"
    const val LOGGED = "logged"
    const val SKIPPED = "skipped"
    const val MISSED = "missed"
}
