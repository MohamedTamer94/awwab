package app.awwab.browser.music

/**
 * Streaming fragmented-MP4 demuxer for the audio track (AAC, or Opus in MP4), as MSE players append it:
 * an init segment (ftyp + moov), then fragments (moof + mdat). Muxed audio+video buffers work too: only the
 * sound track is read. Top-level boxes are parsed once complete.
 */
class Mp4Demuxer(private val sink: DemuxSink) : Demuxer {
    private val q = ByteQueue()
    private var audioTrack = -1L
    private var timescale = 0L
    private var defaultDuration = 0L
    private var defaultSize = 0L
    private var codec = ""

    /** Samples announced by the last moof, waiting for their mdat: stream offset, size, time (in timescale). */
    private class Sample(val offset: Long, val size: Int, val time: Long)
    private val pending = ArrayList<Sample>()

    override fun push(bytes: ByteArray) { q.append(bytes); parse() }

    override fun abort() { q.clear(); pending.clear() }

    private fun parse() {
        while (q.size >= 8) {
            var size = u32(q, 0)
            val type = fourcc(q, 4)
            var head = 8
            if (size == 1L) { if (q.size < 16) return; size = u64(q, 8); head = 16 }
            else if (size == 0L) {
                // "to the end of the file": only sensible for a final mdat; take what is there when it's an mdat.
                if (type != "mdat") { sink.onWarning("mp4 open-ended $type"); q.clear(); return }
                size = q.size.toLong()
            }
            if (size < head || type.any { it.code !in 32..126 }) { sink.onWarning("mp4 bad box"); q.clear(); pending.clear(); return }
            if (type == "mdat") {
                readMdat(q.consumedTotal + head, size - head)
                if (size > q.size) return
                q.skip(size.toInt()); pending.clear()
                continue
            }
            if (size > q.size) return
            val box = q.copy(head, (size - head).toInt())
            val at = q.consumedTotal
            q.skip(size.toInt())
            when (type) {
                "moov" -> readMoov(box)
                "moof" -> readMoof(box, at)
            }
        }
    }

    /** Hands out the pending samples whose bytes are already in the queue (an mdat can arrive in pieces). */
    private fun readMdat(payloadAt: Long, payloadSize: Long) {
        if (pending.isEmpty()) return
        val have = q.consumedTotal + q.size
        val it = pending.iterator()
        while (it.hasNext()) {
            val s = it.next()
            if (s.offset < payloadAt || s.offset + s.size > payloadAt + payloadSize) { it.remove(); continue }
            if (s.offset + s.size > have) return
            val from = (s.offset - q.consumedTotal).toInt()
            sink.onFrame(s.time * 1_000_000 / timescale, q.copy(from, s.size))
            it.remove()
        }
    }

    // ---- init segment ----

    private fun readMoov(b: ByteArray) {
        audioTrack = -1
        for ((type, s, e) in children(b, 0, b.size)) when (type) {
            "trak" -> readTrak(b, s, e)
            "mvex" -> for ((t2, s2, e2) in children(b, s, e)) if (t2 == "trex") {
                val track = u32(b, s2 + 4)
                if (track == audioTrack) { defaultDuration = u32(b, s2 + 12); defaultSize = u32(b, s2 + 16) }
            }
        }
        if (audioTrack < 0) sink.onWarning("no audio track in moov")
    }

    private fun readTrak(b: ByteArray, s: Int, e: Int) {
        var id = -1L
        var ts = 0L
        var sound = false
        var config: AudioConfig? = null
        for ((t, cs, ce) in children(b, s, e)) when (t) {
            "tkhd" -> id = if (b[cs].toInt() == 1) u32(b, cs + 20) else u32(b, cs + 12)
            "mdia" -> for ((t2, s2, e2) in children(b, cs, ce)) when (t2) {
                "mdhd" -> ts = if (b[s2].toInt() == 1) u32(b, s2 + 20) else u32(b, s2 + 12)
                "hdlr" -> sound = fourcc(b, s2 + 8) == "soun"
                "minf" -> find(b, s2, e2, "stbl")?.let { (ss, se) -> find(b, ss, se, "stsd")?.let { (ds, de) -> config = readStsd(b, ds, de) } }
            }
        }
        if (sound && config != null && audioTrack < 0) {
            audioTrack = id; timescale = ts; codec = config!!.codec
            sink.onConfig(config!!)
        }
    }

    private fun readStsd(b: ByteArray, s: Int, e: Int): AudioConfig? {
        // full box (4) + entry count (4), then sample entries
        for ((t, es, ee) in children(b, s + 8, e)) {
            if (t != "mp4a" && t != "Opus") continue
            val version = u16(b, es + 8)
            val channels = u16(b, es + 16)
            val rate = (u32(b, es + 24) shr 16).toInt()
            val boxesAt = es + 28 + when (version) { 1 -> 16; 2 -> 36; else -> 0 }
            for ((ct, cs, ce) in children(b, boxesAt, ee)) {
                if (t == "mp4a" && ct == "esds") {
                    val asc = audioSpecificConfig(b, cs + 4, ce) ?: continue
                    return AudioConfig("aac", asc, ascRate(asc) ?: rate, channels)
                }
                if (t == "Opus" && ct == "dOps") {
                    val ch = b[cs + 1].toInt() and 0xff
                    val preSkip = u16(b, cs + 2)
                    val head = WebmDemuxer.opusHead(ch, preSkip, u32(b, cs + 4).toInt())
                    return AudioConfig("opus", head, 48000, ch, preSkip)
                }
            }
        }
        return null
    }

    /** ES_Descriptor → DecoderConfigDescriptor → DecoderSpecificInfo (the AudioSpecificConfig). */
    private fun audioSpecificConfig(b: ByteArray, s: Int, e: Int): ByteArray? {
        var p = s
        fun len(): Int { var n = 0; repeat(4) { val x = b[p++].toInt() and 0xff; n = (n shl 7) or (x and 0x7f); if (x and 0x80 == 0) return n }; return n }
        while (p < e) {
            val tag = b[p++].toInt() and 0xff
            val l = len()
            when (tag) {
                0x03 -> { p += 2; val f = b[p++].toInt(); if (f and 0x80 != 0) p += 2; if (f and 0x40 != 0) p += 1 + (b[p].toInt() and 0xff); if (f and 0x20 != 0) p += 2 }
                0x04 -> p += 13
                0x05 -> return if (p + l <= e) b.copyOfRange(p, p + l) else null
                else -> p += l
            }
        }
        return null
    }

    private fun ascRate(asc: ByteArray): Int? {
        if (asc.size < 2) return null
        val idx = ((asc[0].toInt() and 0x07) shl 1) or ((asc[1].toInt() and 0x80) shr 7)
        return AAC_RATES.getOrNull(idx)
    }

    // ---- fragments ----

    private fun readMoof(b: ByteArray, moofAt: Long) {
        pending.clear()
        for ((t, s, e) in children(b, 0, b.size)) if (t == "traf") readTraf(b, s, e, moofAt)
    }

    private fun readTraf(b: ByteArray, s: Int, e: Int, moofAt: Long) {
        var track = -1L
        var base = moofAt
        var dur = defaultDuration
        var size = defaultSize
        var time = -1L
        for ((t, cs, ce) in children(b, s, e)) when (t) {
            "tfhd" -> {
                val flags = u24(b, cs + 1)
                track = u32(b, cs + 4)
                var p = cs + 8
                if (flags and 0x01 != 0) { base = u64(b, p); p += 8 }
                if (flags and 0x02 != 0) p += 4
                if (flags and 0x08 != 0) { dur = u32(b, p); p += 4 }
                if (flags and 0x10 != 0) { size = u32(b, p); p += 4 }
            }
            "tfdt" -> time = if (b[cs].toInt() == 1) u64(b, cs + 4) else u32(b, cs + 4)
            "trun" -> {
                if (track != audioTrack || timescale == 0L) return
                if (time < 0) { sink.onWarning("trun without tfdt"); return }
                val flags = u24(b, cs + 1)
                val count = u32(b, cs + 4).toInt()
                var p = cs + 8
                var offset = base
                if (flags and 0x01 != 0) { offset = base + u32(b, p).toInt(); p += 4 }
                if (flags and 0x04 != 0) p += 4
                for (i in 0 until count) {
                    var d = dur; var sz = size
                    if (flags and 0x100 != 0) { d = u32(b, p); p += 4 }
                    if (flags and 0x200 != 0) { sz = u32(b, p); p += 4 }
                    if (flags and 0x400 != 0) p += 4
                    if (flags and 0x800 != 0) p += 4
                    pending += Sample(offset, sz.toInt(), time)
                    offset += sz; time += d
                }
            }
        }
    }

    private companion object {
        val AAC_RATES = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)

        fun u16(b: ByteArray, p: Int) = ((b[p].toInt() and 0xff) shl 8) or (b[p + 1].toInt() and 0xff)
        fun u24(b: ByteArray, p: Int) = ((b[p].toInt() and 0xff) shl 16) or u16(b, p + 1)
        fun u32(b: ByteArray, p: Int) = ((b[p].toLong() and 0xff) shl 24) or ((b[p + 1].toLong() and 0xff) shl 16) or
            ((b[p + 2].toLong() and 0xff) shl 8) or (b[p + 3].toLong() and 0xff)
        fun u64(b: ByteArray, p: Int) = (u32(b, p) shl 32) or u32(b, p + 4)
        fun fourcc(b: ByteArray, p: Int) = String(b, p, 4, Charsets.ISO_8859_1)
        fun u32(q: ByteQueue, p: Int) = (q[p].toLong() shl 24) or (q[p + 1].toLong() shl 16) or (q[p + 2].toLong() shl 8) or q[p + 3].toLong()
        fun u64(q: ByteQueue, p: Int) = (u32(q, p) shl 32) or u32(q, p + 4)
        fun fourcc(q: ByteQueue, p: Int) = String(CharArray(4) { (q[p + it]).toChar() })

        /** The child boxes in b[s, e): (type, payload start, payload end). */
        fun children(b: ByteArray, s: Int, e: Int): List<Triple<String, Int, Int>> {
            val out = ArrayList<Triple<String, Int, Int>>()
            var p = s
            while (p + 8 <= e) {
                var size = u32(b, p)
                var head = 8
                if (size == 1L && p + 16 <= e) { size = u64(b, p + 8); head = 16 }
                if (size == 0L) size = (e - p).toLong()
                if (size < head || p + size > e) break
                out += Triple(fourcc(b, p + 4), p + head, (p + size).toInt())
                p += size.toInt()
            }
            return out
        }

        fun find(b: ByteArray, s: Int, e: Int, type: String) = children(b, s, e).firstOrNull { it.first == type }?.let { it.second to it.third }
    }
}
