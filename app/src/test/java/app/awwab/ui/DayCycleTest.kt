package app.awwab.ui

import app.awwab.ui.garden.DayCycle
import app.awwab.ui.garden.GardenStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DayCycleTest {
    @Test fun fullDayAtNoonDarkAtMidnight() {
        assertEquals(1f, DayCycle.daylight(12f), 0.001f)
        assertEquals(0f, DayCycle.daylight(0f), 0.001f)
        assertEquals(0f, DayCycle.daylight(23f), 0.001f)
    }

    @Test fun lightRisesThroughTheMorningAndFallsInTheEvening() {
        assertTrue(DayCycle.daylight(6f) in 0.2f..0.8f)
        assertTrue(DayCycle.daylight(6.5f) > DayCycle.daylight(5.5f))
        assertTrue(DayCycle.daylight(18f) > DayCycle.daylight(19f))
    }

    @Test fun warmthPeaksAtDawnAndDuskNotAtNoon() {
        assertTrue(DayCycle.warmth(6f) > 0.9f)
        assertTrue(DayCycle.warmth(18.4f) > 0.9f)
        assertTrue(DayCycle.warmth(12f) < 0.05f)
    }

    @Test fun gardenNeverRunsOut() {
        assertEquals(60, GardenStage.nextMilestone(40))
        assertEquals(730, GardenStage.nextMilestone(365))
        assertEquals(1095, GardenStage.nextMilestone(1000))
        assertTrue(GardenStage.groveTrees(2000) >= GardenStage.groveTrees(60))
    }
}
