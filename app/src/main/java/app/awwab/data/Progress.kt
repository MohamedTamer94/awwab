package app.awwab.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * The user's journey, stored only on this phone. Days are epoch days (LocalDate.toEpochDay()).
 */
data class Progress(
    val startDay: Long? = null,
    val slipDays: Set<Long> = emptySet(),
    /** Urges left for Allah: "تركتها لله" on the block page, or an urge routine that ended calm. */
    val resisted: Int = 0,
    /** Every «سبحان الله العظيم وبحمده» counted on the tasbeeh screen. (Named for the palms it used to plant.) */
    val palms: Long = 0,
)

/** What the screens show, derived from [Progress] for a given day. */
data class JourneyStats(
    /** Day number of the current clean run, starting at 1 on its first day; 0 on a day with a slip. */
    val currentStreak: Int,
    val bestStreak: Int,
    /** Every clean day since the start. A slip never takes these away. */
    val totalCleanDays: Int,
)

object StreakMath {
    fun stats(p: Progress, today: Long): JourneyStats {
        val start = p.startDay ?: today
        if (today < start) return JourneyStats(0, 0, 0)
        val slips = p.slipDays.filter { it in start..today }.sorted()
        val total = (today - start + 1).toInt() - slips.size

        var best = 0
        var runStart = start
        for (s in slips) {
            best = maxOf(best, (s - runStart).toInt())
            runStart = s + 1
        }
        val current = if (today >= runStart) (today - runStart + 1).toInt() else 0
        best = maxOf(best, current)
        return JourneyStats(current, best, total)
    }
}

class ProgressRepository(private val dataStore: DataStore<Preferences>) {
    private object Keys {
        val START = longPreferencesKey("start_day")
        val SLIPS = stringSetPreferencesKey("slip_days")
        val RESISTED = intPreferencesKey("resisted")
        val PALMS = longPreferencesKey("palms")
    }

    val progress: Flow<Progress> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            Progress(
                startDay = p[Keys.START],
                slipDays = p[Keys.SLIPS].orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
                resisted = p[Keys.RESISTED] ?: 0,
                palms = p[Keys.PALMS] ?: 0,
            )
        }

    /** Starts the journey on [today] unless it has already started. */
    suspend fun ensureStarted(today: Long) {
        dataStore.edit { if (it[Keys.START] == null) it[Keys.START] = today }
    }

    /**
     * Onboarding: the journey starts on [startDay] with no slips. Used for "I've been clean for N days"
     * and for "today is day one", so the garden begins where the person really is.
     */
    suspend fun setStartDay(startDay: Long) {
        dataStore.edit { it[Keys.START] = startDay; it[Keys.SLIPS] = emptySet() }
    }

    /** Records a slip on [today]; one per day at most. */
    suspend fun recordSlip(today: Long) {
        dataStore.edit { p ->
            if (p[Keys.START] == null) p[Keys.START] = today
            p[Keys.SLIPS] = p[Keys.SLIPS].orEmpty() + today.toString()
        }
    }

    suspend fun recordResisted() {
        dataStore.edit { it[Keys.RESISTED] = (it[Keys.RESISTED] ?: 0) + 1 }
    }

    suspend fun addPalms(count: Long) {
        if (count <= 0) return
        dataStore.edit { it[Keys.PALMS] = (it[Keys.PALMS] ?: 0) + count }
    }
}
