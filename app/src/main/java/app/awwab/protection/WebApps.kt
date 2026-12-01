package app.awwab.protection

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.net.Uri
import kotlinx.coroutines.launch
import app.awwab.R

/**
 * Social media through Awwab's browser instead of their apps: a home-screen icon that opens the site in the
 * browser (where images are filtered, people blurred, Reels/Shorts blocked, ads removed), and the real app blocked.
 */
object WebApps {
    const val EXTRA_ID = "web_app_id"
    data class WebApp(val id: String, val name: String, val url: String, val packages: List<String>, val iconRes: Int)

    val ALL = listOf(
        WebApp("facebook", "Facebook", "https://m.facebook.com/", listOf("com.facebook.katana", "com.facebook.lite"), R.drawable.webapp_facebook),
        WebApp("instagram", "Instagram", "https://www.instagram.com/", listOf("com.instagram.android"), R.drawable.webapp_instagram),
        WebApp("x", "X", "https://x.com/", listOf("com.twitter.android"), R.drawable.webapp_x),
        WebApp("youtube", "YouTube", "https://m.youtube.com/", listOf("com.google.android.youtube"), R.drawable.webapp_youtube),
    )

    const val EXTRA_WEB_APP = "app.awwab.WEB_APP"

    /** Which of our web-app shortcuts are on the home screen now (the user may have added or removed them). */
    fun pinnedIds(context: Context): Set<String> = runCatching {
        context.getSystemService(ShortcutManager::class.java)?.pinnedShortcuts.orEmpty()
            .filter { it.isEnabled }.map { it.id.removePrefix("web_") }.toSet()
    }.getOrDefault(emptySet())

    fun installed(context: Context, a: WebApp) = a.packages.filter { runCatching { context.packageManager.getPackageInfo(it, 0) }.isSuccess }

    /** Asks the launcher to add the icon (it shows its own confirmation). Returns false if it can't. */
    fun pin(context: Context, a: WebApp): Boolean {
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return false
        if (!sm.isRequestPinShortcutSupported) return false
        val open = Intent(Intent.ACTION_VIEW, Uri.parse(a.url))
            .setComponent(ComponentName(context, "app.awwab.browser.BrowserActivity"))
            .putExtra(EXTRA_WEB_APP, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val info = ShortcutInfo.Builder(context, "web_${a.id}")
            .setShortLabel(a.name)
            .setIcon(icon(context, a))
            .setIntent(open)
            .build()
        // The original app is blocked only once the icon is really added (WebAppPinnedReceiver), never on a cancel:
        // blocking is instant but unblocking waits 24 hours.
        val added = android.app.PendingIntent.getBroadcast(
            context, 700 + ALL.indexOf(a),
            Intent(context, WebAppPinnedReceiver::class.java).putExtra(EXTRA_ID, a.id),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return runCatching { sm.requestPinShortcut(info, added.intentSender) }.getOrDefault(false)
    }

    /**
     * Bundled official icons (res/drawable-nodpi/webapp_*.png), not the installed app's: the real app may not be on
     * the phone at all.
     */
    private fun icon(context: Context, a: WebApp): Icon =
        Icon.createWithBitmap(BitmapFactory.decodeResource(context.resources, a.iconRes))
}

/** Called by the launcher once a web-app icon was added: now block the original app. */
class WebAppPinnedReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val a = WebApps.ALL.firstOrNull { it.id == intent.getStringExtra(WebApps.EXTRA_ID) } ?: return
        val repo = (context.applicationContext as app.awwab.AwwabApp).inAppRepository
        val pending = goAsync()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try { WebApps.installed(context, a).forEach { repo.enable(InAppRepository.appKey(it)) } } finally { pending.finish() }
        }
    }
}
