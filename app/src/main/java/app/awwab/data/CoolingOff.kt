package app.awwab.data

/**
 * The waiting period before protection can be turned off.
 * After onboarding it can only be made longer, never shorter, so a moment of
 * weakness can't undo a decision made in a moment of strength.
 */
object CoolingOff {
    val OPTIONS_HOURS = listOf(24, 48, 72)
    const val DEFAULT_HOURS = 48

    /** Options shown in Settings: the current value and anything longer. */
    fun allowedChanges(currentHours: Int): List<Int> = OPTIONS_HOURS.filter { it >= currentHours }

    /** Returns the value to store when the user asks for [requestedHours]. Shortening is ignored. */
    fun resolveChange(currentHours: Int, requestedHours: Int): Int =
        if (requestedHours in OPTIONS_HOURS && requestedHours > currentHours) requestedHours else currentHours
}
