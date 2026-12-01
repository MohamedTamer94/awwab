package app.awwab.journey

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JourneyMathTest {
    private val today = 20_000L

    @Test fun firstStepOpensAtOnce() = assertEquals(1, JourneyMath.open(JourneyState(), today))

    @Test fun oneStepPerDay() {
        val s = JourneyState(done = mapOf(1 to today))
        assertNull(JourneyMath.open(s, today))
        assertEquals(2, JourneyMath.open(s, today + 1))
    }

    @Test fun missedDaysDoNotSkipSteps() =
        assertEquals(3, JourneyMath.open(JourneyState(done = mapOf(1 to today - 10, 2 to today - 9)), today))

    @Test fun clockBackwardsWaits() = assertNull(JourneyMath.open(JourneyState(done = mapOf(1 to today + 1)), today))

    @Test fun endsAfterForty() =
        assertNull(JourneyMath.open(JourneyState(done = (1..40).associateWith { today - 100 + it }), today))
}
