package app.awwab.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class SitePermissionsTest {
    @Test fun allSavedYesAllows() = assertEquals(Decision.ALLOW, decide(listOf(true, true)))
    @Test fun anySavedNoDenies() = assertEquals(Decision.DENY, decide(listOf(true, false)))
    @Test fun undecidedAsks() = assertEquals(Decision.ASK, decide(listOf(true, null)))
    @Test fun nothingToDecideAsks() = assertEquals(Decision.ASK, decide(emptyList()))
    @Test fun hostIsTheSameWithOrWithoutWww() {
        assertEquals("example.com", permissionHost("https://www.example.com/page?x=1"))
        assertEquals("example.com", permissionHost("https://Example.com"))
        assertEquals("example.com", permissionHost("www.example.com"))
    }
    @Test fun sameSiteIgnoresWww() = assertEquals(true, sameSite("https://www.example.com", "https://example.com/login"))
}
