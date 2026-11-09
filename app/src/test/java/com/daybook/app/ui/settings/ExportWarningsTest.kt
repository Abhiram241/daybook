package com.daybook.app.ui.settings

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportWarningsTest {
    @Test fun noneSkippedGivesNoMessage() {
        assertNull(ExportWarnings.photosSkippedMessage(0))
        assertNull(ExportWarnings.photosSkippedMessage(-1))
    }

    @Test fun singularAndPlural() {
        assertTrue(ExportWarnings.photosSkippedMessage(1)!!.contains("1 older workout photo."))
        assertTrue(ExportWarnings.photosSkippedMessage(7)!!.contains("7 older workout photos."))
        assertTrue(ExportWarnings.photosSkippedMessage(3)!!.contains("cloud account"))
    }
}
