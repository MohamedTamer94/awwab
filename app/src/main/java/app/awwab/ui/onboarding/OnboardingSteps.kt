package app.awwab.ui.onboarding

/** The onboarding screens in order. No Android types here, so the order and skip rules are unit-tested. */
enum class OnboardingStep(val key: String) {
    WELCOME("welcome"),
    GENDER("gender"),
    SITR("sitr"),
    HOW("how"),
    LEVEL("level"),
    COOLING("cooling"),
    PERMISSIONS("permissions"),
    WHERE("where"),
    LETTER("letter"),
    SUPPORTS("supports"),
    DONE("done");

    companion object {
        /** Unknown or missing keys start from the beginning. */
        fun fromKey(key: String?): OnboardingStep = entries.firstOrNull { it.key == key } ?: WELCOME

        fun next(step: OnboardingStep): OnboardingStep = entries.getOrElse(step.ordinal + 1) { step }
        fun previous(step: OnboardingStep): OnboardingStep = entries.getOrElse(step.ordinal - 1) { step }

        /** Dots count every screen after the welcome one. */
        val DOTS = entries.size - 1
        fun dotIndex(step: OnboardingStep): Int = (step.ordinal - 1).coerceAtLeast(0)
    }
}

/** What the "where are you now" screen turns into a journey start. */
object OnboardingStart {
    const val MAX_DAYS = 3650

    /** Parses the typed number of clean days; blank or junk gives null, and the result is kept between 1 and [MAX_DAYS]. */
    fun parseDays(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it >= 1 }?.coerceAtMost(MAX_DAYS)

    /** "N clean days" means today is day N, matching what the Home screen counts. N = 1 starts today. */
    fun startDay(cleanDays: Int, today: Long): Long = today - (cleanDays.coerceIn(1, MAX_DAYS) - 1)
}
