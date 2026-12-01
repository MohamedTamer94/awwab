package app.awwab.browser.music

import android.os.SystemClock
import android.util.Log
import org.json.JSONObject
import java.util.Base64
import java.util.concurrent.Executors
import kotlin.math.roundToLong

/**
 * One audio SourceBuffer of a page: its appended bytes are demuxed and decoded (on its own thread) into a
 * [Timeline]; the engine's workers ask it for the next window to filter ([nextJob]) and hand results back
 * ([deliver]), which go to the page. Timeline and planning state are guarded by the engine's lock.
 */
class MusicStream(
    val id: String,
    mime: String,
    private val engine: MusicEngine,
    private val send: (JSONObject) -> Unit,
) {
    private val thread = Executors.newSingleThreadExecutor { r -> Thread(r, "awwab-music-demux").apply { isDaemon = true } }
    private val timeline = Timeline()
    private val done = Ranges()
    private val inflight = Ranges()
    private var demuxer: Demuxer? = null
    private var decoder: AudioDecoder? = null
    private var config: AudioConfig? = null
    private var offsetUs = 0L
    @Volatile private var closed = false
    private var appended = 0L
    private var appends = 0
    private var lastPlanLog = 0L

    @Volatile var lastPlayheadAt = 0L; private set
    internal var generation = 0; private set
    private var playhead = 0L
    private var playing = false
    private var lastAppendAt = 0L
    private var lastAppendLog = -10_000L
    /** Set after a seek or a start: the first windows are short so the video can resume sooner. */
    private var quickFrom = 0L

    private val sink = object : DemuxSink {
        override fun onConfig(config: AudioConfig) {
            if (config.sameAs(this@MusicStream.config)) return
            this@MusicStream.config = config
            Music.log("$id config ${config.codec} ${config.sampleRate} Hz ${config.channels} ch preSkip ${config.preSkip}")
            decoder?.release()
            decoder = try {
                AudioDecoder(config) { pos, pcm -> synchronized(engine.lock) { timeline.write(pos, pcm) }; engine.wake() }
                    .also { it.offsetUs = offsetUs }
            } catch (t: Throwable) {
                Log.w(MusicEngine.TAG, "no decoder for ${config.codec}", t)
                Music.log("$id decoder FAILED $t")
                fail("decoder")
                null
            }
        }
        override fun onFrame(timeUs: Long, data: ByteArray) { decoder?.decode(timeUs, data) }
        override fun onWarning(msg: String) { Log.d(MusicEngine.TAG, "$id: $msg"); Music.log("$id warn $msg") }
    }

    init {
        demuxer = Demuxer.forMime(mime, sink)
        Music.log("$id new stream $mime -> ${demuxer?.javaClass?.simpleName}")
        if (demuxer == null) fail("codec") else engine.register(this)
    }

    // ---- from the page (UI thread) ----

    fun append(bytes: ByteArray) = onThread {
        lastAppendAt = SystemClock.elapsedRealtime()
        appended += bytes.size; appends++
        demuxer?.push(bytes)
        // Debug log only, and not every chunk: writing a file per chunk costs kernel time of its own.
        if (Music.logFile != null && lastAppendAt - lastAppendLog > 1000) {
            lastAppendLog = lastAppendAt
            val c = synchronized(engine.lock) { timeline.covered.list() }
            Music.log("$id append #$appends ${bytes.size} B (total $appended) decoded ${c.joinToString { "%.2f–%.2f".format(it.first / 48000.0, it.second / 48000.0) }}")
        }
    }

    fun abort() = onThread {
        synchronized(engine.lock) { generation++; done.clear(); inflight.clear() }
        demuxer?.abort()
    }

    fun changeType(mime: String) = onThread {
        synchronized(engine.lock) { generation++; done.clear(); inflight.clear() }
        demuxer = Demuxer.forMime(mime, sink)
        if (demuxer == null) fail("codec")
    }

    fun timestampOffset(seconds: Double) = onThread {
        offsetUs = (seconds * 1_000_000).roundToLong()
        decoder?.offsetUs = offsetUs
    }

    fun playhead(seconds: Double, isPlaying: Boolean, seeked: Boolean) {
        synchronized(engine.lock) {
            val p = (seconds * Job.SR).roundToLong()
            if (seeked || lastPlayheadAt == 0L) {
                // Old windows and in-flight claims belong to the previous position; a seek starts fresh.
                generation++; done.clear(); inflight.clear()
                quickFrom = Math.floorDiv(p, GRID) * GRID
            }
            playhead = p; playing = isPlaying
            lastPlayheadAt = SystemClock.elapsedRealtime()
            // Keep what's near: 3 minutes back (seeking back a little needs no new appends), 10 ahead.
            timeline.keepOnly(p - 180L * Job.SR, p + 600L * Job.SR)
            done.remove(Long.MIN_VALUE / 4, p - 50L * Job.SR) // the page drops what's this far behind
        }
        engine.wake()
    }

    fun close() {
        closed = true
        engine.unregister(this)
        thread.execute { decoder?.release(); decoder = null }
        thread.shutdown()
    }

    private fun onThread(block: () -> Unit) {
        if (closed) return
        thread.execute { if (!closed) try { block() } catch (t: Throwable) { Log.w(MusicEngine.TAG, "$id stream", t); fail("decode") } }
    }

    // ---- to the page ----

    private fun planLog(now: Long, msg: String) { if (now - lastPlanLog > 2000) { lastPlanLog = now; Music.log("$id plan: $msg") } }

    private fun fail(why: String) {
        Music.log("$id error $why")
        send(JSONObject().put("t", "err").put("id", id).put("why", why))
    }
    fun engineReady() = send(JSONObject().put("t", "ready").put("id", id))
    fun engineFailed() = fail("model")

    // ---- planning (engine lock held) ----

    /**
     * The next window for [worker], claimed as in flight; null when nothing is needed or ready yet.
     * A worker with a [lane] continues it from where it stopped (no warm-up, exact seams). A worker without one
     * reserves a whole stretch, so two workers can't split the same audio into alternating slivers.
     */
    fun nextJob(now: Long, worker: Int, lane: Lane?, rate: Int = 48_000): Job? {
        if (closed || now - lastPlayheadAt > ACTIVE_MS) return null
        val p = playhead
        // Only the 48 kHz path keeps a model state across windows; at 16 kHz every window is filtered alone.
        if (rate == 48_000 && lane != null && lane.generation == generation && lane.end >= p - GRID && lane.end < p + AHEAD &&
            lane.end < lane.spanEnd && done.endAt(lane.end) == null) {
            val s = lane.end
            var e = minOf(s + WINDOW, lane.spanEnd)
            listOfNotNull(done.nextStart(s), inflight.nextStart(s)).minOrNull()?.let { e = minOf(e, it) }
            val have = timeline.covered.endAt(s)
            if (have == null) { planLog(now, "lane waits at %.2f s".format(s / 48000.0)); return null }
            val end = windowEnd(now, s, e, have)
            if (end <= s) return null
            val from = lane.fed
            inflight.add(s, end)
            return Job(this, s, end, from, timeline.read(from, (end - from + Job.TAIL).toInt()), cont = true, worker = worker)
        }
        var s = Math.floorDiv(p, GRID) * GRID
        while (s < p + AHEAD) {
            val taken = done.endAt(s) ?: inflight.endAt(s)
            if (taken != null) { s = taken; continue }
            // Audio there yet? The very start of a stream may begin a little after the grid point.
            var have = timeline.covered.endAt(s)
            if (have == null) {
                val next = timeline.covered.nextStart(s)
                if (next == null || next - s >= GRID) { planLog(now, "no audio at %.2f s (playhead %.2f, decoded ${timeline.covered.list().joinToString { "%.2f–%.2f".format(it.first / 48000.0, it.second / 48000.0) }})".format(s / 48000.0, p / 48000.0)); return null }
                s = next; have = timeline.covered.endAt(s)!!
            }
            val quick = s - quickFrom in 0 until QUICK_ZONE
            // End on the whole-second grid (a window after a short one realigns), so windows stay whole.
            var e = Math.floorDiv(s + (if (quick) QUICK else WINDOW), GRID) * GRID
            if (e - s < GRID / 2) e += GRID
            listOfNotNull(done.nextStart(s), inflight.nextStart(s)).minOrNull()?.let { e = minOf(e, it) }
            val end = windowEnd(now, s, e, have)
            if (end <= s) return null
            val from = maxOf(timeline.covered.startAt(s) ?: s, s - WARM)
            // At 48 kHz reserve a whole lane stretch; at 16 kHz a lane can't continue, so claim just this window.
            inflight.add(s, if (rate == 48_000) s + Lane.SPAN else end)
            return Job(this, s, end, from, timeline.read(from, (end - from + Job.TAIL).toInt()), worker = worker)
        }
        return null
    }

    /** How much of [e] can be used: all of it when decoded, else a shortened window only when urgent/stalled. */
    private fun windowEnd(now: Long, s: Long, e: Long, have: Long): Long {
        if (have >= e + Job.TAIL) return e
        val stalled = now - lastAppendAt > STALL_MS
        val urgent = s - playhead < URGENT
        if (!stalled && !urgent) {
            planLog(now, "waits for audio at %.2f s (decoded to %.2f)".format(s / 48000.0, have / 48000.0))
            return 0
        }
        val end = if (stalled) minOf(e, have) else minOf(e, have - Job.TAIL)
        if (end - s < (if (stalled) MIN_LAST else QUICK / 2)) {
            planLog(now, "waits for audio at %.2f s (decoded to %.2f)".format(s / 48000.0, have / 48000.0))
            return 0
        }
        return end
    }

    /** Hands back the unused part of a lane's stretch (the worker left it for another reason, e.g. a new stream). */
    fun releaseLane(from: Long, to: Long) = synchronized(engine.lock) { inflight.remove(from, to) }

    /** A worker finished [job] (null: it failed). Sent as 16-bit PCM in base64. */
    fun deliver(job: Job, out: FloatArray?) {
        synchronized(engine.lock) {
            inflight.remove(job.start, job.end)
            // A failed window isn't retried at once (it would likely fail again in a loop): the page waits, then gives up.
            done.add(job.start, job.end)
        }
        if (out == null || closed) return
        val bytes = ByteArray(out.size * 2)
        for (i in out.indices) {
            val v = (out[i].coerceIn(-1f, 1f) * 32767f).toInt()
            bytes[2 * i] = v.toByte(); bytes[2 * i + 1] = (v shr 8).toByte()
        }
        send(JSONObject().put("t", "win").put("id", id).put("s", job.start).put("pcm", Base64.getEncoder().encodeToString(bytes)))
    }

    private companion object {
        const val GRID = 48_000L          // windows start on whole seconds, so a small seek reuses them
        const val WINDOW = 4 * 48_000L
        const val QUICK = 48_000L
        const val QUICK_ZONE = 2 * 48_000L
        const val WARM = 48_000L
        const val AHEAD = 15 * 48_000L    // enough to ride out a slow window; further ahead is work lost to a seek or leaving
        const val MIN_LAST = 12_000L      // 250 ms: shorter windows click under the cross-fade
        const val URGENT = 72_000L        // 1.5 s: closer than this to the playhead, a partial window beats waiting
        const val STALL_MS = 1_500L
        const val ACTIVE_MS = 5_000L      // a page that stopped reporting its playhead (tab in the back) waits
    }
}
