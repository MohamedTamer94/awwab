package app.awwab.browser.music

/**
 * Streaming WebM demuxer for the Opus audio track. Ported from Music Filter (Apache-2.0,
 * github.com/HighWatersDev/music-filter, src/pipeline/webm-demuxer.js): tolerant of chunk boundaries anywhere,
 * of a new init segment mid-stream (quality change) and of abort(); resyncs on a Cluster or EBML header.
 */
class WebmDemuxer(private val sink: DemuxSink) : Demuxer {
    private val q = ByteQueue()
    private var skipRemaining = 0L
    private var resyncing = false

    private var timecodeScale = 1_000_000L
    private class Track { var number = -1L; var type = 0L; var codecId = ""; var codecPrivate: ByteArray? = null
        var codecDelayNs = 0L; var sampleRate = 48000.0; var channels = 2L }
    private val tracks = ArrayList<Track>()
    private var current: Track? = null
    private var audio: Track? = null
    private var initDone = false
    private var clusterTimecode = -1L

    override fun push(bytes: ByteArray) { q.append(bytes); parse() }

    override fun abort() {
        q.clear(); skipRemaining = 0; clusterTimecode = -1; resyncing = true
    }

    private fun resetStream() {
        timecodeScale = 1_000_000L; tracks.clear(); current = null; audio = null; initDone = false; clusterTimecode = -1
    }

    private class Vint(val value: Long, val length: Int, val unknown: Boolean)

    private fun vint(at: Int, keepMarker: Boolean) = vintOf(q, at, keepMarker)

    private fun parse() {
        while (true) {
            if (skipRemaining > 0) {
                val s = minOf(skipRemaining, q.size.toLong()).toInt()
                q.skip(s); skipRemaining -= s
                if (skipRemaining > 0) return
            }
            if (resyncing && !findSync()) return
            val id = vint(0, true) ?: return
            if (id.length == 0 || id.length > 4) { resync("invalid id"); continue }
            val size = vint(id.length, false) ?: return
            if (size.length == 0) { resync("invalid size"); continue }
            val head = id.length + size.length
            val idv = id.value
            when {
                idv == EBML -> { resetStream(); q.skip(head); skipRemaining = if (size.unknown) 0 else size.value }
                idv in MASTERS -> { q.skip(head); enterMaster(idv) }
                idv in LEAVES || idv == BLOCK_GROUP -> {
                    if (size.unknown || size.value > MAX_LEAF) { resync("leaf 0x${idv.toString(16)} too big"); continue }
                    if (head + size.value > q.size) return
                    val payload = q.copy(head, size.value.toInt())
                    q.skip(head + size.value.toInt())
                    if (idv == BLOCK_GROUP) readBlockGroup(payload) else readLeaf(idv, payload)
                }
                else -> {
                    // Anything else (Cues, SeekHead, Tags, Void…) is skipped by its size.
                    if (size.unknown) { resync("unknown-size element 0x${idv.toString(16)}"); continue }
                    q.skip(head); skipRemaining = size.value
                }
            }
        }
    }

    private fun resync(why: String) { sink.onWarning("webm resync: $why"); q.skip(1); resyncing = true }

    /** Looks for a Cluster (followed by its Timecode) or an EBML header. */
    private fun findSync(): Boolean {
        var i = 0
        while (i + 4 <= q.size) {
            val id = (q[i].toLong() shl 24) or (q[i + 1].toLong() shl 16) or (q[i + 2].toLong() shl 8) or q[i + 3].toLong()
            if (id == CLUSTER || id == EBML) {
                val size = vint(i + 4, false)
                val child = size?.let { if (it.length == 0) null else vint(i + 4 + it.length, true) }
                if (size == null || (size.length != 0 && child == null)) { q.skip(i); return false } // wait for more
                if (child != null && child.length != 0 &&
                    (if (id == CLUSTER) child.value == TIMECODE else child.value in EBML_CHILDREN)) {
                    q.skip(i); resyncing = false; return true
                }
            }
            i++
        }
        q.skip(maxOf(0, q.size - 3))
        return false
    }

    private fun enterMaster(id: Long) {
        if (id == TRACK_ENTRY) current = Track().also { tracks += it }
        if (id == CLUSTER) { finishInit(); clusterTimecode = -1 }
    }

    private fun readLeaf(id: Long, p: ByteArray) {
        val t = current
        when (id) {
            TIMECODE_SCALE -> timecodeScale = uint(p)
            TRACK_NUMBER -> t?.number = uint(p)
            TRACK_TYPE -> t?.type = uint(p)
            CODEC_ID -> t?.codecId = String(p, Charsets.US_ASCII).trimEnd('\u0000')
            CODEC_PRIVATE -> t?.codecPrivate = p
            CODEC_DELAY -> t?.codecDelayNs = uint(p)
            SAMPLING_FREQUENCY -> t?.sampleRate = float(p)
            CHANNELS -> t?.channels = uint(p)
            TIMECODE -> clusterTimecode = uint(p)
            SIMPLE_BLOCK, BLOCK -> readBlock(p, 0, p.size)
        }
    }

    private fun finishInit() {
        if (initDone) return
        initDone = true
        val a = tracks.firstOrNull { it.codecId == "A_OPUS" }
        audio = a
        if (a == null) { sink.onWarning("no Opus track"); return }
        val head = a.codecPrivate?.takeIf { it.size >= 19 && String(it, 0, 8, Charsets.US_ASCII) == "OpusHead" }
            ?: opusHead(a.channels.toInt(), (a.codecDelayNs * 48000 / 1_000_000_000L).toInt())
        val preSkip = (head[10].toInt() and 0xff) or ((head[11].toInt() and 0xff) shl 8)
        sink.onConfig(AudioConfig("opus", head, 48000, head[9].toInt(), preSkip))
    }

    private fun readBlockGroup(p: ByteArray) {
        var off = 0
        val sub = ByteQueue().apply { append(p) }
        while (off < p.size) {
            val id = vintOf(sub, off, true) ?: return
            val size = vintOf(sub, off + id.length, false) ?: return
            if (id.length == 0 || size.length == 0 || size.unknown) return
            val start = off + id.length + size.length
            off = start + size.value.toInt()
            if (off > p.size) return
            if (id.value == BLOCK) readBlock(p, start, off)
        }
    }

    /** null: not enough bytes yet. length 0: invalid. */
    private fun vintOf(b: ByteQueue, at: Int, keepMarker: Boolean): Vint? {
        if (at >= b.size) return null
        val first = b[at]
        if (first == 0) return Vint(0, 0, false)
        val len = Integer.numberOfLeadingZeros(first) - 23
        if (at + len > b.size) return null
        val mask = 0xff shr len
        var v = (if (keepMarker) first else first and mask).toLong()
        var allOnes = (first and mask) == mask
        for (i in 1 until len) { val x = b[at + i]; v = v * 256 + x; if (x != 0xff) allOnes = false }
        return Vint(v, len, !keepMarker && allOnes)
    }

    private fun readBlock(p: ByteArray, from: Int, to: Int) {
        val a = audio ?: return
        val first = p[from].toInt() and 0xff
        if (first == 0) return
        val len = Integer.numberOfLeadingZeros(first) - 23
        var track = (first and (0xff shr len)).toLong()
        for (i in 1 until len) track = track * 256 + (p[from + i].toInt() and 0xff)
        if (track != a.number) return
        if (clusterTimecode < 0) { sink.onWarning("block before cluster timecode"); return }
        val headerEnd = from + len + 3
        if (headerEnd > to) return
        val rel = ((p[from + len].toInt() shl 8) or (p[from + len + 1].toInt() and 0xff)).toShort().toInt()
        val flags = p[from + len + 2].toInt()
        if (flags and 0x06 != 0) { sink.onWarning("laced block skipped"); return }
        val ns = (clusterTimecode + rel) * timecodeScale - a.codecDelayNs
        sink.onFrame(ns / 1000, p.copyOfRange(headerEnd, to))
    }

    companion object {
        const val EBML = 0x1a45dfa3L
        const val SEGMENT = 0x18538067L
        const val INFO = 0x1549a966L
        const val TIMECODE_SCALE = 0x2ad7b1L
        const val TRACKS = 0x1654ae6bL
        const val TRACK_ENTRY = 0xaeL
        const val TRACK_NUMBER = 0xd7L
        const val TRACK_TYPE = 0x83L
        const val CODEC_ID = 0x86L
        const val CODEC_PRIVATE = 0x63a2L
        const val CODEC_DELAY = 0x56aaL
        const val AUDIO = 0xe1L
        const val SAMPLING_FREQUENCY = 0xb5L
        const val CHANNELS = 0x9fL
        const val CLUSTER = 0x1f43b675L
        const val TIMECODE = 0xe7L
        const val SIMPLE_BLOCK = 0xa3L
        const val BLOCK_GROUP = 0xa0L
        const val BLOCK = 0xa1L
        private const val MAX_LEAF = 16L * 1024 * 1024
        private val MASTERS = setOf(SEGMENT, INFO, TRACKS, TRACK_ENTRY, AUDIO, CLUSTER)
        private val LEAVES = setOf(TIMECODE_SCALE, TRACK_NUMBER, TRACK_TYPE, CODEC_ID, CODEC_PRIVATE, CODEC_DELAY,
            SAMPLING_FREQUENCY, CHANNELS, TIMECODE, SIMPLE_BLOCK, BLOCK)
        private val EBML_CHILDREN = setOf(0x4286L, 0x42f7L, 0x42f2L, 0x42f3L, 0x4282L, 0x4287L, 0x4285L)

        private fun uint(p: ByteArray): Long { var v = 0L; for (b in p) v = v * 256 + (b.toInt() and 0xff); return v }
        private fun float(p: ByteArray): Double = when (p.size) {
            4 -> java.lang.Float.intBitsToFloat(uint(p).toInt()).toDouble()
            8 -> java.lang.Double.longBitsToDouble(uint(p))
            else -> 48000.0
        }

        /** A minimal OpusHead (mono/stereo, mapping family 0) for tracks that carry none. */
        fun opusHead(channels: Int, preSkip: Int, rate: Int = 48000) = ByteArray(19).also { h ->
            "OpusHead".toByteArray(Charsets.US_ASCII).copyInto(h)
            h[8] = 1; h[9] = channels.coerceIn(1, 2).toByte()
            h[10] = preSkip.toByte(); h[11] = (preSkip shr 8).toByte()
            for (i in 0 until 4) h[12 + i] = (rate shr (8 * i)).toByte()
        }
    }
}
