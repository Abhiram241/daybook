package com.daybook.app.ui.settings

import com.daybook.app.util.readCapped
import java.io.ByteArrayInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ApiKeysImportCapTest {
    @Test fun oversizedTextRejected() {
        val big = encodeApiKeysJson(mapOf("OPENAI" to "k")) + " ".repeat(API_KEYS_MAX_BYTES)
        assertNull(decodeApiKeysJson(big))
    }

    @Test fun tooManyEntriesRejected() {
        val many = (1..21).associate { "P$it" to "k" }
        assertNull(decodeApiKeysJson(encodeApiKeysJson(many)))
    }

    @Test fun overlongKeyRejected() {
        assertNull(decodeApiKeysJson(encodeApiKeysJson(mapOf("OPENAI" to "x".repeat(513)))))
    }

    @Test fun normalStillRoundTrips() {
        val m = mapOf("OPENAI" to "sk-abc")
        assertEquals(m, decodeApiKeysJson(encodeApiKeysJson(m)))
    }

    @Test fun readCapped_underAtOver() {
        val data = ByteArray(100) { 1 }
        assertArrayEquals(data, ByteArrayInputStream(data).readCapped(200))
        assertNotNull(ByteArrayInputStream(data).readCapped(100))
        assertNull(ByteArrayInputStream(data).readCapped(99))
    }
}
