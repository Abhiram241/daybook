package com.daybook.app.data.sync

import com.daybook.app.data.mergeDefinitionIds
import com.daybook.app.data.model.TaskType
import com.daybook.app.data.photoRowsToDeleteOnEviction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncDataLossLogicTest {

    @Test fun hydrationSeedIgnoredOnBootstrapButCountedForPushGuard() {
        assertFalse(taskCountsAsUserData(TaskType.HYDRATION, ignoreSeededHydration = true))
        assertTrue(taskCountsAsUserData(TaskType.HYDRATION, ignoreSeededHydration = false))
        TaskType.values().filter { it != TaskType.HYDRATION }.forEach {
            assertTrue(taskCountsAsUserData(it, true))
        }
    }

    @Test fun accountDeleteWipeTruthTable() {
        assertTrue(shouldWipeLocalOnAuthSignOut(genuineSignOut = true, deleteInProgress = false))
        assertFalse(shouldWipeLocalOnAuthSignOut(true, true))
        assertFalse(shouldWipeLocalOnAuthSignOut(false, false))
        assertFalse(shouldWipeLocalOnAuthSignOut(false, true))
    }

    @Test fun signOutDecisionRefusesOnlyWhenPendingFlushFailedAndNotForced() {
        assertEquals(SignOutDecision.REFUSE, signOutDecision(true, false, false))
        assertEquals(SignOutDecision.PROCEED, signOutDecision(true, false, true))
        assertEquals(SignOutDecision.PROCEED, signOutDecision(false, false, false))
        assertEquals(SignOutDecision.PROCEED, signOutDecision(true, true, false))
    }

    @Test fun systemOnlyLocalWithDifferingDefsPulls() {
        assertEquals(
            SyncLogic.BootstrapAction.PULL_REMOTE,
            SyncLogic.decideBootstrap(false, true, false, true, localOnlySystemData = true)
        )
        assertEquals(
            SyncLogic.BootstrapAction.PULL_REMOTE,
            SyncLogic.decideBootstrap(true, true, false, false)
        )
        assertEquals(
            SyncLogic.BootstrapAction.ATTACH_ONLY,
            SyncLogic.decideBootstrap(false, true, true, false, localOnlySystemData = true)
        )
    }

    @Test fun hydratedAfterImportRules() {
        val existing = setOf("2020-01", "2026-05")
        val covered = setOf("2026-04")
        val recent = setOf("2026-10", "2026-11")
        assertEquals(covered + recent, hydratedAfterImport(existing, covered, recent, true))
        assertEquals(existing + covered + recent, hydratedAfterImport(existing, covered, recent, false))
    }

    @Test fun evictGate() {
        assertTrue(canEvict("a", "a", pendingPush = false, dirtyMoved = false))
        assertFalse(canEvict("a", "b", false, false))
        assertFalse(canEvict("a", "a", true, false))
        assertFalse(canEvict("a", "a", false, true))
        assertFalse(canEvict(null, null, false, false))
    }

    @Test fun definitionsSizeGuard() {
        assertTrue(definitionsFitsParent(699_999))
        assertTrue(definitionsFitsParent(700_000))
        assertFalse(definitionsFitsParent(700_001))
        assertFalse(definitionsFitsParent(690_000, otherFieldsEstimate = 20_000))
    }

    @Test fun additiveMerge() {
        val local = setOf("a", "b")
        val remote = setOf("b", "c")
        val (upsert, prune) = mergeDefinitionIds(local, remote, preserveLocal = true)
        assertEquals(setOf("c"), upsert)
        assertTrue(prune.isEmpty())
        val (up2, prune2) = mergeDefinitionIds(local, remote, preserveLocal = false)
        assertEquals(remote, up2)
        assertEquals(setOf("a"), prune2)
    }

    @Test fun uidGuard() {
        assertTrue(shouldApplyForUid("u1", "u1"))
        assertFalse(shouldApplyForUid("u1", "u2"))
        assertFalse(shouldApplyForUid("u1", null))
        assertFalse(shouldApplyForUid(null, null))
    }

    @Test fun syncIdentityRegen() {
        assertTrue(shouldRegenSyncIdentity(markerExists = false))
        assertFalse(shouldRegenSyncIdentity(markerExists = true))
    }

    @Test fun evictionKeepsPhotoRows() {
        assertTrue(photoRowsToDeleteOnEviction(listOf("s1", "s2")).isEmpty())
    }

    @Test fun deleteFlagKeepsPauseUntilFailure() {
        val f = DeleteFlagState()
        f.begin()
        assertTrue(f.inProgress && f.paused)
        f.end(success = true)
        assertTrue(!f.inProgress && f.paused)
        val g = DeleteFlagState()
        g.begin(); g.end(success = false)
        assertTrue(!g.inProgress && !g.paused)
    }
}
