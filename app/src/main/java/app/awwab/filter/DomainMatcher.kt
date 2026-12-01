package app.awwab.filter

import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Fast, memory-light domain blocklist.
 *
 * Domains are stored as sorted 64-bit FNV-1a hashes (8 bytes each, ~0.8 MB for 95k domains)
 * instead of strings. A domain is blocked if it, or any parent domain, is on a list:
 * "a.b.example.com" checks "a.b.example.com", "b.example.com", "example.com", "com".
 */
class DomainMatcher private constructor(private val hashes: LongArray) {

    val size: Int get() = hashes.size

    fun isBlocked(domain: String): Boolean {
        var d = normalize(domain)
        while (d.isNotEmpty()) {
            if (hashes.binarySearch(hash(d)) >= 0) return true
            val dot = d.indexOf('.')
            if (dot < 0) return false
            d = d.substring(dot + 1)
        }
        return false
    }

    companion object {
        fun normalize(domain: String): String = domain.trim().trimEnd('.').lowercase()

        /** FNV-1a 64-bit. Stable across runs so hashes could be cached later. */
        fun hash(s: String): Long {
            var h = -0x340d631b7bdddcdbL // 0xcbf29ce484222325
            for (c in s) {
                h = h xor c.code.toLong()
                h *= 0x100000001b3L
            }
            return h
        }

        fun fromDomains(domains: Sequence<String>): DomainMatcher {
            val list = LongArrayBuilder()
            for (raw in domains) {
                val d = normalize(raw)
                if (d.isEmpty() || d.startsWith("#")) continue
                list.add(hash(d))
            }
            val arr = list.toArray()
            arr.sort()
            return DomainMatcher(arr.distinctSorted())
        }

        /** Reads gzip'd one-domain-per-line lists (the format tools/update-blocklists.sh writes). */
        fun fromGzipStreams(streams: List<InputStream>): DomainMatcher {
            val all = mutableListOf<String>()
            streams.forEach { s -> GZIPInputStream(s).bufferedReader().useLines { all.addAll(it) } }
            return fromDomains(all.asSequence())
        }

        private fun LongArray.distinctSorted(): LongArray {
            if (isEmpty()) return this
            var n = 1
            for (i in 1 until size) if (this[i] != this[n - 1]) this[n++] = this[i]
            return copyOf(n)
        }
    }
}

private class LongArrayBuilder {
    private var data = LongArray(1 shl 16)
    private var n = 0
    fun add(v: Long) {
        if (n == data.size) data = data.copyOf(n * 2)
        data[n++] = v
    }
    fun toArray(): LongArray = data.copyOf(n)
}
