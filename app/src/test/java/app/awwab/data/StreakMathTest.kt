package app.awwab.data

import org.junit.Assert.assertEquals
import org.junit.Test

class StreakMathTest {
    private fun stats(start: Long, today: Long, vararg slips: Long) =
        StreakMath.stats(Progress(startDay = start, slipDays = slips.toSet()), today)

    @Test fun firstDayIsDayOne() = assertEquals(JourneyStats(1, 1, 1), stats(100, 100))
    @Test fun countsCleanRun() = assertEquals(JourneyStats(10, 10, 10), stats(100, 109))

    @Test
    fun slipTodayMeansZeroButKeepsEverythingBuilt() {
        // Days 100..109 clean (10), slip on 110.
        assertEquals(JourneyStats(0, 10, 10), stats(100, 110, 110))
    }

    @Test
    fun newRunStartsTheDayAfterASlip() {
        assertEquals(JourneyStats(3, 10, 13), stats(100, 113, 110))
    }

    @Test
    fun bestStreakCanBeAnEarlierRun() {
        // 100..104 clean (5), slip 105, 106..107 clean (2).
        assertEquals(JourneyStats(2, 5, 7), stats(100, 107, 105))
    }

    @Test
    fun ignoresSlipsOutsideTheJourney() = assertEquals(JourneyStats(5, 5, 5), stats(100, 104, 50, 200))

    @Test
    fun clockBeforeStartShowsNothing() = assertEquals(JourneyStats(0, 0, 0), stats(100, 99))
}
