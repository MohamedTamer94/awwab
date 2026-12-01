package app.awwab.ui.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingStepsTest {
    @Test
    fun orderIsTheDesignedFlow() {
        assertEquals(
            listOf("welcome", "gender", "sitr", "how", "level", "cooling", "permissions", "where", "letter", "supports", "done"),
            OnboardingStep.entries.map { it.key },
        )
    }

    @Test
    fun coolingOffIsSavedBeforeProtectionIsSwitchedOn() {
        assertTrue(OnboardingStep.COOLING.ordinal < OnboardingStep.PERMISSIONS.ordinal)
        assertTrue(OnboardingStep.LEVEL.ordinal < OnboardingStep.PERMISSIONS.ordinal)
    }

    @Test
    fun nextAndPreviousStopAtTheEnds() {
        assertEquals(OnboardingStep.DONE, OnboardingStep.next(OnboardingStep.DONE))
        assertEquals(OnboardingStep.WELCOME, OnboardingStep.previous(OnboardingStep.WELCOME))
        assertEquals(OnboardingStep.GENDER, OnboardingStep.next(OnboardingStep.WELCOME))
        assertEquals(OnboardingStep.SITR, OnboardingStep.next(OnboardingStep.GENDER))
    }

    @Test
    fun keysRoundTripAndUnknownStartsOver() {
        OnboardingStep.entries.forEach { assertEquals(it, OnboardingStep.fromKey(it.key)) }
        assertEquals(OnboardingStep.WELCOME, OnboardingStep.fromKey(null))
        assertEquals(OnboardingStep.WELCOME, OnboardingStep.fromKey("nonsense"))
    }

    @Test
    fun dotsSkipTheWelcomeScreen() {
        assertEquals(0, OnboardingStep.dotIndex(OnboardingStep.WELCOME))
        assertEquals(0, OnboardingStep.dotIndex(OnboardingStep.GENDER))
        assertEquals(OnboardingStep.DOTS - 1, OnboardingStep.dotIndex(OnboardingStep.DONE))
    }

    @Test
    fun cleanDaysBecomeAStartDay() {
        assertEquals(100L, OnboardingStart.startDay(1, 100L))
        assertEquals(71L, OnboardingStart.startDay(30, 100L))
        assertEquals(100L, OnboardingStart.startDay(0, 100L)) // never before today by "zero"
    }

    @Test
    fun typedDaysAreParsedAndCapped() {
        assertEquals(30, OnboardingStart.parseDays(" 30 "))
        assertEquals(null, OnboardingStart.parseDays(""))
        assertEquals(null, OnboardingStart.parseDays("abc"))
        assertEquals(null, OnboardingStart.parseDays("0"))
        assertEquals(OnboardingStart.MAX_DAYS, OnboardingStart.parseDays("999999"))
    }
}
