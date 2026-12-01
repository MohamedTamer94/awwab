package app.awwab.protection

/**
 * Decides, from the text visible on screen, whether the user is about to weaken protection.
 * Kept free of Android types so it can be unit-tested. Keywords cover English and Arabic
 * system languages; OEM wording varies, so each rule needs more than one signal.
 */
object GuardRules {

    data class Screen(
        val packageName: String,
        val texts: List<String>,
        /**
         * Class name of the window that just opened (activity or dialog), as the accessibility event reports it.
         * It does not change with the system language, so it backs up the word lists below.
         */
        val windowClass: String = "",
    )

    data class Context(
        val appLabel: String,
        /** Unique phrases that appear only on Awwab's own accessibility / device-admin detail pages. */
        val guardMarker: String,
        val adminMarker: String,
        /** The VPN is locked in (always-on + block connections without VPN): its settings can be closed. */
        val vpnLocked: Boolean,
        /** Device admin is already on; before that, its page is the activation screen and must stay open. */
        val adminActive: Boolean,
        /** The guard's own name as Android lists it ("حماية أوّاب"): its stop dialog shows this, not the marker. */
        val guardLabel: String = "",
        /** Awwab's package name: Samsung's VPN consent dialog cuts the label short ("أوّا…") but shows the package. */
        val appPackage: String = "",
    )

    enum class Reason { APP_INFO, UNINSTALL, ACCESSIBILITY, DEVICE_ADMIN, VPN_SETTINGS, OTHER_VPN }

    private val SETTINGS_PACKAGES = setOf(
        "com.android.settings",
        "com.miui.securitycenter",
        "com.hihonor.systemmanager",
        "com.huawei.systemmanager",
        "com.coloros.safecenter",
        "com.samsung.android.lool",
        // vivo / iQOO and Transsion (Tecno, Infinix, itel) keep their own security and phone-manager apps.
        // Names are from public package lists, not yet tried on those phones.
        "com.iqoo.secure",
        "com.vivo.permissionmanager",
        "com.transsion.phonemaster",
    )

    private val INSTALLER_PACKAGES = setOf(
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.miui.packageinstaller",
        "com.samsung.android.packageinstaller",
    )

    private const val VPN_DIALOGS = "com.android.vpndialogs"

    private val APP_INFO_WORDS = listOf(
        "force stop", "uninstall", "clear storage", "clear data", "storage & cache", "storage and cache",
        "فرض الإيقاف", "فرض إيقاف", "إيقاف إجباري", "إيقاف قسري", "فرض التوقف",
        "إلغاء التثبيت", "إلغاء تثبيت", "إزالة التثبيت", "مسح البيانات", "مسح التخزين", "التخزين وذاكرة التخزين",
    )
    private val UNINSTALL_WORDS = listOf(
        "uninstall", "إلغاء تثبيت", "إلغاء التثبيت", "إزالة تثبيت", "إزالة التثبيت", "حذف التطبيق", "إزالة",
    )
    /** Words on the "Stop <service>?" confirmation dialog, across OEMs and languages. */
    private val STOP_WORDS = listOf(
        "stop", "turn off", "disable", "إيقاف", "إيقاف التشغيل", "تعطيل", "إلغاء التفعيل", "أوقف",
    )
    /** Window class names of an app's details page and of the uninstall confirmation, in any system language. */
    private val APP_INFO_CLASSES = listOf("installedappdetails", "appinfo", "appdetail")
    private const val UNINSTALL_CLASS = "uninstall"

    private val VPN_WORDS = listOf("vpn", "always-on", "always on", "دائم التشغيل", "الشبكة الافتراضية")

    fun check(screen: Screen, ctx: Context): Reason? {
        val all = screen.texts.joinToString("\n").lowercase()
        val hasLabel = screen.texts.any { it.contains(ctx.appLabel) }
        fun hasAny(words: List<String>) = words.any { all.contains(it) }
        val cls = screen.windowClass.lowercase()

        return when (screen.packageName) {
            in INSTALLER_PACKAGES -> if (hasLabel && (hasAny(UNINSTALL_WORDS) || cls.contains(UNINSTALL_CLASS))) Reason.UNINSTALL else null
            // Another app asking to become the VPN. Ours is recognised by label, or by package where the label is cut.
            VPN_DIALOGS -> if (!hasLabel && (ctx.appPackage.isEmpty() || !all.contains(ctx.appPackage))) Reason.OTHER_VPN else null
            in SETTINGS_PACKAGES -> when {
                all.contains(ctx.guardMarker.lowercase()) -> Reason.ACCESSIBILITY
                // "Stop حماية أوّاب?" — the last step of switching the guard off, which lacks the marker phrase.
                // Any small screen naming the guard counts: the confirmation's wording follows the system language.
                ctx.guardLabel.isNotEmpty() && all.contains(ctx.guardLabel.lowercase()) &&
                    screen.texts.size <= 12 -> Reason.ACCESSIBILITY
                ctx.adminActive && all.contains(ctx.adminMarker.lowercase()) -> Reason.DEVICE_ADMIN
                hasLabel && (hasAny(APP_INFO_WORDS) || APP_INFO_CLASSES.any { cls.contains(it) }) -> Reason.APP_INFO
                ctx.vpnLocked && hasLabel && hasAny(VPN_WORDS) -> Reason.VPN_SETTINGS
                else -> null
            }
            else -> null
        }
    }

    /** Packages whose screens can weaken protection; only these are read on every change (battery). */
    fun watches(pkg: String) = pkg in SETTINGS_PACKAGES || pkg in INSTALLER_PACKAGES || pkg == VPN_DIALOGS

    /** Browser address-bar view IDs, by package. */
    val BROWSER_URL_BARS = mapOf(
        "com.android.chrome" to "com.android.chrome:id/url_bar",
        "com.chrome.beta" to "com.chrome.beta:id/url_bar",
        "com.brave.browser" to "com.brave.browser:id/url_bar",
        "com.microsoft.emmx" to "com.microsoft.emmx:id/url_bar",
        "com.sec.android.app.sbrowser" to "com.sec.android.app.sbrowser:id/location_bar_edit_text",
        "org.mozilla.firefox" to "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
        "com.opera.browser" to "com.opera.browser:id/url_field",
        "com.opera.mini.native" to "com.opera.mini.native:id/url_field",
        "com.kiwibrowser.browser" to "com.kiwibrowser.browser:id/url_bar",
        "com.vivaldi.browser" to "com.vivaldi.browser:id/url_bar",
        "com.duckduckgo.mobile.android" to "com.duckduckgo.mobile.android:id/omnibarTextInput",
    )

    /** "https://m.Example.com/path?q" or "example.com/x" → "m.example.com". */
    fun hostOf(urlBarText: String): String? {
        // Chrome may append a status to the address for accessibility:
        // "example.com. Connection is not secure" / "example.com. الاتصال غير آمن".
        var s = urlBarText.trim().lowercase().split(Regex("\\s+")).firstOrNull().orEmpty()
        s = s.substringAfter("://")
        s = s.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
        s = s.trimEnd('.', ',', '،')
        return s.takeIf { it.contains('.') && it.all { c -> c.isLetterOrDigit() || c == '.' || c == '-' } }
    }

    /** "https://www.google.com/search?q=a+b" → "a b"; plain search text is returned as is. */
    fun searchText(url: String): String {
        val q = Regex("[?&](q|query|search_query|p)=([^&#]*)").find(url)?.groupValues?.get(2)
            ?: return url
        return runCatching { java.net.URLDecoder.decode(q, "UTF-8") }.getOrDefault(q)
    }

    /**
     * Short-video pages on the web: "shorts" (YouTube Shorts, TikTok) or "reels" (Instagram, Facebook), else null.
     * Works on full addresses and on what a browser's address bar shows ("m.youtube.com/shorts/…").
     */
    fun shortVideo(url: String): String? {
        val u = url.trim().lowercase().substringAfter("://").removePrefix("www.").removePrefix("m.")
        return when {
            Regex("^(youtube\\.com|youtu\\.be)/shorts(/|\\?|$)").containsMatchIn(u) -> "shorts"
            Regex("^([a-z]+\\.)?tiktok\\.com(/|\\?|$)").containsMatchIn(u) -> "shorts"
            Regex("^instagram\\.com/(reels?|[^/]+/reels?)(/|\\?|$)").containsMatchIn(u) -> "reels"
            Regex("^(facebook\\.com|fb\\.com)/(reels?|watch/reels?)(/|\\?|$)").containsMatchIn(u) -> "reels"
            else -> null
        }
    }
}
