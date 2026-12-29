package com.daybook.app.data.hydration

import com.daybook.app.data.model.AppSettings
import com.daybook.app.data.model.FoodMedTask
import com.daybook.app.data.model.TaskType

/**
 * Plan §7.2.2 — the system HYDRATION task stays in `food_med_tasks` as the notification/alarm
 * engine, but its row is hidden from Today and the Intake tab (hydration lives on Beast Mode now).
 */
fun List<FoodMedTask>.excludingHydration(): List<FoodMedTask> = filter { it.type != TaskType.HYDRATION }

/**
 * Plan §7.3 — one-time "Hydration moved to Beast Mode" hint on Today: only for users who actually
 * had the row (hydration enabled) and have not dismissed the hint.
 */
fun shouldShowHydrationMovedHint(settings: AppSettings): Boolean =
    settings.hydrationEnabled && !settings.hydrationMovedHintSeen
