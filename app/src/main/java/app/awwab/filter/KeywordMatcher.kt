package app.awwab.filter

/**
 * Checks typed text (search fields, address bars) against keyword lists in Arabic, English and
 * Franco-Arab. Pure Kotlin, so it is unit-tested. Nothing is stored: text is checked and dropped.
 *
 * - strong: matched inside the "compact" form (letters only, leetspeak undone), so "p.o.r.n" and
 *   "p0rn" are caught.
 * - words: whole words only, so "كس" doesn't hit "كسر" and "sex" doesn't hit "sextant".
 * - phrases: multi-word, on word boundaries.
 * - help: if any appear, nothing is blocked. Searching for a way out must never be punished.
 */
class KeywordMatcher(
    strong: Collection<String>,
    words: Collection<String>,
    phrases: Collection<String>,
    help: Collection<String>,
) {
    private val strong = strong.map { compact(normalize(it)) }.filter { it.isNotEmpty() }.toSet()
    private val words = words.map(::normalize).filter { it.isNotEmpty() }.toSet()
    private val phrases = phrases.map { " " + tokens(normalize(it)).joinToString(" ") + " " }.toSet()
    private val help = help.map(::normalize).filter { it.isNotEmpty() }.toSet()

    /**
     * Returns true when [text] should be blocked.
     * [complete] = false while the person is still typing: the last word may be unfinished, so it
     * is only checked against the strong list.
     */
    fun matches(text: String, complete: Boolean = true): Boolean {
        // A space or punctuation after the last word means that word is finished.
        val done = complete || text.lastOrNull()?.let { !it.isLetterOrDigit() } == true
        val n = normalize(text)
        if (n.isBlank()) return false
        val toks = tokens(n)
        val joined = " " + toks.joinToString(" ") + " "
        if (help.any { h -> if (h.contains(' ')) joined.contains(" $h ") else h in toks || toks.any { it.startsWith(h) && h.length >= 4 } }) return false

        if (strong.any { compact(n).contains(it) }) return true
        val checked = if (done || toks.isEmpty()) toks else toks.dropLast(1)
        if (checked.any { it in words || leet(it) in words }) return true
        if (phrases.any { joined.contains(it) }) {
            // A phrase ending in the unfinished last word only counts once typing is complete.
            return done || phrases.any { (" " + checked.joinToString(" ") + " ").contains(it) }
        }
        return false
    }

    companion object {
        private val DIACRITICS = Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")

        fun normalize(s: String): String = s.lowercase()
            .replace(DIACRITICS, "")
            .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ٱ', 'ا')
            .replace('ة', 'ه').replace('ى', 'ي').replace('ؤ', 'و').replace('ئ', 'ي')
            .replace(Regex("[٠-٩]")) { (it.value[0] - '٠').toString() }

        /** Words: runs of letters or digits (digits stay: Franco-Arab uses 2, 3, 7 as letters). */
        fun tokens(s: String): List<String> = Regex("[\\p{L}\\p{N}]+").findAll(s).map { it.value }.toList()

        /** Undo common leetspeak for English words: p0rn, s3x, 5ex. */
        fun leet(s: String): String = s.map {
            when (it) { '0' -> 'o'; '1' -> 'i'; '3' -> 'e'; '4' -> 'a'; '5' -> 's'; '7' -> 't'; '@' -> 'a'; '$' -> 's'; else -> it }
        }.joinToString("")

        /** Letters only, leetspeak undone: "p.o.r.n" / "p0 rn" → "porn". */
        fun compact(s: String): String = leet(s).filter { it.isLetter() }

        fun parseList(text: String): List<String> =
            text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toList()
    }
}
