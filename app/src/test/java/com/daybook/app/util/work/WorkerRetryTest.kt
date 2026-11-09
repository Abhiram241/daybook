package com.daybook.app.util.work

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkerRetryTest {
    @Test fun belowCapRetries() {
        for (max in listOf(3, 5, 8)) assertEquals(RetryDecision.RETRY, retryOrGiveUp(max - 1, max))
    }

    @Test fun atCapGivesUp() {
        for (max in listOf(3, 5, 8)) {
            assertEquals(RetryDecision.GIVE_UP, retryOrGiveUp(max, max))
            assertEquals(RetryDecision.GIVE_UP, retryOrGiveUp(max + 1, max))
        }
    }
}
