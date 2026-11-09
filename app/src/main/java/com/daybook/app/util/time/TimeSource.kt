package com.daybook.app.util.time

/**
 * Minimal injectable time seam (TEST-008). Nothing existing is migrated to it. Prefer a pure
 * function with a `nowMs: Long` parameter; use this only where a class owns the clock read.
 * JVM tests use a fake, never [SystemTimeSource] (`SystemClock` is Android-only).
 */
interface TimeSource {
    fun nowMillis(): Long
    fun elapsedRealtimeMillis(): Long
}

object SystemTimeSource : TimeSource {
    override fun nowMillis(): Long = System.currentTimeMillis()
    override fun elapsedRealtimeMillis(): Long = android.os.SystemClock.elapsedRealtime()
}
