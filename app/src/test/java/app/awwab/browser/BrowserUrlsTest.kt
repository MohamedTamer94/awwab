package app.awwab.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserUrlsTest {
    private fun isSearch(s: String) = BrowserUrls.fromInput(s).startsWith("https://www.google.com/search?safe=active&q=")

    @Test fun bareDomainGetsHttps() = assertEquals("https://example.com", BrowserUrls.fromInput("example.com"))
    @Test fun pathKept() = assertEquals("https://ar.wikipedia.org/wiki/x", BrowserUrls.fromInput("ar.wikipedia.org/wiki/x"))
    @Test fun schemeKept() = assertEquals("http://example.com", BrowserUrls.fromInput("http://example.com"))
    @Test fun ipAndLocalhost() {
        assertEquals("https://192.168.1.1", BrowserUrls.fromInput("192.168.1.1"))
        assertEquals("https://localhost:8080", BrowserUrls.fromInput("localhost:8080"))
    }
    @Test fun wordsAreSearches() {
        assertTrue(isSearch("how to pray fajr"))
        assertTrue(isSearch("صلاة الفجر"))
        assertTrue(isSearch("quran"))
        assertTrue(isSearch("1.5"))
    }
    @Test fun arabicSearchEncoded() = assertTrue(BrowserUrls.fromInput("قرآن").endsWith("%D9%82%D8%B1%D8%A2%D9%86"))
    @Test fun display() {
        assertEquals("example.com", BrowserUrls.display("https://www.example.com/a?b"))
        assertEquals("", BrowserUrls.display(BrowserUrls.HOME))
    }
    @Test fun host() = assertEquals("m.example.com", BrowserUrls.host("https://user@M.Example.com:443/x"))
}

class SiteNameTest {
    @Test fun names() {
        assertEquals("Youtube", siteName("m.youtube.com"))
        assertEquals("Wikipedia", siteName("ar.wikipedia.org"))
        assertEquals("Google", siteName("google.com.eg"))
        assertEquals("Bbc", siteName("bbc.co.uk"))
        assertEquals("X", siteName("x.com"))
    }

    @Test fun topSitesByDistinctPages() {
        val h = listOf(
            Page("https://a.com/1", "", 3), Page("https://a.com/2", "", 2), Page("https://www.b.org/", "", 5),
        )
        val s = topSites(h, emptySet())
        assertEquals(listOf("a.com", "b.org"), s.map { it.host })
        assertEquals(listOf("b.org"), topSites(h, setOf("a.com")).map { it.host })
    }
}

class UtilityHostTest {
    @Test fun skips() {
        assertTrue(isUtilityHost("192.168.1.9"))
        assertTrue(isUtilityHost("auth.wikimedia.org"))
        assertTrue(!isUtilityHost("quran.com"))
    }

    @Test fun shownKeepsTheWholeAddress() {
        assertEquals("example.com/a/b?c=1#d", BrowserUrls.shown("https://www.example.com/a/b?c=1#d"))
        assertEquals("example.com", BrowserUrls.shown("https://example.com/"))
        assertEquals("", BrowserUrls.shown(BrowserUrls.HOME))
    }
    @Test fun shownKeepsPlainHttpVisible() = assertEquals("http://example.com/x", BrowserUrls.shown("http://www.example.com/x"))
    @Test fun hostEndSplitsHostFromPath() {
        assertEquals(11, BrowserUrls.hostEnd("example.com/a/b"))
        assertEquals(11, BrowserUrls.hostEnd("example.com?x=1"))
        assertEquals(18, BrowserUrls.hostEnd("http://example.com/x"))
        assertEquals(11, BrowserUrls.hostEnd("example.com"))
    }
    @Test fun hostEndNeverPassesTheScheme() = assertEquals(7, BrowserUrls.hostEnd("http://"))
}
