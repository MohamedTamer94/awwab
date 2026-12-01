package app.awwab.browser.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin

class DpdfTest {
    @Test
    fun fftMatchesNaiveDft() {
        for (n in intArrayOf(320, 960, 12, 5)) {
            val x = DoubleArray(n) { sin(it * 0.37) + 0.3 * cos(it * 1.9) }
            val re = x.copyOf(); val im = DoubleArray(n)
            Fft(n).transform(re, im, false)
            for (k in 0 until n) {
                var sr = 0.0; var si = 0.0
                for (j in 0 until n) { sr += x[j] * cos(2 * PI * j * k / n); si -= x[j] * sin(2 * PI * j * k / n) }
                assertEquals(sr, re[k], 1e-8); assertEquals(si, im[k], 1e-8)
            }
            Fft(n).transform(re, im, true)
            for (j in 0 until n) assertEquals(x[j], re[j] / n, 1e-9)
        }
    }

    /**
     * The Kotlin engine against the Python reference from the model bake-off (12 dB+ music cut, by ear).
     * Needs the models and reference audio: set AWWAB_MUSIC_TESTDATA to a folder with <model>.onnx,
     * <model>.ref.f32 and en_m1_5_<rate>.f32 (raw float32 mono). Skipped otherwise.
     */
    @Test
    fun engineMatchesPythonReference() {
        val dir = System.getenv("AWWAB_MUSIC_TESTDATA")?.let(::File)
        assumeTrue("AWWAB_MUSIC_TESTDATA not set", dir?.isDirectory == true)
        for ((model, rate) in listOf("dpdfnet2_48khz_hr" to 48000, "dpdfnet2" to 16000)) {
            val x = floats(File(dir, "en_m1_5_$rate.f32"))
            val ref = floats(File(dir, "$model.ref.f32"))
            Dpdf(File(dir, "$model.onnx").path).use { e ->
                assertEquals(rate, e.sampleRate)
                val hops = x.size / e.hop
                val y = FloatArray(hops * e.hop)
                for (h in 0 until hops) e.processHop(x, h * e.hop, y, h * e.hop)
                val snr = snr(y, ref)
                println("$model: Kotlin vs Python SNR %.1f dB".format(snr))
                assertTrue("$model SNR $snr dB", snr > 50)
                // processAligned removes the delay: output lines up with the streamed output shifted back.
                val aligned = e.processAligned(x, 0, rate * 2)
                val shifted = y.copyOfRange(e.delay, e.delay + rate * 2)
                assertTrue("aligned SNR", snr(aligned, shifted) > 50)
            }
        }
    }

    private fun floats(f: File): FloatArray {
        val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        return FloatArray(b.remaining()).also { b.get(it) }
    }

    private fun snr(a: FloatArray, ref: FloatArray): Double {
        var s = 0.0; var e = 0.0
        for (i in 0 until minOf(a.size, ref.size)) { s += ref[i] * ref[i]; e += (a[i] - ref[i]).let { it * it } }
        return 10 * log10(s / e)
    }
}
