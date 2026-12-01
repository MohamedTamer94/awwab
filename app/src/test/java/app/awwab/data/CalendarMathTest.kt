package app.awwab.data

import app.awwab.journey.JourneyState
import app.awwab.practice.PracticeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class CalendarMathTest {
    private fun index(
        start: Long, today: Long, slips: Set<Long> = emptySet(), practice: PracticeState = PracticeState(),
        journey: JourneyState = JourneyState(),
    ) = CalendarIndex(Progress(startDay = start, slipDays = slips), practice, journey, emptyList(), today, ZoneOffset.UTC)

    @Test
    fun cleanFromStartToToday() {
        val c = index(100, 105)
        assertFalse(c.marks(99).clean)
        assertTrue(c.marks(100).clean && c.marks(105).clean)
        assertTrue(c.marks(106).future && !c.marks(106).clean)
    }

    @Test
    fun slipDayIsNotCleanButTheRestIs() {
        val c = index(100, 105, slips = setOf(102))
        assertTrue(c.marks(102).slip && !c.marks(102).clean)
        assertTrue(c.marks(103).clean)
    }

    @Test
    fun fastsAndDuhaAndJourneyAreMarked() {
        val c = index(
            100, 110,
            practice = PracticeState(fasts = mapOf(104L to true), duhaDays = setOf(105L)),
            journey = JourneyState(done = mapOf(1 to 106L)),
        )
        assertTrue(c.marks(104).fasted)
        assertTrue(c.marks(105).duha)
        assertEquals(1, c.marks(106).journeyStep)
        assertNull(c.marks(107).journeyStep)
        assertEquals(1, c.marks(104).extras)
    }

    @Test
    fun plannedFastShowsOnlyWhenNotAnswered() {
        // Find a Monday outside Ramadan and plan Monday fasts.
        var d = LocalDate.of(2026, 7, 6)
        while (d.dayOfWeek != java.time.DayOfWeek.MONDAY) d = d.plusDays(1)
        val day = d.toEpochDay()
        val plan = PracticeState(fastMonThu = true)
        assertTrue(index(day - 10, day + 10, practice = plan).marks(day).fastPlanned)
        val answered = plan.copy(fasts = mapOf(day to true))
        assertFalse(index(day - 10, day + 10, practice = answered).marks(day).fastPlanned)
    }

    @Test
    fun monthGridStartsOnSaturdayAndIsFullWeeks() {
        val grid = CalendarIndex.monthGrid(YearMonth.of(2026, 11)) // 1 Nov 2026 is a Sunday
        assertTrue(grid.all { it.size == 7 })
        assertNull(grid[0][0]) // Saturday 31 Oct is outside the month
        assertEquals(LocalDate.of(2026, 11, 1), grid[0][1])
        assertEquals(30, grid.flatten().filterNotNull().size)
    }
}

class StreakDayTest {
    private fun idx(start: Long, today: Long, vararg slips: Long) =
        CalendarIndex(Progress(startDay = start, slipDays = slips.toSet()), PracticeState(), JourneyState(), emptyList(), today, ZoneOffset.UTC)

    @Test
    fun streakDayCountsFromStartAndRestartsAfterASlip() {
        val c = idx(100, 110, 103)
        assertEquals(1, c.marks(100).streakDay)
        assertEquals(3, c.marks(102).streakDay)
        assertEquals(0, c.marks(103).streakDay) // the slip day
        assertEquals(1, c.marks(104).streakDay)
        assertEquals(7, c.marks(110).streakDay)
    }

    @Test fun futureAndPreStartDaysHaveNoStreak() {
        val c = idx(100, 105)
        assertEquals(0, c.marks(99).streakDay)
        assertEquals(0, c.marks(106).streakDay)
    }
}
