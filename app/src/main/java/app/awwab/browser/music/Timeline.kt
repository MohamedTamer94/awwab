package app.awwab.browser.music

/** Merged half-open intervals [start, end) of sample positions. Gaps up to [join] samples are joined. */
class Ranges(private val join: Long = 0) {
    private val starts = ArrayList<Long>()
    private val ends = ArrayList<Long>()

    val isEmpty get() = starts.isEmpty()

    fun add(s: Long, e: Long) {
        if (e <= s) return
        var ns = s; var ne = e
        var i = 0
        while (i < starts.size && ends[i] + join < ns) i++
        while (i < starts.size && starts[i] <= ne + join) {
            ns = minOf(ns, starts[i]); ne = maxOf(ne, ends[i])
            starts.removeAt(i); ends.removeAt(i)
        }
        starts.add(i, ns); ends.add(i, ne)
    }

    fun clear() { starts.clear(); ends.clear() }

    fun remove(s: Long, e: Long) {
        var i = 0
        while (i < starts.size) {
            val a = starts[i]; val b = ends[i]
            if (b <= s || a >= e) { i++; continue }
            starts.removeAt(i); ends.removeAt(i)
            if (b > e) { starts.add(i, e); ends.add(i, b) }
            if (a < s) { starts.add(i, a); ends.add(i, s); i++ }
        }
    }

    /** The end of the range holding [p], or null when [p] isn't covered. */
    fun endAt(p: Long): Long? { for (i in starts.indices) if (p >= starts[i] && p < ends[i]) return ends[i]; return null }
    fun startAt(p: Long): Long? { for (i in starts.indices) if (p >= starts[i] && p < ends[i]) return starts[i]; return null }
    /** The first range start after [p], or null. */
    fun nextStart(p: Long): Long? = starts.firstOrNull { it > p }
    fun contains(p: Long) = endAt(p) != null
    fun list() = starts.indices.map { starts[it] to ends[it] }
}

/**
 * Decoded mono audio at 48 kHz, keyed by presentation time in samples, stored in 1-second pages of 16-bit samples
 * (half the memory of floats; inaudible for this use). Only what's near the playhead is kept.
 */
class Timeline {
    private val pages = HashMap<Long, ShortArray>()
    val covered = Ranges(join = 96) // decoders' rounding leaves gaps of a sample or two

    fun write(pos: Long, x: FloatArray) {
        var i = 0
        while (i < x.size) {
            val p = pos + i
            val page = Math.floorDiv(p, PAGE)
            val off = (p - page * PAGE).toInt()
            val arr = pages.getOrPut(page) { ShortArray(PAGE.toInt()) }
            val n = minOf(x.size - i, PAGE.toInt() - off)
            for (k in 0 until n) arr[off + k] = (x[i + k].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            i += n
        }
        covered.add(pos, pos + x.size)
    }

    /** [len] samples from [pos]; silence where nothing was decoded. */
    fun read(pos: Long, len: Int): FloatArray {
        val out = FloatArray(len)
        var i = 0
        while (i < len) {
            val p = pos + i
            val page = Math.floorDiv(p, PAGE)
            val off = (p - page * PAGE).toInt()
            val n = minOf(len - i, PAGE.toInt() - off)
            pages[page]?.let { arr -> for (k in 0 until n) out[i + k] = arr[off + k] / 32768f }
            i += n
        }
        return out
    }

    /** Forgets everything outside [from, to). */
    fun keepOnly(from: Long, to: Long) {
        pages.keys.removeAll { (it + 1) * PAGE <= from || it * PAGE >= to }
        covered.remove(Long.MIN_VALUE / 4, from)
        covered.remove(to, Long.MAX_VALUE / 4)
    }

    fun clear() { pages.clear(); covered.remove(Long.MIN_VALUE / 4, Long.MAX_VALUE / 4) }

    companion object { const val PAGE = 48_000L }
}
