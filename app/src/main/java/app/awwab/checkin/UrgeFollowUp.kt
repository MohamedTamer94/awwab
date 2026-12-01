package app.awwab.checkin

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.awwab.AwwabApp
import app.awwab.MainActivity
import app.awwab.R
import app.awwab.journal.UrgeLogic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * A gentle "how are you now?" about half an hour after «لحظة» ends, because a second wave often
 * comes. The person opts in on the last screen. Inexact alarm, no special permission. The text
 * names nothing on the lock screen.
 */
object UrgeFollowUp {
    private const val CHANNEL = "urge_followup"
    private const val NOTIFICATION_ID = 410
    private const val EXTRA_STARTED = "startedAt"

    fun schedule(context: Context, startedAt: Long, minutes: Int = UrgeLogic.FOLLOW_UP_MINUTES) {
        val am = context.getSystemService(AlarmManager::class.java)
        am.setWindow(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + minutes * 60_000L, 5 * 60_000L, pending(context, startedAt))
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(pending(context, 0))
    }

    // One alarm at a time: a newer «لحظة» replaces the older follow-up (same request code, extras updated).
    private fun pending(context: Context, startedAt: Long) = PendingIntent.getBroadcast(
        context, 400,
        Intent(context, UrgeFollowUpReceiver::class.java).putExtra(EXTRA_STARTED, startedAt),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    internal fun startedAt(intent: Intent) = intent.getLongExtra(EXTRA_STARTED, 0)

    fun notify(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.channel_urge_followup), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            context, 401, MainActivity.intent(context, MainActivity.ROUTE_URGE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val public = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(context.getString(R.string.app_name))
            .build()
        val n = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(context.getString(R.string.u_follow_notify_title))
            .setContentText(context.getString(R.string.u_follow_notify_body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .build()
        runCatching { nm.notify(NOTIFICATION_ID, n) }
    }
}

class UrgeFollowUpReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as AwwabApp
        val startedAt = UrgeFollowUp.startedAt(intent)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.journalRepository.load()
                if (UrgeLogic.followUpNeeded(startedAt, app.journalRepository.entries.value)) UrgeFollowUp.notify(context)
            } finally {
                pending.finish()
            }
        }
    }
}
