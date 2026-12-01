package app.awwab.journal

/**
 * One entry per line, tab-separated. Plain text on purpose: no library, easy to read and to
 * export later, and works in unit tests. Unknown or broken lines are skipped, never fatal.
 */
object JournalCodec {
    fun encode(e: Entry): String = when (e) {
        is UrgeEntry -> listOf("U", e.time, e.startIntensity, e.endIntensity, set(e.feelings), e.place, e.trigger, e.outcome, e.helper)
        is SlipEntry -> listOf("S", e.time, e.place, e.trigger, set(e.feelings), e.leadMinutes)
        is CheckInEntry -> listOf("C", e.time, e.day, e.kind, e.intention, e.mood, e.kept)
        is UsageEntry -> listOf("A", e.time, e.day, e.pkg, e.opens, e.ms, e.nightMs)
    }.joinToString("\t") { escape(it?.toString().orEmpty()) }

    fun decode(line: String): Entry? = runCatching {
        val f = line.split('\t').map(::unescape)
        fun s(i: Int) = f.getOrNull(i)?.takeIf { it.isNotEmpty() }
        when (f[0]) {
            "U" -> UrgeEntry(
                f[1].toLong(), f[2].toInt(), s(3)?.toInt(), feelings(s(4)),
                s(5)?.let(Place::valueOf), s(6)?.let(Trigger::valueOf), UrgeOutcome.valueOf(f[7]),
                // Added later: older lines have no helper column, and an unknown name is dropped, not fatal.
                s(8)?.let { h -> runCatching { Helper.valueOf(h) }.getOrNull() },
            )
            "S" -> SlipEntry(f[1].toLong(), s(2)?.let(Place::valueOf), s(3)?.let(Trigger::valueOf), feelings(s(4)), s(5)?.toInt())
            "C" -> CheckInEntry(f[1].toLong(), f[2].toLong(), CheckInKind.valueOf(f[3]), s(4), s(5)?.toInt(), s(6)?.let(Kept::valueOf))
            "A" -> UsageEntry(f[1].toLong(), f[2].toLong(), f[3], f[4].toInt(), f[5].toLong(), f[6].toLong())
            else -> null
        }
    }.getOrNull()

    private fun set(s: Set<Feeling>) = s.joinToString(",") { it.name }.ifEmpty { null }
    private fun feelings(s: String?) = s?.split(',')?.mapNotNull { runCatching { Feeling.valueOf(it) }.getOrNull() }?.toSet().orEmpty()

    private fun escape(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")
    private fun unescape(s: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                out.append(when (s[i + 1]) { 't' -> '\t'; 'n' -> '\n'; else -> s[i + 1] }); i += 2
            } else { out.append(c); i++ }
        }
        return out.toString()
    }
}
