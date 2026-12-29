package com.daybook.app.ui.components

import com.daybook.app.data.habitIsEffectivelyUntimed
import com.daybook.app.data.isUntimedSentinelMillis
import com.daybook.app.data.model.Habit
import com.daybook.app.util.DateTimeUtils
import java.time.ZoneId

const val ALL_DAY_LABEL = "All day"

/** Pure: "All day" for an untimed habit's 23:59 sentinel, else the clock time of [millis]. */
fun scheduledTimeText(
    millis: Long,
    untimed: Boolean,
    zone: ZoneId = ZoneId.systemDefault(),
    formatClock: (Long) -> String = { DateTimeUtils.formatTime(DateTimeUtils.timestampToLocalTime(it)) }
): String = if (untimed && isUntimedSentinelMillis(millis, zone)) ALL_DAY_LABEL else formatClock(millis)

/** Habit-aware wrapper over [scheduledTimeText]. */
fun habitScheduledTimeText(millis: Long, habit: Habit?): String =
    scheduledTimeText(millis, habit != null && habitIsEffectivelyUntimed(habit.type, habit.isUntimed))

/** Caption line: "All day" stands alone, a clock time reads "Scheduled 9:00 AM". */
fun scheduledCaption(timeText: String): String =
    if (timeText == ALL_DAY_LABEL) timeText else "Scheduled $timeText"
