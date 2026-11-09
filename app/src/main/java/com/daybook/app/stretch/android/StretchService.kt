package com.daybook.app.stretch.android

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.daybook.app.stretch.engine.RoutinePlan
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Foreground service (type mediaPlayback) that keeps a stretch routine alive with the screen off.
 * Thin: all logic lives in the engine owned by [StretchSession]. Started ONLY from a foreground
 * UI tap via [start]; never from receivers/boot. START_NOT_STICKY: process death ends the routine.
 */
@AndroidEntryPoint
class StretchService : Service() {
    @Inject lateinit var session: StretchSession
    private var shutDown = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == StretchNotificationModel.ACTION_START) {
            // First statement of the start path: promote within the 5 s window, explicit type.
            val plan = session.takePending()
            try {
                ServiceCompat.startForeground(
                    this, StretchNotifier.NOTIFICATION_ID,
                    StretchNotifier.buildInitial(this, plan?.routineName),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } catch (t: Exception) {
                Log.w(TAG, "startForeground refused; stopping service", t)
                session.reportStartFailure("Android would not start the stretch service. Open the app and try again.")
                shutdown()
                return START_NOT_STICKY
            }
            shutDown = false
            // A second ACTION_START while a run is starting/active is a no-op (the live run keeps going).
            if (plan == null || !session.startRun(plan) { shutdown() }) {
                if (plan == null && !session.hasRun) shutdown() // truly stale intent: no empty FGS behind
            }
        } else {
            val event = StretchNotificationModel.eventFor(action)
            if (event != null && session.isRunning) session.send(event) else if (!session.isRunning) shutdown()
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        shutdown()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    /** The one shutdown path (end / stop / task removal / destroy). Idempotent. */
    private fun shutdown() {
        if (shutDown) return
        shutDown = true
        runCatching { session.releaseRun() }
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    companion object {
        private const val TAG = "StretchService"

        /**
         * Call from a foreground UI tap only. Returns false (and starts nothing) if the OS refuses
         * a foreground-service start; the caller shows a toast.
         */
        fun start(context: Context, plan: RoutinePlan, session: StretchSession): Boolean {
            if (!session.prepare(plan)) return true // already starting/running: ignore the repeat tap
            val i = Intent(context, StretchService::class.java).setAction(StretchNotificationModel.ACTION_START)
            return try {
                ContextCompat.startForegroundService(context, i)
                true
            } catch (t: Exception) { // ForegroundServiceStartNotAllowedException / SecurityException
                Log.w(TAG, "foreground start refused", t)
                session.takePending()
                false
            }
        }
    }
}
