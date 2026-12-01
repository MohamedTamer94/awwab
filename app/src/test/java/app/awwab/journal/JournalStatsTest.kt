package app.awwab.journal

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneOffset

class JournalStatsTest {
    private val hour = 3_600_000L

    @Test
    fun hourHistogramCountsUrgesAndSlipsOnly() {
        val e = listOf(
            UrgeEntry(23 * hour, 5), SlipEntry(23 * hour + 5), UrgeEntry(2 * hour, 4),
            CheckInEntry(9 * hour, 0, CheckInKind.MORNING),
        )
        val h = JournalStats.hourHistogram(e, ZoneOffset.UTC)
        assertEquals(2, h[23]); assertEquals(1, h[2]); assertEquals(0, h[9])
    }

    @Test
    fun triggersSkipUnknownAndSortByCount() {
        val e = listOf(
            UrgeEntry(0, 5, trigger = Trigger.FEED), SlipEntry(1, trigger = Trigger.FEED),
            SlipEntry(2, trigger = Trigger.UNKNOWN), UrgeEntry(3, 5, trigger = Trigger.IMAGE),
        )
        assertEquals(listOf(Trigger.FEED to 2, Trigger.IMAGE to 1), JournalStats.triggers(e))
    }

    @Test
    fun usageByDayFillsGapsAndRoundsUp() {
        val min = 60_000L
        val e = listOf(
            UsageEntry(0, 10, "a", 1, 25_000, 0), UsageEntry(0, 10, "a", 2, 30 * min, 10 * min), // upserted: last wins
            UsageEntry(0, 12, "b", 1, 5 * min, 0), UsageEntry(0, 12, "x", 1, 99 * min, 0),
        )
        val u = JournalStats.usageByDay(e, setOf("a", "b"), today = 12, days = 3)
        assertEquals(listOf(10L, 11L, 12L), u.map { it.day })
        assertEquals(listOf(30, 0, 5), u.map { it.minutes })
        assertEquals(10, u[0].nightMinutes)
    }

    @Test
    fun averageLead() {
        assertEquals(20, JournalStats.averageLeadMinutes(listOf(SlipEntry(0, leadMinutes = 10), SlipEntry(1, leadMinutes = 30), SlipEntry(2))))
    }
}
