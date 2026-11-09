package com.daybook.app.stretch.android

import android.content.Context
import android.os.PowerManager
import com.daybook.app.stretch.engine.WakeLockPort

/** Partial wake lock, held only while a routine actively runs; always acquired with a timeout. */
class WakeLockController(context: Context) : WakeLockPort {
    private val lock = Any()
    private val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
    private var wl: PowerManager.WakeLock? = null

    override fun acquire(timeoutMs: Long) {
        synchronized(lock) {
            val l = wl ?: pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG).apply {
                setReferenceCounted(false)
            }.also { wl = it }
            runCatching { l.acquire(timeoutMs.coerceAtLeast(1_000L)) }
        }
    }

    override fun release() {
        synchronized(lock) {
            val l = wl ?: return
            wl = null
            runCatching { if (l.isHeld) l.release() }
        }
    }

    companion object { const val TAG = "daybook:stretch" }
}
