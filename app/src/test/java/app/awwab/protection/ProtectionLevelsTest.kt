package app.awwab.protection

import org.junit.Assert.assertEquals
import org.junit.Test

class ProtectionLevelsTest {
    // The Recommended level as the app now applies it: people blurred in images only (videos are opt-in, beta).
    private val recommended = InAppState(
        keywords = true, images = true, shorts = true, reels = true, otherBrowsers = true,
        people = true, peopleMedia = "images", reveal = "balanced",
    )

    @Test fun recommendedMeansImagesOnly() = assertEquals(ProtectionLevels.RECOMMENDED, ProtectionLevels.current(recommended))

    @Test fun optingIntoVideoKeepsTheLevel() =
        assertEquals(ProtectionLevels.RECOMMENDED, ProtectionLevels.current(recommended.copy(peopleMedia = "both")))

    @Test fun videosOnlyIsCustom() =
        assertEquals(ProtectionLevels.CUSTOM, ProtectionLevels.current(recommended.copy(peopleMedia = "videos")))

    @Test fun strictFollowsTheSameRule() {
        val strict = recommended.copy(reveal = "strict")
        assertEquals(ProtectionLevels.STRICT, ProtectionLevels.current(strict))
        assertEquals(ProtectionLevels.STRICT, ProtectionLevels.current(strict.copy(peopleMedia = "both")))
    }
}
