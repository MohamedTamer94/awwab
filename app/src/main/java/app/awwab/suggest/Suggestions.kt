package app.awwab.suggest

import androidx.annotation.StringRes
import app.awwab.R

/** Where a suggestion leads. The scaffold maps these to its routes. */
enum class SuggestionTarget { PROTECTION, SLEEP, PARTNER, PRACTICE }

data class Suggestion(
    val id: String,
    @StringRes val title: Int,
    @StringRes val body: Int,
    @StringRes val action: Int,
    val target: SuggestionTarget,
)

/** What decides which suggestions apply. */
data class SuggestionInputs(
    val cleanDays: Int = 0,
    val protectionOn: Boolean = false,
    val sleepModeOn: Boolean = false,
    val hasPartner: Boolean = false,
    val fastingPlanned: Boolean = false,
    val duhaOn: Boolean = false,
    val fridayOn: Boolean = false,
)

/**
 * One gentle suggestion at a time, for things the person may not know the app can do. Most important
 * first; protection always, the rest only once the first day is under way so nobody is overwhelmed.
 * A dismissed suggestion rests for [SNOOZE_DAYS] days.
 */
object Suggestions {
    const val SNOOZE_DAYS = 7

    private val protection = Suggestion("protection", R.string.sg_protection_title, R.string.sg_protection_body, R.string.sg_protection_action, SuggestionTarget.PROTECTION)
    private val sleep = Suggestion("sleep", R.string.sg_sleep_title, R.string.sg_sleep_body, R.string.sg_sleep_action, SuggestionTarget.SLEEP)
    private val partner = Suggestion("partner", R.string.sg_partner_title, R.string.sg_partner_body, R.string.sg_partner_action, SuggestionTarget.PARTNER)
    private val fasting = Suggestion("fasting", R.string.sg_fasting_title, R.string.sg_fasting_body, R.string.sg_fasting_action, SuggestionTarget.PRACTICE)
    private val duha = Suggestion("duha", R.string.sg_duha_title, R.string.sg_duha_body, R.string.sg_duha_action, SuggestionTarget.PRACTICE)
    private val friday = Suggestion("friday", R.string.sg_friday_title, R.string.sg_friday_body, R.string.sg_friday_action, SuggestionTarget.PRACTICE)

    /** Everything that applies, most important first. */
    fun applicable(i: SuggestionInputs): List<Suggestion> = buildList {
        if (!i.protectionOn) add(protection)
        if (i.cleanDays < 1) return@buildList
        if (!i.sleepModeOn) add(sleep)
        if (!i.hasPartner) add(partner)
        if (!i.fastingPlanned) add(fasting)
        if (!i.duhaOn) add(duha)
        if (!i.fridayOn) add(friday)
    }

    /** The one to show today: the first that is not resting. [snoozedUntil]: id → epoch day it may return. */
    fun pick(i: SuggestionInputs, snoozedUntil: Map<String, Long>, today: Long): Suggestion? =
        applicable(i).firstOrNull { (snoozedUntil[it.id] ?: Long.MIN_VALUE) <= today }
}
