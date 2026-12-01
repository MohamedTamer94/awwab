package app.awwab.protection.fortress

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

class PhoneReadoutTest {
    @Test
    fun accountsAreKindsOnlyForTheOwner() {
        val out = """
            User UserInfo{0:المالك:4c13}:
              Accounts: 3
                Account {name=someone@gmail.com, type=com.google}
                Account {name=x, type=www.instagram.com}
                Account {name=y, type=www.instagram.com}

            User UserInfo{10:Work:30}:
              Accounts: 1
                Account {name=w, type=com.microsoft.workaccount}
        """.trimIndent()
        val a = PhoneReadout.accounts(out)
        assertEquals(listOf(PhoneReadout.Accounts("com.google", 1), PhoneReadout.Accounts("www.instagram.com", 2)), a)
        assertFalse(a.toString().contains("gmail"))
        assertEquals(emptyList<PhoneReadout.Accounts>(), PhoneReadout.accounts("User UserInfo{0:Owner:4c13}:\n  Accounts: 0\n"))
    }

    @Test
    fun usersOwnerAndResults() {
        assertEquals(1, PhoneReadout.extraUsers("Users:\n\tUserInfo{0:Owner:4c13} running\n\tUserInfo{95:DUAL_APP:20001010}\n"))
        assertEquals("app.awwab", PhoneReadout.owner("  Device Owner: \n    admin=ComponentInfo{app.awwab/app.awwab.protection.AwwabAdminReceiver}\n"))
        assertNull(PhoneReadout.owner("  Device Owner Type: -1\n"))
        assertEquals(PhoneReadout.Result.OK, PhoneReadout.dpm("Success: Device owner set to package app.awwab/x"))
        assertEquals(
            PhoneReadout.Result.ACCOUNTS,
            PhoneReadout.dpm("java.lang.IllegalStateException: Not allowed to set the device owner because there are already some accounts on the device."),
        )
        assertEquals(PhoneReadout.Result.XIAOMI, PhoneReadout.dpm("Neither user 2000 nor current process has android.permission.MANAGE_DEVICE_ADMINS."))
    }

    @Test
    fun selfSignedCertificateParsesAndVerifies() {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val der = SelfSignedCert.build(pair.public.encoded, pair.private)
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(der.inputStream()) as X509Certificate
        cert.verify(pair.public)
        assertEquals(pair.public, cert.publicKey)
        assertEquals("CN=awwab", cert.subjectX500Principal.name)
    }
}
