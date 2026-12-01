package app.awwab.protection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoolingOffClockTest {
    private val hour = 60L * 60 * 1000

    @Test
    fun countsUptimeWithinOneBoot() {
        val r = CoolingOffClock.advance(CoolingOffClock.start(48, bootCount = 5, elapsedMs = 1_000), 5, 1_000 + 10 * hour)
        assertEquals(DisablePhase.Waiting(38 * hour), CoolingOffClock.phase(r))
    }

    @Test
    fun rebootCountsOnlyTimeSinceNewBoot() {
        var r = CoolingOffClock.start(24, 5, 0)
        r = CoolingOffClock.advance(r, 5, 6 * hour)      // checkpoint at 6h
        r = CoolingOffClock.advance(r, 6, 2 * hour)      // rebooted; 2h since boot
        assertEquals(8 * hour, r.waitedMs)               // time while off isn't counted
    }

    @Test
    fun uptimeGoingBackwardsNeverAddsTime() {
        val r = CoolingOffClock.advance(CoolingOffClock.start(24, 1, 10 * hour), 1, 2 * hour)
        assertEquals(0L, r.waitedMs)
    }

    @Test
    fun readyThenExpires() {
        val start = CoolingOffClock.start(24, 1, 0)
        assertTrue(CoolingOffClock.phase(CoolingOffClock.advance(start, 1, 25 * hour)) is DisablePhase.Ready)
        assertEquals(DisablePhase.Expired, CoolingOffClock.phase(CoolingOffClock.advance(start, 1, 49 * hour)))
    }

    @Test
    fun rewrittenBootCountDoesNotSkipTheWait() {
        // Phone up for 3 days; someone sets boot_count from adb without rebooting.
        var r = CoolingOffClock.start(24, 5, 72 * hour)
        r = CoolingOffClock.advance(r, 99, 72 * hour + 1 * hour)
        assertEquals(1 * hour, r.waitedMs)
    }

    @Test
    fun realRebootWithLongUptimeSinceIsUndercountedNeverOvercounted() {
        var r = CoolingOffClock.start(24, 5, 1 * hour)
        r = CoolingOffClock.advance(r, 6, 3 * hour) // rebooted, then up 3h: counted as 2h (safe side)
        assertEquals(2 * hour, r.waitedMs)
    }
}
