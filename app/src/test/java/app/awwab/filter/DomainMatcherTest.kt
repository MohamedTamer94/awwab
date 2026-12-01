package app.awwab.filter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream

class DomainMatcherTest {
    private val m = DomainMatcher.fromDomains(sequenceOf("bad.com", "Evil.Example.org.", "# comment", ""))

    @Test fun blocksExactDomain() = assertTrue(m.isBlocked("bad.com"))
    @Test fun blocksSubdomains() = assertTrue(m.isBlocked("cdn.img.bad.com"))
    @Test fun normalizesCaseAndTrailingDot() = assertTrue(m.isBlocked("WWW.EVIL.example.org."))
    @Test fun doesNotBlockParentOfListedDomain() = assertFalse(m.isBlocked("example.org"))
    @Test fun doesNotBlockLookalikes() = assertFalse(m.isBlocked("notbad.com"))
    @Test fun skipsCommentsAndBlanks() = assertEquals(2, m.size)

    @Test
    fun readsGzipStreams() {
        val gz = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write("a.com\nb.com\n".toByteArray()) } }
        val g = DomainMatcher.fromGzipStreams(listOf(ByteArrayInputStream(gz.toByteArray())))
        assertTrue(g.isBlocked("x.b.com"))
    }

    @Test
    fun bundledListsBlockKnownSitesAndSpareMainstreamOnes() {
        val dir = listOf("src/main/assets/blocklists", "app/src/main/assets/blocklists").map(::File).first { it.exists() }
        val bundled = DomainMatcher.fromGzipStreams(dir.listFiles()!!.filter { it.name.endsWith(".gz") }.map { it.inputStream() })
        assertTrue("expected tens of thousands of domains", bundled.size > 50_000)
        listOf("pornhub.com", "www.xvideos.com", "dns.google", "cloudflare-dns.com").forEach {
            assertTrue("should block $it", bundled.isBlocked(it))
        }
        listOf("google.com", "youtube.com", "wikipedia.org", "whatsapp.net", "quran.com", "facebook.com", "gstatic.com")
            .forEach { assertFalse("should not block $it", bundled.isBlocked(it)) }
    }
}
