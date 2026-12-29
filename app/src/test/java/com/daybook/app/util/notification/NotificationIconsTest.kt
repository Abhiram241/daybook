package com.daybook.app.util.notification

import com.daybook.app.R
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationIconsTest {
    private val drawableDir = listOf("src/main/res/drawable", "app/src/main/res/drawable")
        .map(::File).first { it.isDirectory }

    private fun nameOf(id: Int): String =
        R.drawable::class.java.fields.first { it.getInt(null) == id }.name

    @Test fun everyKindHasIconAndColour() {
        for (k in NotificationKind.values()) {
            assertTrue("$k icon", NotificationIcons.icon(k) != 0)
            assertTrue("$k colour opaque", (NotificationIcons.color(k).toLong() and 0xFF000000L) == 0xFF000000L)
        }
    }

    @Test fun everyIconFileExistsAndIsMonochrome() {
        for (k in NotificationKind.values()) {
            val name = nameOf(NotificationIcons.icon(k))
            val f = File(drawableDir, "$name.xml")
            assertTrue("$k -> $name.xml missing", f.isFile)
            val xml = f.readText()
            assertTrue("$name gradient", !xml.contains("gradient", true))
            Regex("(fill|stroke)Color=\"(#[0-9A-Fa-f]+)\"").findAll(xml).forEach {
                val c = it.groupValues[2].uppercase()
                assertTrue("$name colour $c", c == "#FFFFFFFF" || c == "#00000000")
            }
        }
    }

    @Test fun taskTypesMap() {
        assertEquals(NotificationKind.MED, NotificationIcons.kindFor(com.daybook.app.data.model.TaskType.MED))
        assertEquals(NotificationKind.GENERAL, NotificationIcons.kindFor(null))
    }
}
