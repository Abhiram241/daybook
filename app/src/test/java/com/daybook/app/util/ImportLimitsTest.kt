package com.daybook.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportLimitsTest {
    @Test fun capIs48MiB() = assertEquals(48L * 1024 * 1024, BACKUP_IMPORT_MAX_BYTES)
    @Test fun unknownSizeNotRejectedHere() = assertFalse(isOverImportCap(null))
    @Test fun exactlyCapAllowed() = assertFalse(isOverImportCap(BACKUP_IMPORT_MAX_BYTES))
    @Test fun oneOverRejected() = assertTrue(isOverImportCap(BACKUP_IMPORT_MAX_BYTES + 1))

    @Test fun boundedReadRejectsOversize() {
        assertNull(ByteArray(11).inputStream().readCapped(10))
        assertEquals(10, ByteArray(10).inputStream().readCapped(10)?.size)
    }
}
