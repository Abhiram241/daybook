package com.daybook.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepLinkIdsTest {
    @Test fun accepts() {
        assertTrue(isValidOccurrenceId("3f2b8c1e-aaaa-bbbb-cccc-1234567890ab:1760000000000"))
        assertTrue(isValidOccurrenceId("abc_1-2"))
    }

    @Test fun rejects() {
        listOf(null, "", "a/b", "x?isHabit=true#", "..", "a b", "a".repeat(129), "a.b").forEach {
            assertFalse("should reject $it", isValidOccurrenceId(it))
        }
    }
}
