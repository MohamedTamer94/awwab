package app.awwab.journey

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * «أربعون يومًا»: forty short daily steps. One opens per calendar day; a slip never moves you back.
 * [done]: step number → the epoch day it was completed. [answers]: the reflection answers (on this phone only).
 */
data class JourneyState(
    val done: Map<Int, Long> = emptyMap(),
    val answers: Map<Int, String> = emptyMap(),
)

object JourneyMath {
    const val DAYS = 40

    /** The last step completed (0 before the first). */
    fun reached(s: JourneyState): Int = s.done.keys.maxOrNull() ?: 0

    /** A step was already completed today (or the clock went backwards): the next one waits for tomorrow. */
    fun doneToday(s: JourneyState, today: Long): Boolean = s.done.values.any { it >= today }

    /** The step that is open now, or null when today's step is done or all forty are. */
    fun open(s: JourneyState, today: Long): Int? {
        val n = reached(s) + 1
        return if (n > DAYS || doneToday(s, today)) null else n
    }
}

class JourneyRepository(private val dataStore: DataStore<Preferences>) {
    private object Keys {
        val DONE = stringSetPreferencesKey("done") // "step|epochDay"
        fun answer(n: Int) = stringPreferencesKey("answer_$n")
    }

    val state: Flow<JourneyState> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map(::parse)

    /** Completes step [n] on [today] if it is the open one. Returns false otherwise. */
    suspend fun complete(n: Int, today: Long): Boolean {
        var ok = false
        dataStore.edit { p ->
            if (JourneyMath.open(parse(p), today) != n) return@edit
            p[Keys.DONE] = p[Keys.DONE].orEmpty() + "$n|$today"
            ok = true
        }
        return ok
    }

    suspend fun setAnswer(n: Int, text: String) {
        dataStore.edit { it[Keys.answer(n)] = text.trim() }
    }

    private fun parse(p: Preferences) = JourneyState(
        done = p[Keys.DONE].orEmpty().mapNotNull { v ->
            val f = v.split('|')
            if (f.size != 2) null else f[0].toIntOrNull()?.let { n -> f[1].toLongOrNull()?.let { n to it } }
        }.toMap(),
        answers = (1..JourneyMath.DAYS).mapNotNull { n -> p[Keys.answer(n)]?.takeIf { it.isNotBlank() }?.let { n to it } }.toMap(),
    )
}
