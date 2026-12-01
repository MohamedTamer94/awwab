package app.awwab.data

import app.awwab.journal.CheckInEntry
import app.awwab.journal.Entry
import app.awwab.journal.UrgeEntry
import app.awwab.journal.UrgeOutcome
import app.awwab.journey.JourneyState
import app.awwab.practice.PracticeMath
import app.awwab.practice.PracticeState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What the app knows about one day, for the calendar. */
data class DayMarks(
    val day: Long,
    val clean: Boolean = false,
    val slip: Boolean = false,
    /** Fasted (marked in the app). */
    val fasted: Boolean = false,
    /** A fast day in the plan that is still to come or unanswered. */
    val fastPlanned: Boolean = false,
    val duha: Boolean = false,
    /** The step of «أربعون يومًا» finished on this day. */
    val journeyStep: Int? = null,
    val checkIn: Boolean = false,
    /** Urges left for Allah or passed calmly on this day. */
    val urgesHeld: Int = 0,
    val future: Boolean = false,
    /** Day number within the current clean run (1 on its first day); 0 when the day is not clean. */
    val streakDay: Int = 0,
) {
    /** Anything beyond clean/slip worth a small dot. */
    val extras: Int get() = listOf(fasted, duha, journeyStep != null, checkIn, urgesHeld > 0).count { it }
    val hasAnything: Boolean get() = clean || slip || extras > 0 || fastPlanned
}

/** Built once per change of data; asking for a day is then a few set lookups. */
class CalendarIndex(
    private val progress: Progress,
    private val practice: PracticeState,
    journey: JourneyState,
    entries: List<Entry>,
    private val today: Long,
    private val zone: ZoneId,
) {
    private fun dayOf(time: Long) = Instant.ofEpochMilli(time).atZone(zone).toLocalDate().toEpochDay()

    private val journeyDays: Map<Long, Int> = journey.done.entries.associate { (n, d) -> d to n }
    private val checkIns: Set<Long> = entries.filterIsInstance<CheckInEntry>().map { it.day }.toSet()
    private val urges: Map<Long, Int> = entries.filterIsInstance<UrgeEntry>()
        .filter { it.outcome != UrgeOutcome.SLIPPED }.groupingBy { dayOf(it.time) }.eachCount()

    private val slipsSorted = progress.slipDays.sorted()

    fun marks(day: Long): DayMarks {
        val start = progress.startDay ?: today
        val future = day > today
        val slip = day in progress.slipDays
        val fasted = practice.fasts[day] == true
        val planned = !fasted && practice.fasts[day] == null && !PracticeMath.excused(practice, day) &&
            PracticeMath.fastReason(practice, LocalDate.ofEpochDay(day)) != null && day >= start
        return DayMarks(
            day = day,
            clean = !future && day >= start && !slip,
            slip = slip && !future,
            fasted = fasted,
            fastPlanned = planned,
            duha = day in practice.duhaDays,
            journeyStep = journeyDays[day],
            checkIn = day in checkIns,
            urgesHeld = urges[day] ?: 0,
            future = future,
            streakDay = if (!future && day >= start && !slip) (day - maxOf(start, (slipsSorted.lastOrNull { it < day } ?: Long.MIN_VALUE / 2) + 1) + 1).toInt() else 0,
        )
    }

    /** Weeks (Saturday first, as in Arabic calendars) covering [month], padded with nulls outside it. */
    companion object {
        fun monthGrid(month: java.time.YearMonth): List<List<LocalDate?>> {
            val first = month.atDay(1)
            // Saturday = 0 ... Friday = 6
            val lead = (first.dayOfWeek.value % 7 + 1) % 7
            val cells = List(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
            return cells.chunked(7).map { w -> w + List(7 - w.size) { null } }
        }
    }
}
