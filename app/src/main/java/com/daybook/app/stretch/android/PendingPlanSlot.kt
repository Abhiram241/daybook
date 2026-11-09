package com.daybook.app.stretch.android

import com.daybook.app.stretch.engine.RoutinePlan

/**
 * Single-slot handoff of the plan from the UI tap to the service. Idempotent start: while a plan
 * is waiting (younger than [TTL_MS]) a second offer is refused, so a double tap cannot replace the
 * plan the service is about to take. A stale entry (service never took it) expires. Pure + testable.
 */
class PendingPlanSlot(private val clock: () -> Long) {
    private val lock = Any()
    private var plan: RoutinePlan? = null
    private var offeredAt = 0L

    /** True when stored; false when a fresh plan is already waiting. */
    fun offer(p: RoutinePlan): Boolean = synchronized(lock) {
        val now = clock()
        if (plan != null && now - offeredAt < TTL_MS) return false
        plan = p
        offeredAt = now
        true
    }

    fun take(): RoutinePlan? = synchronized(lock) { plan.also { plan = null } }

    companion object { const val TTL_MS = 10_000L }
}
