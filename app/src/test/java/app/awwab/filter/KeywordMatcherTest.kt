package app.awwab.filter

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class KeywordMatcherTest {
    private val dir = listOf("src/main/assets/keywords", "app/src/main/assets/keywords").map(::File).first { it.exists() }
    private fun list(name: String) = KeywordMatcher.parseList(File(dir, name).readText())
    private val m = KeywordMatcher(list("strong.txt"), list("words.txt"), list("phrases.txt"), list("help.txt"))

    @Test fun englishWords() {
        assertTrue(m.matches("sexy girls"))
        assertTrue(m.matches("nudes"))
    }
    @Test fun strongTermsSurviveObfuscation() {
        assertTrue(m.matches("p.o.r.n"))
        assertTrue(m.matches("p0rn hub"))
        assertTrue(m.matches("XVIDEOS"))
        assertTrue(m.matches("free pornhub", complete = false))
    }
    @Test fun leetWords() = assertTrue(m.matches("s3x video"))
    @Test fun arabicWithDiacriticsAndVariants() {
        assertTrue(m.matches("سِكْس"))
        assertTrue(m.matches("أفلام إباحية"))
        assertTrue(m.matches("شرموطة"))
    }
    @Test fun arabicDigits() = assertTrue(m.matches("٢a٧ba".replace("٢", "2").replace("٧", "7")))
    @Test fun franco() {
        assertTrue(m.matches("sks 3araby"))
        assertTrue(m.matches("2a7ba"))
    }
    @Test fun wholeWordsOnly() {
        assertFalse(m.matches("كسر الخاطر"))
        assertFalse(m.matches("مكسب"))
        assertFalse(m.matches("sextant"))
        assertFalse(m.matches("essex county"))
        assertFalse(m.matches("Middlesex"))
        assertFalse(m.matches("zebra"))
        assertFalse(m.matches("weekend in sussex"))
    }
    @Test fun ordinarySearchesPass() {
        assertFalse(m.matches("مواقيت الصلاة القاهرة"))
        assertFalse(m.matches("how to cook rice"))
        assertFalse(m.matches("تفسير سورة يوسف"))
        assertFalse(m.matches(""))
    }
    @Test fun helpSearchesAreNeverBlocked() {
        assertFalse(m.matches("ترك الإباحية"))
        assertFalse(m.matches("علاج إدمان الافلام الاباحية"))
        assertFalse(m.matches("porn addiction recovery"))
        assertFalse(m.matches("how to stop watching porn"))
        assertFalse(m.matches("nofap"))
        assertFalse(m.matches("حكم مشاهدة الافلام الاباحيه"))
    }
    @Test fun unfinishedLastWordWaits() {
        assertFalse("still typing 'sexton'", m.matches("se", complete = false))
        assertFalse(m.matches("sex", complete = false))
        assertTrue(m.matches("sex ", complete = false))
        assertTrue(m.matches("sex"))
    }
}
