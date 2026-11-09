package com.daybook.app.ui

private val OCCURRENCE_ID = Regex("[A-Za-z0-9_:-]{1,128}")

/**
 * F-061 / INTENT-001: occurrence ids built by OccurrenceScheduler are "$itemId:$epochMillis"
 * (itemId = UUID or seeded slug). Anything else (slashes, '?', '#', '.', spaces) could rewrite the
 * navigation route string, so it is rejected before it reaches navController.
 */
fun isValidOccurrenceId(s: String?): Boolean = s != null && OCCURRENCE_ID.matches(s)
