package dev.mufasaxz.freefall

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.util.UUID

/** The system decides where to show an eligible Android 16 Live Update. */
class LiveStatus(private val sky: Sky) {
    private var current: TaskState? = null
    private var stopAction: String? = null
    private var initialized = false

    fun sync() {
        if (Build.VERSION.SDK_INT < 36) return
        val engine = sky.engine
        val next = eligible(engine.task, engine.navigating, sky.unlocked, sky.guide)
        // Post once per task. Refreshes of the overlay must respect a user's dismissal.
        if (initialized && next === current) return
        initialized = true
        current = next
        stopAction = null
        val manager = NotificationManagerCompat.from(sky)
        // Also clear anything left behind by a previous process on first sync.
        runCatching { manager.cancel(ID) }
        if (next == null) return
        if (
            sky.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
        )
            return
        // Some vendor builds expose the APIs but disable promotion.
        runCatching {
            if (!manager.areNotificationsEnabled() || !manager.canPostPromotedNotifications())
                return
            val channel = manager.getNotificationChannel(CHANNEL)
            if (channel == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                            CHANNEL,
                            "Active tasks",
                            NotificationManager.IMPORTANCE_DEFAULT,
                        )
                        .apply {
                            setSound(null, null)
                            enableVibration(false)
                            setShowBadge(false)
                        }
                )
            } else if (channel.importance <= NotificationManager.IMPORTANCE_MIN) return
            val action = UUID.randomUUID().toString()
            manager.notify(ID, notification(sky, action))
            stopAction = action
        }
    }

    internal fun stop(action: String?) {
        // A delayed tap on an older notification cannot cancel a different task.
        if (
            action != null &&
                action == stopAction &&
                current === sky.engine.task &&
                sky.engine.navigating
        ) {
            sky.engine.cancel()
            if (sky.unlocked) sky.show("Stopped.")
        }
        sync()
    }

    internal companion object {
        private const val ID = 57
        private const val CHANNEL = "active_tasks"

        fun eligible(task: TaskState?, navigating: Boolean, unlocked: Boolean, guide: Boolean) =
            task?.takeIf {
                navigating &&
                    unlocked &&
                    !guide &&
                    it.targetDevice == null &&
                    it.phase != TaskState.Phase.STOPPED
            }

        fun notification(context: Context, action: String): Notification {
            val stop =
                PendingIntent.getBroadcast(
                    context,
                    0,
                    Intent(context, StopLiveTask::class.java).setAction(action),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT,
                )
            return NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.mark)
                .setContentTitle("Blu is controlling this phone")
                .setContentText("Tap Stop to end this task.")
                .setShowWhen(false)
                .setShortCriticalText("Blu")
                .setOngoing(true)
                .setRequestPromotedOngoing(true)
                .setOnlyAlertOnce(true)
                .setLocalOnly(true)
                .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .setTimeoutAfter(120_000)
                .addAction(0, "Stop", stop)
                .build()
        }
    }
}

class StopLiveTask : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        (context.applicationContext as Sky).liveStatus.stop(intent.action)
    }
}
