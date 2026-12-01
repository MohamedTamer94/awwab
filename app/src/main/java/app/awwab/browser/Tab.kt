package app.awwab.browser

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession

/**
 * One tab. Restored tabs stay closed (no engine memory) until they are first shown.
 */
class Tab(
    val session: GeckoSession,
    private var pendingState: String? = null,
    private var pendingUrl: String? = null,
    /** A page's window.open(): the engine opens this session itself. */
    private val engineOpens: Boolean = false,
    /** Stable across restarts; names the tab's preview image on disk. */
    val key: String = java.util.UUID.randomUUID().toString(),
) {
    val id = nextId++
    /** Last screenshot of the page, for the tab grid. */
    var thumb by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    var desktop by mutableStateOf(false)
    /** The tab whose page opened this one (a link in a new tab, window.open); back returns there, like Chrome. */
    var opener: Tab? = null
    var url by mutableStateOf(pendingUrl ?: BrowserUrls.HOME)
    /** Back from the first page shows the new-tab page over the tab instead of leaving the browser. */
    var homeOverlay by mutableStateOf(false)
    val atHome: Boolean get() = url == BrowserUrls.HOME || homeOverlay
    var title by mutableStateOf("")
    /** The lock in the address bar: the engine's verdict on the page's connection, once it has one. */
    var secure by mutableStateOf(true)
    /** Who vouched for the page's certificate, for the site info sheet. */
    var certIssuer by mutableStateOf<String?>(null)
    var progress by mutableIntStateOf(100)
    /**
     * "Not secure" only once the page has finished loading. Gecko reports an insecure state for the new page
     * until its connection is up, so judging earlier showed a warning on every https page while it loaded.
     */
    val connectionBroken: Boolean get() = !secure && progress >= 100
    var canBack by mutableStateOf(false)
    var canForward by mutableStateOf(false)
    /** The engine's back/forward list, saved so tabs come back after the app is closed. */
    var state: String? = pendingState
    /**
     * The address this tab is on its way to. A fresh engine session first reports "about:blank";
     * while a real page is expected, that report is ignored so the new-tab page never flashes.
     */
    var expected: String? = pendingUrl?.takeIf { it != BrowserUrls.HOME }
    /** The last address the engine actually showed. */
    var committed: String = BrowserUrls.HOME

    /** A load was refused (blocked site, app link): go back to showing what's really there. */
    fun cancelPending() {
        if (expected == null) return
        expected = null
        url = committed
    }

    fun ensureOpen(runtime: GeckoRuntime) {
        if (session.isOpen || engineOpens) return
        session.open(runtime)
        val s = pendingState?.let { runCatching { GeckoSession.SessionState.fromString(it) }.getOrNull() }
        // The saved back/forward list can lag behind; use it only when it ends on the saved address.
        val stateUrl: String? = s?.let { st -> runCatching { st.getOrNull(st.currentIndex)?.uri as String? }.getOrNull() }
        val target = pendingUrl
        if (s != null && (target == null || target == stateUrl)) {
            expected = stateUrl?.takeIf { it != BrowserUrls.HOME }
            session.restoreState(s)
        } else {
            expected = target?.takeIf { it != BrowserUrls.HOME }
            session.loadUri(target ?: BrowserUrls.HOME)
        }
        pendingState = null
        pendingUrl = null
    }

    private companion object { var nextId = 1L }
}
