package app.awwab.protection

import app.awwab.protection.GuardRules.Reason
import app.awwab.protection.GuardRules.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuardRulesTest {
    private val ctx = GuardRules.Context("أوّاب", "يحرس أوّاب", "يمنع إزالة أوّاب", vpnLocked = true, adminActive = true)
    private fun check(pkg: String, vararg texts: String, c: GuardRules.Context = ctx) = GuardRules.check(Screen(pkg, texts.toList()), c)

    @Test fun blocksOurAppInfoInEnglish() = assertEquals(Reason.APP_INFO, check("com.android.settings", "App info", "أوّاب", "Force stop", "Uninstall"))
    @Test fun blocksOurAppInfoInArabic() = assertEquals(Reason.APP_INFO, check("com.android.settings", "معلومات التطبيق", "أوّاب", "فرض الإيقاف"))
    @Test fun allowsOtherAppsInfo() = assertNull(check("com.android.settings", "WhatsApp", "Force stop", "Uninstall"))
    @Test fun allowsAppListShowingOurName() = assertNull(check("com.android.settings", "Apps", "أوّاب", "WhatsApp", "YouTube"))
    @Test fun blocksUninstallDialog() = assertEquals(Reason.UNINSTALL, check("com.google.android.packageinstaller", "أوّاب", "Do you want to uninstall this app?"))
    @Test fun allowsUpdateDialog() = assertNull(check("com.google.android.packageinstaller", "أوّاب", "Do you want to update this app?"))
    @Test fun blocksOurAccessibilityPage() = assertEquals(Reason.ACCESSIBILITY, check("com.android.settings", "حماية أوّاب", "يحرس أوّاب من الإيقاف"))
    @Test fun blocksOurDeviceAdminPage() = assertEquals(Reason.DEVICE_ADMIN, check("com.android.settings", "Deactivate", "يمنع إزالة أوّاب بسهولة"))
    @Test fun allowsAdminActivationScreen() = assertNull(check("com.android.settings", "Activate", "يمنع إزالة أوّاب بسهولة", c = ctx.copy(adminActive = false)))
    @Test fun blocksVpnSettingsOnceLocked() = assertEquals(Reason.VPN_SETTINGS, check("com.android.settings", "VPN", "أوّاب", "Always-on VPN"))
    @Test fun allowsVpnSettingsWhileSettingUp() = assertNull(check("com.android.settings", "VPN", "أوّاب", "Always-on VPN", c = ctx.copy(vpnLocked = false)))
    @Test fun blocksOtherVpnAppsConsent() = assertEquals(Reason.OTHER_VPN, check("com.android.vpndialogs", "Connection request", "FreeVPN wants to set up a VPN"))
    @Test fun allowsOurOwnVpnConsent() = assertNull(check("com.android.vpndialogs", "Connection request", "أوّاب wants to set up a VPN"))
    @Test fun allowsOurOwnVpnConsentWhenSamsungCutsTheLabel() = assertNull(
        GuardRules.check(
            GuardRules.Screen("com.android.vpndialogs", listOf("Connection request", "أوّا… ( app.awwab.debug) wants to set up a VPN connection")),
            GuardRules.Context("أوّاب", "m", "a", vpnLocked = false, adminActive = false, appPackage = "app.awwab.debug"),
        ),
    )
    private fun checkIn(pkg: String, cls: String, vararg texts: String) =
        GuardRules.check(Screen(pkg, texts.toList(), cls), ctx.copy(guardLabel = "حماية أوّاب"))

    // System language is neither English nor Arabic: only the window class and the app label are left.
    @Test fun blocksAppInfoInAnyLanguageByClass() = assertEquals(Reason.APP_INFO,
        checkIn("com.android.settings", "com.android.settings.applications.InstalledAppDetailsTop", "Informations sur l'appli", "أوّاب", "Forcer l'arrêt"))
    @Test fun allowsAppListByClass() = assertNull(
        checkIn("com.android.settings", "com.android.settings.applications.ManageApplications", "Applis", "أوّاب", "WhatsApp"))
    @Test fun blocksUninstallDialogInAnyLanguageByClass() = assertEquals(Reason.UNINSTALL,
        checkIn("com.google.android.packageinstaller", "com.android.packageinstaller.UninstallerActivity", "أوّاب", "Voulez-vous désinstaller cette appli ?"))
    @Test fun allowsUpdateDialogByClass() = assertNull(
        checkIn("com.google.android.packageinstaller", "com.android.packageinstaller.PackageInstallerActivity", "أوّاب", "Mettre à jour ?"))
    @Test fun blocksStopGuardDialogInAnyLanguage() = assertEquals(Reason.ACCESSIBILITY,
        checkIn("com.android.settings", "android.app.AlertDialog", "Arrêter حماية أوّاب ?", "Annuler", "OK"))
    @Test fun blocksVivoAndTranssionSettingsApps() {
        assertEquals(Reason.APP_INFO, check("com.iqoo.secure", "App info", "أوّاب", "Force stop"))
        assertEquals(Reason.APP_INFO, check("com.transsion.phonemaster", "App info", "أوّاب", "Force stop"))
    }

    @Test fun ignoresOtherApps() = assertNull(check("com.whatsapp", "أوّاب", "Uninstall"))

    @Test fun hostFromFullUrl() = assertEquals("m.example.com", GuardRules.hostOf("https://m.Example.com/a?b"))
    @Test fun hostFromBareDomain() = assertEquals("example.com", GuardRules.hostOf("example.com/x"))
    @Test fun searchTextIsNotAHost() = assertNull(GuardRules.hostOf("how to pray"))
    @Test fun hostWithChromeStatusSuffix() = assertEquals("xvideos.com", GuardRules.hostOf("xvideos.com. Connection is not secure"))
    @Test fun hostWithArabicStatusSuffix() = assertEquals("example.com", GuardRules.hostOf("example.com. الاتصال غير آمن"))

    @Test fun shortVideos() {
        assertEquals("shorts", GuardRules.shortVideo("https://m.youtube.com/shorts/abc123"))
        assertEquals("shorts", GuardRules.shortVideo("youtube.com/shorts/abc"))
        assertEquals("shorts", GuardRules.shortVideo("https://www.tiktok.com/@x/video/1"))
        assertEquals("reels", GuardRules.shortVideo("https://www.instagram.com/reels/xyz/"))
        assertEquals("reels", GuardRules.shortVideo("instagram.com/reel/xyz"))
        assertEquals("reels", GuardRules.shortVideo("https://m.facebook.com/reel/123"))
        assertNull(GuardRules.shortVideo("https://m.youtube.com/watch?v=abc"))
        assertNull(GuardRules.shortVideo("https://www.instagram.com/someone/"))
        assertNull(GuardRules.shortVideo("https://www.youtube.com/@channel/shortsandmore"))
    }

    @Test fun stopGuardDialogIsProtected() {
        val c = ctx.copy(guardLabel = "حماية أوّاب")
        assertEquals(GuardRules.Reason.ACCESSIBILITY, GuardRules.check(GuardRules.Screen("com.android.settings", listOf("إيقاف حماية أوّاب؟", "إلغاء", "إيقاف")), c))
        assertEquals(GuardRules.Reason.ACCESSIBILITY, GuardRules.check(GuardRules.Screen("com.android.settings", listOf("Stop حماية أوّاب?", "Cancel", "Stop")), c))
    }
}
