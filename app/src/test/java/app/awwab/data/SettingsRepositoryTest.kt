package app.awwab.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun TestScope.repo() = SettingsRepository(
        PreferenceDataStoreFactory.create(scope = backgroundScope) { tmp.newFile("s.preferences_pb") },
    )

    @Test
    fun freshInstallNeedsOnboarding() = runTest(UnconfinedTestDispatcher()) {
        val s = repo().settings.first()
        assertFalse(s.onboardingDone)
        assertEquals(CoolingOff.DEFAULT_HOURS, s.coolingOffHours)
    }

    @Test
    fun onboardingSavesEverything() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        r.completeOnboarding(Gender.FEMALE, "  لأني أريد رضا الله  ", 72)
        val s = r.settings.first()
        assertTrue(s.onboardingDone)
        assertEquals(Gender.FEMALE, s.gender)
        assertEquals("لأني أريد رضا الله", s.letterToSelf)
        assertEquals(72, s.coolingOffHours)
    }

    @Test
    fun coolingOffCannotBeShortenedAfterOnboarding() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        r.completeOnboarding(Gender.MALE, "", 48)
        r.requestCoolingOff(24)
        assertEquals(48, r.settings.first().coolingOffHours)
        r.requestCoolingOff(72)
        assertEquals(72, r.settings.first().coolingOffHours)
    }

    @Test
    fun onboardingProgressIsSavedAndClearedAtTheEnd() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        r.setOnboardingStep("permissions")
        r.setInitialCoolingOff(72)
        r.setGender(Gender.FEMALE)
        val mid = r.settings.first()
        assertEquals("permissions", mid.onboardingStep)
        assertEquals(72, mid.coolingOffHours)
        assertEquals(Gender.FEMALE, mid.gender)
        r.completeOnboarding(Gender.FEMALE, "", 72)
        assertEquals(null, r.settings.first().onboardingStep)
    }

    @Test
    fun initialCoolingOffMayBeShortenedWhileChoosingButNotAfter() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        r.setInitialCoolingOff(72)
        r.setInitialCoolingOff(24)
        assertEquals(24, r.settings.first().coolingOffHours)
        r.completeOnboarding(Gender.MALE, "", 24)
        r.setInitialCoolingOff(72) // ignored: onboarding is over, use requestCoolingOff
        assertEquals(24, r.settings.first().coolingOffHours)
    }
}
