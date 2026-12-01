package app.awwab.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ProgressRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun TestScope.repo() = ProgressRepository(
        PreferenceDataStoreFactory.create(scope = backgroundScope) { tmp.newFile("g.preferences_pb") },
    )

    @Test
    fun startIsSetOnce() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        r.ensureStarted(100)
        r.ensureStarted(200)
        assertEquals(100L, r.progress.first().startDay)
    }

    @Test
    fun oneSlipPerDay() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        r.ensureStarted(100)
        r.recordSlip(105); r.recordSlip(105)
        assertEquals(setOf(105L), r.progress.first().slipDays)
    }

    @Test
    fun countersAccumulate() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        r.recordResisted(); r.recordResisted()
        r.addPalms(33); r.addPalms(0); r.addPalms(10)
        val p = r.progress.first()
        assertEquals(2, p.resisted)
        assertEquals(43L, p.palms)
    }

    @Test
    fun onboardingCanSetTheStartDayAndClearsSlips() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        r.recordSlip(50)
        r.setStartDay(21)
        val p = r.progress.first()
        assertEquals(21L, p.startDay)
        assertTrue(p.slipDays.isEmpty())
    }
}
