package com.daybook.app.data.sync

import com.daybook.app.data.EXPORT_PHOTO_BUDGET_BYTES
import com.daybook.app.data.selectPhotosWithinBudget
import com.daybook.app.di.ClearFlagAction
import com.daybook.app.di.clearFlagAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncFixesTest {

    // ---- H1
    @Test fun onlyHistoryEdited_remoteDefinitionsNotPreserved() {
        // pendingPush is true for a history edit, but definitions + AI hashes equal the synced ones.
        val m = parentApplyMode("D1", "D1", "A1", "A1")
        assertFalse("remote definitions must be applied normally", m.additiveDefs)
        assertFalse("remote AI settings must be applied", m.skipAi)
    }

    @Test fun localDefinitionsEdited_preserved() {
        val m = parentApplyMode("D2", "D1", "A1", "A1")
        assertTrue(m.additiveDefs)
        assertFalse(m.skipAi)
    }

    @Test fun localAiEdited_remoteAiSkipped() {
        val m = parentApplyMode("D1", "D1", "A2", "A1")
        assertFalse(m.additiveDefs)
        assertTrue(m.skipAi)
    }

    @Test fun neverSynced_preserved() {
        val m = parentApplyMode("D1", null, "A1", null)
        assertTrue(m.additiveDefs)
        assertTrue(m.skipAi)
    }

    // ---- M1
    @Test fun upgradeWithExistingDb_keepsIdentity() {
        assertFalse(shouldRegenSyncIdentity(markerExists = false, dbFileExists = true))
    }

    @Test fun restoreOrFreshWithoutDb_regenerates() {
        assertTrue(shouldRegenSyncIdentity(markerExists = false, dbFileExists = false))
        assertFalse(shouldRegenSyncIdentity(markerExists = true, dbFileExists = false))
        assertFalse(shouldRegenSyncIdentity(markerExists = true, dbFileExists = true))
    }

    // ---- M2
    @Test fun recoveryFileDeletion() {
        assertTrue(shouldDeleteRecoveryFile(1_000L, pushSucceededSinceSignIn = true))
        assertFalse(shouldDeleteRecoveryFile(1_000L, pushSucceededSinceSignIn = false))
        assertTrue(shouldDeleteRecoveryFile(RECOVERY_MAX_AGE_MILLIS, pushSucceededSinceSignIn = false))
        assertFalse(shouldDeleteRecoveryFile(RECOVERY_MAX_AGE_MILLIS - 1, pushSucceededSinceSignIn = false))
    }

    // ---- L-1
    @Test fun clearFlagPolicy() {
        assertEquals(ClearFlagAction.NONE, clearFlagAction(flagExists = false, userSignedIn = true))
        assertEquals(ClearFlagAction.NONE, clearFlagAction(flagExists = false, userSignedIn = false))
        assertEquals(ClearFlagAction.CLEAR_CACHE, clearFlagAction(flagExists = true, userSignedIn = false))
        assertEquals(ClearFlagAction.DISCARD_FLAG, clearFlagAction(flagExists = true, userSignedIn = true))
    }

    // ---- M-1
    @Test fun photoBudget_newestKeptOldestDropped() {
        val mb = 1024L * 1024
        // 200 photos of 300 KB raw (about 400 KB base64) = about 78 MB, over the 40 MiB budget.
        val sizes = List(200) { 300L * 1024 }
        val keep = selectPhotosWithinBudget(sizes, EXPORT_PHOTO_BUDGET_BYTES)
        assertTrue(keep.size in 1 until 200)
        assertEquals((0 until keep.size).toList(), keep) // newest-first prefix kept
        val b64Total = keep.sumOf { (sizes[it] + 2) / 3 * 4 }
        assertTrue(b64Total <= 40 * mb)
    }

    @Test fun photoBudget_smallSetUntouched() {
        assertEquals(listOf(0, 1, 2), selectPhotosWithinBudget(listOf(100L, 0L, 5L), EXPORT_PHOTO_BUDGET_BYTES))
    }
}
