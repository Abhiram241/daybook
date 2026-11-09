package com.daybook.app.ui.routines

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mapSaver
import com.daybook.app.data.model.DayOfWeek
import com.daybook.app.data.model.HabitType
import com.daybook.app.data.model.RedFlag
import com.daybook.app.data.model.TaskType
import com.daybook.app.ui.foodmed.FoodMedFormState
import java.time.LocalTime

/**
 * F-038: rotation / process-death survival for the Add/Edit habit and food-med forms.
 * Field <-> map logic is in pure functions (no SaverScope) so JVM tests can exercise it. Values are
 * Bundle-safe primitives only: times are "HH:mm" strings, enums are stored by name.
 */

private fun timesToStrings(times: List<LocalTime>): ArrayList<String> =
    ArrayList(times.map { it.toString() })

private fun stringsToTimes(raw: Any?): List<LocalTime> =
    (raw as? List<*>).orEmpty().mapNotNull { runCatching { LocalTime.parse(it as String) }.getOrNull() }

private fun stringsToDays(raw: Any?): List<DayOfWeek> =
    (raw as? List<*>).orEmpty().mapNotNull { n -> DayOfWeek.values().firstOrNull { it.name == n } }

private inline fun <reified E : Enum<E>> enumOr(raw: Any?, default: E): E =
    enumValues<E>().firstOrNull { it.name == raw } ?: default

fun HabitFormState.snapshot(): Map<String, Any?> = mapOf(
    "title" to title,
    "description" to description,
    "iconKey" to iconKey,
    "tintName" to tintName,
    "type" to type.name,
    "times" to timesToStrings(times),
    "activeDays" to ArrayList(activeDays.map { it.name }),
    "snooze" to snooze,
    "promptMessage" to promptMessage,
    "motivation" to motivation,
    "streakStartedAt" to streakStartedAt,
    "streakLongest" to streakLongest,
    "journalQuestions" to ArrayList(journalQuestions.toList())
)

fun restoreHabitFormState(map: Map<String, Any?>): HabitFormState = HabitFormState().also { s ->
    (map["title"] as? String)?.let { s.title = it }
    (map["description"] as? String)?.let { s.description = it }
    (map["iconKey"] as? String)?.let { s.iconKey = it }
    (map["tintName"] as? String)?.let { s.tintName = it }
    s.type = enumOr(map["type"], HabitType.INDIVIDUAL)
    s.times.addAll(stringsToTimes(map["times"]))
    s.activeDays.addAll(stringsToDays(map["activeDays"]))
    (map["snooze"] as? Int)?.let { s.snooze = it }
    (map["promptMessage"] as? String)?.let { s.promptMessage = it }
    (map["motivation"] as? String)?.let { s.motivation = it }
    s.streakStartedAt = (map["streakStartedAt"] as? Number)?.toLong()
    s.streakLongest = (map["streakLongest"] as? Int) ?: 0
    s.journalQuestions.addAll((map["journalQuestions"] as? List<*>).orEmpty().filterIsInstance<String>())
}

val habitFormStateSaver: Saver<HabitFormState, Any> = mapSaver(
    save = { it.snapshot().filterValues { v -> v != null } },
    restore = { restoreHabitFormState(it) }
)

fun FoodMedFormState.snapshot(): Map<String, Any?> = mapOf(
    "label" to label,
    "type" to type.name,
    "iconKey" to iconKey,
    "iconTouched" to iconTouched,
    "tintName" to tintName,
    "times" to timesToStrings(times),
    "activeDays" to ArrayList(activeDays.map { it.name }),
    "snooze" to snooze,
    "customCategory" to customCategory,
    "newCategoryDraft" to newCategoryDraft,
    "promptMessage" to promptMessage,
    "newPromptDraft" to newPromptDraft,
    "motivation" to motivation,
    "defaultRedFlag" to defaultRedFlag.name,
    "defaultSuspectedFood" to defaultSuspectedFood,
    "defaultOutsideFood" to defaultOutsideFood
)

fun restoreFoodMedFormState(map: Map<String, Any?>): FoodMedFormState = FoodMedFormState().also { s ->
    (map["label"] as? String)?.let { s.label = it }
    s.type = enumOr(map["type"], TaskType.FOOD)
    (map["iconKey"] as? String)?.let { s.iconKey = it }
    (map["iconTouched"] as? Boolean)?.let { s.iconTouched = it }
    (map["tintName"] as? String)?.let { s.tintName = it }
    s.times.addAll(stringsToTimes(map["times"]))
    s.activeDays.addAll(stringsToDays(map["activeDays"]))
    (map["snooze"] as? Int)?.let { s.snooze = it }
    s.customCategory = map["customCategory"] as? String
    (map["newCategoryDraft"] as? String)?.let { s.newCategoryDraft = it }
    s.promptMessage = map["promptMessage"] as? String
    (map["newPromptDraft"] as? String)?.let { s.newPromptDraft = it }
    (map["motivation"] as? String)?.let { s.motivation = it }
    s.defaultRedFlag = enumOr(map["defaultRedFlag"], RedFlag.NONE)
    (map["defaultSuspectedFood"] as? String)?.let { s.defaultSuspectedFood = it }
    (map["defaultOutsideFood"] as? Boolean)?.let { s.defaultOutsideFood = it }
}

val foodMedFormStateSaver: Saver<FoodMedFormState, Any> = mapSaver(
    save = { it.snapshot().filterValues { v -> v != null } },
    restore = { restoreFoodMedFormState(it) }
)

/**
 * CMP-jca-1: seed a NEW form with the app-wide default snooze only once, only while untouched
 * (still the form default 10), and only once a non-default value has actually arrived (the
 * settings flow emits its initial default first, which must not burn the one-shot).
 */
fun shouldSeedSnooze(seeded: Boolean, current: Int, default: Int): Boolean =
    !seeded && default != 10 && current == 10

/**
 * Edit a reminder time in place. If the new value equals another row, the edited row is merged
 * into it (removed) instead of producing a duplicate (F-041 duplicate LazyColumn keys). Sorted.
 */
fun MutableList<LocalTime>.updateTimeMerging(index: Int, value: LocalTime) {
    if (index !in indices) return
    val duplicate = indices.any { it != index && this[it] == value }
    if (duplicate) removeAt(index) else this[index] = value
    sort()
}
