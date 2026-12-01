package app.awwab.filter

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/** Minimal DNS wire-format support: enough to read a question and build our own answers. */
object DnsMessage {
    const val TYPE_A = 1
    const val TYPE_AAAA = 28
    private const val CLASS_IN = 1

    data class Question(val id: Int, val flags: Int, val name: String, val type: Int, val qclass: Int, val end: Int)
    data class Record(val type: Int, val ttl: Long, val data: ByteArray)

    /** Parses the first question of a query. Returns null for anything malformed or not a plain query. */
    fun parseQuestion(msg: ByteArray, off: Int = 0, len: Int = msg.size): Question? {
        if (len < 12) return null
        val b = ByteBuffer.wrap(msg, off, len)
        val id = b.short.toInt() and 0xFFFF
        val flags = b.short.toInt() and 0xFFFF
        if (flags and 0x8000 != 0) return null // a response, not a query
        val qd = b.short.toInt() and 0xFFFF
        if (qd < 1) return null
        b.position(off + 12)
        val name = readName(msg, off, off + len, b) ?: return null
        if (b.remaining() < 4) return null
        val type = b.short.toInt() and 0xFFFF
        val qclass = b.short.toInt() and 0xFFFF
        return Question(id, flags, name, type, qclass, b.position() - off)
    }

    /** Reads a (possibly compressed) name; leaves [b] positioned right after it in the stream. */
    private fun readName(msg: ByteArray, start: Int, end: Int, b: ByteBuffer): String? {
        val sb = StringBuilder()
        var pos = b.position()
        var jumped = false
        var hops = 0
        while (true) {
            if (pos >= end) return null
            val len = msg[pos].toInt() and 0xFF
            when {
                len == 0 -> { pos++; break }
                len and 0xC0 == 0xC0 -> {
                    if (pos + 1 >= end || ++hops > 16) return null
                    val ptr = ((len and 0x3F) shl 8) or (msg[pos + 1].toInt() and 0xFF)
                    if (!jumped) b.position(pos + 2)
                    jumped = true
                    pos = start + ptr
                }
                else -> {
                    if (pos + 1 + len > end || len > 63) return null
                    if (sb.isNotEmpty()) sb.append('.')
                    for (i in 1..len) sb.append((msg[pos + i].toInt() and 0xFF).toChar())
                    pos += 1 + len
                }
            }
        }
        if (!jumped) b.position(pos)
        return sb.toString().lowercase()
    }

    fun buildQuery(id: Int, name: String, type: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.u16(id); out.u16(0x0100); out.u16(1); out.u16(0); out.u16(0); out.u16(0)
        out.name(name); out.u16(type); out.u16(CLASS_IN)
        return out.toByteArray()
    }

    /**
     * Answer for a blocked domain: 0.0.0.0 / :: for A / AAAA so connections fail at once,
     * and an empty (NODATA) answer for every other type, e.g. HTTPS records with address hints.
     */
    fun blockedResponse(query: ByteArray, q: Question): ByteArray {
        val records = when (q.type) {
            TYPE_A -> listOf(Record(TYPE_A, 60, ByteArray(4)))
            TYPE_AAAA -> listOf(Record(TYPE_AAAA, 60, ByteArray(16)))
            else -> emptyList()
        }
        return response(query, q, records)
    }

    /** Our own answer for [q] carrying [records] (e.g. a safe-search endpoint's addresses). */
    fun response(query: ByteArray, q: Question, records: List<Record>): ByteArray {
        val out = ByteArrayOutputStream()
        out.u16(q.id)
        out.u16(0x8180 or (q.flags and 0x0100)) // response, recursion available, echo RD
        out.u16(1); out.u16(records.size); out.u16(0); out.u16(0)
        out.write(query, 12, q.end - 12) // the original question, byte for byte
        for (r in records) {
            out.u16(0xC00C) // pointer to the question name
            out.u16(r.type); out.u16(CLASS_IN)
            out.u32(r.ttl); out.u16(r.data.size); out.write(r.data)
        }
        return out.toByteArray()
    }

    /** Pulls the A / AAAA records out of an upstream response, following any CNAME chain implicitly. */
    fun addressRecords(resp: ByteArray, len: Int = resp.size): List<Record> {
        if (len < 12) return emptyList()
        val b = ByteBuffer.wrap(resp, 0, len)
        b.position(4)
        val qd = b.short.toInt() and 0xFFFF
        val an = b.short.toInt() and 0xFFFF
        b.position(12)
        repeat(qd) { readName(resp, 0, len, b) ?: return emptyList(); if (b.remaining() < 4) return emptyList(); b.position(b.position() + 4) }
        val out = mutableListOf<Record>()
        repeat(an) {
            readName(resp, 0, len, b) ?: return out
            if (b.remaining() < 10) return out
            val type = b.short.toInt() and 0xFFFF
            b.short // class
            val ttl = b.int.toLong() and 0xFFFFFFFFL
            val rdLen = b.short.toInt() and 0xFFFF
            if (b.remaining() < rdLen) return out
            val data = ByteArray(rdLen).also { b.get(it) }
            if ((type == TYPE_A && rdLen == 4) || (type == TYPE_AAAA && rdLen == 16)) out += Record(type, ttl, data)
        }
        return out
    }

    private fun ByteArrayOutputStream.u16(v: Int) { write(v shr 8 and 0xFF); write(v and 0xFF) }
    private fun ByteArrayOutputStream.u32(v: Long) { u16((v shr 16).toInt() and 0xFFFF); u16(v.toInt() and 0xFFFF) }
    private fun ByteArrayOutputStream.name(n: String) {
        n.trimEnd('.').split('.').filter { it.isNotEmpty() }.forEach { label ->
            val bytes = label.toByteArray(Charsets.US_ASCII)
            write(bytes.size); write(bytes)
        }
        write(0)
    }
}
