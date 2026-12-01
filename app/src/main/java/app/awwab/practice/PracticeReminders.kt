package app.awwab.practice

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
import app.awwab.checkin.Reminders
import app.awwab.data.Gender
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/**
 * Reminders for the practices: the evening before a fast, Duha, and the Friday review.
 * Inexact alarms like the check-ins; each one checks before showing and schedules the next. Discreet text.
 */
object PracticeReminders {
    private const val CHANNEL = "practice"
    const val ROUTE_FRIDAY = "friday"
    enum class Kind { FAST, DUHA, FRIDAY }

    fun schedule(context: Context, s: PracticeState, now: LocalDateTime = LocalDateTime.now()) {
        val am = context.getSystemService(AlarmManager::class.java)
        Kind.entries.forEach { kind ->
            val pi = pending(context, kind)
            am.cancel(pi)
            val at = next(kind, s, now) ?: return@forEach
            am.setWindow(AlarmManager.RTC_WAKEUP, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), 10 * 60 * 1000L, pi)
        }
    }

    internal fun next(kind: Kind, s: PracticeState, now: LocalDateTime): LocalDateTime? = when (kind) {
        Kind.FAST -> if (s.fastMonThu || s.fastWhiteDays) PracticeMath.nextFastEve(s, now) else null
        Kind.DUHA -> if (!s.duhaOn) null else Reminders.nextAt(s.duhaMinute, now).let {
            LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(it), ZoneId.systemDefault())
        }
        Kind.FRIDAY -> if (!s.fridayOn) null else {
            val today = now.toLocalDate().atStartOfDay().plusMinutes(PracticeMath.FRIDAY_MINUTE.toLong())
            if (now.dayOfWeek == DayOfWeek.FRIDAY && today.isAfter(now)) today
            else now.toLocalDate().with(TemporalAdjusters.next(DayOfWeek.FRIDAY)).atStartOfDay().plusMinutes(PracticeMath.FRIDAY_MINUTE.toLong())
        }
    }

    private fun pending(context: Context, kind: Kind) = PendingIntent.getBroadcast(
        context, 400 + kind.ordinal,
        Intent(context, PracticeReceiver::class.java).putExtra("kind", kind.name),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun notify(context: Context, kind: Kind, text: String) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.channel_practice), NotificationManager.IMPORTANCE_DEFAULT))
        val route = if (kind == Kind.FRIDAY) ROUTE_FRIDAY else null
        val open = PendingIntent.getActivity(
            context, 500 + kind.ordinal,
            if (route != null) MainActivity.intent(context, route) else Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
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
        runCatching { nm.notify(600 + kind.ordinal, n) }
    }
}

class PracticeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val kind = intent.getStringExtra("kind")?.let { runCatching { PracticeReminders.Kind.valueOf(it) }.getOrNull() } ?: return
        val app = context.applicationContext as AwwabApp
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val s = app.practiceRepository.state.first()
                val female = app.settingsRepository.settings.first().gender == Gender.FEMALE
                val today = LocalDate.now()
                val day = today.toEpochDay()
                val excused = PracticeMath.excused(s, day)
                val text = when (kind) {
                    PracticeReminders.Kind.FAST -> PracticeMath.fastReason(s, today.plusDays(1))?.takeIf { !excused }?.let {
                        context.getString(
                            when {
                                it == FastReason.WHITE_DAYS && female -> R.string.pr_notify_fast_white_f
                                it == FastReason.WHITE_DAYS -> R.string.pr_notify_fast_white
                                female -> R.string.pr_notify_fast_f
                                else -> R.string.pr_notify_fast
                            },
                        )
                    }
                    PracticeReminders.Kind.DUHA -> context.getString(R.string.pr_notify_duha).takeIf { !excused && day !in s.duhaDays }
                    PracticeReminders.Kind.FRIDAY -> context.getString(if (female) R.string.pr_notify_friday_f else R.string.pr_notify_friday_m)
                        .takeIf { PracticeMath.lastFriday(today).toEpochDay() !in s.fridays }
                }
                if (text != null) PracticeReminders.notify(context, kind, text)
                PracticeReminders.schedule(context, s)
            } finally {
                pending.finish()
            }
        }
    }
}
