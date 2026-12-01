package app.awwab.badges

import app.awwab.data.JourneyStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BadgesTest {
    private fun inputs(best: Int = 0, current: Int = best, total: Int = best, slipped: Boolean = false) =
        BadgeInputs(stats = JourneyStats(current, best, total), hasSlipped = slipped)

    @Test fun nothingEarnedAtTheStart() = assertTrue(Badges.earned(BadgeInputs()).isEmpty())

    @Test fun idsAreUnique() = assertEquals(Badges.all.size, Badges.all.map { it.id }.toSet().size)

    @Test
    fun streakLadderKeepsGoingPastForty() {
        val e = Badges.earned(inputs(best = 400))
        assertTrue("streak_40" in e && "streak_90" in e && "streak_365" in e)
        assertFalse("streak_500" in e)
        assertTrue("streak_1000" in Badges.earned(inputs(best = 1000)))
    }

    @Test
    fun aSlipNeverTakesAStreakBadgeAway() {
        // Best streak is what counts, so the current run dropping to 0 changes nothing.
        assertTrue("streak_30" in Badges.earned(inputs(best = 30, current = 0, total = 30, slipped = true)))
    }

    @Test
    fun comebackNeedsASlipAndThreeCleanDaysAfterIt() {
        assertFalse("comeback" in Badges.earned(inputs(best = 10, current = 10)))
        assertFalse("comeback" in Badges.earned(inputs(best = 10, current = 2, slipped = true)))
        assertTrue("comeback" in Badges.earned(inputs(best = 10, current = 3, slipped = true)))
    }

    @Test
    fun countersEarnTheirOwnBadges() {
        val e = Badges.earned(BadgeInputs(resisted = 10, palms = 33, journeyDone = 7, fastsDone = 1, protectionOn = true))
        assertTrue(listOf("resisted_1", "resisted_10", "palms_1", "palms_33", "journey_1", "journey_7", "fast_1", "protection_on").all { it in e })
        assertFalse("resisted_50" in e)
    }

    @Test
    fun mostImportantFirst() {
        val order = Badges.byImportance(listOf("streak_1", "streak_90", "palms_1", "streak_365")).map { it.id }
        assertEquals(listOf("streak_365", "streak_90", "streak_1", "palms_1"), order)
    }

    @Test
    fun nextInPicksTheClosest() {
        val i = inputs(best = 20)
        val next = Badges.nextIn(BadgeCategory.STREAK, i, Badges.earned(i))
        assertEquals("streak_30", next?.id)
    }
}
