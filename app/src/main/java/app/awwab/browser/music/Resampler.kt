package app.awwab.browser.music

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Streaming band-limited resampler (windowed sinc, Blackman, table-driven) from [inRate] to [outRate].
 * Feed contiguous audio; output comes out with a fixed alignment: output sample j is input time j/outRate.
 * At a discontinuity call [flush] (gets the tail) and start a new one.
 */
class Resampler(private val inRate: Int, private val outRate: Int = 48000) {
    private val step = inRate.toDouble() / outRate
    private val cutoff = minOf(1.0, outRate.toDouble() / inRate) * 0.97
    private var buf = FloatArray(4096)
    private var len = HALF // zeros before the first sample, so output 0 lines up with input 0
    private var pos = HALF.toDouble() // input index of the next output sample, in buf
    private val passthrough = inRate == outRate

    fun process(x: FloatArray): FloatArray {
        if (passthrough) return x
        if (len + x.size > buf.size) {
            // Drop what no future output needs, then grow if still short.
            val keep = maxOf(0, floor(pos).toInt() - HALF)
            buf.copyInto(buf, 0, keep, len); len -= keep; pos -= keep
            if (len + x.size > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, len + x.size))
        }
        x.copyInto(buf, len); len += x.size
        return produce()
    }

    /** The output still owed for the input given so far (pads with silence). */
    fun flush(): FloatArray = if (passthrough) FloatArray(0) else process(FloatArray(HALF))

    private fun produce(): FloatArray {
        val out = FloatArray(maxOf(0, ((len - HALF - pos) / step).toInt() + 2))
        var n = 0
        while (floor(pos).toInt() + HALF < len) { // every tap of this output is in the buffer
            val i = floor(pos).toInt()
            val frac = pos - i
            var acc = 0.0
            for (k in -HALF + 1..HALF) acc += buf[i + k] * kernel(k - frac)
            out[n++] = acc.toFloat()
            pos += step
        }
        return if (n == out.size) out else out.copyOf(n)
    }

    private fun kernel(x: Double): Double {
        val t = (x + HALF) * TABLE_RES
        val i = t.toInt()
        if (i < 0 || i >= table.size - 1) return 0.0
        val f = t - i
        return table[i] * (1 - f) + table[i + 1] * f
    }

    private val table = DoubleArray(2 * HALF * TABLE_RES + 2) { idx ->
        val x = idx.toDouble() / TABLE_RES - HALF
        val sinc = if (x == 0.0) cutoff else sin(PI * cutoff * x) / (PI * x)
        val w = 0.42 + 0.5 * cos(PI * x / HALF) + 0.08 * cos(2 * PI * x / HALF)
        if (kotlin.math.abs(x) >= HALF) 0.0 else sinc * w
    }

    private companion object {
        const val HALF = 16
        const val TABLE_RES = 256
    }
}

/** Offline, zero-phase 48 kHz ↔ 16 kHz conversion around the 16 kHz models (same filter as the prototype). */
object Rate3 {
    private const val NTAP = 121
    private const val GD = (NTAP - 1) / 2
    private val fir = FloatArray(NTAP).also { h ->
        val fc = 7600.0 / 48000
        var s = 0.0
        for (i in 0 until NTAP) {
            val x = (i - GD).toDouble()
            val sinc = if (x == 0.0) 2 * fc else sin(2 * PI * fc * x) / (PI * x)
            val w = 0.42 - 0.5 * cos(2 * PI * i / (NTAP - 1)) + 0.08 * cos(4 * PI * i / (NTAP - 1))
            h[i] = (sinc * w).toFloat(); s += h[i]
        }
        for (i in 0 until NTAP) h[i] = (h[i] / s).toFloat()
    }

    private fun lowpass(x: FloatArray): FloatArray = FloatArray(x.size) { n ->
        var acc = 0f
        for (k in 0 until NTAP) { val j = n + GD - k; if (j >= 0 && j < x.size) acc += fir[k] * x[j] }
        acc
    }

    fun down(x48: FloatArray): FloatArray { val lp = lowpass(x48); return FloatArray(x48.size / 3) { lp[3 * it] } }

    fun up(x16: FloatArray, len48: Int): FloatArray {
        val z = FloatArray(len48)
        for (i in x16.indices) if (3 * i < len48) z[3 * i] = 3 * x16[i]
        return lowpass(z)
    }
}
