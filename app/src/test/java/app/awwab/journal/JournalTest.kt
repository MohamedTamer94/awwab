package app.awwab.journal

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDateTime
import java.time.ZoneId

class JournalTest {
    @get:Rule val tmp = TemporaryFolder()
    private val zone = ZoneId.of("Africa/Cairo")
    private fun at(day: Int, hour: Int) = LocalDateTime.of(2026, 11, day, hour, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun codecRoundTripsEveryKind() {
        val entries = listOf(
            UrgeEntry(1, 8, 3, setOf(Feeling.LONELY, Feeling.TIRED), Place.BED, Trigger.FEED, UrgeOutcome.PASSED),
            UrgeEntry(2, 5),
            UrgeEntry(7, 9, 4, setOf(Feeling.HUNGRY, Feeling.ANXIOUS), Place.DESK, Trigger.THOUGHT, UrgeOutcome.PASSED, Helper.PRAY),
            SlipEntry(3, Place.ALONE_ROOM, Trigger.IMAGE, setOf(Feeling.BORED), 45),
            CheckInEntry(4, 20000, CheckInKind.MORNING, intention = "سأحفظ\tبصري\nاليوم"),
            CheckInEntry(5, 20000, CheckInKind.NIGHT, mood = 4, kept = Kept.PARTLY),
            UsageEntry(6, 20000, "com.instagram.android", 12, 3_600_000, 1_200_000),
        )
        entries.forEach { assertEquals(it, JournalCodec.decode(JournalCodec.encode(it))) }
    }

    @Test
    fun olderUrgeLinesWithoutHelperStillDecode() {
        val old = "U\t1\t8\t3\tLONELY\tBED\tFEED\tPASSED"
        assertEquals(UrgeEntry(1, 8, 3, setOf(Feeling.LONELY), Place.BED, Trigger.FEED, UrgeOutcome.PASSED), JournalCodec.decode(old))
        assertEquals(UrgeEntry(1, 8), JournalCodec.decode("U\t1\t8\t\t\t\t\tLEFT\tNOT_A_HELPER"))
    }

    @Test
    fun brokenLinesAreSkipped() {
        assertNull(JournalCodec.decode("U\tnot-a-number"))
        assertNull(JournalCodec.decode("Z\t1"))
    }

    @Test
    fun repositoryPersistsAndUpserts() = runTest {
        val f = tmp.newFile("j.txt")
        val r = JournalRepository(f)
        r.add(UrgeEntry(10, 7))
        r.upsertLast(UrgeEntry(10, 7, 2, outcome = UrgeOutcome.PASSED)) { it is UrgeEntry && it.time == 10L }
        r.add(SlipEntry(20))
        val again = JournalRepository(f).also { it.load() }
        assertEquals(listOf(UrgeEntry(10, 7, 2, outcome = UrgeOutcome.PASSED), SlipEntry(20)), again.entries.value)
    }

    @Test
    fun peakHoursWrapsMidnight() {
        val times = listOf(at(1, 23), at(2, 0), at(3, 1), at(4, 0), at(5, 15))
        val p = InsightEngine.peakHours(times, zone)!!
        assertEquals(80, p.percent)
        assertTrue("window should cover 23..01, was ${p.fromHour}", p.fromHour in listOf(22, 23))
    }

    @Test
    fun noPatternFromTooFewOrScatteredEvents() {
        assertNull(InsightEngine.peakHours(listOf(at(1, 23), at(2, 0)), zone))
        assertNull(InsightEngine.peakHours((0 until 8).map { at(1 + it, it * 3) }, zone))
    }

    @Test
    fun findsPlaceFeelingTriggerAndRoutineEffect() {
        val urges = (1..5).map {
            UrgeEntry(at(it, 23), 8, 3, setOf(Feeling.LONELY), Place.BED, Trigger.FEED, if (it == 5) UrgeOutcome.SLIPPED else UrgeOutcome.PASSED)
        }
        val ins = InsightEngine.compute(urges, zone, now = at(10, 12))
        assertTrue(Insight.TopPlace(Place.BED, 100) in ins)
        assertTrue(Insight.TopFeeling(Feeling.LONELY, 100) in ins)
        assertTrue(Insight.TopTrigger(Trigger.FEED, 100) in ins)
        assertTrue(Insight.RoutineWorks(4, 5, 5.0) in ins)
    }

    @Test
    fun nightUsageAveragesLastWeek() {
        val today = java.time.LocalDate.of(2026, 11, 10).toEpochDay()
        val usage = (1..4).map { UsageEntry(0, today - it, "x", 3, 0, 20 * 60_000L) }
        val ins = InsightEngine.compute(usage, zone, now = at(10, 12))
        assertTrue(Insight.NightUsage(20, 4) in ins)
    }
}
