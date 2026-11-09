package com.daybook.app.security

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class ProguardLogStripTest {
    @Test fun logVerboseDebugInfoStripped() {
        val f = listOf("proguard-rules.pro", "app/proguard-rules.pro").map(::File).first { it.exists() }
        val t = f.readText()
        assertTrue(t.contains("-assumenosideeffects class android.util.Log"))
        listOf("v", "d", "i").forEach { assertTrue(t.contains("public static int $it(...);")) }
        assertTrue(!t.contains("public static int w(...)") && !t.contains("public static int e(...)"))
    }
}
