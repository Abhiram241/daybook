package com.daybook.app.ui.stretch.meditate

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.daybook.app.data.meditate.MeditatePrefs
import com.daybook.app.data.meditate.MeditateSettings
import com.daybook.app.ui.MainActivity
import com.daybook.app.util.notification.NotificationIcons
import com.daybook.app.util.notification.NotificationKind
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Silent meditation timer as a plain (specialUse) foreground service: the clock keeps running with
 * the screen off. No audio while it counts; the only sounds are the optional start/interval bells
 * and the gentle end tone. Truth is a monotonic end time; the live state is mirrored to prefs so a
 * process kill (START_STICKY restart with a null intent) can resume or finish the session.
 */
@AndroidEntryPoint
class MeditateService : Service() {
    @Inject lateinit var session: MeditateSession
    @Inject lateinit var prefs: MeditatePrefs

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tickJob: Job? = null
    private var toneJob: Job? = null
    private var bellJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var player: MeditateTonePlayer
    private lateinit var settings: MeditateSettings

    private var phase = MeditatePhase.IDLE
    private var totalMs = 0L
    private var endAt = 0L          // elapsedRealtime when RUNNING ends
    private var prepEndAt = 0L
    private var pausedRemaining = 0L
    private var lastElapsedSec = 0L
    private var lastPublishedSec = -1L
    private var shutDown = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        player = MeditateTonePlayer(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_START || intent == null) {
            if (!promote()) { stopAndGo(); return START_NOT_STICKY }
            shutDown = false
            settings = prefs.load()
            if (action == ACTION_START) {
                if (phase != MeditatePhase.IDLE && phase != MeditatePhase.DONE) return START_STICKY
                begin(intent!!.getIntExtra(EXTRA_MINUTES, settings.minutes))
            } else if (!restore()) { stopAndGo(); return START_NOT_STICKY }
            return START_STICKY
        }
        when (action) {
            ACTION_PAUSE -> pause()
            ACTION_RESUME -> resume()
            ACTION_ADD_MINUTE -> addMinute()
            ACTION_END -> end()
            ACTION_STOP_TONE -> stopTone()
        }
        if (phase == MeditatePhase.IDLE) stopAndGo()
        return START_STICKY
    }

    private fun promote(): Boolean = try {
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, build("Meditation", "Starting", null, emptyList()),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
        true
    } catch (t: Exception) {
        Log.w(TAG, "startForeground refused", t)
        false
    }

    // ---- state machine ----

    private fun begin(minutes: Int) {
        totalMs = MeditateLogic.clampMinutes(minutes) * 60_000L
        lastElapsedSec = 0L
        lastPublishedSec = -1L
        acquireWakeLock(totalMs + (settings.prepSeconds + 15) * 1000L)
        val now = SystemClock.elapsedRealtime()
        if (settings.prepSeconds > 0) {
            phase = MeditatePhase.PREP
            prepEndAt = now + settings.prepSeconds * 1000L
        } else startRunning(now)
        publishAndNotify()
        startTicker()
    }

    private fun startRunning(now: Long) {
        phase = MeditatePhase.RUNNING
        endAt = now + totalMs
        lastElapsedSec = 0L
        persist()
        if (settings.startBell) bellJob = scope.launch { runCatching { player.playBell(settings) } }
    }

    private fun startTicker() {
        tickJob?.cancel()
        tickJob = scope.launch {
            while (true) {
                val now = SystemClock.elapsedRealtime()
                when (phase) {
                    MeditatePhase.PREP -> if (now >= prepEndAt) { startRunning(now); publishAndNotify() } else publish()
                    MeditatePhase.RUNNING -> {
                        val rem = endAt - now
                        if (rem <= 0) { finish(); return@launch }
                        val elapsed = (totalMs - rem) / 1000
                        val due = MeditateLogic.intervalBellsDue(lastElapsedSec, elapsed, totalMs / 1000, settings.intervalMinutes)
                        lastElapsedSec = elapsed
                        if (due > 0) bellJob = scope.launch { runCatching { player.playBell(settings) } }
                        publish()
                    }
                    else -> return@launch
                }
                delay(250)
            }
        }
    }

    private fun pause() {
        if (phase != MeditatePhase.RUNNING) return
        pausedRemaining = (endAt - SystemClock.elapsedRealtime()).coerceAtLeast(0)
        phase = MeditatePhase.PAUSED
        tickJob?.cancel()
        persist()
        publishAndNotify()
    }

    private fun resume() {
        if (phase != MeditatePhase.PAUSED) return
        endAt = SystemClock.elapsedRealtime() + pausedRemaining
        phase = MeditatePhase.RUNNING
        persist()
        publishAndNotify()
        startTicker()
    }

    private fun addMinute() {
        when (phase) {
            MeditatePhase.RUNNING -> { endAt += 60_000L; totalMs += 60_000L }
            MeditatePhase.PAUSED -> { pausedRemaining += 60_000L; totalMs += 60_000L }
            else -> return
        }
        persist()
        publishAndNotify()
    }

    /** End early: no tone, no history entry. */
    private fun end() {
        tickJob?.cancel()
        bellJob?.cancel()
        toneJob?.cancel()
        phase = MeditatePhase.IDLE
        prefs.clearSession()
        session.reset()
        shutdown()
    }

    private fun finish() {
        phase = MeditatePhase.DONE
        prefs.clearSession()
        prefs.recordCompleted()
        bellJob?.cancel()
        publishAndNotify(toneSounding = true)
        toneJob = scope.launch {
            try { player.playEnd(settings) } catch (e: Exception) { Log.d(TAG, "tone ended", e) }
            session.publish(MeditateUi(MeditatePhase.DONE, (totalMs / 1000).toInt(), 0L, false))
            postFinished()
            shutdown()
        }
    }

    private fun stopTone() {
        if (phase == MeditatePhase.DONE) toneJob?.cancel()
    }

    /** START_STICKY restart after process death. Returns false when there is nothing to resume. */
    private fun restore(): Boolean {
        val saved = prefs.savedSession() ?: return false
        totalMs = saved.totalSec * 1000L
        acquireWakeLock(totalMs + 60_000L)
        when (saved.phase) {
            MeditatePhase.RUNNING.name -> {
                val remaining = saved.endAtWall - System.currentTimeMillis()
                when {
                    remaining > 0 -> {
                        phase = MeditatePhase.RUNNING
                        endAt = SystemClock.elapsedRealtime() + remaining
                        lastElapsedSec = (totalMs - remaining) / 1000
                        publishAndNotify(); startTicker()
                    }
                    remaining > -10 * 60_000L -> { endAt = SystemClock.elapsedRealtime(); finish() }
                    else -> { prefs.clearSession(); return false }
                }
            }
            MeditatePhase.PAUSED.name -> {
                phase = MeditatePhase.PAUSED
                pausedRemaining = saved.pausedRemainingMs
                publishAndNotify()
            }
            else -> { prefs.clearSession(); return false }
        }
        return true
    }

    private fun persist() {
        val remaining = if (phase == MeditatePhase.PAUSED) pausedRemaining else (endAt - SystemClock.elapsedRealtime())
        prefs.saveSession(phase.name, (totalMs / 1000).toInt(), System.currentTimeMillis() + remaining, pausedRemaining)
    }

    // ---- UI + notification ----

    private fun remainingMs(): Long = when (phase) {
        MeditatePhase.PREP -> prepEndAt - SystemClock.elapsedRealtime()
        MeditatePhase.RUNNING -> endAt - SystemClock.elapsedRealtime()
        MeditatePhase.PAUSED -> pausedRemaining
        else -> 0L
    }.coerceAtLeast(0L)

    /** Cheap UI publish: only when the displayed second changed. */
    private fun publish() {
        val rem = remainingMs()
        val sec = (rem + 999) / 1000
        if (sec == lastPublishedSec) return
        lastPublishedSec = sec
        session.publish(MeditateUi(phase, (totalMs / 1000).toInt(), rem, false))
    }

    private fun publishAndNotify(toneSounding: Boolean = false) {
        lastPublishedSec = -1
        val rem = remainingMs()
        session.publish(MeditateUi(phase, (totalMs / 1000).toInt(), rem, toneSounding))
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val n = when (phase) {
            MeditatePhase.PREP -> build("Meditation", "Get comfortable", rem, listOf(Act.END))
            MeditatePhase.RUNNING -> build("Meditating", "Silent timer running", rem, listOf(Act.PAUSE, Act.ADD, Act.END))
            MeditatePhase.PAUSED -> build("Paused", MeditateLogic.clock(rem) + " left", null, listOf(Act.RESUME, Act.END))
            MeditatePhase.DONE -> build("Session complete", "Tone playing", null, listOf(Act.STOP_TONE))
            MeditatePhase.IDLE -> return
        }
        runCatching { nm.notify(NOTIFICATION_ID, n) }
    }

    private fun postFinished() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val n = base()
            .setContentTitle("Session complete")
            .setContentText("${MeditateLogic.durationLabel((totalMs / 60_000).toInt())} of stillness")
            .setOngoing(false).setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIFICATION_ID + 1, n) }
    }

    private enum class Act(val action: String, val label: String) {
        PAUSE(ACTION_PAUSE, "Pause"), RESUME(ACTION_RESUME, "Resume"),
        ADD(ACTION_ADD_MINUTE, "+1 min"), END(ACTION_END, "End"), STOP_TONE(ACTION_STOP_TONE, "Stop"),
    }

    private fun base(): NotificationCompat.Builder {
        ensureChannel(this)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(NotificationIcons.icon(NotificationKind.MEDITATE))
            .setColor(NotificationIcons.color(NotificationKind.MEDITATE))
            .setOnlyAlertOnce(true).setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0,
                    Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            )
    }

    private fun build(title: String, text: String, countdownMs: Long?, actions: List<Act>): Notification {
        val b = base().setContentTitle(title).setContentText(text).setOngoing(true)
        if (countdownMs != null) {
            b.setShowWhen(true).setWhen(System.currentTimeMillis() + countdownMs)
                .setUsesChronometer(true).setChronometerCountDown(true)
        } else b.setShowWhen(false)
        actions.forEach { a ->
            val pi = PendingIntent.getService(
                this, a.ordinal + 20, Intent(this, MeditateService::class.java).setAction(a.action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            b.addAction(0, a.label, pi)
        }
        return b.build()
    }

    // ---- lifecycle ----

    private fun acquireWakeLock(timeoutMs: Long) {
        runCatching {
            wakeLock?.let { if (it.isHeld) it.release() }
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "daybook:meditate").apply {
                setReferenceCounted(false); acquire(timeoutMs)
            }
        }
    }

    private fun stopAndGo() { shutdown() }

    private fun shutdown() {
        if (shutDown) return
        shutDown = true
        tickJob?.cancel()
        runCatching { wakeLock?.let { if (it.isHeld) it.release() } }
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        runCatching { wakeLock?.let { if (it.isHeld) it.release() } }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "MeditateService"
        const val CHANNEL_ID = "meditate_timer"
        const val NOTIFICATION_ID = 7420
        const val ACTION_START = "com.daybook.meditate.START"
        const val ACTION_PAUSE = "com.daybook.meditate.PAUSE"
        const val ACTION_RESUME = "com.daybook.meditate.RESUME"
        const val ACTION_ADD_MINUTE = "com.daybook.meditate.ADD_MINUTE"
        const val ACTION_END = "com.daybook.meditate.END"
        const val ACTION_STOP_TONE = "com.daybook.meditate.STOP_TONE"
        const val EXTRA_MINUTES = "minutes"

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Meditation timer", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shown while a meditation timer is running"
                    setSound(null, null); enableVibration(false); setShowBadge(false)
                }
            )
        }

        /** Call from a foreground UI tap only. Returns false if the OS refused the start. */
        fun start(context: Context, minutes: Int): Boolean = try {
            ContextCompat.startForegroundService(
                context,
                Intent(context, MeditateService::class.java).setAction(ACTION_START).putExtra(EXTRA_MINUTES, minutes),
            )
            true
        } catch (t: Exception) {
            Log.w(TAG, "foreground start refused", t); false
        }

        /** Pause / resume / +1 min / end / stop-tone from the UI (the service is already running). */
        fun command(context: Context, action: String) {
            runCatching { context.startService(Intent(context, MeditateService::class.java).setAction(action)) }
        }
    }
}
