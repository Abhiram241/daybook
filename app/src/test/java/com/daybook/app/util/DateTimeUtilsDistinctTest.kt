package com.daybook.app.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

class DateTimeUtilsDistinctTest {
    private val eight = LocalTime.of(8, 0)
    private val nine = LocalTime.of(9, 0)

    @Test fun jsonToTimesDedupesKeepingOrder() =
        assertEquals(listOf(eight, nine), DateTimeUtils.jsonToTimes("08:00,08:00,09:00"))

    @Test fun jsonToTimesStillDropsBlankAndMalformed() =
        assertEquals(listOf(eight), DateTimeUtils.jsonToTimes("08:00,,zz,08:00"))

    @Test fun timesToJsonDedupesAndRoundTrips() {
        val json = DateTimeUtils.timesToJson(listOf(eight, eight, nine))
        assertEquals("08:00,09:00", json)
        assertEquals(listOf(eight, nine), DateTimeUtils.jsonToTimes(json))
    }
}
