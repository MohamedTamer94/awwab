package app.awwab.practice

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField

/**
 * Practices that help (stored only on this phone): a fasting plan («فعليه بالصوم فإنه له وجاء»),
 * Duha, and a weekly review on Friday. Days are epoch days.
 */
data class PracticeState(
    val fastMonThu: Boolean = false,
    val fastWhiteDays: Boolean = false,
    /** The reminder the evening before a fast, as minutes after midnight. */
    val fastReminderMinute: Int = 21 * 60,
    /** Women: days of excuse started on this day; fasting and Duha reminders pause for [PracticeMath.EXCUSE_DAYS]. */
    val excusedSince: Long? = null,
    val duhaOn: Boolean = false,
    val duhaMinute: Int = 9 * 60 + 30,
    val fridayOn: Boolean = false,
    /** Fast days: true = fasted, false = "not today" (hides the card). */
    val fasts: Map<Long, Boolean> = emptyMap(),
    val duhaDays: Set<Long> = emptySet(),
    /** Friday reviews by the Friday's epoch day: the three answers. */
    val fridays: Map<Long, List<String>> = emptyMap(),
)

enum class FastReason { MON_THU, WHITE_DAYS }

object PracticeMath {
    const val EXCUSE_DAYS = 10
    /** The Friday review reminder: after Jumu'ah. */
    const val FRIDAY_MINUTE = 15 * 60

    /** (Hijri month, day) by the Umm al-Qura calendar, or null outside its range. */
    fun hijri(d: LocalDate): Pair<Int, Int>? = runCatching {
        HijrahDate.from(d).let { it.get(ChronoField.MONTH_OF_YEAR) to it.get(ChronoField.DAY_OF_MONTH) }
    }.getOrNull()

    /** Fasting is forbidden on the two Eids and the days of tashriq (1 Shawwal; 10–13 Dhul-Hijjah). */
    fun forbidden(d: LocalDate): Boolean {
        val (m, day) = hijri(d) ?: return false
        return (m == 10 && day == 1) || (m == 12 && day in 10..13)
    }

    fun ramadan(d: LocalDate): Boolean = hijri(d)?.first == 9

    fun whiteDay(d: LocalDate): Boolean = hijri(d)?.second in 13..15

    /** Why [d] is a fast day in this plan, or null. Never a forbidden day, and not in Ramadan (everyone fasts). */
    fun fastReason(s: PracticeState, d: LocalDate): FastReason? = when {
        forbidden(d) || ramadan(d) -> null
        s.fastWhiteDays && whiteDay(d) -> FastReason.WHITE_DAYS
        s.fastMonThu && (d.dayOfWeek == DayOfWeek.MONDAY || d.dayOfWeek == DayOfWeek.THURSDAY) -> FastReason.MON_THU
        else -> null
    }

    fun excused(s: PracticeState, today: Long): Boolean = s.excusedSince?.let { today - it in 0 until EXCUSE_DAYS } ?: false

    /** When to remind about the next fast: the evening before it, at the chosen time. */
    fun nextFastEve(s: PracticeState, now: LocalDateTime): LocalDateTime? {
        for (i in 0..60L) {
            val d = now.toLocalDate().plusDays(i)
            if (fastReason(s, d) == null) continue
            val t = d.minusDays(1).atStartOfDay().plusMinutes(s.fastReminderMinute.toLong())
            if (t.isAfter(now)) return t
        }
        return null
    }

    /** The Friday a review belongs to: today if Friday, else the last one. */
    fun lastFriday(d: LocalDate): LocalDate = d.minusDays(((d.dayOfWeek.value - DayOfWeek.FRIDAY.value + 7) % 7).toLong())
}

class PracticeRepository(private val dataStore: DataStore<Preferences>) {
    private object Keys {
        val MON_THU = booleanPreferencesKey("fast_mon_thu")
        val WHITE = booleanPreferencesKey("fast_white")
        val FAST_MIN = intPreferencesKey("fast_minute")
        val EXCUSED = longPreferencesKey("excused_since")
        val DUHA_ON = booleanPreferencesKey("duha_on")
        val DUHA_MIN = intPreferencesKey("duha_minute")
        val FRIDAY_ON = booleanPreferencesKey("friday_on")
        val FASTS = stringSetPreferencesKey("fasts")     // "day|1" or "day|0"
        val DUHA = stringSetPreferencesKey("duha_days")
        val FRIDAYS = stringSetPreferencesKey("fridays") // friday epoch days with a review
        fun friday(day: Long) = stringPreferencesKey("friday_$day")
    }
    private val SEP = "\u001f"

    val state: Flow<PracticeState> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            PracticeState(
                fastMonThu = p[Keys.MON_THU] ?: false,
                fastWhiteDays = p[Keys.WHITE] ?: false,
                fastReminderMinute = p[Keys.FAST_MIN] ?: (21 * 60),
                excusedSince = p[Keys.EXCUSED],
                duhaOn = p[Keys.DUHA_ON] ?: false,
                duhaMinute = p[Keys.DUHA_MIN] ?: (9 * 60 + 30),
                fridayOn = p[Keys.FRIDAY_ON] ?: false,
                fasts = p[Keys.FASTS].orEmpty().mapNotNull { v ->
                    val f = v.split('|'); f.getOrNull(0)?.toLongOrNull()?.let { it to (f.getOrNull(1) == "1") }
                }.toMap(),
                duhaDays = p[Keys.DUHA].orEmpty().mapNotNull(String::toLongOrNull).toSet(),
                fridays = p[Keys.FRIDAYS].orEmpty().mapNotNull(String::toLongOrNull)
                    .associateWith { d -> p[Keys.friday(d)].orEmpty().split(SEP) },
            )
        }

    suspend fun setFasting(monThu: Boolean, white: Boolean, minute: Int) = dataStore.edit {
        it[Keys.MON_THU] = monThu; it[Keys.WHITE] = white; it[Keys.FAST_MIN] = minute
    }

    suspend fun setExcused(since: Long?) = dataStore.edit { if (since == null) it.remove(Keys.EXCUSED) else it[Keys.EXCUSED] = since }

    suspend fun setDuha(on: Boolean, minute: Int) = dataStore.edit { it[Keys.DUHA_ON] = on; it[Keys.DUHA_MIN] = minute }

    suspend fun setFriday(on: Boolean) = dataStore.edit { it[Keys.FRIDAY_ON] = on }

    suspend fun markFast(day: Long, fasted: Boolean) = dataStore.edit { p ->
        p[Keys.FASTS] = p[Keys.FASTS].orEmpty().filterNot { it.startsWith("$day|") }.toSet() + "$day|${if (fasted) 1 else 0}"
    }

    suspend fun markDuha(day: Long) = dataStore.edit { it[Keys.DUHA] = it[Keys.DUHA].orEmpty() + day.toString() }

    suspend fun saveFriday(friday: Long, answers: List<String>) = dataStore.edit { p ->
        p[Keys.friday(friday)] = answers.joinToString(SEP) { it.replace(SEP, " ").trim() }
        p[Keys.FRIDAYS] = p[Keys.FRIDAYS].orEmpty() + friday.toString()
    }

}
