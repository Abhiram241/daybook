package com.daybook.app.util.notification

import androidx.annotation.DrawableRes
import com.daybook.app.R
import com.daybook.app.data.model.TaskType

/** Every distinct kind of notification the app posts (or may post). One icon + accent each. */
enum class NotificationKind {
    HABIT, HABIT_BATCH, HABIT_JOURNAL,
    FOOD, MED, INTAKE, JOURNAL, HYDRATION,
    REST_TIMER, STRETCH, MEDITATE, WORKOUT,
    DAILY_REPORT, SNOOZE, FOLLOW_UP,
    REPLY_ACK, REPLY_FAILED, ALREADY_LOGGED,
    TEST, SYNC, HEALTH_SYNC, GENERAL
}

/**
 * Single source of truth for notification small icons (monochrome ic_stat_* family, tinted by
 * Android) and the accent colour passed to setColor. Every builder must go through here.
 */
object NotificationIcons {
    @DrawableRes
    fun icon(kind: NotificationKind): Int = when (kind) {
        NotificationKind.HABIT, NotificationKind.HABIT_BATCH, NotificationKind.HABIT_JOURNAL -> R.drawable.ic_stat_habit
        NotificationKind.FOOD -> R.drawable.ic_stat_food
        NotificationKind.MED -> R.drawable.ic_stat_med
        NotificationKind.INTAKE -> R.drawable.ic_stat_intake
        NotificationKind.JOURNAL -> R.drawable.ic_stat_journal
        NotificationKind.HYDRATION -> R.drawable.ic_stat_hydration
        NotificationKind.REST_TIMER -> R.drawable.ic_stat_rest
        NotificationKind.STRETCH -> R.drawable.ic_stat_stretch
        NotificationKind.MEDITATE -> R.drawable.ic_stat_meditate
        NotificationKind.WORKOUT -> R.drawable.ic_stat_workout
        NotificationKind.DAILY_REPORT -> R.drawable.ic_stat_report
        NotificationKind.SNOOZE -> R.drawable.ic_stat_snooze
        NotificationKind.FOLLOW_UP, NotificationKind.REPLY_FAILED, NotificationKind.ALREADY_LOGGED -> R.drawable.ic_stat_followup
        NotificationKind.REPLY_ACK -> R.drawable.ic_stat_reply
        NotificationKind.TEST -> R.drawable.ic_stat_test
        NotificationKind.SYNC -> R.drawable.ic_stat_sync
        NotificationKind.HEALTH_SYNC -> R.drawable.ic_stat_health
        NotificationKind.GENERAL -> R.drawable.ic_notification
    }

    /** ARGB accent for setColor (shown behind/around the small icon on most Android versions). */
    fun color(kind: NotificationKind): Int = when (kind) {
        NotificationKind.HABIT, NotificationKind.HABIT_BATCH, NotificationKind.HABIT_JOURNAL -> 0xFF1F7A5C.toInt()
        NotificationKind.FOOD, NotificationKind.INTAKE -> 0xFFE07A2F.toInt()
        NotificationKind.MED -> 0xFFD64550.toInt()
        NotificationKind.JOURNAL -> 0xFF7A5AC8.toInt()
        NotificationKind.HYDRATION -> 0xFF2D8CE0.toInt()
        NotificationKind.REST_TIMER, NotificationKind.WORKOUT -> 0xFFFF5A1F.toInt()
        NotificationKind.STRETCH -> 0xFF14A394.toInt()
        NotificationKind.MEDITATE -> 0xFF6C63C9.toInt()
        NotificationKind.DAILY_REPORT -> 0xFF4F6BED.toInt()
        NotificationKind.SNOOZE, NotificationKind.FOLLOW_UP -> 0xFFF5A623.toInt()
        NotificationKind.REPLY_ACK, NotificationKind.SYNC -> 0xFF1F7A5C.toInt()
        NotificationKind.REPLY_FAILED, NotificationKind.ALREADY_LOGGED -> 0xFF8A8F98.toInt()
        NotificationKind.HEALTH_SYNC -> 0xFFE0405F.toInt()
        NotificationKind.TEST, NotificationKind.GENERAL -> 0xFF1F7A5C.toInt()
    }

    fun kindFor(type: TaskType?): NotificationKind = when (type) {
        TaskType.FOOD -> NotificationKind.FOOD
        TaskType.MED -> NotificationKind.MED
        TaskType.CUSTOM -> NotificationKind.INTAKE
        TaskType.JOURNAL -> NotificationKind.JOURNAL
        TaskType.HYDRATION -> NotificationKind.HYDRATION
        null -> NotificationKind.GENERAL
    }
}
