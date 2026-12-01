package app.awwab.browser

import app.awwab.browser.PersonVote.Look
import app.awwab.browser.PersonVote.Target
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonVoteTest {
    private fun look(man: Float, woman: Float, px: Int = 160, face: Boolean = false, score: Float = 0.8f) =
        Look(floatArrayOf(man, woman, 0.01f, 0.01f, 0.01f), face, px, score)
    private val W = Target.WOMEN

    @Test fun oneClearLookDecidesAPicture() {
        assertFalse(PersonVote.decide(listOf(look(0.95f, 0.03f)), W).cover)
        assertTrue(PersonVote.decide(listOf(look(0.03f, 0.95f)), W).cover)
    }

    @Test fun unsureCountsAsTheTarget() = assertTrue(PersonVote.decide(listOf(look(0.6f, 0.38f)), W).cover)

    @Test fun aSharpLookOutweighsATinyOne() {
        // The tiny frame was unsure; a sharp crop says clearly a man.
        val v = PersonVote.decide(listOf(look(0.55f, 0.43f, px = 40), look(0.97f, 0.02f, px = 200)), W, PersonVote.VIDEO_EVIDENCE)
        assertFalse(v.cover)
    }

    @Test fun tinyLooksAloneNeverUncoverInVideo() {
        val tiny = List(5) { look(0.97f, 0.02f, px = 30) } // tiny looks count for at most 0.4
        assertTrue(PersonVote.decide(tiny, W, PersonVote.VIDEO_EVIDENCE).cover)
    }

    @Test fun aFaceTipsIt() {
        // Body alone 0.83 man (unsure at 0.85); with a face the bar is 0.8.
        assertTrue(PersonVote.decide(listOf(look(0.83f, 0.16f)), W).cover)
        assertFalse(PersonVote.decide(listOf(look(0.83f, 0.16f, face = true)), W).cover)
    }

    @Test fun oneWrongLookIsOutvoted() {
        val looks = listOf(look(0.95f, 0.04f), look(0.94f, 0.05f), look(0.45f, 0.53f))
        assertFalse(PersonVote.decide(looks, W, PersonVote.VIDEO_EVIDENCE).cover)
    }

    @Test fun womenStayCovered() {
        val looks = listOf(look(0.2f, 0.78f), look(0.1f, 0.88f, face = true))
        assertTrue(PersonVote.decide(looks, W, PersonVote.VIDEO_EVIDENCE).cover)
    }

    @Test fun oneMisreadDoesNotUncoverAWoman() {
        val looks = listOf(look(0.2f, 0.78f), look(0.9f, 0.08f), look(0.15f, 0.83f))
        assertTrue(PersonVote.decide(looks, W, PersonVote.VIDEO_EVIDENCE).cover)
    }

    @Test fun swapToAWomanIsCaught() {
        val pooled = PersonVote.decide(listOf(look(0.95f, 0.03f), look(0.94f, 0.04f)), W).female
        assertTrue(PersonVote.swapped(pooled, look(0.05f, 0.92f, face = true), W))
    }

    @Test fun aWomanMisreadAsAManKeepsHerHistory() {
        val pooled = PersonVote.decide(listOf(look(0.1f, 0.88f), look(0.08f, 0.9f)), W).female
        assertFalse(PersonVote.swapped(pooled, look(0.92f, 0.05f, face = true), W))
    }

    @Test fun tinyLooksDontTriggerASwap() =
        assertFalse(PersonVote.swapped(0.05f, look(0.05f, 0.92f, px = 30), W))

    @Test fun videoNeverCallsSomeoneNotAPerson() {
        val unsure = listOf(look(0.25f, 0.72f, score = 0.3f))
        assertFalse(PersonVote.decide(unsure, W).cover) // a picture: probably a pattern
        assertTrue(PersonVote.decide(unsure, W, allowNotPerson = false).cover)
    }

    @Test fun targetMen() {
        assertTrue(PersonVote.decide(listOf(look(0.95f, 0.03f)), Target.MEN).cover)
        assertFalse(PersonVote.decide(listOf(look(0.03f, 0.95f)), Target.MEN).cover)
    }

    // ---- fewer model calls, same safety ----

    @Test fun onlyClearAndWellSeenPeopleAreSettled() {
        assertTrue(PersonVote.settled(2.4f, 0.03f, 4))
        assertTrue(PersonVote.settled(2.4f, 0.97f, 4))
        assertFalse("borderline keeps being looked at", PersonVote.settled(2.4f, 0.3f, 4))
        assertFalse("one face look is not enough", PersonVote.settled(2.0f, 0.03f, 1))
        assertFalse("little evidence", PersonVote.settled(0.9f, 0.03f, 4))
    }

    @Test fun aBigChangeInAPersonsThumbnailTriggersALook() {
        val a = IntArray(64) { 100 }
        assertFalse(PersonVote.appearanceJumped(a, IntArray(64) { 108 }))   // small drift, same person
        assertTrue(PersonVote.appearanceJumped(a, IntArray(64) { 160 }))    // cut to someone else
        assertTrue("no thumbnail yet", PersonVote.appearanceJumped(null, a))
    }

    @Test fun aFaceAloneIsEnoughOnlyWhenItAlreadyCovers() {
        val woman = Look(floatArrayOf(0.01f, 0.97f, 0.005f, 0.005f, 0.01f), true, 160, 0.8f)
        val man = Look(floatArrayOf(0.97f, 0.01f, 0.005f, 0.005f, 0.01f), true, 160, 0.8f)
        assertTrue(PersonVote.faceAloneSuffices(woman, Target.WOMEN))
        assertFalse("a man's face never skips the body when covering women", PersonVote.faceAloneSuffices(man, Target.WOMEN))
        assertTrue(PersonVote.faceAloneSuffices(man, Target.MEN))
        assertFalse(PersonVote.faceAloneSuffices(woman, Target.BOTH))
        val girl = Look(floatArrayOf(0.01f, 0.01f, 0.01f, 0.95f, 0.02f), true, 160, 0.8f)
        assertFalse("a child is never settled by the face alone", PersonVote.faceAloneSuffices(girl, Target.WOMEN))
    }
}
