package app.awwab.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SleepWindowTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun wrapsMidnight() {
        assertTrue(SleepWindow.contains(23 * 60, 6 * 60, 0))
        assertTrue(SleepWindow.contains(23 * 60, 6 * 60, 23 * 60))
        assertFalse(SleepWindow.contains(23 * 60, 6 * 60, 6 * 60))
        assertFalse(SleepWindow.contains(23 * 60, 6 * 60, 12 * 60))
    }

    @Test fun sameDayWindow() {
        assertTrue(SleepWindow.contains(13 * 60, 15 * 60, 14 * 60))
        assertFalse(SleepWindow.contains(13 * 60, 15 * 60, 16 * 60))
    }

    @Test
    fun cannotWeakenDuringWindowButCanStrengthen() = runTest(UnconfinedTestDispatcher()) {
        val r = SettingsRepository(PreferenceDataStoreFactory.create(scope = backgroundScope) { tmp.newFile("s.preferences_pb") })
        val night = 1 * 60
        assertTrue(r.setSleepMode(true, 23 * 60, 6 * 60, setOf("a"), nowMinute = 12 * 60))
        assertFalse("turning off at 1am", r.setSleepMode(false, 23 * 60, 6 * 60, setOf("a"), night))
        assertFalse("removing a risky app at 1am", r.setSleepMode(true, 23 * 60, 6 * 60, emptySet(), night))
        assertTrue("adding a risky app at 1am", r.setSleepMode(true, 23 * 60, 6 * 60, setOf("a", "b"), night))
        assertTrue(r.settings.first().sleepModeOn)
        assertTrue("allowed during the day", r.setSleepMode(false, 23 * 60, 6 * 60, emptySet(), 12 * 60))
    }
}
