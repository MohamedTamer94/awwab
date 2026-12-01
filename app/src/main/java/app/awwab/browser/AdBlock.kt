package app.awwab.browser

import android.content.Context
import android.util.Log
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController

/**
 * The ad blocker: uBlock Origin (GPL-3.0, gorhill/uBlock), built in from assets/extensions/ublock (trimmed: its
 * 12 MB malware URL list is left out, Awwab's DNS filter covers that; only English and Arabic texts kept).
 * It updates its filter lists from the internet by itself; it sends nothing about the user.
 * Lists on by default (assets.json): uBlock's own, EasyList, EasyPrivacy, Peter Lowe's, plus Liste AR (Arabic
 * sites), AdGuard Ads, AdGuard Mobile Ads, mobile app banners, popup overlays and cookie notices.
 */
object AdBlock {
    private const val URI = "resource://android/assets/extensions/ublock/"
    private const val ID = "uBlock0@raymondhill.net"
    private const val PREFS = "browser_settings"
    private const val KEY = "adblock"
    private const val LISTS = "adblock_lists"
    /** Raise when the default lists change: the add-on is reinstalled once so it picks them up. */
    private const val LISTS_VERSION = 2

    @Volatile private var ext: WebExtension? = null

    fun isOn(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)

    /** Installs (or updates) it once per process, then applies the user's choice. */
    fun start(context: Context, runtime: GeckoRuntime) {
        if (ext != null) return
        val c = runtime.webExtensionController
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val install = {
            c.ensureBuiltIn(URI, ID).accept({ e ->
                ext = e ?: return@accept
                prefs.edit().putInt(LISTS, LISTS_VERSION).apply()
                apply(runtime, isOn(context))
            }, { t -> Log.e("AwwabAdBlock", "install failed", t) })
        }
        if (prefs.getInt(LISTS, 0) >= LISTS_VERSION) { install(); return }
        // The list choice is kept by the add-on from its first start: start it afresh to apply the new defaults.
        c.list().accept({ all ->
            val old = all?.firstOrNull { it.id == ID }
            if (old == null) install() else c.uninstall(old).accept({ install() }, { install() })
        }, { install() })
    }

    fun set(context: Context, runtime: GeckoRuntime, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
        apply(runtime, on)
    }

    private fun apply(runtime: GeckoRuntime, on: Boolean) {
        val e = ext ?: return
        val c = runtime.webExtensionController
        val r = if (on) c.enable(e, WebExtensionController.EnableSource.APP) else c.disable(e, WebExtensionController.EnableSource.APP)
        r.accept({ updated -> if (updated != null) ext = updated }, { t -> Log.w("AwwabAdBlock", "enable/disable failed", t) })
    }
}
