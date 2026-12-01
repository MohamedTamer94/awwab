package app.awwab.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CoolingOffTest {
    @Test fun canLengthen() = assertEquals(72, CoolingOff.resolveChange(48, 72))
    @Test fun cannotShorten() = assertEquals(48, CoolingOff.resolveChange(48, 24))
    @Test fun ignoresUnsupportedValues() = assertEquals(24, CoolingOff.resolveChange(24, 1))
    @Test fun settingsOffersOnlyEqualOrLonger() = assertEquals(listOf(48, 72), CoolingOff.allowedChanges(48))
    @Test fun defaultIsAnOption() = assert(CoolingOff.DEFAULT_HOURS in CoolingOff.OPTIONS_HOURS)
}
