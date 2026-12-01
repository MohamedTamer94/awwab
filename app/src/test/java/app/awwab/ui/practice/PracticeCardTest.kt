package app.awwab.ui.practice

import app.awwab.practice.FastReason
import app.awwab.practice.PracticeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.chrono.HijrahDate

class PracticeCardTest {
    /** A day of the given weekday in Rabi' al-Awwal 1448: not Ramadan, no Eid, not a white day. */
    private fun day(dow: DayOfWeek): LocalDate {
        var d = LocalDate.from(HijrahDate.of(1448, 3, 1))
        while (d.dayOfWeek != dow) d = d.plusDays(1)
        return d
    }
    private val plan = PracticeState(fastMonThu = true, duhaOn = true, fridayOn = true)

    @Test fun fastQuestionOnMonday() =
        assertEquals(PracticeCard.FastToday(FastReason.MON_THU), PracticeCard.pick(plan, day(DayOfWeek.MONDAY), LocalTime.of(9, 0)))

    @Test fun notTodayHidesIt() {
        val mon = day(DayOfWeek.MONDAY)
        val s = plan.copy(fasts = mapOf(mon.toEpochDay() to false), duhaDays = setOf(mon.toEpochDay()))
        assertNull(PracticeCard.pick(s, mon, LocalTime.of(9, 0)))
    }

    @Test fun duhaInTheMorningOnly() {
        val tue = day(DayOfWeek.TUESDAY)
        assertEquals(PracticeCard.Duha, PracticeCard.pick(plan, tue, LocalTime.of(9, 0)))
        assertNull(PracticeCard.pick(plan, tue, LocalTime.of(14, 0)))
    }

    @Test fun eveningBeforeAFast() =
        assertEquals(PracticeCard.FastTomorrow, PracticeCard.pick(plan, day(DayOfWeek.WEDNESDAY), LocalTime.of(19, 0)))

    @Test fun fridayReviewAfterJumuah() {
        val fri = day(DayOfWeek.FRIDAY)
        assertEquals(PracticeCard.Friday, PracticeCard.pick(plan, fri, LocalTime.of(14, 0)))
        assertNull(PracticeCard.pick(plan.copy(fridays = mapOf(fri.toEpochDay() to listOf("", "", ""))), fri, LocalTime.of(14, 0)))
    }

    @Test fun daysOfExcusePauseFastAndDuha() {
        val mon = day(DayOfWeek.MONDAY)
        assertNull(PracticeCard.pick(plan.copy(excusedSince = mon.toEpochDay() - 2), mon, LocalTime.of(9, 0)))
    }
}
