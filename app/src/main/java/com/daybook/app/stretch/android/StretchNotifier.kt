package com.daybook.app.stretch.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.daybook.app.R
import com.daybook.app.stretch.engine.NotifierPort
import com.daybook.app.stretch.engine.StretchState
import com.daybook.app.ui.MainActivity

/**
 * Ongoing media-style notification on its own low-importance channel. Posted on state change
 * only (the chronometer counts down on its own; no per-second updates).
 */
class StretchNotifier(
    private val context: Context,
    private val onStopped: () -> Unit,
) : NotifierPort {
    private val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override fun onState(state: StretchState) {
        val model = StretchNotificationModel.from(state, SystemClock.elapsedRealtime()) ?: return
        runCatching { nm.notify(NOTIFICATION_ID, build(context, model)) }
    }

    override fun onStopped() = onStopped.invoke()

    fun cancel() {
        runCatching { nm.cancel(NOTIFICATION_ID) }
    }

    companion object {
        const val CHANNEL_ID = "stretch_routine"
        const val NOTIFICATION_ID = 7410
        /** MainActivity extra: S4 reads it to open the runner. */
        const val EXTRA_OPEN_RUNNER = "daybook.stretch.open_runner"

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            val ch = NotificationChannel(CHANNEL_ID, "Stretch routine", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while a stretch routine is running"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }

        /** Used as the very first startForeground notification, before the engine has any state. */
        fun buildInitial(context: Context, routineName: String?): Notification {
            ensureChannel(context)
            return base(context)
                .setContentTitle(routineName ?: "Stretch routine")
                .setContentText("Starting")
                .addAction(action(context, NotifAction.STOP))
                .build()
        }

        fun build(context: Context, model: StretchNotifModel): Notification {
            ensureChannel(context)
            val b = base(context)
                .setContentTitle(model.title)
                .setContentText(model.text)
                .setSubText(model.subText)
            val remaining = model.countdownRemainingMs
            if (remaining != null) {
                b.setShowWhen(true)
                    .setWhen(System.currentTimeMillis() + remaining)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(true)
            } else {
                b.setShowWhen(false).setUsesChronometer(false)
            }
            model.actions.forEach { b.addAction(action(context, it)) }
            return b.build()
        }

        private fun base(context: Context): NotificationCompat.Builder =
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(com.daybook.app.util.notification.NotificationIcons.icon(com.daybook.app.util.notification.NotificationKind.STRETCH))
                .setColor(com.daybook.app.util.notification.NotificationIcons.color(com.daybook.app.util.notification.NotificationKind.STRETCH))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(contentIntent(context))

        private fun contentIntent(context: Context): PendingIntent {
            val i = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_OPEN_RUNNER, true)
            }
            return PendingIntent.getActivity(context, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        private fun action(context: Context, a: NotifAction): NotificationCompat.Action {
            val i = Intent(context, StretchService::class.java).setAction(a.intentAction)
            val pi = PendingIntent.getService(
                context, a.ordinal + 1, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val icon = when (a) {
                NotifAction.PAUSE -> android.R.drawable.ic_media_pause
                NotifAction.RESUME -> android.R.drawable.ic_media_play
                NotifAction.PREV -> android.R.drawable.ic_media_previous
                NotifAction.NEXT -> android.R.drawable.ic_media_next
                NotifAction.STOP -> android.R.drawable.ic_menu_close_clear_cancel
            }
            return NotificationCompat.Action.Builder(icon, a.label, pi).build()
        }
    }
}
