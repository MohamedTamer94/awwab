package app.awwab.browser.music

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Coded frames → mono 48 kHz PCM at its presentation position, with Android's own decoders (MediaCodec).
 * Placement follows Music Filter's frame decoder (Apache-2.0): contiguous frames are laid end to end; after a
 * jump (a seek) the decoder is flushed and its first output is dropped while it settles (pre-roll), and at the
 * very start the Opus pre-skip is dropped. Not thread-safe: one stream thread owns it.
 */
class AudioDecoder(private val config: AudioConfig, private val out: (pos48: Long, mono: FloatArray) -> Unit) {
    private val rate = config.sampleRate
    private val codec: MediaCodec
    private val info = MediaCodec.BufferInfo()
    private var channels = config.channels.coerceAtLeast(1)
    private var floatPcm = false

    /** Where the next input frame would start if contiguous (in samples at [rate]); null at start / after a jump. */
    private var expectedIn: Long? = null
    /** Where the next decoded sample goes (at [rate]). */
    private var outPos = 0L
    private var discard = 0
    private var resampler = Resampler(rate)
    private var runStart48 = 0L
    private var produced48 = 0L
    /** Where outputs are placed relative to the stream clock: SourceBuffer.timestampOffset, in samples at [rate]. */
    var offsetUs = 0L

    init {
        val mime = if (config.codec == "opus") MediaFormat.MIMETYPE_AUDIO_OPUS else MediaFormat.MIMETYPE_AUDIO_AAC
        val f = MediaFormat.createAudioFormat(mime, rate, channels)
        if (config.codec == "opus") {
            // Pre-skip and pre-roll are handled here, so the decoder is told there are none.
            val head = config.csd.copyOf().also { it[10] = 0; it[11] = 0 }
            f.setByteBuffer("csd-0", ByteBuffer.wrap(head))
            f.setByteBuffer("csd-1", ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(0, 0))
            f.setByteBuffer("csd-2", ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(0, 0))
        } else {
            f.setByteBuffer("csd-0", ByteBuffer.wrap(config.csd))
            f.setInteger(MediaFormat.KEY_IS_ADTS, 0)
        }
        codec = MediaCodec.createDecoderByType(mime)
        codec.configure(f, null, null, 0)
        codec.start()
    }

    fun decode(timeUs: Long, data: ByteArray) {
        val start = ((timeUs + offsetUs) * rate / 1_000_000.0).roundToLong()
        val exp = expectedIn
        val frameLen = frameSamples(data)
        if (exp == null || abs(start - exp) > TOLERANCE_MS * rate / 1000) {
            if (exp != null) jump()
            outPos = start
            discard = when {
                config.codec == "opus" && start <= config.preSkip -> config.preSkip
                config.codec == "opus" -> rate * PREROLL_MS / 1000
                exp == null -> 0
                else -> 1024 // AAC: the first frame after a flush has no overlap partner
            }
            resampler = Resampler(rate)
            runStart48 = (outPos * 48000.0 / rate).roundToLong()
            produced48 = 0
        }
        expectedIn = start + frameLen
        val i = codec.dequeueInputBuffer(20_000)
        if (i < 0) return // decoder stuck: drop the frame rather than block the stream
        codec.getInputBuffer(i)!!.apply { clear(); put(data) }
        codec.queueInputBuffer(i, 0, data.size, timeUs, 0)
        drain(2_000)
    }

    /** A seek: hand out what's still in the decoder, then start clean. */
    private fun jump() {
        drain(5_000)
        emit(resampler.flush())
        codec.flush()
    }

    private fun drain(timeoutUs: Long) {
        while (true) {
            val o = codec.dequeueOutputBuffer(info, timeoutUs)
            when {
                o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> codec.outputFormat.let { f ->
                    channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    floatPcm = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                }
                o < 0 -> return
                else -> {
                    val b = codec.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                    b.position(info.offset); b.limit(info.offset + info.size)
                    val mono = downmix(b)
                    codec.releaseOutputBuffer(o, false)
                    place(mono)
                }
            }
        }
    }

    private fun downmix(b: ByteBuffer): FloatArray {
        val ch = channels
        return if (floatPcm) {
            val fb = b.asFloatBuffer()
            FloatArray(fb.remaining() / ch) { j -> var s = 0f; for (c in 0 until ch) s += fb.get(j * ch + c); s / ch }
        } else {
            val sb = b.asShortBuffer()
            FloatArray(sb.remaining() / ch) { j -> var s = 0f; for (c in 0 until ch) s += sb.get(j * ch + c); s / (ch * 32768f) }
        }
    }

    private fun place(mono: FloatArray) {
        var x = mono
        outPos += x.size
        if (discard > 0) {
            val d = minOf(discard, x.size)
            discard -= d
            x = x.copyOfRange(d, x.size)
            // Dropped samples still take up their time: restart the run where the kept ones begin.
            if (produced48 == 0L) { runStart48 = ((outPos - x.size) * 48000.0 / rate).roundToLong(); resampler = Resampler(rate) }
        }
        if (x.isNotEmpty()) emit(resampler.process(x))
    }

    private fun emit(y: FloatArray) {
        if (y.isEmpty()) return
        out(runStart48 + produced48, y)
        produced48 += y.size
    }

    /** Samples in one frame, so a jump can be told from a normal next frame. */
    private fun frameSamples(data: ByteArray): Long = if (config.codec == "aac") 1024 else opusSamples(data).toLong()

    fun release() { runCatching { codec.stop() }; runCatching { codec.release() } }

    companion object {
        private const val TOLERANCE_MS = 5
        private const val PREROLL_MS = 80

        /** Opus packet duration at 48 kHz from its TOC byte (RFC 6716 §3.1). */
        fun opusSamples(p: ByteArray): Int {
            if (p.isEmpty()) return 0
            val toc = p[0].toInt() and 0xff
            val config = toc shr 3
            val perFrame = when {
                config < 12 -> intArrayOf(480, 960, 1920, 2880)[config and 3]
                config < 16 -> intArrayOf(480, 960)[config and 1]
                else -> intArrayOf(120, 240, 480, 960)[config and 3]
            }
            val frames = when (toc and 3) { 0 -> 1; 1, 2 -> 2; else -> if (p.size > 1) p[1].toInt() and 0x3f else 0 }
            return perFrame * frames
        }
    }
}
