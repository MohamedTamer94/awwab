package app.awwab.browser

import android.content.Context
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime

/**
 * The browser's own switches. They are conveniences, not protections, so they change instantly
 * (same store as the ad blocker and music filter). Only the browser process reads them.
 */
object BrowserSettings {
    private const val PREFS = "browser_settings"
    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Page text follows the phone's font size unless the person picked one. */
    fun textAuto(c: Context) = p(c).getBoolean("text_auto", true)
    fun textScale(c: Context) = p(c).getFloat("text_scale", 1f)
    fun forceZoom(c: Context) = p(c).getBoolean("force_zoom", false)
    fun askDownload(c: Context) = p(c).getBoolean("ask_download", true)
    /** Awwab's own password manager (on) or the system's autofill service such as Bitwarden (off). */
    fun ownPasswords(c: Context) = p(c).getBoolean("own_passwords", true)
    fun systemAutofill(c: Context) = p(c).getBoolean("system_autofill", false)
    /** -1 = never chosen: keep the engine's default. */
    fun cookies(c: Context) = p(c).getInt("cookies", -1)
    fun neverSave(c: Context): Set<String> = p(c).getStringSet("never_save", emptySet()) ?: emptySet()

    fun setText(c: Context, auto: Boolean, scale: Float) = p(c).edit().putBoolean("text_auto", auto).putFloat("text_scale", scale).apply()
    fun setForceZoom(c: Context, on: Boolean) = p(c).edit().putBoolean("force_zoom", on).apply()
    fun setAskDownload(c: Context, on: Boolean) = p(c).edit().putBoolean("ask_download", on).apply()
    fun setOwnPasswords(c: Context, on: Boolean) = p(c).edit().putBoolean("own_passwords", on).apply()
    fun setSystemAutofill(c: Context, on: Boolean) = p(c).edit().putBoolean("system_autofill", on).apply()
    fun setCookies(c: Context, behavior: Int) = p(c).edit().putInt("cookies", behavior).apply()
    fun addNeverSave(c: Context, host: String) = p(c).edit().putStringSet("never_save", neverSave(c) + host).apply()
    fun clearNeverSave(c: Context) = p(c).edit().remove("never_save").apply()

    /** The cookie choices offered, in order. */
    val cookieChoices = listOf(ContentBlocking.CookieBehavior.ACCEPT_ALL, ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS, ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY)

    fun apply(c: Context, runtime: GeckoRuntime) {
        val s = runtime.settings
        if (textAuto(c)) s.automaticFontSizeAdjustment = true
        else { s.automaticFontSizeAdjustment = false; s.fontSizeFactor = textScale(c) }
        s.forceUserScalableEnabled = forceZoom(c)
        s.loginAutofillEnabled = ownPasswords(c)
        val cookies = cookies(c)
        if (cookies >= 0) s.contentBlocking.setCookieBehavior(cookies)
    }
}
