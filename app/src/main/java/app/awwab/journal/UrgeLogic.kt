package app.awwab.journal

/** The screens of «لحظة». [AWAY] is the timed pause after choosing an extra step. */
enum class UrgeStep { STOP, NAME, MOVE, SURF, TAPE, ANCHOR, RERATE, SECOND, AWAY, DONE }

/**
 * The decisions behind «لحظة», kept free of Android types so they can be unit-tested.
 * The screen only asks this object what comes next.
 */
object UrgeLogic {
    /** From this rating up, reading comes after moving: a strong urge needs the body to act first. */
    const val STRONG = 8

    /** The first round, in order. A strong urge gets up and rides the wave before naming anything. */
    fun firstRound(startIntensity: Int): List<UrgeStep> =
        if (startIntensity >= STRONG) listOf(UrgeStep.STOP, UrgeStep.MOVE, UrgeStep.SURF, UrgeStep.NAME, UrgeStep.TAPE, UrgeStep.ANCHOR, UrgeStep.RERATE)
        else listOf(UrgeStep.STOP, UrgeStep.NAME, UrgeStep.MOVE, UrgeStep.SURF, UrgeStep.TAPE, UrgeStep.ANCHOR, UrgeStep.RERATE)

    /** The step after [step] in the first round; RERATE and later steps are decided by [afterRerate] and the screen. */
    fun next(step: UrgeStep, startIntensity: Int): UrgeStep {
        val round = firstRound(startIntensity)
        val i = round.indexOf(step)
        return if (i in 0 until round.lastIndex) round[i + 1] else UrgeStep.RERATE
    }

    /**
     * Has the urge passed? Low is enough on its own. A clear fall also counts, so a 9 that became
     * a 5 is a win. A small fall from a mild start (5 to 4) counts too: telling someone at 4 that it
     * is "still strong" would be wrong.
     */
    fun passed(start: Int, end: Int): Boolean =
        end <= 3 || start - end >= 4 || (end <= 4 && end < start)

    /** Still at 6 or more after the first round: the "still strong" wording. Below that it is "still here". */
    fun stillStrong(end: Int): Boolean = end >= 6

    /**
     * Night is the person's sleep window, used even when sleep mode is off, because that window is
     * their own idea of night. Outside people are asleep, so the advice changes.
     */
    fun isNight(minuteOfDay: Int, sleepStart: Int, sleepEnd: Int): Boolean =
        if (sleepStart <= sleepEnd) minuteOfDay in sleepStart until sleepEnd
        else minuteOfDay >= sleepStart || minuteOfDay < sleepEnd

    /** The extra steps offered after the first round. At night, going out and calling friends make no sense. */
    fun options(night: Boolean, hasPartner: Boolean): List<Helper> =
        if (night) listOf(Helper.PHONE_AWAY, Helper.ADHKAR, Helper.PRAY, Helper.QURAN)
        else listOfNotNull(Helper.OUT, Helper.PRAY, Helper.CALL.takeIf { !hasPartner }, Helper.QURAN)

    /** Minutes to wait away from the screen after choosing [h]. */
    fun awayMinutes(h: Helper): Int = when (h) {
        Helper.OUT -> 10
        Helper.PRAY, Helper.QURAN, Helper.ADHKAR -> 5
        Helper.CALL, Helper.PARTNER -> 10
        Helper.PHONE_AWAY -> 15
    }

    /** How often each helper ended in a passed urge. */
    fun successes(entries: List<Entry>): Map<Helper, Int> =
        entries.asSequence().filterIsInstance<UrgeEntry>()
            .filter { it.outcome == UrgeOutcome.PASSED }
            .mapNotNull { it.helper }
            .groupingBy { it }.eachCount()

    /** [options] with the ones that helped this person most often first; ties keep the given order. */
    fun rank(options: List<Helper>, entries: List<Entry>): List<Helper> {
        val wins = successes(entries)
        return options.sortedByDescending { wins[it] ?: 0 }
    }

    /** The helper worth naming ("last times, X helped you"), once it has worked at least twice. */
    fun proven(options: List<Helper>, entries: List<Entry>): Helper? {
        val wins = successes(entries)
        return options.filter { (wins[it] ?: 0) >= 2 }.maxByOrNull { wins[it] ?: 0 }
    }

    /** Minutes after a finished «لحظة» to ask again: a second wave often comes within the half hour. */
    const val FOLLOW_UP_MINUTES = 30

    /** Skip the follow-up if the person already opened «لحظة» again after this one. */
    fun followUpNeeded(startedAt: Long, entries: List<Entry>): Boolean =
        entries.none { it is UrgeEntry && it.time > startedAt }
}
