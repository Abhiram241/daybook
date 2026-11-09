package com.daybook.app.data.lock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockTimeoutPolicyTest {
    @Test fun neverBackgroundedLocks() = assertTrue(LockTimeoutPolicy.shouldLock(10_000, 0, 60_000))

    @Test fun clockBeforeBackgroundLocks() = assertTrue(LockTimeoutPolicy.shouldLock(500, 10_000, 60_000))

    @Test fun withinTimeoutStaysUnlocked() = assertFalse(LockTimeoutPolicy.shouldLock(40_000, 10_000, 60_000))

    @Test fun exactlyAtTimeoutStaysUnlocked() = assertFalse(LockTimeoutPolicy.shouldLock(70_000, 10_000, 60_000))

    @Test fun overTimeoutLocks() = assertTrue(LockTimeoutPolicy.shouldLock(70_001, 10_000, 60_000))

    @Test fun immediatelyLocksOnAnyGap() = assertTrue(LockTimeoutPolicy.shouldLock(10_001, 10_000, 0))
}
