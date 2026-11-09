package com.daybook.app.util.time

/** Test double for [TimeSource]; advance both clocks together with [advance]. */
class FakeTimeSource(var now: Long = 0L, var elapsed: Long = 0L) : TimeSource {
    override fun nowMillis(): Long = now
    override fun elapsedRealtimeMillis(): Long = elapsed
    fun advance(ms: Long) {
        now += ms
        elapsed += ms
    }
}
