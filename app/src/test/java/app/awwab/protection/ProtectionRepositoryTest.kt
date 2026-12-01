package app.awwab.protection

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ProtectionRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()
    private val hour = 60L * 60 * 1000

    private fun TestScope.repo() = ProtectionRepository(
        PreferenceDataStoreFactory.create(scope = backgroundScope) { tmp.newFile("p.preferences_pb") },
    )

    @Test
    fun cannotDisableBeforeWaitEnds() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        r.activate()
        r.requestDisable(48, 1, 0)
        assertNull(r.confirmDisable(1, 47 * hour))
        assertTrue(r.state.first().active)
    }

    @Test
    fun wipedDataWithAdminStillActiveTurnsProtectionBackOn() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        assertTrue(r.state.first().unset)
        assertTrue(r.rearmIfWiped(adminActive = true))
        val s = r.state.first()
        assertTrue(s.active)
        assertFalse(s.unset)
    }

    @Test
    fun freshInstallWithoutAdminStaysOff() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        assertFalse(r.rearmIfWiped(adminActive = false))
        assertFalse(r.state.first().active)
    }

    @Test
    fun realSwitchOffIsNotRearmed() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        r.activate()
        r.requestDisable(24, 1, 0)
        r.confirmDisable(1, 25 * hour)
        assertFalse(r.rearmIfWiped(adminActive = true))
        assertFalse(r.state.first().active)
    }

    @Test
    fun disablesAfterWait() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        r.activate()
        r.requestDisable(24, 1, 0)
        assertEquals(DisableTarget.ALL, r.confirmDisable(1, 25 * hour))
        val s = r.state.first()
        assertFalse(s.active)
        assertNull(s.disableRequest)
    }

    @Test
    fun secondRequestDoesNotRestartTimer() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        r.activate()
        r.requestDisable(72, 1, 0)
        r.checkpoint(1, 10 * hour)
        r.requestDisable(24, 1, 10 * hour)
        assertEquals(72 * hour, r.state.first().disableRequest!!.requiredMs)
    }

    @Test
    fun lapsedRequestIsDropped() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        r.activate()
        r.requestDisable(24, 1, 0)
        r.checkpoint(1, 49 * hour)
        assertNull(r.state.first().disableRequest)
        assertTrue(r.state.first().active)
    }

    @Test
    fun leavingFortressOnlyKeepsProtectionOn() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        r.activate()
        r.requestDisable(24, 1, 0, DisableTarget.FORTRESS_ONLY)
        assertTrue(r.state.first().leaveFortressOnly)
        // A second request can't replace the running one.
        r.requestDisable(1, 1, 0)
        assertNull(r.confirmDisable(1, 2 * hour))
        assertEquals(DisableTarget.FORTRESS_ONLY, r.confirmDisable(1, 25 * hour))
        val s = r.state.first()
        assertTrue(s.active)
        assertFalse(s.leaveFortressOnly)
        assertNull(s.disableRequest)
    }
}
