package com.daybook.app.data.health

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DATA-01 — restored/cloud weight rows must never be reconciliation-delete candidates. */
class SynthesizedWeightIdTest {

    @Test fun restoredIdIsSynthesized() {
        assertTrue(isSynthesizedWeightId("2026-09-01:1788250000000"))
    }

    @Test fun negativeMillisIsSynthesized() {
        assertTrue(isSynthesizedWeightId("2026-09-01:-5"))
    }

    @Test fun healthConnectUuidIsNotSynthesized() {
        assertFalse(isSynthesizedWeightId("3f2b8c1e-5a4d-4e7a-9c11-0d2f6b7a8e90"))
    }

    @Test fun dateOnlyOrEmptyIsNotSynthesized() {
        assertFalse(isSynthesizedWeightId("2026-09-01"))
        assertFalse(isSynthesizedWeightId(""))
    }
}
