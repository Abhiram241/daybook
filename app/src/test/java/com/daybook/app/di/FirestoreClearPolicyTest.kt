package com.daybook.app.di

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirestoreClearPolicyTest {
    @Test fun clearsOnlyWhenFlagPresent() {
        assertTrue(shouldClearFirestorePersistence(true))
        assertFalse(shouldClearFirestorePersistence(false))
    }

    @Test fun flagKeptWhenClearFails() {
        assertTrue(shouldDeleteClearFlag(true))
        assertFalse(shouldDeleteClearFlag(false))
    }
}
