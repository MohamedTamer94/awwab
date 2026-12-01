package app.awwab.browser.music

/** What a demuxer found in an init segment: enough to configure a decoder. */
class AudioConfig(
    /** "opus" or "aac". */
    val codec: String,
    /** Opus: an OpusHead. AAC: the AudioSpecificConfig. */
    val csd: ByteArray,
    val sampleRate: Int,
    val channels: Int,
    /** Opus samples (at 48 kHz) to drop at the very start of the stream. */
    val preSkip: Int = 0,
) {
    fun sameAs(o: AudioConfig?) = o != null && codec == o.codec && csd.contentEquals(o.csd) && channels == o.channels
}

interface DemuxSink {
    fun onConfig(config: AudioConfig)
    /** One coded frame. [timeUs] is its presentation time in the stream's own clock (before timestampOffset). */
    fun onFrame(timeUs: Long, data: ByteArray)
    fun onWarning(msg: String) {}
}

/** Streaming demuxer: bytes go in as the page appends them, in pieces of any size. */
interface Demuxer {
    fun push(bytes: ByteArray)
    /** SourceBuffer.abort(): the next bytes start at a new segment. */
    fun abort()

    companion object {
        /** Picks the demuxer for a SourceBuffer MIME type, or null when it can't be filtered. */
        fun forMime(mime: String, sink: DemuxSink): Demuxer? {
            val m = mime.lowercase()
            return when {
                m.contains("webm") && (m.contains("opus") || !m.contains("codecs")) -> WebmDemuxer(sink)
                m.contains("mp4") && (m.contains("mp4a") || m.contains("opus") || !m.contains("codecs")) -> Mp4Demuxer(sink)
                else -> null
            }
        }
    }
}

/** A growable byte queue: append at the end, consume from the front. */
internal class ByteQueue {
    var buf = ByteArray(64 * 1024); private set
    var start = 0; private set
    var end = 0; private set
    /** Bytes ever consumed: the stream position of [start]. */
    var consumedTotal = 0L; private set

    val size get() = end - start

    fun append(b: ByteArray) {
        if (end + b.size > buf.size) {
            val live = size
            if (live + b.size > buf.size || start == 0) {
                val n = ByteArray(maxOf(buf.size * 2, live + b.size))
                buf.copyInto(n, 0, start, end); buf = n
            } else buf.copyInto(buf, 0, start, end)
            start = 0; end = live
        }
        b.copyInto(buf, end); end += b.size
    }

    fun skip(n: Int) { start += n; consumedTotal += n }
    fun clear() { consumedTotal += size; start = 0; end = 0 }
    operator fun get(i: Int) = buf[start + i].toInt() and 0xff
    fun copy(from: Int, len: Int) = buf.copyOfRange(start + from, start + from + len)
}
