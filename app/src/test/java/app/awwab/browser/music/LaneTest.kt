package app.awwab.browser.music

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10

class LaneTest {
    /** A continuous lane must equal one long streaming run: no warm-up at window seams, no drift. */
    @Test
    fun laneMatchesContinuousStreaming() {
        val dir = System.getenv("AWWAB_MUSIC_TESTDATA")?.let(::File)
        assumeTrue("AWWAB_MUSIC_TESTDATA not set", dir?.isDirectory == true)
        val x = floats(File(dir, "en_m1_5_48000.f32"))
        Dpdf(File(dir, "dpdfnet2_48khz_hr.onnx").path).use { d ->
            val len = 6 * d.sampleRate
            val expected = d.processAligned(x, 0, len)

            val lane = Lane(null)
            d.reset(); lane.reset(0, d.delay)
            val hop = FloatArray(d.hop)
            val hops = (len + d.delay + d.hop - 1) / d.hop
            for (h in 0 until hops) {
                d.processHop(x, h * d.hop, hop, 0)
                lane.append(hop)
                lane.fed += d.hop.toLong()
            }
            val actual = lane.take(0, len.toLong())
            val snr = snr(expected, actual)
            println("lane vs streaming SNR %.1f dB".format(snr))
            assertTrue("lane SNR $snr dB", snr > 50)
        }
    }

    private fun floats(f: File): FloatArray {
        val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        return FloatArray(b.remaining()).also { b.get(it) }
    }

    private fun snr(a: FloatArray, b: FloatArray): Double {
        var s = 0.0; var e = 0.0
        for (i in a.indices) { s += a[i] * a[i]; e += (a[i] - b[i]).let { it * it } }
        return 10 * log10(s / e)
    }
}
