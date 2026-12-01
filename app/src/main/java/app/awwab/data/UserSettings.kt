package app.awwab.data

data class UserSettings(
    val onboardingDone: Boolean = false,
    val gender: Gender = Gender.MALE,
    val letterToSelf: String = "",
    val coolingOffHours: Int = CoolingOff.DEFAULT_HOURS,
    /** Daily check-in reminders, as minutes after midnight. */
    val remindersOn: Boolean = true,
    val morningMinute: Int = 7 * 60,
    val nightMinute: Int = 22 * 60,
    /** Sleep mode: risky apps open only after a pause between [sleepStart] and [sleepEnd]. */
    val sleepModeOn: Boolean = false,
    val sleepStart: Int = 23 * 60,
    val sleepEnd: Int = 6 * 60,
    /** Apps the person marked as risky (package names). */
    val riskyApps: Set<String> = emptySet(),
    /** In-bed detection: lying down in the dark late at night counts like the sleep window (see BedDetector). */
    val bedDetectOn: Boolean = false,
    /** One trusted person to call in a hard moment (stored only here). Blank = none. */
    val partnerName: String = "",
    val partnerPhone: String = "",
    /** Where onboarding stopped (an OnboardingStep key); null before it starts and after it ends. */
    val onboardingStep: String? = null,
) {
    val hasPartner: Boolean get() = partnerPhone.isNotBlank()

    /** True when [minuteOfDay] falls in the sleep window (which may wrap past midnight). */
    fun inSleepWindow(minuteOfDay: Int): Boolean = sleepModeOn && SleepWindow.contains(sleepStart, sleepEnd, minuteOfDay)
}

object SleepWindow {
    fun contains(start: Int, end: Int, m: Int): Boolean =
        if (start <= end) m in start until end else m >= start || m < end
}
