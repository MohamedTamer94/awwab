package app.awwab.suggest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SuggestionsTest {
    private val everything = SuggestionInputs(cleanDays = 5, protectionOn = true, sleepModeOn = true, hasPartner = true, fastingPlanned = true, duhaOn = true, fridayOn = true)

    @Test fun nothingToSuggestWhenEverythingIsOn() = assertNull(Suggestions.pick(everything, emptyMap(), 100))

    @Test fun protectionComesFirstEvenOnDayZero() =
        assertEquals("protection", Suggestions.pick(SuggestionInputs(cleanDays = 0), emptyMap(), 100)?.id)

    @Test fun onDayZeroOnlyProtectionIsOffered() =
        assertEquals(listOf("protection"), Suggestions.applicable(SuggestionInputs(cleanDays = 0)).map { it.id })

    @Test fun orderFollowsImportance() {
        val ids = Suggestions.applicable(SuggestionInputs(cleanDays = 3)).map { it.id }
        assertEquals(listOf("protection", "sleep", "partner", "fasting", "duha", "friday"), ids)
    }

    @Test fun aSnoozedOneRestsThenReturns() {
        val i = everything.copy(duhaOn = false, fridayOn = false)
        assertEquals("duha", Suggestions.pick(i, emptyMap(), 100)?.id)
        assertEquals("friday", Suggestions.pick(i, mapOf("duha" to 107L), 100)?.id)
        assertEquals("duha", Suggestions.pick(i, mapOf("duha" to 107L), 107)?.id)
    }

    @Test fun allSnoozedMeansNothing() {
        val i = everything.copy(fridayOn = false)
        assertNull(Suggestions.pick(i, mapOf("friday" to 200L), 100))
    }
}
