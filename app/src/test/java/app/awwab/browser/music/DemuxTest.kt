package app.awwab.browser.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Fixtures: 3 s tones made by ffmpeg (WebM/Opus in DASH style, fragmented MP4 with AAC and with Opus). */
class DemuxTest {
    private class Collect : DemuxSink {
        var config: AudioConfig? = null
        val times = ArrayList<Long>()
        val sizes = ArrayList<Int>()
        override fun onConfig(config: AudioConfig) { this.config = config }
        override fun onFrame(timeUs: Long, data: ByteArray) { times += timeUs; sizes += data.size }
    }

    private fun bytes(name: String) = javaClass.getResourceAsStream("/music/$name")!!.readBytes()

    /** Pushes the file in random pieces, like a page appending segments in odd sizes. */
    private fun run(name: String, mime: String, seed: Int = 1): Collect {
        val c = Collect()
        val d = Demuxer.forMime(mime, c)!!
        val b = bytes(name)
        val r = Random(seed)
        var p = 0
        while (p < b.size) { val n = minOf(b.size - p, 1 + r.nextInt(3000)); d.push(b.copyOfRange(p, p + n)); p += n }
        return c
    }

    @Test fun webmOpus() {
        for (seed in 1..5) {
            val c = run("tone.webm", "audio/webm; codecs=\"opus\"", seed)
            assertEquals("opus", c.config!!.codec)
            assertEquals(2, c.config!!.channels)
            assertEquals(151, c.times.size)
            assertEquals(-6_500L, c.times.first()) // ffmpeg's 6.5 ms codec delay (312 samples) taken off
            assertEquals(2_994_500L, c.times.last()) // WebM timecodes are whole ms: one step rounds to 21
            assertTrue(c.times.zipWithNext().all { (a, b) -> b - a in 19_000L..21_000L })
        }
    }

    @Test fun mp4Aac() {
        for (seed in 1..5) {
            val c = run("tone.mp4", "audio/mp4; codecs=\"mp4a.40.2\"", seed)
            val cfg = c.config!!
            assertEquals("aac", cfg.codec)
            assertEquals(44100, cfg.sampleRate)
            assertEquals(2, cfg.channels)
            assertEquals(131, c.times.size)
            assertEquals(0L, c.times.first())
            assertEquals(3_018_594L, c.times.last())
            assertTrue(c.sizes.all { it in 1..2000 })
        }
    }

    @Test fun mp4Opus() {
        val c = run("tone-opus.mp4", "audio/mp4; codecs=\"opus\"")
        assertEquals("opus", c.config!!.codec)
        assertEquals("OpusHead", String(c.config!!.csd, 0, 8))
        assertEquals(151, c.times.size)
        assertEquals(3_000_000L, c.times.last())
    }

    @Test fun abortThenNewInitSegment() {
        val c = Collect()
        val d = Demuxer.forMime("audio/webm;codecs=opus", c)!!
        val b = bytes("tone.webm")
        d.push(b.copyOfRange(0, b.size / 2))
        val before = c.times.size
        d.abort()
        d.push(b) // a fresh init segment and the whole stream again
        assertEquals(before + 151, c.times.size)
    }

    @Test fun unsupportedMimes() {
        val c = Collect()
        assertEquals(null, Demuxer.forMime("video/webm; codecs=\"vp9\"", c))
        assertEquals(null, Demuxer.forMime("audio/mp4; codecs=\"ec-3\"", c))
        assertNotNull(Demuxer.forMime("video/mp4; codecs=\"avc1.64001f, mp4a.40.2\"", c))
    }
}
