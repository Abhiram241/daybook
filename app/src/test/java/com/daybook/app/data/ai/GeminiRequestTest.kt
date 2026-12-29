package com.daybook.app.data.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class GeminiRequestTest {
    @Test fun generateKeyInHeaderNotUrl() {
        val r = buildGenerateRequest("gemini-flash", "SECRET", "{}")
        assertFalse(r.url.toString().contains("key="))
        assertFalse(r.url.toString().contains("SECRET"))
        assertEquals("SECRET", r.header("x-goog-api-key"))
        assertEquals(1, r.url.pathSegments.count { it.endsWith(":generateContent") })
    }

    @Test fun listModelsKeyInHeaderNotUrl() {
        val r = buildListModelsRequest("SECRET")
        assertEquals("pageSize=1000", r.url.query) // no key in the URL
        assertEquals("SECRET", r.header("x-goog-api-key"))
    }
}
