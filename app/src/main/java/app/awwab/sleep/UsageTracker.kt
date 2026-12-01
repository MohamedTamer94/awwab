package app.awwab.sleep

/**
 * Turns "this app is now in front" events into time spent per risky app.
 * Pure logic (the guard feeds it), so it is unit-tested.
 */
class UsageTracker(
    private val dayOf: (Long) -> Long,
    private val inSleepWindow: (Long) -> Boolean,
    /** Earlier totals for a (day, package), e.g. saved before the process restarted. */
    private val seed: (Long, String) -> Totals? = { _, _ -> null },
) {

    data class Totals(var opens: Int = 0, var ms: Long = 0, var nightMs: Long = 0)

    /** (day, package) → totals. */
    val totals = mutableMapOf<Pair<Long, String>, Totals>()

    private var current: String? = null
    private var since = 0L

    /** Call whenever the foreground app changes. [risky] is the person's current list. */
    fun onForeground(pkg: String, now: Long, risky: Set<String>) {
        if (pkg == current) return
        closeCurrent(now, risky)
        current = pkg
        since = now
        if (pkg in risky) totals(dayOf(now), pkg).opens++
    }

    /** Ends the running session, e.g. when the screen turns off. */
    fun pause(now: Long, risky: Set<String>) {
        closeCurrent(now, risky)
        current = null
    }

    private fun closeCurrent(now: Long, risky: Set<String>) {
        val pkg = current ?: return
        if (pkg !in risky) return
        // Ignore absurd spans (missed events); cap one session at 3 hours.
        val ms = (now - since).coerceIn(0, 3 * 60 * 60 * 1000L)
        val t = totals(dayOf(since), pkg)
        t.ms += ms
        if (inSleepWindow(since)) t.nightMs += ms
    }

    private fun totals(day: Long, pkg: String) = totals.getOrPut(day to pkg) { seed(day, pkg) ?: Totals() }

    /** The app currently in front, if any. */
    val foreground: String? get() = current

    fun todayFor(day: Long): Map<String, Totals> = totals.filterKeys { it.first == day }.mapKeys { it.key.second }
}
