package app.awwab.partner

import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneDigitsTest {
    private fun d(phone: String, cc: String?) = PartnerActions.internationalDigits(phone, cc)

    @Test fun egyptLocal() = assertEquals("201012345678", d("010 1234 5678", "20"))
    @Test fun saudiLocal() = assertEquals("966501234567", d("0501234567", "966"))
    @Test fun saudiWithoutZero() = assertEquals("966501234567", d("501234567", "966"))
    @Test fun plusKeepsCountry() = assertEquals("201012345678", d("+20 101 234 5678", "966"))
    @Test fun doubleZero() = assertEquals("971501234567", d("00971 50 123 4567", "20"))
    @Test fun alreadyInternational() = assertEquals("201012345678", d("201012345678", "20"))
    @Test fun unknownCountry() = assertEquals("01012345678", d("01012345678", null))
}
