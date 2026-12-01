package app.awwab.browser.music

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Mixed-radix complex FFT (factors 4, 2, 3, 5) for the sizes DPDFNet uses (320 and 960, not powers of two).
 * In place on [re]/[im]; the inverse is unscaled (divide by n yourself). Not thread-safe: one per engine.
 */
class Fft(val n: Int) {
    private val factors: IntArray
    private val cosT = DoubleArray(n) { cos(2 * PI * it / n) }
    private val sinT = DoubleArray(n) { sin(2 * PI * it / n) }
    private val oRe = DoubleArray(n)
    private val oIm = DoubleArray(n)
    private val tRe = DoubleArray(8)
    private val tIm = DoubleArray(8)
    private var sgn = -1.0

    init {
        val f = ArrayList<Int>()
        var m = n
        for (p in intArrayOf(4, 2, 3, 5)) while (m % p == 0) { f += p; m /= p }
        require(m == 1) { "FFT size $n has an unsupported factor $m" }
        factors = f.toIntArray()
    }

    fun transform(re: DoubleArray, im: DoubleArray, inverse: Boolean) {
        sgn = if (inverse) 1.0 else -1.0
        rec(n, re, im, 0, 1, 0, 0)
        oRe.copyInto(re)
        oIm.copyInto(im)
    }

    /** Decimation in time: a transform of length [len] over x[off + j*stride], written to out[outOff ..]. */
    private fun rec(len: Int, xRe: DoubleArray, xIm: DoubleArray, off: Int, stride: Int, outOff: Int, fi: Int) {
        if (len == 1) { oRe[outOff] = xRe[off]; oIm[outOff] = xIm[off]; return }
        val p = factors[fi]
        val sub = len / p
        val scale = n / len
        for (q in 0 until p) rec(sub, xRe, xIm, off + q * stride, stride * p, outOff + q * sub, fi + 1)
        val step = n / p
        for (k in 0 until sub) {
            for (q in 0 until p) { // twiddle each sub-transform's k-th output
                val idx = outOff + q * sub + k
                val e = (q * k * scale) % n
                val wr = cosT[e]; val wi = sgn * sinT[e]
                val ar = oRe[idx]; val ai = oIm[idx]
                tRe[q] = ar * wr - ai * wi; tIm[q] = ar * wi + ai * wr
            }
            for (r in 0 until p) { // p-point DFT of the twiddled values
                var sr = 0.0; var si = 0.0
                for (q in 0 until p) {
                    val e = ((q * r) % p) * step
                    val wr = cosT[e]; val wi = sgn * sinT[e]
                    sr += tRe[q] * wr - tIm[q] * wi; si += tRe[q] * wi + tIm[q] * wr
                }
                oRe[outOff + r * sub + k] = sr; oIm[outOff + r * sub + k] = si
            }
        }
    }
}
