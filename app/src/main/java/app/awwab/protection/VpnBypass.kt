package app.awwab.protection

import android.content.Context
import android.content.Intent
import android.net.Uri
import app.awwab.sleep.SUGGESTED_RISKY

/**
 * Apps that run outside Awwab's VPN. Some banking and government apps (Nafath, Absher, banks) refuse to work
 * while any VPN is on; the user can let those through. Browsers and social apps can never be chosen, so this
 * can't become a way around the protection.
 */
object VpnBypass {
    private const val PREFS = "vpn_bypass"
    private const val KEY = "apps"

    /** Social and video apps that hold in-app browsers or feeds: never outside the protection. */
    private val NEVER = SUGGESTED_RISKY + setOf(
        "com.facebook.katana", "com.facebook.lite", "com.instagram.android", "com.twitter.android", "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill", "com.snapchat.android", "org.telegram.messenger", "org.thunderdog.challegram", "com.reddit.frontpage",
        "com.google.android.youtube", "com.discord", "com.pinterest", "com.tumblr", "com.vkontakte.android",
    )

    fun apps(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY, emptySet()).orEmpty().filter { allowed(context, it) }.toSet()

    fun set(context: Context, pkg: String, on: Boolean) {
        val now = apps(context).let { if (on) it + pkg else it - pkg }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY, now).apply()
        AwwabVpnService.restart(context)
    }

    /** Whether [pkg] may be chosen: not a browser (anything that opens web links) and not a social app. */
    fun allowed(context: Context, pkg: String): Boolean {
        if (pkg in NEVER) return false
        return !Browsers.opensWebLinks(context, pkg)
    }
}
