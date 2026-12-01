package app.awwab.protection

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
class InAppRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()
    private val hour = 60L * 60 * 1000
    private fun TestScope.repo() = InAppRepository(PreferenceDataStoreFactory.create(scope = backgroundScope) { tmp.newFile("i.preferences_pb") })

    @Test
    fun enablingIsInstantDisablingWaits24h() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        r.enable(InAppRepository.appKey("tiktok"))
        assertTrue("tiktok" in r.state.first().blockedApps)
        r.requestDisable(InAppRepository.appKey("tiktok"), 1, 0)
        r.checkpoint(1, 23 * hour)
        assertTrue("still blocked at 23h", "tiktok" in r.state.first().blockedApps)
        r.checkpoint(1, 24 * hour + 1)
        val s = r.state.first()
        assertFalse("tiktok" in s.blockedApps)
        assertTrue(s.pending.isEmpty())
    }

    @Test
    fun keywordsOnByDefaultAndCancelKeepsThemOn() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        assertTrue(r.state.first().keywords)
        r.requestDisable(InAppRepository.KEYWORDS, 1, 0)
        r.cancel(InAppRepository.KEYWORDS)
        r.checkpoint(1, 48 * hour)
        assertTrue(r.state.first().keywords)
    }

    @Test
    fun repeatRequestDoesNotRestartTheWait() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        r.enable(InAppRepository.SHORTS)
        r.requestDisable(InAppRepository.SHORTS, 1, 0)
        r.checkpoint(1, 10 * hour)
        r.requestDisable(InAppRepository.SHORTS, 1, 10 * hour)
        assertEquals(10 * hour, r.state.first().pending[InAppRepository.SHORTS]!!.waitedMs)
    }

    @Test
    fun reEnablingCancelsAPendingSwitchOff() = runTest(UnconfinedTestDispatcher()) {
        val r = repo()
        r.enable(InAppRepository.SHORTS)
        r.requestDisable(InAppRepository.SHORTS, 1, 0)
        r.enable(InAppRepository.SHORTS)
        r.checkpoint(1, 30 * hour)
        assertTrue(r.state.first().shorts)
    }
}
