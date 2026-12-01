package app.awwab.journal

import java.time.Instant
import java.time.ZoneId

/**
 * Patterns found in the person's own journal, computed on the phone. Each insight needs a minimum
 * amount of data so it never claims a pattern from one or two events.
 */
sealed interface Insight {
    /** Most urges and slips fall in [fromHour]..[toHour) (wrapping past midnight). */
    data class PeakHours(val fromHour: Int, val toHour: Int, val percent: Int) : Insight
    data class TopPlace(val place: Place, val percent: Int) : Insight
    data class TopFeeling(val feeling: Feeling, val percent: Int) : Insight
    data class TopTrigger(val trigger: Trigger, val percent: Int) : Insight
    /** The urge routine worked [passed] of [total] times; intensity fell by [avgDrop] points on average. */
    data class RoutineWorks(val passed: Int, val total: Int, val avgDrop: Double) : Insight
    /** Average daily minutes in risky apps inside the sleep window, over the last week. */
    data class NightUsage(val avgMinutes: Int, val days: Int) : Insight
    /** Nights after a kept morning intention were clean [percentClean]% of the time vs [percentOther]%. */
    data class IntentionHelps(val percentClean: Int, val percentOther: Int) : Insight
}

object InsightEngine {
    const val MIN_EVENTS = 4
    private const val WINDOW_HOURS = 4

    fun compute(entries: List<Entry>, zone: ZoneId, now: Long = System.currentTimeMillis()): List<Insight> {
        val urges = entries.filterIsInstance<UrgeEntry>()
        val slips = entries.filterIsInstance<SlipEntry>()
        val out = mutableListOf<Insight>()

        // Every moment of weakness, urge or slip, for time / place / feeling / trigger patterns.
        val times = urges.map { it.time } + slips.map { it.time }
        peakHours(times, zone)?.let(out::add)

        val places = urges.mapNotNull { it.place } + slips.mapNotNull { it.place }
        top(places)?.let { (v, p) -> out += Insight.TopPlace(v, p) }
        val feelings = urges.flatMap { it.feelings } + slips.flatMap { it.feelings }
        val withFeelings = urges.count { it.feelings.isNotEmpty() } + slips.count { it.feelings.isNotEmpty() }
        if (withFeelings >= MIN_EVENTS) {
            feelings.groupingBy { it }.eachCount().maxByOrNull { it.value }?.let { (f, n) ->
                val pct = n * 100 / withFeelings
                if (pct >= 40) out += Insight.TopFeeling(f, pct)
            }
        }
        val triggers = (urges.mapNotNull { it.trigger } + slips.mapNotNull { it.trigger }).filter { it != Trigger.UNKNOWN }
        top(triggers)?.let { (v, p) -> out += Insight.TopTrigger(v, p) }

        val finished = urges.filter { it.outcome != UrgeOutcome.LEFT }
        if (finished.size >= MIN_EVENTS) {
            val drops = finished.mapNotNull { u -> u.endIntensity?.let { u.startIntensity - it } }
            out += Insight.RoutineWorks(
                passed = finished.count { it.outcome == UrgeOutcome.PASSED },
                total = finished.size,
                avgDrop = if (drops.isEmpty()) 0.0 else drops.average(),
            )
        }

        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()
        val week = entries.filterIsInstance<UsageEntry>().filter { it.day in (today - 7) until today }
        val nightByDay = week.groupBy { it.day }.mapValues { (_, l) -> l.sumOf { it.nightMs } }
        if (nightByDay.size >= 3) {
            val avg = (nightByDay.values.average() / 60_000).toInt()
            if (avg >= 5) out += Insight.NightUsage(avg, nightByDay.size)
        }

        intentionHelps(entries, slips, zone)?.let(out::add)
        return out
    }

    /** The [WINDOW_HOURS]-hour window (any start hour, wrapping midnight) holding the most events. */
    internal fun peakHours(times: List<Long>, zone: ZoneId): Insight.PeakHours? {
        if (times.size < MIN_EVENTS) return null
        val hours = times.map { Instant.ofEpochMilli(it).atZone(zone).hour }
        val counts = IntArray(24).also { c -> hours.forEach { c[it]++ } }
        var bestStart = 0
        var best = -1
        for (start in 0 until 24) {
            val n = (0 until WINDOW_HOURS).sumOf { counts[(start + it) % 24] }
            if (n > best) { best = n; bestStart = start }
        }
        val pct = best * 100 / times.size
        // 4 of 24 hours is ~17% by chance; only speak up when it's clearly concentrated.
        return if (pct >= 50) Insight.PeakHours(bestStart, (bestStart + WINDOW_HOURS) % 24, pct) else null
    }

    private fun <T> top(values: List<T>): Pair<T, Int>? {
        if (values.size < MIN_EVENTS) return null
        val (v, n) = values.groupingBy { it }.eachCount().maxByOrNull { it.value } ?: return null
        val pct = n * 100 / values.size
        return if (pct >= 40) v to pct else null
    }

    private fun intentionHelps(entries: List<Entry>, slips: List<SlipEntry>, zone: ZoneId): Insight.IntentionHelps? {
        val nights = entries.filterIsInstance<CheckInEntry>().filter { it.kind == CheckInKind.NIGHT && it.kept != null }
        if (nights.size < 7) return null
        val slipDays = slips.map { Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate().toEpochDay() }.toSet()
        val (kept, other) = nights.partition { it.kept == Kept.YES }
        if (kept.size < 3 || other.size < 3) return null
        fun cleanPct(l: List<CheckInEntry>) = l.count { it.day !in slipDays } * 100 / l.size
        val a = cleanPct(kept)
        val b = cleanPct(other)
        return if (a - b >= 15) Insight.IntentionHelps(a, b) else null
    }
}
