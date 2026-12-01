package app.awwab.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.chrono.HijrahDate

class PracticeMathTest {
    private fun g(y: Int, m: Int, d: Int): LocalDate = LocalDate.from(HijrahDate.of(y, m, d))
    private val both = PracticeState(fastMonThu = true, fastWhiteDays = true)

    @Test fun whiteDays() {
        assertTrue(PracticeMath.whiteDay(g(1448, 5, 13)))
        assertTrue(PracticeMath.whiteDay(g(1448, 5, 15)))
        assertFalse(PracticeMath.whiteDay(g(1448, 5, 16)))
        assertEquals(FastReason.WHITE_DAYS, PracticeMath.fastReason(both, g(1448, 5, 14)))
    }

    @Test fun neverOnEidOrTashriq() {
        assertNull(PracticeMath.fastReason(both, g(1448, 10, 1)))
        for (d in 10..13) assertNull("Dhul-Hijjah $d", PracticeMath.fastReason(both, g(1448, 12, d)))
    }

    @Test fun notInRamadan() = assertNull(PracticeMath.fastReason(both, g(1448, 9, 14)))

    @Test fun mondayThursdayOnly() {
        val s = PracticeState(fastMonThu = true)
        // Pick a Monday and a Tuesday outside Ramadan and the Eids.
        var d = g(1448, 3, 1); while (d.dayOfWeek.value != 1) d = d.plusDays(1)
        assertEquals(FastReason.MON_THU, PracticeMath.fastReason(s, d))
        assertNull(PracticeMath.fastReason(s, d.plusDays(1)))
        assertEquals(FastReason.MON_THU, PracticeMath.fastReason(s, d.plusDays(3)))
    }

    @Test fun reminderIsTheEveningBefore() {
        val s = PracticeState(fastMonThu = true, fastReminderMinute = 21 * 60)
        var mon = g(1448, 3, 1); while (mon.dayOfWeek.value != 1) mon = mon.plusDays(1)
        val sundayNoon = mon.minusDays(1).atTime(12, 0)
        assertEquals(mon.minusDays(1).atTime(21, 0), PracticeMath.nextFastEve(s, sundayNoon))
        // After the Sunday reminder has passed, the next one is Wednesday evening (for Thursday).
        assertEquals(mon.plusDays(2).atTime(21, 0), PracticeMath.nextFastEve(s, mon.minusDays(1).atTime(22, 0)))
    }

    @Test fun excuseEndsByItself() {
        val s = PracticeState(excusedSince = 100)
        assertTrue(PracticeMath.excused(s, 100)); assertTrue(PracticeMath.excused(s, 109)); assertFalse(PracticeMath.excused(s, 110))
    }

    @Test fun lastFriday() {
        val fri = LocalDate.of(2026, 11, 20)
        assertEquals(fri, PracticeMath.lastFriday(fri))
        assertEquals(fri, PracticeMath.lastFriday(fri.plusDays(3)))
        assertEquals(fri.minusDays(7), PracticeMath.lastFriday(fri.minusDays(1)))
    }

}
