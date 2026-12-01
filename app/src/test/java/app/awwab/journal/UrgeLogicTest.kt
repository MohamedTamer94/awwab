package app.awwab.journal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrgeLogicTest {

    @Test
    fun strongUrgeMovesBeforeNaming() {
        assertEquals(UrgeStep.MOVE, UrgeLogic.next(UrgeStep.STOP, 9))
        assertEquals(UrgeStep.NAME, UrgeLogic.next(UrgeStep.SURF, 9))
        assertEquals(UrgeStep.TAPE, UrgeLogic.next(UrgeStep.NAME, 9))
        assertEquals(UrgeStep.NAME, UrgeLogic.next(UrgeStep.STOP, 7))
        assertEquals(UrgeStep.TAPE, UrgeLogic.next(UrgeStep.SURF, 7))
    }

    @Test
    fun bothRoundsVisitEveryStepOnceAndEndWithRerate() {
        listOf(3, 9).forEach { start ->
            val round = UrgeLogic.firstRound(start)
            assertEquals(round.toSet().size, round.size)
            assertEquals(UrgeStep.RERATE, round.last())
            assertEquals(UrgeStep.RERATE, UrgeLogic.next(UrgeStep.RERATE, start))
        }
    }

    @Test
    fun passRule() {
        assertTrue(UrgeLogic.passed(7, 3))     // low is enough
        assertTrue(UrgeLogic.passed(9, 5))     // clear fall
        assertTrue(UrgeLogic.passed(5, 4))     // mild and falling
        assertFalse(UrgeLogic.passed(4, 4))    // no change
        assertFalse(UrgeLogic.passed(9, 6))    // still strong
        assertFalse(UrgeLogic.passed(5, 5))
    }

    @Test
    fun nightFollowsTheSleepWindowAcrossMidnight() {
        assertTrue(UrgeLogic.isNight(2 * 60, 23 * 60, 6 * 60))
        assertTrue(UrgeLogic.isNight(23 * 60, 23 * 60, 6 * 60))
        assertFalse(UrgeLogic.isNight(6 * 60, 23 * 60, 6 * 60))
        assertFalse(UrgeLogic.isNight(15 * 60, 23 * 60, 6 * 60))
        assertTrue(UrgeLogic.isNight(13 * 60, 13 * 60, 14 * 60))
    }

    @Test
    fun nightOptionsDropGoingOutAndCalling() {
        val night = UrgeLogic.options(night = true, hasPartner = false)
        assertFalse(Helper.OUT in night)
        assertFalse(Helper.CALL in night)
        assertFalse(Helper.CALL in UrgeLogic.options(night = false, hasPartner = true))
        assertTrue(Helper.CALL in UrgeLogic.options(night = false, hasPartner = false))
    }

    private fun passed(h: Helper?, t: Long = 1) = UrgeEntry(t, 8, 2, outcome = UrgeOutcome.PASSED, helper = h)

    @Test
    fun rankPutsWhatWorkedFirstAndKeepsOrderOtherwise() {
        val opts = listOf(Helper.OUT, Helper.PRAY, Helper.QURAN)
        assertEquals(opts, UrgeLogic.rank(opts, emptyList()))
        val log = listOf(passed(Helper.QURAN), passed(Helper.QURAN), passed(Helper.PRAY),
            UrgeEntry(5, 8, 8, outcome = UrgeOutcome.SLIPPED, helper = Helper.OUT))
        assertEquals(listOf(Helper.QURAN, Helper.PRAY, Helper.OUT), UrgeLogic.rank(opts, log))
    }

    @Test
    fun provenNeedsTwoWins() {
        val opts = listOf(Helper.OUT, Helper.PRAY)
        assertNull(UrgeLogic.proven(opts, listOf(passed(Helper.PRAY))))
        assertEquals(Helper.PRAY, UrgeLogic.proven(opts, listOf(passed(Helper.PRAY), passed(Helper.PRAY), passed(null))))
        // A helper not offered now (night vs day) is not named.
        assertNull(UrgeLogic.proven(opts, listOf(passed(Helper.ADHKAR), passed(Helper.ADHKAR))))
    }

    @Test
    fun followUpSkippedWhenAnotherMomentStarted() {
        assertTrue(UrgeLogic.followUpNeeded(10, listOf(passed(null, 10), SlipEntry(20))))
        assertFalse(UrgeLogic.followUpNeeded(10, listOf(passed(null, 10), UrgeEntry(15, 6))))
    }
}
