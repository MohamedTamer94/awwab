package app.awwab.ui

import app.awwab.ui.text.toArabicDigits
import org.junit.Assert.assertEquals
import org.junit.Test

class ArabicDigitsTest {
    @Test fun convertsNumbers() = assertEquals("٤٨", 48.toArabicDigits())
    @Test fun keepsOtherCharacters() = assertEquals("الإصدار ٠.١.٠", "الإصدار 0.1.0".toArabicDigits())
}
