package app.awwab.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateLogicTest {

    @Test fun parsesTagsAndFlavorSuffixes() {
        assertEquals(listOf(1, 2, 3), UpdateLogic.parseVersion("v1.2.3"))
        assertEquals(listOf(1, 2, 3), UpdateLogic.parseVersion("1.2.3-arm32"))
        assertEquals(listOf(1, 0), UpdateLogic.parseVersion(" 1.0 "))
        assertNull(UpdateLogic.parseVersion("latest"))
        assertNull(UpdateLogic.parseVersion("v1.x"))
        assertNull(UpdateLogic.parseVersion(""))
    }

    @Test fun newerComparesNumericallyNotAsText() {
        assertTrue(UpdateLogic.isNewer("v1.0.10", "1.0.9"))
        assertTrue(UpdateLogic.isNewer("v1.1", "1.0.9-arm32"))
        assertFalse(UpdateLogic.isNewer("v1.0", "1.0.0"))
        assertFalse(UpdateLogic.isNewer("v0.9.9", "1.0.0"))
        assertFalse(UpdateLogic.isNewer("nightly", "1.0.0"))
    }

    @Test fun picksTheApkForThisFlavor() {
        val names = listOf("SHA256SUMS", "awwab-1.0.3-arm32.apk", "awwab-1.0.3-arm64.apk")
        assertEquals("awwab-1.0.3-arm64.apk", UpdateLogic.pickApk(names, "arm64"))
        assertEquals("awwab-1.0.3-arm32.apk", UpdateLogic.pickApk(names, "arm32"))
        assertNull(UpdateLogic.pickApk(listOf("SHA256SUMS"), "arm64"))
    }

    @Test fun parsesSha256sumOutput() {
        val a = "a".repeat(64)
        val b = "B".repeat(64)
        val sums = UpdateLogic.parseSums("$a  awwab-1.0.3-arm64.apk\n$b *awwab-1.0.3-arm32.apk\ngarbage\n")
        assertEquals(a, sums["awwab-1.0.3-arm64.apk"])
        assertEquals("b".repeat(64), sums["awwab-1.0.3-arm32.apk"])
        assertEquals(2, sums.size)
    }

    @Test fun hexIsLowerCaseAndPadded() {
        assertEquals("000fff", UpdateLogic.hex(byteArrayOf(0, 15, -1)))
    }

    @Test fun dueAfterIntervalOrWhenClockGoesBack() {
        val day = UpdateLogic.CHECK_INTERVAL_MS
        assertTrue(UpdateLogic.isDue(now = 1000, lastCheck = 0))
        assertFalse(UpdateLogic.isDue(now = 1000 + day - 1, lastCheck = 1000))
        assertTrue(UpdateLogic.isDue(now = 1000 + day, lastCheck = 1000))
        assertTrue(UpdateLogic.isDue(now = 500, lastCheck = 1000))
    }

    @Test fun onlySameAppNewerAndSameKeyIsAccepted() {
        val key = setOf("abc")
        assertTrue(UpdateLogic.acceptable("app.awwab", "app.awwab", 20, 12, key, key))
        assertFalse(UpdateLogic.acceptable("app.evil", "app.awwab", 20, 12, key, key))
        assertFalse(UpdateLogic.acceptable("app.awwab", "app.awwab", 12, 12, key, key))
        assertFalse(UpdateLogic.acceptable("app.awwab", "app.awwab", 20, 12, setOf("other"), key))
        assertFalse(UpdateLogic.acceptable("app.awwab", "app.awwab", 20, 12, emptySet(), emptySet()))
    }
}
