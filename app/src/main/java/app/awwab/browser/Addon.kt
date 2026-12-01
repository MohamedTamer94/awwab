package app.awwab.browser

import android.util.Log
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.WebExtension

/** Awwab's built-in browser add-on (assets/extensions/awwab): site icons, and later the image filter. */
object Addon {
    const val APP = "awwab"
    private const val URI = "resource://android/assets/extensions/awwab/"
    private const val ID = "browser@awwab.app"

    @Volatile var extension: WebExtension? = null
        private set
    private val waiting = mutableListOf<(WebExtension) -> Unit>()

    /** Installs (or updates) the add-on once per process; [onReady] runs on the main thread. */
    fun whenReady(runtime: GeckoRuntime, onReady: (WebExtension) -> Unit) {
        extension?.let { onReady(it); return }
        val first = waiting.isEmpty()
        waiting.add(onReady)
        if (!first) return
        runtime.webExtensionController.ensureBuiltIn(URI, ID).accept({ ext ->
            if (ext == null) return@accept
            extension = ext
            waiting.toList().forEach { it(ext) }
            waiting.clear()
        }, { e -> Log.e("AwwabAddon", "install failed", e) })
    }
}
