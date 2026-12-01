package app.awwab.journal

import java.time.Instant
import java.time.ZoneId

/** Plain counts from the journal for the charts in the journey tab. Pure, so it is tested on the JVM. */
object JournalStats {
    /** Urges and slips by hour of the day (24 slots). */
    fun hourHistogram(entries: List<Entry>, zone: ZoneId): IntArray {
        val out = IntArray(24)
        entries.forEach { e ->
            if (e is UrgeEntry || e is SlipEntry) out[Instant.ofEpochMilli(e.time).atZone(zone).hour]++
        }
        return out
    }

    /** Each value's count among urges and slips, biggest first. [UNKNOWN] triggers are left out. */
    fun triggers(entries: List<Entry>): List<Pair<Trigger, Int>> =
        (entries.filterIsInstance<UrgeEntry>().mapNotNull { it.trigger } + entries.filterIsInstance<SlipEntry>().mapNotNull { it.trigger })
            .filter { it != Trigger.UNKNOWN }.counts()

    fun places(entries: List<Entry>): List<Pair<Place, Int>> =
        (entries.filterIsInstance<UrgeEntry>().mapNotNull { it.place } + entries.filterIsInstance<SlipEntry>().mapNotNull { it.place }).counts()

    fun feelings(entries: List<Entry>): List<Pair<Feeling, Int>> =
        (entries.filterIsInstance<UrgeEntry>().flatMap { it.feelings } + entries.filterIsInstance<SlipEntry>().flatMap { it.feelings }).counts()

    /** Average minutes between the first step and the slip, from slips where it was given. */
    fun averageLeadMinutes(entries: List<Entry>): Int? =
        entries.filterIsInstance<SlipEntry>().mapNotNull { it.leadMinutes }.takeIf { it.isNotEmpty() }?.average()?.toInt()

    private fun <T> List<T>.counts(): List<Pair<T, Int>> =
        groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value }

    /** One day of risky-app use. */
    data class UsageDay(val day: Long, val minutes: Int, val nightMinutes: Int)

    /** The last [days] days ending on [today], oldest first; days without data are zero. Minutes round up. */
    fun usageByDay(entries: List<Entry>, risky: Set<String>, today: Long, days: Int = 7): List<UsageDay> {
        val rows = entries.filterIsInstance<UsageEntry>().filter { it.pkg in risky && it.day in (today - days + 1)..today }
        fun mins(ms: Long) = ((ms + 59_999) / 60_000).toInt()
        return ((today - days + 1)..today).map { d ->
            val r = rows.filter { it.day == d }.groupBy { it.pkg }.map { it.value.last() }
            UsageDay(d, mins(r.sumOf { it.ms }), mins(r.sumOf { it.nightMs }))
        }
    }

    data class AppUsage(val pkg: String, val ms: Long, val opens: Int)

    /** One day's use per app, most used first. */
    fun appsOn(entries: List<Entry>, risky: Set<String>, day: Long): List<AppUsage> =
        entries.filterIsInstance<UsageEntry>().filter { it.day == day && it.pkg in risky }
            .groupBy { it.pkg }.map { (p, l) -> l.last().let { AppUsage(p, it.ms, it.opens) } }.sortedByDescending { it.ms }
}
