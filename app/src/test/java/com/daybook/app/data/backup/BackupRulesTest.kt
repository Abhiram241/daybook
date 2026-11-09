package com.daybook.app.data.backup

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupRulesTest {
    private fun read(name: String): String {
        val f = listOf("src/main/res/xml/$name", "app/src/main/res/xml/$name").map(::File).first { it.exists() }
        // Strip XML comments: they legitimately mention excluded file names.
        return f.readText().replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
    }

    private val files = listOf("backup_rules.xml", "data_extraction_rules.xml")

    @Test fun noWholeDomainInclude() {
        files.forEach { assertFalse("$it has path=\".\"", read(it).contains("path=\".\"")) }
    }

    @Test fun sensitivePrefsNeverIncluded() {
        val banned = listOf("daybook_prefs", "daybook_lock", "daybook_ai_keys", "_plain", "notification_id_seq", "privacy_prefs")
        files.forEach { f ->
            val text = read(f)
            banned.forEach { assertFalse("$f mentions $it", text.contains(it)) }
        }
    }

    @Test fun onlyExplicitAllowlist() {
        files.forEach { f ->
            val text = read(f)
            assertTrue(text.contains("haptics_prefs.xml"))
            assertTrue(text.contains("beast_mode_prefs.xml"))
        }
        val ex = read("data_extraction_rules.xml")
        assertTrue(Regex("<cloud-backup>.*haptics_prefs.*</cloud-backup>", RegexOption.DOT_MATCHES_ALL).containsMatchIn(ex))
        assertTrue(Regex("<device-transfer>.*haptics_prefs.*</device-transfer>", RegexOption.DOT_MATCHES_ALL).containsMatchIn(ex))
    }
}
