package app.awwab.browser.music

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.sin

/**
 * DPDFNet (Ceva, Apache-2.0) streaming speech enhancement: keeps voices, removes music and noise.
 * One model hop in, one hop out. The ONNX graph takes the raw complex STFT frame plus a flat state vector
 * (recurrent states and running normalisation, seeded from the model's metadata) and returns both updated.
 *
 * Port of Music Filter's engine (Apache-2.0, github.com/HighWatersDev/music-filter, native/dpdf/src/lib.rs).
 * One instance per thread: ONNX Runtime with one intra-op thread is fastest for these tiny ops, so parallelism
 * comes from several engines, not from threads inside one.
 */
class Dpdf(modelPath: String) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession
    val sampleRate: Int
    val n: Int
    val hop: Int
    private val bins: Int
    private val initialState: FloatArray
    private val window: FloatArray
    private val norm: FloatArray
    private val fft: Fft
    private val re: DoubleArray
    private val im: DoubleArray
    private val analysis: FloatArray
    private val synthesis: FloatArray
    private val specBuf: FloatBuffer
    private val specShape: LongArray
    private val stateShape: LongArray
    private val initialStateBuf: FloatBuffer
    /** The model's last state_out, fed back as the next state_in (kept as a tensor: no copying 200 KB per hop). */
    private var state: OnnxTensor? = null
    private var lastResult: OrtSession.Result? = null

    init {
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(1)
            setInterOpNumThreads(1)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            addConfigEntry("session.intra_op.allow_spinning", "0")
        }
        session = env.createSession(modelPath, opts)
        val meta = session.metadata.customMetadata
        fun get(k: String) = meta[k] ?: error("model has no $k")
        require(get("window_type") == "vorbis") { "unexpected window ${get("window_type")}" }
        sampleRate = get("sample_rate").toInt()
        n = get("n_fft").toInt()
        hop = get("hop_length").toInt()
        require(n == 2 * hop) { "expected n_fft = 2 × hop, got $n and $hop" }
        bins = n / 2 + 1
        val stateSize = get("state_size").toInt()
        val erbSize = get("erb_norm_state_size").toInt()
        val erb = parseList(get("erb_norm_init"))
        val spec = parseList(get("spec_norm_init"))
        require(erb.size <= erbSize && erbSize + spec.size <= stateSize) { "norm init does not fit the state" }
        initialState = FloatArray(stateSize).also { erb.copyInto(it, 0); spec.copyInto(it, erbSize) }
        window = vorbis(n)
        norm = overlapAddNorm(window, hop)
        fft = Fft(n)
        re = DoubleArray(n); im = DoubleArray(n)
        analysis = FloatArray(n); synthesis = FloatArray(n)
        specBuf = direct(bins * 2)
        specShape = longArrayOf(1, 1, bins.toLong(), 2)
        stateShape = longArrayOf(stateSize.toLong())
        initialStateBuf = direct(stateSize).apply { put(initialState); rewind() }
        reset()
    }

    /** Model delay in samples at the model's own rate (look-ahead included), measured on the reference. */
    val delay: Int get() = if (sampleRate == 48000) 1964 else 800

    /** Back to a fresh state (start of a new window). */
    fun reset() {
        releaseState()
        state = OnnxTensor.createTensor(env, initialStateBuf, stateShape)
        analysis.fill(0f); synthesis.fill(0f)
    }

    /** One hop of [hop] samples from [input] at [inOff] → one hop into [out] at [outOff]. */
    fun processHop(input: FloatArray, inOff: Int, out: FloatArray, outOff: Int) {
        analysis.copyInto(analysis, 0, hop, n)
        input.copyInto(analysis, n - hop, inOff, inOff + hop)
        for (i in 0 until n) { re[i] = (analysis[i] * window[i]).toDouble(); im[i] = 0.0 }
        fft.transform(re, im, false)
        specBuf.clear()
        for (k in 0 until bins) { specBuf.put(re[k].toFloat()); specBuf.put(im[k].toFloat()) }
        specBuf.rewind()
        val specIn = OnnxTensor.createTensor(env, specBuf, specShape)
        val result = try {
            session.run(mapOf("spec" to specIn, "state_in" to state!!))
        } finally { specIn.close() }
        // The new state lives in this result: keep it open until the next hop has used it.
        val y = (result.get("spec_e").get() as OnnxTensor).floatBuffer
        val newState = result.get("state_out").get() as OnnxTensor
        releaseState()
        lastResult = result
        state = newState
        for (k in 0 until bins) { re[k] = y.get(2 * k).toDouble(); im[k] = y.get(2 * k + 1).toDouble() }
        for (k in bins until n) { re[k] = re[n - k]; im[k] = -im[n - k] }
        fft.transform(re, im, true)
        synthesis.copyInto(synthesis, 0, hop, n)
        synthesis.fill(0f, n - hop, n)
        for (i in 0 until n) synthesis[i] += ((re[i] / n) * window[i] / norm[i]).toFloat()
        synthesis.copyInto(out, outOff, 0, hop)
    }

    /**
     * Filters [len] samples of [x] from [off] at the model's rate, from a fresh state, and returns the output
     * already shifted back by the model's delay (output[i] lines up with input[i]). Audio in [x] after the
     * [len] samples (up to [delay] more) is used for the model's look-ahead; silence stands in where there's none.
     */
    fun processAligned(x: FloatArray, off: Int, len: Int): FloatArray {
        reset()
        val total = len + delay
        val hops = (total + hop - 1) / hop
        val padded = FloatArray(hops * hop)
        x.copyInto(padded, 0, off, minOf(x.size, off + total))
        val y = FloatArray(hops * hop)
        for (h in 0 until hops) processHop(padded, h * hop, y, h * hop)
        return y.copyOfRange(delay, delay + len)
    }

    private fun releaseState() {
        // A state from a result is closed with its result; the initial one is ours to close.
        if (lastResult != null) { lastResult?.close(); lastResult = null } else state?.close()
        state = null
    }

    override fun close() {
        releaseState()
        session.close()
    }

    private companion object {
        fun parseList(s: String) = s.split(',').map { it.trim().toFloat() }.toFloatArray()

        fun vorbis(n: Int) = FloatArray(n) { i ->
            val s = sin(0.5 * PI * (i + 0.5) / (n / 2.0))
            sin(0.5 * PI * s * s).toFloat()
        }

        fun overlapAddNorm(w: FloatArray, hop: Int): FloatArray {
            val n = w.size
            val reach = ceil(n.toDouble() / hop).toInt()
            return FloatArray(n) { i ->
                var s = 0f
                for (k in -reach..reach) { val j = i + k * hop; if (j in 0 until n) s += w[j] * w[j] }
                s
            }
        }

        fun direct(floats: Int): FloatBuffer =
            ByteBuffer.allocateDirect(floats * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    }
}
