package app.awwab.sleep

import org.junit.Assert.assertEquals
import org.junit.Test

class UsageTrackerTest {
    private val min = 60_000L
    private val risky = setOf("insta")
    // Day = minute / 1440; "night" = first 6 hours of each day.
    private val t = UsageTracker(dayOf = { it / (1440 * min) }, inSleepWindow = { (it % (1440 * min)) < 6 * 60 * min })

    @Test
    fun countsOpensAndTimeForRiskyAppsOnly() {
        t.onForeground("insta", 10 * min, risky)
        t.onForeground("launcher", 25 * min, risky)
        t.onForeground("whatsapp", 30 * min, risky)
        t.onForeground("insta", 40 * min, risky)
        t.pause(45 * min, risky)
        val today = t.todayFor(0)
        assertEquals(setOf("insta"), today.keys)
        assertEquals(2, today["insta"]!!.opens)
        assertEquals(20 * min, today["insta"]!!.ms)
        assertEquals(20 * min, today["insta"]!!.nightMs)
    }

    @Test
    fun repeatedEventsForSameAppDoNotCountAsNewOpens() {
        t.onForeground("insta", 0, risky)
        t.onForeground("insta", min, risky)
        assertEquals(1, t.todayFor(0)["insta"]!!.opens)
    }

    @Test
    fun daytimeUseIsNotNight() {
        t.onForeground("insta", 12 * 60 * min, risky)
        t.pause(12 * 60 * min + 5 * min, risky)
        assertEquals(0L, t.todayFor(0)["insta"]!!.nightMs)
    }
}
