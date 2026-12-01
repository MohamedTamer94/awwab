package app.awwab.badges

import androidx.annotation.StringRes
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import app.awwab.R
import app.awwab.data.JourneyStats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

enum class BadgeCategory { STREAK, DAYS, MERCY, URGE, PALMS, JOURNEY, CHECKIN, PRACTICE, SETUP }

/** Everything a badge can depend on. All of it is already on the phone; nothing here leaves it. */
data class BadgeInputs(
    val stats: JourneyStats = JourneyStats(0, 0, 0),
    val hasSlipped: Boolean = false,
    /** Urges left for Allah. */
    val resisted: Int = 0,
    /** Urge routines that ended calm. */
    val routinesPassed: Int = 0,
    val palms: Long = 0,
    val journeyDone: Int = 0,
    /** Distinct days with a morning or night check-in. */
    val checkInDays: Int = 0,
    val fastsDone: Int = 0,
    val duhaDays: Int = 0,
    val fridays: Int = 0,
    val protectionOn: Boolean = false,
    val sleepModeOn: Boolean = false,
    val hasPartner: Boolean = false,
    val hasLetter: Boolean = false,
)

/**
 * One badge. It is earned when [value] reaches [target]. Every value only grows (best streak, totals,
 * counts) and earned badges are stored, so a slip never takes a badge away: mercy, not shame.
 * [tier] 1..4 only picks the medal's metal.
 */
data class Badge(
    val id: String,
    val category: BadgeCategory,
    val tier: Int,
    @StringRes val name: Int,
    @StringRes val desc: Int,
    val target: Int,
    val value: (BadgeInputs) -> Int,
    /** Formats [desc] with the target (most badges); false when the text has no number. */
    val numbered: Boolean = true,
)

object Badges {
    private fun streak(n: Int, tier: Int, name: Int) =
        Badge("streak_$n", BadgeCategory.STREAK, tier, name, R.string.badge_d_streak, n, { it.stats.bestStreak })
    private fun days(n: Int, tier: Int, name: Int) =
        Badge("days_$n", BadgeCategory.DAYS, tier, name, R.string.badge_d_days, n, { it.stats.totalCleanDays })
    private fun resisted(n: Int, tier: Int, name: Int) =
        Badge("resisted_$n", BadgeCategory.URGE, tier, name, R.string.badge_d_resisted, n, { it.resisted })
    private fun palms(n: Int, tier: Int, name: Int) =
        Badge("palms_$n", BadgeCategory.PALMS, tier, name, R.string.badge_d_palms, n, { it.palms.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() })
    private fun journey(n: Int, tier: Int, name: Int) =
        Badge("journey_$n", BadgeCategory.JOURNEY, tier, name, R.string.badge_d_journey, n, { it.journeyDone })
    private fun checkIn(n: Int, tier: Int, name: Int) =
        Badge("checkin_$n", BadgeCategory.CHECKIN, tier, name, R.string.badge_d_checkin, n, { it.checkInDays })
    private fun fast(n: Int, tier: Int, name: Int) =
        Badge("fast_$n", BadgeCategory.PRACTICE, tier, name, R.string.badge_d_fast, n, { it.fastsDone })
    private fun duha(n: Int, tier: Int, name: Int) =
        Badge("duha_$n", BadgeCategory.PRACTICE, tier, name, R.string.badge_d_duha, n, { it.duhaDays })
    private fun friday(n: Int, tier: Int, name: Int) =
        Badge("friday_$n", BadgeCategory.PRACTICE, tier, name, R.string.badge_d_friday, n, { it.fridays })
    private fun setup(id: String, name: Int, desc: Int, on: (BadgeInputs) -> Boolean) =
        Badge(id, BadgeCategory.SETUP, 1, name, desc, 1, { if (on(it)) 1 else 0 }, numbered = false)

    /** In the order they are shown. The streak ladder keeps going: there is no last day. */
    val all: List<Badge> = listOf(
        streak(1, 1, R.string.badge_streak_1), streak(3, 1, R.string.badge_streak_3), streak(7, 1, R.string.badge_streak_7),
        streak(14, 2, R.string.badge_streak_14), streak(30, 2, R.string.badge_streak_30), streak(40, 3, R.string.badge_streak_40),
        streak(60, 3, R.string.badge_streak_60), streak(90, 3, R.string.badge_streak_90), streak(180, 4, R.string.badge_streak_180),
        streak(365, 4, R.string.badge_streak_365), streak(500, 4, R.string.badge_streak_500), streak(730, 4, R.string.badge_streak_730),
        streak(1000, 4, R.string.badge_streak_1000),
        days(100, 2, R.string.badge_days_100), days(365, 3, R.string.badge_days_365), days(1000, 4, R.string.badge_days_1000),
        Badge("comeback", BadgeCategory.MERCY, 2, R.string.badge_comeback, R.string.badge_d_comeback, 3,
            { if (it.hasSlipped) it.stats.currentStreak else 0 }, numbered = false),
        resisted(1, 1, R.string.badge_resisted_1), resisted(10, 2, R.string.badge_resisted_10),
        resisted(50, 3, R.string.badge_resisted_50), resisted(100, 4, R.string.badge_resisted_100),
        Badge("routine_1", BadgeCategory.URGE, 1, R.string.badge_routine_1, R.string.badge_d_routine, 1, { it.routinesPassed }),
        Badge("routine_10", BadgeCategory.URGE, 2, R.string.badge_routine_10, R.string.badge_d_routine, 10, { it.routinesPassed }),
        palms(1, 1, R.string.badge_palms_1), palms(33, 2, R.string.badge_palms_33),
        palms(100, 3, R.string.badge_palms_100), palms(1000, 4, R.string.badge_palms_1000),
        journey(1, 1, R.string.badge_journey_1), journey(7, 1, R.string.badge_journey_7),
        journey(20, 2, R.string.badge_journey_20), journey(40, 3, R.string.badge_journey_40),
        checkIn(1, 1, R.string.badge_checkin_1), checkIn(7, 2, R.string.badge_checkin_7), checkIn(30, 3, R.string.badge_checkin_30),
        fast(1, 1, R.string.badge_fast_1), fast(10, 2, R.string.badge_fast_10), fast(30, 3, R.string.badge_fast_30),
        duha(1, 1, R.string.badge_duha_1), duha(10, 2, R.string.badge_duha_10), duha(30, 3, R.string.badge_duha_30),
        friday(1, 1, R.string.badge_friday_1), friday(4, 2, R.string.badge_friday_4), friday(12, 3, R.string.badge_friday_12),
        setup("protection_on", R.string.badge_protection, R.string.badge_d_protection) { it.protectionOn },
        setup("sleep_mode", R.string.badge_sleep, R.string.badge_d_sleep) { it.sleepModeOn },
        setup("partner", R.string.badge_partner, R.string.badge_d_partner) { it.hasPartner },
        setup("letter", R.string.badge_letter, R.string.badge_d_letter) { it.hasLetter },
    )

    private val byId = all.associateBy { it.id }
    fun byId(id: String): Badge? = byId[id]

    fun earned(i: BadgeInputs): Set<String> = all.filter { it.value(i) >= it.target }.map { it.id }.toSet()

    /** The unearned badge in [category] closest to being earned, or null when all of them are. */
    fun nextIn(category: BadgeCategory, i: BadgeInputs, have: Set<String>): Badge? =
        all.filter { it.category == category && it.id !in have }.minByOrNull { it.target - it.value(i) }

    /** Most important first: higher metal, then bigger goal. Used to pick what to celebrate. */
    fun byImportance(ids: Collection<String>): List<Badge> =
        ids.mapNotNull(::byId).sortedWith(compareByDescending<Badge> { it.tier }.thenByDescending { it.target })
}

/**
 * Which badges have been earned, and on what day. Earned stays earned. A badge is "celebrated"
 * once the person has seen the celebration, so reinstalling the screen never repeats it.
 */
class BadgeRepository(private val dataStore: DataStore<Preferences>) {
    private object Keys {
        val EARNED = stringSetPreferencesKey("earned") // "id|epochDay"
        val SEEN = stringSetPreferencesKey("seen")
    }

    data class State(val earned: Map<String, Long> = emptyMap(), val seen: Set<String> = emptySet()) {
        val unseen: Set<String> get() = earned.keys - seen
    }

    val state: Flow<State> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            State(
                earned = p[Keys.EARNED].orEmpty().mapNotNull { v ->
                    val f = v.split('|'); f.getOrNull(1)?.toLongOrNull()?.let { f[0] to it }
                }.toMap(),
                seen = p[Keys.SEEN].orEmpty(),
            )
        }

    /** Stores any newly earned badge with today's date; returns the ones that were new. */
    suspend fun record(now: Set<String>, today: Long): Set<String> {
        var fresh = emptySet<String>()
        dataStore.edit { p ->
            val have = p[Keys.EARNED].orEmpty().map { it.substringBefore('|') }.toSet()
            fresh = now - have
            if (fresh.isNotEmpty()) p[Keys.EARNED] = p[Keys.EARNED].orEmpty() + fresh.map { "$it|$today" }
        }
        return fresh
    }

    suspend fun markSeen(ids: Collection<String>) {
        dataStore.edit { it[Keys.SEEN] = it[Keys.SEEN].orEmpty() + ids }
    }
}
