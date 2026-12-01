package app.awwab.browser.music

import android.os.SystemClock
import android.util.Log
import java.io.File

/**
 * Read-ahead music removal, app side. Pages hand over the audio their players append (see music.js); each
 * audio SourceBuffer becomes a [MusicStream] that decodes it into a timeline. A few worker threads, each with
 * its own DPDFNet session, filter windows of that audio from the playhead forward, seconds before it plays,
 * and send them back to the page, which plays them in sync with the (silenced) video.
 *
 * No real-time deadline: a slow window only means the video waits, never a glitch. Each 48 kHz worker keeps one
 * lane for the whole stream, so only its first window needs warm-up audio (1 s) and there are no reset seams;
 * two full-band workers would compete and throttle. Windows are 4 s (1 s near the playhead, so the video can
 * start sooner), cross-faded over 20 ms.
 */
class MusicEngine(private val model: File, threads: Int) {
    internal val lock = Object()
    private val streams = ArrayList<MusicStream>()
    @Volatile private var running = true
    @Volatile var readyWorkers = 0; private set
    @Volatile var failed: String? = null; private set
    val workers = threads.coerceIn(1, 4)
    private var idleSince = SystemClock.elapsedRealtime()
    /** Called (on a worker thread) when the engine stopped after sitting idle; the owner forgets it. */
    var onStopped: (() -> Unit)? = null

    init {
        repeat(workers) { i -> Thread({ loop(i) }, "awwab-music-$i").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }.start() }
    }

    val isRunning get() = running

    fun register(s: MusicStream) = synchronized(lock) { streams += s; lock.notifyAll() }
    fun unregister(s: MusicStream) = synchronized(lock) { streams -= s; if (streams.isEmpty()) idleSince = SystemClock.elapsedRealtime() }
    fun wake() = synchronized(lock) { lock.notifyAll() }

    private fun loop(worker: Int) {
        // Below the browser's own threads: the page, video decoding and audio must never wait for read-ahead.
        runCatching { android.os.Process.setThreadPriority(WORKER_NICE) }
        val t0 = SystemClock.elapsedRealtime()
        val dpdf = try {
            Dpdf(model.path).also { warmUp(it) }
        } catch (t: Throwable) {
            Log.e(TAG, "model load failed", t)
            Music.log("worker: model load FAILED $t")
            failed = t.message ?: t.javaClass.simpleName
            synchronized(lock) { streams.toList() }.forEach { it.engineFailed() }
            return
        }
        Music.log("worker ready in ${SystemClock.elapsedRealtime() - t0} ms (${model.name})")
        synchronized(lock) { readyWorkers++; streams.toList() }.forEach { it.engineReady() }
        var lane: Lane? = null
        try {
            while (running) {
                val job = take(worker, lane, dpdf.sampleRate) ?: break
                if (!job.cont) {
                    lane?.release()
                    lane = Lane(job.stream)
                }
                val ts = SystemClock.elapsedRealtime()
                val out = try { job.run(dpdf, lane) } catch (t: Throwable) {
                    Log.e(TAG, "window failed", t); Music.log("window FAILED $t"); lane?.release(); lane = null; null
                }
                val ms = SystemClock.elapsedRealtime() - ts
                Music.log("w$worker window ${job.stream.id} %.2f–%.2f s %s in $ms ms".format(
                    job.start / 48000.0, job.end / 48000.0,
                    if (job.cont) "cont" else "new, warm %.2f".format((job.start - job.from) / 48000.0)))
                job.stream.deliver(job, out)
            }
        } finally { lane?.release(); dpdf.close() }
    }

    /** The first runs of a fresh session are slow; get them out of the way before real audio arrives. */
    private fun warmUp(d: Dpdf) {
        val x = FloatArray(d.hop) { (it % 97) / 970f }; val y = FloatArray(d.hop)
        val t = SystemClock.elapsedRealtime()
        var n = 0
        while (SystemClock.elapsedRealtime() - t < 600) { d.processHop(x, 0, y, 0); n++ }
        // The speed here, in the app with the page loading, against the setup's speed check.
        val t2 = System.nanoTime()
        repeat(50) { d.processHop(x, 0, y, 0) }
        Music.log("worker speed after warm-up: %.2f ms per hop ($n warm-up hops)".format((System.nanoTime() - t2) / 1e6 / 50))
        d.reset()
    }

    /** The most urgent window of any stream (its own lane's next one first), waiting for one; null once stopped. */
    private fun take(worker: Int, lane: Lane?, rate: Int): Job? = synchronized(lock) {
        while (running) {
            val now = SystemClock.elapsedRealtime()
            // Most recently active stream first: the tab in front, the video playing.
            for (s in streams.sortedByDescending { it.lastPlayheadAt }) s.nextJob(now, worker, lane?.takeIf { it.stream === s }, rate)?.let { return it }
            if (streams.isEmpty() && now - idleSince > IDLE_STOP_MS) { running = false; lock.notifyAll(); onStopped?.invoke(); break }
            lock.wait(250)
        }
        null
    }

    fun stop() = synchronized(lock) { running = false; lock.notifyAll() }

    companion object {
        const val TAG = "AwwabMusic"
        private const val IDLE_STOP_MS = 60_000L
        private const val WORKER_NICE = 4

        /** Two workers for independent 16 kHz windows on phones with 6+ cores, one below; 48 kHz uses one lane. */
        fun defaultThreads(): Int = if (Runtime.getRuntime().availableProcessors() >= 6) 2 else 1
    }
}

/**
 * One worker's running place in a stream. The model keeps its state from one window to the next, so a run of
 * windows costs one warm-up at its start, not one per window, and the seams between them are exact.
 */
class Lane(val stream: MusicStream?) {
    /** Where the next window of this lane starts (the last one's end). */
    var end = 0L
    /** Timeline position of the next input sample to feed the model. */
    var fed = 0L
    /** This lane owns a contiguous stretch; past it a fresh lane (and warm-up) starts. */
    var spanEnd = 0L
    /** The stream generation this lane was reset in; a seek invalidates it. */
    var generation = 0
    // Aligned output not handed out yet: buf[i] is timeline position bufStart + i.
    private var buf = FloatArray(16 * 1024)
    private var bufStart = 0L
    private var bufLen = 0

    fun reset(from: Long, delay: Int, spanStart: Long = from) {
        fed = from; bufStart = from - delay; bufLen = 0; spanEnd = spanStart + SPAN
        generation = stream?.generation ?: 0
    }

    /** Give back the stretch this lane hasn't used, so another worker can take it. */
    fun release() { if (spanEnd > end) stream?.releaseLane(end, spanEnd) }

    /** Output for positions [pos, pos + x.size) (always right after what's there). */
    fun append(x: FloatArray) {
        if (bufLen + x.size > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, bufLen + x.size))
        x.copyInto(buf, bufLen); bufLen += x.size
    }

    val outEnd get() = bufStart + bufLen

    /** Output for [a, b); zeros where there's none. */
    fun take(a: Long, b: Long): FloatArray {
        val r = FloatArray((b - a).toInt())
        val from = maxOf(a, bufStart); val to = minOf(b, outEnd)
        if (to > from) buf.copyInto(r, (from - a).toInt(), (from - bufStart).toInt(), (to - bufStart).toInt())
        return r
    }

    /** Forgets output before [p]. */
    fun dropBefore(p: Long) {
        val n = (p - bufStart).toInt().coerceIn(0, bufLen)
        buf.copyInto(buf, 0, n, bufLen); bufLen -= n; bufStart += n
    }

    /** Effectively the whole stream: a full-band lane has one warm-up and no periodic model-state seam. */
    companion object { const val SPAN = 2_000_000_000L }
}

/**
 * One window to filter: [start, end) on the 48 kHz timeline, with audio from [from] on. A new lane's audio
 * starts with warm-up before [start]; a continuation ([cont]) starts where its lane stopped feeding.
 */
class Job(
    val stream: MusicStream, val start: Long, val end: Long, val from: Long, private val audio: FloatArray,
    val cont: Boolean = false, val worker: Int = 0,
) {
    /** Filtered audio for [start, end + XF), faded in and out over XF for the cross-fade with its neighbours. */
    fun run(d: Dpdf, lane: Lane? = null): FloatArray {
        val len = (end - start).toInt() + XF
        val out = if (d.sampleRate == 48000 && lane != null) runLane(d, lane) else {
            val lead = (start - from).toInt()
            val y = if (d.sampleRate == 48000) d.processAligned(audio, 0, lead + len)
            else Rate3.up(d.processAligned(Rate3.down(audio), 0, (lead + len + 2) / 3), audio.size)
            y.copyOfRange(lead, lead + len)
        }
        for (k in 0 until XF) { out[k] *= k / XF.toFloat(); out[len - XF + k] *= 1 - k / XF.toFloat() }
        return out
    }

    private fun runLane(d: Dpdf, lane: Lane): FloatArray {
        if (!cont) { d.reset(); lane.reset(from, d.delay, start) }
        check(lane.fed == from) { "lane at ${lane.fed}, job from $from" }
        val hop = FloatArray(d.hop)
        val target = end + XF
        while (lane.outEnd < target) {
            val off = (lane.fed - from).toInt()
            if (off + d.hop > audio.size) break // planner gives enough; never read past it
            d.processHop(audio, off, hop, 0)
            lane.append(hop)
            lane.fed += d.hop
        }
        val r = lane.take(start, target)
        lane.dropBefore(end)
        lane.end = end
        return r
    }

    companion object {
        const val SR = 48000
        const val XF = 960 // 20 ms cross-fade
        /** Audio needed after a window: the cross-fade tail plus the model's delay (16 kHz: 800 × 3) and some slack. */
        const val TAIL = XF + 2400 + 512
    }
}
