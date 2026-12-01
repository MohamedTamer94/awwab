package app.awwab.sleep

import app.awwab.data.UserSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BedDetectorTest {
    @Test fun postures() {
        assertFalse("sitting, portrait, tilted up", BedDetector.lying(0f, 7.5f, 6f))
        assertTrue("on the back, screen facing down", BedDetector.lying(0.5f, 2f, -9f))
        assertTrue("on the side", BedDetector.lying(9f, 2f, 1f))
        assertFalse("flat on a table", BedDetector.lying(0f, 0.3f, 9.8f))
        assertFalse("standing", BedDetector.lying(0f, 9.5f, 1f))
    }

    private fun feed(d: BedDetector, seconds: Int, lying: Boolean, lux: Float? = 3f, from: Long = 0) {
        for (s in 0 until seconds) {
            val (x, y, z) = if (lying) Triple(0f, 2f, -9f) else Triple(0f, 7.5f, 6f)
            d.feed(from + s * 1000L, x, y, z, lux)
        }
    }

    @Test fun needsTwoMinutesMostlyLyingInTheDark() {
        val d = BedDetector()
        feed(d, 60, lying = true)
        assertFalse("one minute is not enough", d.inBed(59_000))
        feed(d, 70, lying = true, from = 60_000)
        assertTrue(d.inBed(129_000))
    }

    @Test fun lightRoomIsNotBed() {
        val d = BedDetector()
        feed(d, 130, lying = true, lux = 200f)
        assertFalse(d.inBed(129_000))
    }

    @Test fun noLightSensorCountsAsDark() {
        val d = BedDetector()
        feed(d, 130, lying = true, lux = null)
        assertTrue(d.inBed(129_000))
    }

    @Test fun sittingUpEndsIt() {
        val d = BedDetector()
        feed(d, 130, lying = true)
        feed(d, 60, lying = false, from = 130_000)
        assertFalse(d.inBed(189_000))
    }

    @Test fun lateHours() {
        val s = UserSettings()
        assertTrue(BedDetector.late(23 * 60, s)); assertTrue(BedDetector.late(2 * 60, s))
        assertFalse(BedDetector.late(14 * 60, s)); assertFalse(BedDetector.late(6 * 60, s))
        assertTrue("inside a sleep window that starts earlier", BedDetector.late(20 * 60, s.copy(sleepModeOn = true, sleepStart = 19 * 60, sleepEnd = 6 * 60)))
    }
}
