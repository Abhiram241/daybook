package com.daybook.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** F-060 / SEC-010: the boot receiver must not be reachable by other apps. */
class ManifestExportTest {

    private fun manifestText(): String {
        // Gradle runs unit tests with the module directory as the working directory.
        val f = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml"))
            .firstOrNull { it.exists() }
        assertTrue("AndroidManifest.xml not found", f != null)
        return f!!.readText()
    }

    @Test fun bootCompletedReceiver_isNotExported() {
        val text = manifestText()
        val start = text.indexOf(".util.alarm.BootCompletedReceiver")
        assertTrue("BootCompletedReceiver not declared", start >= 0)
        val tag = text.substring(start, text.indexOf('>', start))
        assertTrue("BootCompletedReceiver must be exported=false, was: $tag", tag.contains("android:exported=\"false\""))
    }
}
