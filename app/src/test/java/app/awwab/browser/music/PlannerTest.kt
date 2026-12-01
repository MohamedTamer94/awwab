package app.awwab.browser.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Field

/** The planner must produce touching windows; a hole makes the page's covered() stop and give up. */
class PlannerTest {
    @Test
    fun windowsAreContiguousAcrossLanes() {
        val dir = System.getenv("AWWAB_MUSIC_TESTDATA")?.let(::File)
        assumeTrue("AWWAB_MUSIC_TESTDATA not set", dir?.isDirectory == true)
        val model = File(dir, "dpdfnet2_48khz_hr.onnx")
        val engine = MusicEngine(File(dir, "NO_SUCH_MODEL.onnx"), 1)
        engine.stop()
        val stream = MusicStream("test", "audio/webm; codecs=\"opus\"", engine) {}
        try {
            val sr = Job.SR
            val timeline = getPrivate(stream, "timeline") as Timeline
            timeline.write(0L, FloatArray((90 * sr).toInt()))
            setPrivate(stream, "playhead", 11L * sr)
            setPrivate(stream, "lastPlayheadAt", 0L)
            setPrivate(stream, "quickFrom", 11L * sr)
            setPrivate(stream, "lastAppendAt", 0L)

            val windows = ArrayList<Pair<Long, Long>>()
            Dpdf(model.path).use { d ->
                var lane: Lane? = null
                repeat(14) {
                    val job = stream.nextJob(0L, 0, lane) ?: return@repeat
                    windows += job.start to job.end
                    if (!job.cont) {
                        lane?.release()
                        lane = Lane(stream)
                    }
                    job.run(d, lane)
                    stream.deliver(job, null)
                }
                lane?.release()
            }

            assertTrue("expected at least 6 windows, got ${windows.size}: $windows", windows.size >= 6)
            for (i in 1 until windows.size) {
                assertEquals("gap before window $i: ${windows[i - 1]} then ${windows[i]}",
                    windows[i - 1].second, windows[i].first)
            }
        } finally {
            stream.close()
            engine.stop()
        }
    }

    /** The 16 kHz model can't carry state across windows; claiming a whole lane left 6 s holes. */
    @Test
    fun windowsAreContiguousWith16kModel() {
        val engine = MusicEngine(File("/nonexistent-model"), 1)
        engine.stop()
        val stream = MusicStream("test", "audio/webm; codecs=\"opus\"", engine) {}
        try {
            val sr = Job.SR
            val timeline = getPrivate(stream, "timeline") as Timeline
            timeline.write(0L, FloatArray((90 * sr).toInt()))
            setPrivate(stream, "playhead", 0L)
            setPrivate(stream, "lastPlayheadAt", 0L)
            setPrivate(stream, "quickFrom", 0L)
            setPrivate(stream, "lastAppendAt", 0L)

            val windows = ArrayList<Pair<Long, Long>>()
            repeat(20) {
                val job = stream.nextJob(0L, 0, null, 16_000) ?: return@repeat
                windows += job.start to job.end
                stream.deliver(job, null)
            }
            assertTrue("expected at least 6 windows, got ${windows.size}: $windows", windows.size >= 6)
            for (i in 1 until windows.size) {
                assertEquals("gap before window $i: ${windows[i - 1]} then ${windows[i]}",
                    windows[i - 1].second, windows[i].first)
            }
        } finally {
            stream.close()
            engine.stop()
        }
    }

    private fun getPrivate(o: Any, name: String): Any {
        val f: Field = o.javaClass.getDeclaredField(name)
        f.isAccessible = true
        return f.get(o)
    }

    private fun setPrivate(o: Any, name: String, v: Any) {
        val f: Field = o.javaClass.getDeclaredField(name)
        f.isAccessible = true
        f.set(o, v)
    }
}
