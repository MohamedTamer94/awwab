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
import app.awwab.data.UserSettings
import app.awwab.journal.CheckInEntry
import app.awwab.journal.CheckInKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Morning and night check-in reminders. Inexact alarms (no special permission), rescheduled after
 * each one fires, after boot, and whenever the times change. Text is discreet on the lock screen.
 */
object Reminders {
    private const val CHANNEL = "checkins"
    const val ROUTE_MORNING = "checkin/MORNING"
    const val ROUTE_NIGHT = "checkin/NIGHT"

    fun schedule(context: Context, s: UserSettings) {
        val am = context.getSystemService(AlarmManager::class.java)
        CheckInKind.entries.forEach { kind ->
            val pi = pending(context, kind)
            am.cancel(pi)
            if (!s.remindersOn) return@forEach
            val minute = if (kind == CheckInKind.MORNING) s.morningMinute else s.nightMinute
            am.setWindow(AlarmManager.RTC_WAKEUP, nextAt(minute), 10 * 60 * 1000L, pi)
        }
    }

    internal fun nextAt(minute: Int, now: LocalDateTime = LocalDateTime.now(), zone: ZoneId = ZoneId.systemDefault()): Long {
        var t = now.toLocalDate().atStartOfDay().plusMinutes(minute.toLong())
        if (!t.isAfter(now)) t = t.plusDays(1)
        return t.atZone(zone).toInstant().toEpochMilli()
    }

    private fun pending(context: Context, kind: CheckInKind) = PendingIntent.getBroadcast(
        context, 100 + kind.ordinal,
        Intent(context, ReminderReceiver::class.java).putExtra("kind", kind.name),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun notify(context: Context, kind: CheckInKind) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.channel_checkins), NotificationManager.IMPORTANCE_DEFAULT))
        val route = if (kind == CheckInKind.MORNING) ROUTE_MORNING else ROUTE_NIGHT
        val open = PendingIntent.getActivity(
            context, 200 + kind.ordinal, MainActivity.intent(context, route),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = context.getString(if (kind == CheckInKind.MORNING) R.string.ci_notify_morning else R.string.ci_notify_night)
        val public = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(context.getString(R.string.app_name))
            .build()
        val n = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .build()
        runCatching { nm.notify(300 + kind.ordinal, n) }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val kind = intent.getStringExtra("kind")?.let { runCatching { CheckInKind.valueOf(it) }.getOrNull() } ?: return
        val app = context.applicationContext as AwwabApp
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = app.settingsRepository.settings.first()
                app.journalRepository.load()
                val today = LocalDate.now().toEpochDay()
                val done = app.journalRepository.entries.value.any { it is CheckInEntry && it.day == today && it.kind == kind }
                if (settings.onboardingDone && !done) Reminders.notify(context, kind)
                Reminders.schedule(context, settings)
            } finally {
                pending.finish()
            }
        }
    }
}
