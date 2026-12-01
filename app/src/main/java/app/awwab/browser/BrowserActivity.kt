package app.awwab.browser

import app.awwab.browser.music.Music
import app.awwab.browser.music.MusicModel
import app.awwab.browser.music.MusicPort
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import android.app.PendingIntent
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import app.awwab.AwwabApp
import app.awwab.BuildConfig
import app.awwab.quick.QuickAccess
import app.awwab.R
import app.awwab.data.Gender
import app.awwab.data.UserSettings
import app.awwab.filter.Blocklists
import app.awwab.filter.Keywords
import app.awwab.protection.GuardRules
import app.awwab.protection.InAppState
import app.awwab.protection.InterventionActivity
import app.awwab.ui.text.LocalGender
import app.awwab.ui.theme.AwwabTheme
import app.awwab.protection.WebApps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.ContentDelegate
import org.mozilla.geckoview.GeckoSession.NavigationDelegate
import org.mozilla.geckoview.GeckoSession.ProgressDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.StorageController
import androidx.compose.ui.graphics.asImageBitmap
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse

/** A prompt from the page waiting for the user (alert, confirm, text, a <select> list). */
sealed class PagePrompt(val result: GeckoResult<PromptResponse>) {
    class Alert(val p: PromptDelegate.AlertPrompt, r: GeckoResult<PromptResponse>) : PagePrompt(r)
    class Confirm(val p: PromptDelegate.ButtonPrompt, r: GeckoResult<PromptResponse>) : PagePrompt(r)
    class Text(val p: PromptDelegate.TextPrompt, r: GeckoResult<PromptResponse>) : PagePrompt(r)
    class Choice(val p: PromptDelegate.ChoicePrompt, r: GeckoResult<PromptResponse>) : PagePrompt(r)
    /** "Save this password?" after a sign-in form was sent. */
    class SaveLogin(
        val req: PromptDelegate.AutocompleteRequest<org.mozilla.geckoview.Autocomplete.LoginSaveOption>,
        val option: org.mozilla.geckoview.Autocomplete.LoginSaveOption, r: GeckoResult<PromptResponse>,
    ) : PagePrompt(r)
    /** Which saved account to fill into the form. */
    class SelectLogin(val req: PromptDelegate.AutocompleteRequest<org.mozilla.geckoview.Autocomplete.LoginSelectOption>, r: GeckoResult<PromptResponse>) : PagePrompt(r)
}

enum class Sheet { NONE, TABS, BOOKMARKS, HISTORY, DOWNLOADS, SETTINGS, SITE_SETTINGS, PASSWORDS }

/** A site asking for location, camera or microphone; [answer] gets the decision and whether to remember it. */
class SitePrompt(val host: String, val kinds: List<SiteKind>, val answer: (allow: Boolean, remember: Boolean) -> Unit)

/** A download waiting for "yes" (the page's answer is held open until then). */
class DownloadAsk(val response: WebResponse, val name: String, val size: Long, val host: String?)

/** A page asking to open another app (tel:, mailto:, intent:, app links). */
class ExternalAsk(val uri: String, val intent: Intent)

class ClosedTab(val url: String, val title: String, val state: String?)

/** What "clear browsing data" should remove. */
data class ClearOptions(
    val history: Boolean = true, val cookies: Boolean = true, val cache: Boolean = true,
    val permissions: Boolean = false, val passwords: Boolean = false, val downloads: Boolean = false,
)

private const val MAX_REVEALS = 5
private const val REVEAL_WINDOW = 10 * 60_000L
private const val REVEAL_PAUSE = 10 * 60_000L

class DownloadJob(val id: Int, val name: String, val total: Long) {
    var done by mutableLongStateOf(0L)
}

private const val DOWNLOAD_CHANNEL = "downloads"
private const val MAX_CLOSED = 10

fun formatSize(b: Long): String = when {
    b < 0 -> ""
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> "%.0f KB".format(b / 1024.0)
    b < 1024L * 1024 * 1024 -> "%.1f MB".format(b / 1048576.0)
    else -> "%.2f GB".format(b / 1073741824.0)
}

data class ContextTarget(val link: String?, val image: String?)

data class FindState(val query: String = "", val current: Int = 0, val total: Int = 0)

/**
 * The Awwab browser: Firefox's engine (GeckoView) with Awwab's protection built in.
 * Tabs, bookmarks, history and downloads stay on the phone.
 */
class BrowserActivity : ComponentActivity() {
    private val app get() = application as AwwabApp
    private val runtime by lazy { Gecko.runtime(this) }
    private val store get() = app.browserStore
    val favicons get() = app.favicons
    private val thumbDir by lazy { java.io.File(filesDir, "browser/thumbs").apply { mkdirs() } }
    private lateinit var view: PageView
    /** Pull-to-refresh around the page. */
    lateinit var swipe: androidx.swiperefreshlayout.widget.SwipeRefreshLayout
        private set

    val tabs = mutableStateListOf<Tab>()
    var current by mutableIntStateOf(0)
    var sheet by mutableStateOf(Sheet.NONE)
    var prompt by mutableStateOf<PagePrompt?>(null)
    /** Long-press menu target: a link, an image, or both (an image inside a link). */
    var contextTarget by mutableStateOf<ContextTarget?>(null)
    var fullScreen by mutableStateOf(false)
    var isDefault by mutableStateOf(false)
    /** Find in page: null when the find bar is closed. */
    var find by mutableStateOf<FindState?>(null)
    /** Set to focus the address bar (e.g. tapping the search box on the new-tab page). */
    var focusAddress by mutableIntStateOf(0)
    var adBlock by mutableStateOf(true)
        private set
    /** The music filter (an add-on, off by default); [musicSetup] is shown while it's being set up. */
    var music by mutableStateOf(false)
    var musicSetup by mutableStateOf<Music.Setup?>(null)
    var musicAsk by mutableStateOf(false)
    /** Questions waiting for the person; the first is shown. */
    val sitePrompts = mutableStateListOf<SitePrompt>()
    var downloadAsk by mutableStateOf<DownloadAsk?>(null)
    var externalAsk by mutableStateOf<ExternalAsk?>(null)
    /** The lock icon's sheet: site info and this site's permissions. */
    var siteInfo by mutableStateOf(false)
    var clearDialog by mutableStateOf(false)
    var cookieDialog by mutableStateOf(false)
    /** The last tabs closed, newest first, for "reopen closed tab". */
    val closedTabs = mutableStateListOf<ClosedTab>()
    /** Settings the pages show through; read again by the settings screens after a change. */
    var settingsVersion by mutableIntStateOf(0)
    val sitePermissions get() = app.sitePermissions
    val passwords get() = Gecko.passwords(this)
    @Volatile private var inApp = InAppState()

    private var filePrompt: Pair<PromptDelegate.FilePrompt, GeckoResult<PromptResponse>>? = null
    private val pickOne = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val (p, r) = filePrompt ?: return@registerForActivityResult
        filePrompt = null
        if (uri == null) { r.complete(p.dismiss()); return@registerForActivityResult }
        lifecycleScope.launch { val f = withContext(Dispatchers.IO) { localCopy(listOf(uri)) }; r.complete(if (f.isEmpty()) p.dismiss() else p.confirm(this@BrowserActivity, f[0])) }
    }
    private val pickMany = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val (p, r) = filePrompt ?: return@registerForActivityResult
        filePrompt = null
        if (uris.isEmpty()) { r.complete(p.dismiss()); return@registerForActivityResult }
        lifecycleScope.launch { val f = withContext(Dispatchers.IO) { localCopy(uris) }; r.complete(if (f.isEmpty()) p.dismiss() else p.confirm(this@BrowserActivity, f.toTypedArray())) }
    }

    /** The engine can't always open a picker's content:// link, so the chosen files are copied into the app's cache
     *  (under their own names) and given to the page from there. The previous picks are deleted first. */
    private fun localCopy(uris: List<android.net.Uri>): List<android.net.Uri> {
        val dir = java.io.File(cacheDir, "picked").apply { deleteRecursively(); mkdirs() }
        return uris.mapIndexedNotNull { i, uri ->
            runCatching {
                val name = contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }?.replace('/', '_')?.takeIf { it.isNotBlank() } ?: "file$i"
                val out = java.io.File(java.io.File(dir, "$i").apply { mkdirs() }, name)
                contentResolver.openInputStream(uri)!!.use { input -> out.outputStream().use { input.copyTo(it) } }
                android.net.Uri.fromFile(out)
            }.getOrNull()
        }
    }

    val tab: Tab? get() = tabs.getOrNull(current)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (BuildConfig.DEBUG) Music.logFile = java.io.File(filesDir, "debug.log")
        enableEdgeToEdge()
        // Load the block lists and keywords now so the first page check is instant.
        lifecycleScope.launch(Dispatchers.IO) { Blocklists.get(this@BrowserActivity); Keywords.get(this@BrowserActivity) }
        lifecycleScope.launch { app.inAppRepository.state.collect { inApp = it } }
        lifecycleScope.launch { app.settingsRepository.settings.collect { userFemale = it.gender == Gender.FEMALE } }
        lifecycleScope.launch(Dispatchers.Default) { filter } // load the filter's models early

        view = PageView(this).apply { setAutofillEnabled(BrowserSettings.systemAutofill(this@BrowserActivity)); onPanStart = { hideVideoPatches() } } // the system's autofill service (Bitwarden…), only if chosen; otherwise Awwab's own passwords
        swipe = androidx.swiperefreshlayout.widget.SwipeRefreshLayout(this).apply {
            addView(view)
            setOnChildScrollUpCallback { _, _ -> !view.canPullToRefresh || tab?.atHome == true }
            setOnRefreshListener {
                tab?.session?.reload()
                postDelayed({ isRefreshing = false }, 8000) // never spin forever
            }
            setColorSchemeColors(getColor(R.color.ic_launcher_background))
        }
        Addon.whenReady(runtime) { ext -> tabs.forEach { attachAddon(it, ext) } }
        AdBlock.start(this, runtime)
        adBlock = AdBlock.isOn(this)
        music = Music.isOn(this)
        restoreTabs()
        handleIntent(intent)
        if (tabs.isEmpty()) addTab(BrowserUrls.HOME)
        show(current.coerceIn(tabs.indices))

        // Android gives first focus to the first text field (the address bar), popping the keyboard; give it to the page.
        view.postDelayed({ view.requestFocus() }, 300)

        val settingsFlow = app.settingsRepository.settings
        setContent {
            val settings by settingsFlow.collectAsState(initial = UserSettings())
            AwwabTheme {
                CompositionLocalProvider(LocalGender provides settings.gender) {
                    BrowserUi(this, swipe, store, female = settings.gender == Gender.FEMALE)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        isDefault = Build.VERSION.SDK_INT >= 29 && getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_BROWSER)
    }

    override fun onPause() {
        super.onPause()
        captureThumb()
        saveTabs()
    }

    override fun onDestroy() {
        if (isFinishing) tabs.forEach { if (it.session.isOpen) it.session.close() }
        super.onDestroy()
    }

    /** Links opened from other apps get their own tab. */
    private fun handleIntent(intent: Intent?) {
        val url = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_WEB_SEARCH, Intent.ACTION_SEARCH -> intent.getStringExtra("query")?.let(BrowserUrls::fromInput)
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let(BrowserUrls::fromInput)
            else -> null
        } ?: return
        val webApp = intent?.getBooleanExtra(WebApps.EXTRA_WEB_APP, false) == true
        intent?.action = null // don't reopen on rotation / recreate
        if (blocked(url)) { showBlocked(); return } // no empty tab left behind
        // A home-screen icon for a site (Facebook through Awwab): back to its tab if one is open, like an app.
        if (webApp) {
            val host = BrowserUrls.host(url)?.removePrefix("www.")?.removePrefix("m.")
            val i = tabs.indexOfFirst { t -> BrowserUrls.host(t.url)?.removePrefix("www.")?.removePrefix("m.") == host }
            if (host != null && i >= 0) { show(i); return }
        }
        addTab(url)
        show(tabs.lastIndex)
    }

    // ---- tabs ----

    fun addTab(url: String, engineOpens: Boolean = false): Tab {
        val t = Tab(GeckoSession(), pendingUrl = url, engineOpens = engineOpens)
        wire(t)
        tabs.add(t)
        return t
    }

    fun show(index: Int) {
        val t = tabs.getOrNull(index) ?: return
        if (t !== tab) captureThumb()
        if (find != null) closeFind()
        clearVideos()
        tabs.getOrNull(current)?.takeIf { it !== t && it.session.isOpen }?.session?.setActive(false)
        current = index
        t.ensureOpen(runtime)
        if (!t.session.isOpen) { // window.open(): wait for the engine to open it
            view.postDelayed({ if (tab === t) show(tabs.indexOf(t)) }, 50)
            return
        }
        if (view.session !== t.session) {
            view.releaseSession()
            view.setSession(t.session)
        }
        t.session.setActive(true)
    }

    fun closeTab(t: Tab) {
        val i = tabs.indexOf(t)
        if (i < 0) return
        MediaHub.deactivated(applicationContext, t.session)
        if (t.url.startsWith("http")) {
            closedTabs.add(0, ClosedTab(t.url, t.title, t.state))
            while (closedTabs.size > MAX_CLOSED) closedTabs.removeAt(closedTabs.lastIndex)
        }
        if (view.session === t.session) view.releaseSession()
        if (t.session.isOpen) t.session.close()
        tabs.removeAt(i)
        java.io.File(thumbDir, t.key + ".jpg").delete()
        if (tabs.isEmpty()) addTab(BrowserUrls.HOME)
        saveSoon()
        show(if (i <= current) (current - 1).coerceAtLeast(0) else current)
    }

    fun newTab(focus: Boolean = true) {
        addTab(BrowserUrls.HOME)
        show(tabs.lastIndex)
        sheet = Sheet.NONE
        if (focus) focusAddress++
    }

    /** Brings back the last closed tab with its back/forward list, like Chrome's "reopen closed tab". */
    fun reopenClosedTab() {
        val c = closedTabs.firstOrNull() ?: return
        closedTabs.removeAt(0)
        val t = Tab(GeckoSession(), pendingState = c.state, pendingUrl = c.url)
        t.title = c.title
        wire(t)
        tabs.add(t)
        show(tabs.lastIndex)
        sheet = Sheet.NONE
        saveSoon()
    }

    fun duplicateTab(src: Tab) {
        val t = Tab(GeckoSession(), pendingState = src.state, pendingUrl = src.url.takeIf { !src.atHome })
        t.title = src.title
        wire(t)
        tabs.add(t)
        show(tabs.lastIndex)
        sheet = Sheet.NONE
        saveSoon()
    }

    fun closeOtherTabs(keep: Tab) {
        tabs.toList().filter { it !== keep }.forEach { t ->
            MediaHub.deactivated(applicationContext, t.session)
            if (view.session === t.session) view.releaseSession()
            if (t.session.isOpen) t.session.close()
            java.io.File(thumbDir, t.key + ".jpg").delete()
            tabs.remove(t)
        }
        current = tabs.indexOf(keep)
        show(current)
        saveSoon()
    }

    fun closeAllTabs() {
        tabs.toList().forEach { t ->
            if (view.session === t.session) view.releaseSession()
            if (t.session.isOpen) t.session.close()
            java.io.File(thumbDir, t.key + ".jpg").delete()
        }
        tabs.clear()
        addTab(BrowserUrls.HOME)
        show(0)
        saveSoon()
    }

    fun openTabs() {
        captureThumb()
        sheet = Sheet.TABS
    }

    /** Screenshot of the visible tab for the tab grid, kept small (about 480px wide). */
    private fun captureThumb() {
        val t = tab ?: return
        if (!t.session.isOpen || view.session !== t.session || t.atHome || view.width == 0) return
        runCatching {
            view.capturePixels().accept({ bmp ->
                if (bmp == null) return@accept
                val w = 480
                val h = (bmp.height * w / bmp.width.toFloat()).toInt().coerceAtLeast(1)
                val small = android.graphics.Bitmap.createScaledBitmap(bmp, w, h, true)
                if (small !== bmp) bmp.recycle()
                t.thumb = small.asImageBitmap()
                lifecycleScope.launch(Dispatchers.IO) {
                    runCatching { java.io.File(thumbDir, t.key + ".jpg").outputStream().use { small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 70, it) } }
                }
            }, { })
        }
    }

    private fun loadThumb(t: Tab) {
        lifecycleScope.launch(Dispatchers.IO) {
            val f = java.io.File(thumbDir, t.key + ".jpg")
            val b = if (f.exists()) android.graphics.BitmapFactory.decodeFile(f.path) else null
            if (b != null) withContext(Dispatchers.Main) { if (t.thumb == null) t.thumb = b.asImageBitmap() }
        }
    }

    // ---- find in page, desktop site ----

    fun openFind() { find = FindState() }

    fun findText(text: String, backwards: Boolean = false, again: Boolean = false) {
        val t = tab ?: return
        val f = find ?: return
        find = f.copy(query = text)
        if (text.isEmpty()) { t.session.finder.clear(); find = FindState(); return }
        val flags = if (backwards) GeckoSession.FINDER_FIND_BACKWARDS else 0
        t.session.finder.find(if (again) null else text, flags).accept({ r ->
            if (r != null && find != null) find = find!!.copy(current = r.current, total = r.total)
        }, { })
    }

    fun closeFind() {
        tab?.session?.finder?.clear()
        find = null
    }

    /** Ad blocking on or off (for a site that breaks with it); reloads the page to apply. */
    fun toggleAdBlock() {
        adBlock = !adBlock
        AdBlock.set(this, runtime, adBlock)
        tab?.takeIf { !it.atHome }?.session?.reload()
    }

    /** Music filter on/off from the menu. The first time, it asks, downloads the model and checks the phone's speed. */
    fun toggleMusic() {
        if (!music && Music.installed(this) == null) { musicAsk = true; return }
        music = !music
        Music.setOn(this, music)
        tab?.takeIf { !it.atHome }?.session?.reload()
    }

    fun startMusicSetup() {
        musicAsk = false
        musicSetup = Music.Setup.Downloading(0, MusicModel.FULL2.bytes)
        lifecycleScope.launch(Dispatchers.IO) {
            val r = Music.setup(applicationContext) { p -> runOnUiThread { if (musicSetup != null) musicSetup = p } }
            runOnUiThread {
                if (r is Music.Setup.Ready && musicSetup != null) {
                    music = true
                    Music.setOn(this@BrowserActivity, true)
                    tab?.takeIf { !it.atHome }?.session?.reload()
                }
            }
        }
    }

    /** Closes the setup dialog (a download keeps going in the background and is kept if it finishes). */
    fun closeMusicSetup() { musicSetup = null }

    /** Settings for the page's music script, as JSON text: whether it's on, and its status lines. */
    private fun musicConfig(): String = org.json.JSONObject()
        .put("on", music && Music.isOn(this))
        .put("text", org.json.JSONObject()
            .put("loading", getString(R.string.music_page_loading))
            .put("waiting", getString(R.string.music_page_waiting))
            .put("tap", getString(R.string.music_page_tap))
            .put("unsupported", getString(R.string.music_page_unsupported))
            .put("failed", getString(R.string.music_page_failed))
            .put("plain", getString(R.string.music_page_plain)))
        .toString()

    fun toggleDesktop() {
        val t = tab ?: return
        t.desktop = !t.desktop
        t.session.settings.userAgentMode = if (t.desktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        t.session.settings.viewportMode = if (t.desktop) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        t.session.reload()
    }

    fun hideSite(host: String) {
        lifecycleScope.launch(Dispatchers.IO) { store.hideSite(host) }
    }

    /** Moves focus to the page so the address bar doesn't take it back. */
    fun focusPage() { view.requestFocus() }

    fun load(url: String) {
        val t = tab ?: return
        t.url = url
        t.homeOverlay = false
        t.expected = url.takeIf { it != BrowserUrls.HOME }
        t.session.loadUri(url)
    }

    private fun restoreTabs() {
        val (saved, selected) = runCatching { store.loadTabs() }.getOrDefault(emptyList<SavedTab>() to 0)
        saved.filter { it.url.isNotEmpty() || it.state != null }.forEach { st ->
            val t = Tab(GeckoSession(), pendingState = st.state, pendingUrl = st.url.ifEmpty { null }, key = st.key ?: java.util.UUID.randomUUID().toString())
            t.title = st.title
            wire(t)
            tabs.add(t)
            loadThumb(t)
        }
        current = selected
    }

    private val saver = Runnable { saveTabs() }

    /** Tabs are saved shortly after any change too, not only on pause, so a killed app loses nothing. */
    private fun saveSoon() {
        view.removeCallbacks(saver)
        view.postDelayed(saver, 1500)
    }

    private fun saveTabs() {
        val states = tabs.map { SavedTab(it.url, it.title, it.state, it.key) }
        val sel = current
        lifecycleScope.launch(Dispatchers.IO) { store.saveTabs(states, sel) }
    }

    // ---- protection ----

    /** The browser's own copy of the guard rules: blocked sites and blocked searches never load. */
    private fun blocked(uri: String): Boolean {
        val host = BrowserUrls.host(uri) ?: return false
        if (Blocklists.get(this).isBlocked(host)) return true
        if (inApp.keywords && Regex("[?&](q|query|search_query|p)=").containsMatchIn(uri) &&
            Keywords.get(this).matches(GuardRules.searchText(uri))
        ) return true
        return false
    }

    private fun shortBlocked(uri: String): Boolean = when (GuardRules.shortVideo(uri)) {
        "shorts" -> inApp.shorts
        "reels" -> inApp.reels
        else -> false
    }

    private fun shortClosed() {
        Toast.makeText(this, R.string.inapp_short_closed, Toast.LENGTH_SHORT).show()
    }

    private fun showBlocked() {
        startActivity(InterventionActivity.intent(this, InterventionActivity.MODE_BLOCKED))
    }

    /** tel:, mailto:, intent: and app links: the intent that would open them in the matching app. */
    private fun externalIntent(uri: String): Intent? = try {
        if (uri.startsWith("intent:")) Intent.parseUri(uri, Intent.URI_INTENT_SCHEME).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            component = null
            selector = null
        } else Intent(Intent.ACTION_VIEW, Uri.parse(uri))
    } catch (_: Exception) { null }

    /**
     * A page wants another app. It only gets a question if the person's own tap or typing led here;
     * a page that does it by itself (a redirect, a timer) is refused, so a site can't pull the person into apps.
     */
    private fun askExternal(uri: String, byPerson: Boolean) {
        if (!byPerson) { Toast.makeText(this, R.string.br_ext_blocked, Toast.LENGTH_SHORT).show(); return }
        val intent = externalIntent(uri) ?: run { Toast.makeText(this, R.string.br_no_app, Toast.LENGTH_SHORT).show(); return }
        externalAsk = ExternalAsk(uri, intent)
    }

    fun launchExternal(a: ExternalAsk) {
        externalAsk = null
        try {
            startActivity(a.intent)
        } catch (_: ActivityNotFoundException) {
            val fallback = a.intent.getStringExtra("browser_fallback_url")
            if (fallback != null && fallback.startsWith("http")) load(fallback)
            else Toast.makeText(this, R.string.br_no_app, Toast.LENGTH_SHORT).show()
        }
    }

    // ---- engine callbacks ----

    /** Messages from the built-in add-on, per tab. */
    private fun attachAddon(t: Tab, ext: org.mozilla.geckoview.WebExtension) {
        t.session.webExtensionController.setMessageDelegate(ext, object : org.mozilla.geckoview.WebExtension.MessageDelegate {
            override fun onMessage(nativeApp: String, message: Any, sender: org.mozilla.geckoview.WebExtension.MessageSender): GeckoResult<Any>? {
                val m = message as? org.json.JSONObject ?: return null
                return when (m.optString("type")) {
                    "iconNeeded" -> GeckoResult.fromValue(favicons.needed(m.optString("host")))
                    "icon" -> { favicons.save(m.optString("host"), m.optString("png")); GeckoResult.fromValue(true) }
                    "filterConfig" -> GeckoResult.fromValue(filterConfig())
                    "musicConfig" -> GeckoResult.fromValue(musicConfig())
                    "reveal" -> GeckoResult.fromValue(allowReveal())
                    "log" -> {
                        if (BuildConfig.DEBUG) runCatching { java.io.File(filesDir, "debug.log").appendText("page ${m.optString("msg").take(400)}\n") }
                        GeckoResult.fromValue(true)
                    }
                    "classify" -> classify(m.optString("key"), m.optString("img"))
                    // Videos: pages can't read hardware-decoded frames on Android, so the app captures the video's
                    // area from the screen. A blurred video is covered natively while its blur is lifted for the capture.
                    "vtrack" -> if (t.session === view.session) videoTrack(t, m) else GeckoResult.fromValue(false)
                    "vstop" -> { m.optString("id").let { if (it.isEmpty()) clearVideos() else stopVideo(it) }; GeckoResult.fromValue(true) }
                    // After a stop, the person chose to skip ahead: start checking again from scratch.
                    "vresume" -> { videos[m.optString("id")]?.let(::resumeVideo); GeckoResult.fromValue(true) }
                    else -> null
                }
            }

            /** The music filter's stream of audio from the page (music.js), while the filter is on. */
            override fun onConnect(port: org.mozilla.geckoview.WebExtension.Port) {
                if (music) MusicPort(applicationContext, port) else port.disconnect()
            }
        }, Addon.APP)
    }

    private val filter by lazy { ImageFilter.get(this) }
    @Volatile private var userFemale = false

    /** Settings for the page's add-on, as JSON text: whether to filter, and how long to hold to reveal. */
    private fun filterConfig(): String {
        val (s, p) = when (inApp.reveal) {
            "easy" -> 0 to 0
            "strict" -> -1 to 3000      // -1: suggestive images can't be revealed
            else -> 3000 to 1500
        }
        return org.json.JSONObject().put("enabled", filter.active(policy()) || filter.active(videoPolicy())).put("holdS", s).put("holdP", p)
            .put("video", filter.active(videoPolicy()))
            .put("text", getString(if (userFemale) R.string.br_hold_text_f else R.string.br_hold_text_m))
            .put("locked", getString(R.string.br_reveal_locked))
            .put("vstop", getString(R.string.br_video_stopped))
            .put("vskip", getString(R.string.br_video_skip))
            .put("vback", getString(R.string.br_video_back)).toString()
    }

    private val reveals = ArrayDeque<Long>()
    /** Shown when revealing pauses after many reveals in a short time. */
    var revealPause by mutableStateOf(false)

    /** Called after a completed hold. Many reveals in a few minutes pause revealing for a while. */
    private fun allowReveal(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now < pausedUntil) { revealPause = true; return false }
        while (reveals.isNotEmpty() && now - reveals.first() > REVEAL_WINDOW) reveals.removeFirst()
        if (reveals.size >= MAX_REVEALS) {
            pausedUntil = now + REVEAL_PAUSE
            reveals.clear()
            revealPause = true
            return false
        }
        reveals.addLast(now)
        val day = java.time.LocalDate.now().toEpochDay()
        lifecycleScope.launch(Dispatchers.IO) { store.addReveal(day) }
        return true
    }
    private var pausedUntil = 0L

    fun openMoment() {
        revealPause = false
        startActivity(QuickAccess.urgeIntent(this))
    }

    /** Pictures (and download previews): people are blurred if the user chose images or both. */
    private fun policy(): ImageFilter.Policy = policyFor(inApp.peopleMedia != "videos")

    /** Videos: people are followed and covered if the user chose videos or both; explicit scenes are always stopped. */
    private fun videoPolicy(): ImageFilter.Policy = policyFor(inApp.peopleMedia != "images")

    private fun policyFor(peopleHere: Boolean): ImageFilter.Policy {
        val target = when (inApp.peopleTarget) {
            "women" -> ImageFilter.Target.WOMEN
            "men" -> ImageFilter.Target.MEN
            "both" -> ImageFilter.Target.BOTH
            else -> if (userFemale) ImageFilter.Target.MEN else ImageFilter.Target.WOMEN
        }
        return ImageFilter.Policy(images = inApp.images, people = inApp.people && peopleHere, target = target)
    }

    // ---- videos: people followed frame by frame, covered by patches the app draws over the page ----
    // Pages can't read video frames on Android, so the app captures the video's area (already shrunk) from the
    // engine about five times a second, finds the people, and covers those of the target gender. Screen captures
    // don't see the app's own patches, so every frame is the clean video.

    private class VideoTrack(val id: String, val session: GeckoSession) {
        var rect = android.graphics.Rect()
        var playing = false
        var moving = false
        var busy = false
        var ready = false           // a frame was checked since the video last moved
        var frame = 0
        /** Explicit checks in a row that scored high; three stop the video. */
        var explicitHits = 0
        /** After one high score, the next frames are all checked, with the whole video covered meanwhile. */
        var suspect = 0
        var suspectCover: android.graphics.drawable.Drawable? = null
        var blocked = false
        var lastFrameAt = 0L
        var lastCheckedAt = 0L
        var lastSeen = 0L           // the page reports each video about every 0.4 s while it's on screen
        var avgMs = 80f
        var sig: IntArray? = null
        /** The cut-watcher's last thumbnail, and its bookkeeping (see [watchForCut]). */
        var watchSig: IntArray? = null
        var watching = false
        var lastWatchAt = 0L
        val tracks = ArrayList<ImageFilter.Track>()
        val patchMap = HashMap<Int, Patch>()
        var cover: android.graphics.drawable.Drawable? = null
        val waiters = ArrayList<GeckoResult<Any>>()
    }
    private val videos = HashMap<String, VideoTrack>()
    private val videoLoop = object : Runnable {
        override fun run() {
            val now = android.os.SystemClock.elapsedRealtime()
            // A video the page stopped reporting (removed, replaced, page gone): drop it and anything it drew.
            videos.values.filter { now - it.lastSeen > 2500 }.forEach { stopVideo(it.id) }
            for (v in videos.values) {
                if (v.busy || v.moving || v.blocked || v.session !== view.session) continue
                if (!v.playing && v.ready) continue // paused: its patches stay where they are
                if (now - v.lastFrameAt < frameInterval(v)) { watchForCut(v, now); continue }
                videoFrame(v)
            }
            if (videos.isNotEmpty()) swipe.postDelayed(this, 50)
        }
    }

    /** The page reports a video's place and state; answers "ready" once a frame has been checked and its patches
     *  are drawn (the page then lifts its own blur), "block" for explicit, or false while it can't be followed. */
    private fun videoTrack(t: Tab, m: org.json.JSONObject): GeckoResult<Any> {
        val id = m.optString("id")
        val v = videos.getOrPut(id) { VideoTrack(id, t.session) }
        v.lastSeen = android.os.SystemClock.elapsedRealtime()
        if (v.blocked) return GeckoResult.fromValue("block")
        v.moving = m.optBoolean("moving")
        v.playing = m.optBoolean("playing")
        if (v.moving) { v.ready = false; clearPatches(v); return GeckoResult.fromValue(false) }
        val r = android.graphics.Rect(m.optInt("x"), m.optInt("y"), m.optInt("x") + m.optInt("w"), m.optInt("y") + m.optInt("h"))
        if (!r.intersect(0, 0, view.width, view.height) || r.width() < 48 || r.height() < 48) return GeckoResult.fromValue(false)
        if (r != v.rect) { v.rect = r; v.ready = false } // patches stay until the next frame puts them right
        swipe.removeCallbacks(videoLoop); swipe.post(videoLoop)
        if (v.ready) return GeckoResult.fromValue("ready")
        return GeckoResult<Any>().also { v.waiters += it }
    }

    /**
     * Between the models' frames (they run only about every half second, to spare the battery), looks for a cut on
     * its own: a tiny capture (96 px, about a tenth of a frame's cost) every [WATCH_MS], compared as a 16×9 thumbnail,
     * no model. When the whole picture changed at once, the normal frame (people, gender) runs right away instead of
     * waiting out the interval, so someone new after a cut isn't on screen for the wait. The models' own schedule,
     * and how much work each frame does, are unchanged.
     */
    private fun watchForCut(v: VideoTrack, now: Long) {
        if (v.watching || !v.ready || !videoPolicy().people || now - v.lastWatchAt < WATCH_MS) return
        v.watching = true; v.lastWatchAt = now
        val r = android.graphics.Rect(v.rect)
        val s = minOf(1f, WATCH_SIDE.toFloat() / maxOf(r.width(), r.height()))
        val w = (r.width() * s).toInt().coerceAtLeast(1); val h = (r.height() * s).toInt().coerceAtLeast(1)
        runCatching {
            org.mozilla.geckoview.AwwabShot.capture(v.session, r, w, h).accept({ bmp ->
                v.watching = false
                if (bmp == null) return@accept
                val sig = signature(bmp)
                val prev = v.watchSig
                v.watchSig = sig
                val diff = prev?.let { p -> p.indices.sumOf { kotlin.math.abs(p[it] - sig[it]) } / sig.size } ?: return@accept
                if (diff > SCENE_CUT && !v.busy && !v.moving && !v.blocked && v.rect == r) {
                    videoFrame(v)
                }
            }, { v.watching = false })
        }.onFailure { v.watching = false }
    }

    private fun videoFrame(v: VideoTrack) {
        val r = android.graphics.Rect(v.rect)
        val s = minOf(1f, VIDEO_SIDE.toFloat() / maxOf(r.width(), r.height()))
        val w = (r.width() * s).toInt().coerceAtLeast(1); val h = (r.height() * s).toInt().coerceAtLeast(1)
        v.busy = true
        v.lastFrameAt = android.os.SystemClock.elapsedRealtime()
        val policy = videoPolicy()
        val fail = { v.busy = false }
        runCatching {
            org.mozilla.geckoview.AwwabShot.capture(v.session, r, w, h).accept({ bmp ->
                if (bmp == null) { fail(); return@accept }
                // Nothing changed on screen (a still scene, a talking head): keep the patches, skip the models.
                val sig = signature(bmp)
                val now = android.os.SystemClock.elapsedRealtime()
                val diff = v.sig?.let { prev -> prev.indices.sumOf { kotlin.math.abs(prev[it] - sig[it]) } / sig.size }
                val same = diff != null && diff < 3
                if (same && v.ready && now - v.lastCheckedAt < 1000 && v.suspect == 0) { fail(); return@accept }
                // Most of the picture changed at once: a new scene, so nobody's cover carries over.
                val cut = diff != null && diff > SCENE_CUT
                v.sig = sig
                v.watchSig = sig
                v.lastCheckedAt = now
                val frameNo = v.frame++
                val checkExplicit = frameNo % 5 == 0 || v.suspect > 0
                saveDebug("f${frameNo}_frame", bmp)
                filter.post {
                    val res = runCatching { filter.trackVideo(bmp, policy, v.tracks, now, cut, checkExplicit) }.getOrNull()
                    // What each patch shows: its own area of this frame, shrunk to a few pixels and drawn stretched,
                    // which looks like a heavy blur of what's underneath.
                    val looks = res?.boxes?.associate { (id, b) -> id to runCatching { tinyCrop(bmp, b) }.getOrNull() }.orEmpty()
                    runOnUiThread {
                        videoResult(v, r, res, looks)
                    }
                }
            }, { fail() })
        }.onFailure { fail() }
    }

    private fun tinyCrop(bmp: android.graphics.Bitmap, b: android.graphics.RectF): android.graphics.Bitmap {
        val l = (b.left * bmp.width).toInt().coerceIn(0, bmp.width - 1); val t = (b.top * bmp.height).toInt().coerceIn(0, bmp.height - 1)
        val w = ((b.right * bmp.width).toInt() - l).coerceIn(1, bmp.width - l); val h = ((b.bottom * bmp.height).toInt() - t).coerceIn(1, bmp.height - t)
        val tw = 6; val th = (6f * h / w).toInt().coerceIn(2, 12)
        return android.graphics.Bitmap.createScaledBitmap(android.graphics.Bitmap.createBitmap(bmp, l, t, w, h), tw, th, true)
    }

    /** One patch over a person: slides and resizes smoothly towards its target, but any side that must grow jumps
     *  at once (it's never late to cover). Fades out when the person is gone. */
    private inner class Patch(var shown: android.graphics.RectF) : android.graphics.drawable.Drawable() {
        var target = android.graphics.RectF(shown)
        var look: android.graphics.Bitmap? = null
        private var before: android.graphics.Bitmap? = null // the previous look, fading out
        private var mix = 1f
        var dying = false
        var fade = 1f
        private val image = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
        private val plain = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.rgb(58, 70, 64) }
        private val veil = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.argb(60, 16, 24, 20) }
        private val radius = 16 * resources.displayMetrics.density
        private val clip = android.graphics.Path()
        private val box = android.graphics.RectF()

        /** A new picture: cross-fades from the old one over about the time to the next check, so it flows. */
        fun show(img: android.graphics.Bitmap) {
            if (look == null) { look = img; return }
            before = look; look = img; mix = 0f
        }

        fun aim(t: android.graphics.RectF) {
            // Small changes (a hand moving) are ignored, so the patch stays calm.
            val dead = 0.06f * maxOf(target.width(), target.height())
            if (kotlin.math.abs(t.left - target.left) < dead && kotlin.math.abs(t.top - target.top) < dead &&
                kotlin.math.abs(t.right - target.right) < dead && kotlin.math.abs(t.bottom - target.bottom) < dead &&
                t.left >= shown.left && t.top >= shown.top && t.right <= shown.right && t.bottom <= shown.bottom) return
            target = android.graphics.RectF(t)
            shown.set(minOf(shown.left, t.left), minOf(shown.top, t.top), maxOf(shown.right, t.right), maxOf(shown.bottom, t.bottom))
            dying = false; fade = 1f
        }

        /** Moves a frame's worth; returns whether it still has somewhere to go. */
        fun step(dtMs: Float): Boolean {
            val k = 1f - kotlin.math.exp(-dtMs / 140f)
            fun ease(c: Float, t: Float) = if (kotlin.math.abs(t - c) < 0.5f) t else c + (t - c) * k
            shown.set(ease(shown.left, target.left), ease(shown.top, target.top), ease(shown.right, target.right), ease(shown.bottom, target.bottom))
            if (dying) fade = (fade - dtMs / 220f).coerceAtLeast(0f)
            if (mix < 1f) { mix = (mix + dtMs / 220f).coerceAtMost(1f); if (mix >= 1f) before = null }
            setBounds(shown.left.toInt() + view.left, shown.top.toInt() + view.top, shown.right.toInt() + view.left, shown.bottom.toInt() + view.top)
            return shown != target || (dying && fade > 0f) || mix < 1f
        }

        override fun draw(c: android.graphics.Canvas) {
            box.set(bounds)
            val a = (fade * 255).toInt()
            clip.reset(); clip.addRoundRect(box, radius, radius, android.graphics.Path.Direction.CW)
            c.save(); c.clipPath(clip)
            val img = look
            val old = before
            if (img != null) {
                if (old != null) { image.alpha = a; c.drawBitmap(old, null, box, image) }
                image.alpha = (a * (if (old != null) mix else 1f)).toInt(); c.drawBitmap(img, null, box, image)
            } else { plain.alpha = a; c.drawRect(box, plain) }
            veil.alpha = (60 * fade).toInt(); c.drawRect(box, veil)
            c.restore()
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    private var ticking = false
    private var lastTick = 0L
    private val ticker = object : android.view.Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            val dt = if (lastTick == 0L) 16f else ((frameTimeNanos - lastTick) / 1e6f).coerceIn(1f, 64f)
            lastTick = frameTimeNanos
            var more = false
            for (v in videos.values) {
                val gone = ArrayList<Int>()
                for ((id, p) in v.patchMap) { if (p.step(dt)) more = true; if (p.dying && p.fade <= 0f) gone += id }
                gone.forEach { swipe.overlay.remove(v.patchMap.remove(it)!!) }
            }
            swipe.invalidate()
            if (more) android.view.Choreographer.getInstance().postFrameCallback(this) else { ticking = false; lastTick = 0L }
        }
    }
    private fun animatePatches() {
        if (ticking) return
        ticking = true
        android.view.Choreographer.getInstance().postFrameCallback(ticker)
    }

    private fun videoResult(v: VideoTrack, r: android.graphics.Rect, res: ImageFilter.VideoResult?, looks: Map<Int, android.graphics.Bitmap?>) {
        v.busy = false
        if (videos[v.id] !== v) return
        if (res == null) return
        v.avgMs = 0.8f * v.avgMs + 0.2f * res.ms
        if (res.explicitChecked) {
            if (res.explicitScore >= ImageFilter.BLOCK_EXPLICIT_VIDEO) {
                v.explicitHits++
                // One high score: cover the whole video and check the next frames before deciding (the model misfires
                // now and then on ordinary scenes: close-ups, dark or skin-toned frames).
                if (v.explicitHits >= EXPLICIT_CONFIRM) {
                    v.blocked = true; v.suspect = 0; clearPatches(v); v.waiters.forEach { it.complete("block") }; v.waiters.clear(); return
                }
                v.suspect = EXPLICIT_CONFIRM
                coverWhole(v, r)
            } else {
                v.explicitHits = 0; v.suspect = 0; uncoverWhole(v)
            }
            if (v.suspect > 0) v.suspect--
        }
        if (v.moving || r != v.rect) return // it moved meanwhile: this frame's places are stale
        applyPatches(v, r, res.boxes, looks)
        if (!v.ready) { v.ready = true; v.waiters.forEach { it.complete("ready") }; v.waiters.clear() }
        if (res.sharp.isNotEmpty()) captureSharp(v, r, res.sharp.toMutableList())
    }

    /** Puts the covers for [boxes] (track id → area, 0..1 of the video) on screen. Used for the early cover (people
     *  just found, gender not judged yet) and again for the final result of the same frame. */
    private fun applyPatches(v: VideoTrack, r: android.graphics.Rect, boxes: List<Pair<Int, android.graphics.RectF>>,
                             looks: Map<Int, android.graphics.Bitmap?>) {
        v.cover?.let { swipe.overlay.remove(it); v.cover = null }
        val seen = HashSet<Int>()
        for ((id, b) in boxes) {
            seen += id
            val target = android.graphics.RectF(r.left + b.left * r.width(), r.top + b.top * r.height(), r.left + b.right * r.width(), r.top + b.bottom * r.height())
            val p = v.patchMap[id] ?: Patch(android.graphics.RectF(target)).also { v.patchMap[id] = it; swipe.overlay.add(it) }
            p.aim(target)
            looks[id]?.let { p.show(it) }
            p.step(0f)
        }
        for ((id, p) in v.patchMap) if (id !in seen) p.dying = true
        animatePatches()
    }

    /** Captures each listed person again, closer up (the frame is shrunk to 320 px; a person in it is often only
     *  ~60 px tall and their face too small to find), and adds what the model sees as one more look. */
    private fun captureSharp(v: VideoTrack, r: android.graphics.Rect, todo: MutableList<Pair<Int, android.graphics.RectF>>) {
        if (todo.isEmpty() || videos[v.id] !== v || v.moving || r != v.rect || v.blocked) { v.busy = false; return }
        v.busy = true
        val (id, b) = todo.removeAt(0)
        // The person's box with the same margin the model's crops use, in the page view's pixels.
        val mx = b.width() * 0.08f; val my = b.height() * 0.05f
        val box = android.graphics.Rect(
            (r.left + (b.left - mx) * r.width()).toInt(), (r.top + (b.top - my) * r.height()).toInt(),
            (r.left + (b.right + mx) * r.width()).toInt(), (r.top + (b.bottom + my) * r.height()).toInt(),
        )
        if (!box.intersect(r) || box.width() < 16 || box.height() < 16) { captureSharp(v, r, todo); return }
        val s = minOf(1f, SHARP_SIDE.toFloat() / maxOf(box.width(), box.height()))
        val w = (box.width() * s).toInt().coerceAtLeast(1); val h = (box.height() * s).toInt().coerceAtLeast(1)
        val policy = videoPolicy()
        runCatching {
            org.mozilla.geckoview.AwwabShot.capture(v.session, box, w, h).accept({ bmp ->
                if (bmp == null) { runOnUiThread { captureSharp(v, r, todo) }; return@accept }
                saveDebug("f${v.frame}_t${id}_sharp", bmp)
                filter.post {
                    runCatching { filter.judgeSharp(id, bmp, policy, v.tracks) }
                    runOnUiThread { captureSharp(v, r, todo) }
                }
            }, { runOnUiThread { captureSharp(v, r, todo) } })
        }.onFailure { captureSharp(v, r, todo) }
    }

    /** The whole video covered while a high explicit score is being confirmed. */
    private fun coverWhole(v: VideoTrack, r: android.graphics.Rect) {
        if (v.suspectCover != null) return
        val d = android.graphics.drawable.ColorDrawable(android.graphics.Color.rgb(58, 70, 64))
        d.setBounds(r.left + view.left, r.top + view.top, r.right + view.left, r.bottom + view.top)
        v.suspectCover = d; swipe.overlay.add(d); swipe.invalidate()
    }

    private fun uncoverWhole(v: VideoTrack) {
        v.suspectCover?.let { swipe.overlay.remove(it); v.suspectCover = null; swipe.invalidate() }
    }

    private fun resumeVideo(v: VideoTrack) {
        v.blocked = false; v.explicitHits = 0; v.suspect = 0; v.ready = false; v.sig = null
        v.tracks.clear(); uncoverWhole(v); clearPatches(v)
        swipe.removeCallbacks(videoLoop); swipe.post(videoLoop)
    }

    // ---- debug builds: (for a few minutes, on request from Settings → DEV) the filter's frames and crops ----

    private var saveCheckedAt = 0L
    private var saveUntil = 0L
    private var savedCount = 0
    /** Settings → DEV writes the end time to a file (the browser runs in its own process). */
    private fun savingDebug(): Boolean {
        if (!BuildConfig.DEBUG) return false
        val now = System.currentTimeMillis()
        if (now - saveCheckedAt > 5_000) {
            saveCheckedAt = now
            val until = runCatching { java.io.File(filesDir, "vdebug_until").readText().trim().toLong() }.getOrDefault(0L)
            if (until != saveUntil) { saveUntil = until; savedCount = 0 }
        }
        return now < saveUntil && savedCount < MAX_DEBUG_FILES
    }

    private fun saveDebug(name: String, bmp: android.graphics.Bitmap) {
        if (!savingDebug()) return
        savedCount++
        runCatching {
            val dir = java.io.File(filesDir, "vdebug").apply { mkdirs() }
            java.io.File(dir, "${System.currentTimeMillis()}_$name.jpg").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
        }
    }

    private fun clearPatches(v: VideoTrack) {
        uncoverWhole(v)
        v.patchMap.values.forEach { swipe.overlay.remove(it) }
        v.patchMap.clear()
        v.cover?.let { swipe.overlay.remove(it) }
        v.cover = null
        swipe.invalidate()
    }

    private fun stopVideo(id: String) {
        val v = videos.remove(id) ?: return
        clearPatches(v)
        v.waiters.forEach { it.complete(false) }
    }

    /** A pan or pinch is starting: the page moves before it can put its own blur back, so each followed video is
     *  covered whole (with a margin) until the page reports it's moving and blurs it itself. */
    private fun hideVideoPatches() {
        val e = view.height / 4
        for (v in videos.values) if (v.ready && !v.moving && v.cover == null) {
            val d = android.graphics.drawable.ColorDrawable(android.graphics.Color.rgb(58, 70, 64))
            // Only over the page itself, and only briefly: the page puts its own blur on as soon as it moves.
            d.setBounds(v.rect.left + view.left, maxOf(0, v.rect.top - e) + view.top, v.rect.right + view.left, minOf(view.height, v.rect.bottom + e) + view.top)
            v.cover = d; swipe.overlay.add(d); swipe.invalidate()
            swipe.postDelayed({ if (v.cover === d) { swipe.overlay.remove(d); v.cover = null; swipe.invalidate() } }, 800)
        }
    }

    private val VIDEO_FRAME_MS = 200L  // at most five frames a second

    /** Slower on slower phones (the models get at most about 40% of a core), in battery saver and when hot. */
    private fun frameInterval(v: VideoTrack): Long {
        // Only explicit scenes to catch (people aren't blurred in videos): one check a second is enough.
        var ms = maxOf(if (videoPolicy().people) VIDEO_FRAME_MS else 1000L, (v.avgMs * 2.5f).toLong())
        val pm = getSystemService(android.os.PowerManager::class.java)
        if (pm.isPowerSaveMode) ms *= 2
        if (android.os.Build.VERSION.SDK_INT >= 29 && pm.currentThermalStatus >= android.os.PowerManager.THERMAL_STATUS_MODERATE) ms *= 2
        return ms
    }

    /** A 16×9 gray thumbnail, to tell whether the picture changed since the last check. */
    private fun signature(bmp: android.graphics.Bitmap): IntArray {
        val small = android.graphics.Bitmap.createScaledBitmap(bmp, 16, 9, true)
        val px = IntArray(16 * 9)
        small.getPixels(px, 0, 16, 0, 0, 16, 9)
        return IntArray(px.size) { val c = px[it]; ((c shr 16 and 0xff) * 3 + (c shr 8 and 0xff) * 6 + (c and 0xff)) / 10 }
    }
    private val VIDEO_SIDE = 320       // captures are shrunk to this
    private val WATCH_SIDE = 96        // the cut-watcher's tiny captures
    private val WATCH_MS = 200L        // how often it looks (a tiny capture costs ~20 ms whatever its size, so this is the battery knob)
    private val SHARP_SIDE = 320       // a closer look at one person: their own box, up to this
    private val SCENE_CUT = 40         // mean change (0–255) of the 16×9 thumbnail that counts as a new scene
    private val EXPLICIT_CONFIRM = 3   // high explicit checks in a row before a video is stopped
    private val MAX_DEBUG_FILES = 1500

    private fun clearVideos() { videos.keys.toList().forEach { stopVideo(it) }; swipe.overlay.clear() }

    /** An image from the page (a small JPEG data URL) → "show", "blur" or "block". */
    private fun classify(key: String, dataUrl: String): GeckoResult<Any> {
        val result = GeckoResult<Any>()
        filter.submit(key, policy(), bitmap = {
            val b64 = dataUrl.substringAfter("base64,", "")
            val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }) { r ->
            result.complete(verdictOf(r))
        }
        return result
    }

    private fun verdictOf(r: ImageFilter.Result): String =
                when (r.verdict) {
                    ImageFilter.Verdict.SHOW -> "show"
                    ImageFilter.Verdict.BLOCK -> "block"
                    // "s": suggestive (or unchecked suggestive), "p": a person / couldn't check.
                    ImageFilter.Verdict.BLUR -> when (r.reason) {
                        "suggestive", "no-detector" -> "blur:s"
                        // Patches over the people only: "blur:r:x,y,w,h;…" (fractions of the image).
                        "region" -> "blur:r:" + r.boxes.joinToString(";") { "%.3f,%.3f,%.3f,%.3f".format(java.util.Locale.ROOT, it.left, it.top, it.width(), it.height()) }
                        else -> "blur:p"
                    }
                }

    private fun wire(t: Tab) {
        Addon.extension?.let { attachAddon(t, it) }
        val s = t.session
        s.navigationDelegate = object : NavigationDelegate {
            override fun onLocationChange(session: GeckoSession, url: String?, perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>, hasUserGesture: Boolean) {
                val u = url ?: return
                if (u == BrowserUrls.HOME && t.expected != null) return // engine start-up, the real page is coming
                // YouTube and Instagram switch to Shorts/Reels without a new page load, so check here too.
                if (shortBlocked(u)) {
                    shortClosed()
                    if (t.canBack) session.goBack() else session.loadUri("https://" + (BrowserUrls.host(u) ?: "www.youtube.com") + "/")
                    return
                }
                t.expected = null
                t.homeOverlay = false
                t.url = u
                t.committed = u
                if (t === tab) clearVideos()
                saveSoon()
                val title = t.title
                if (u.startsWith("http")) lifecycleScope.launch(Dispatchers.IO) { store.visit(u, title) }
            }
            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) { t.canBack = canGoBack }
            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) { t.canForward = canGoForward }

            override fun onLoadRequest(session: GeckoSession, request: NavigationDelegate.LoadRequest): GeckoResult<AllowOrDeny> {
                val uri = request.uri
                val scheme = uri.substringBefore(':').lowercase()
                if (scheme !in setOf("http", "https", "about", "data", "blob", "file", "moz-extension", "resource")) {
                    askExternal(uri, request.hasUserGesture || request.isDirectNavigation)
                    t.cancelPending()
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                if (blocked(uri)) {
                    showBlocked()
                    t.cancelPending()
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                if (shortBlocked(uri)) {
                    shortClosed()
                    t.cancelPending()
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                return GeckoResult.fromValue(AllowOrDeny.ALLOW)
            }

            override fun onSubframeLoadRequest(session: GeckoSession, request: NavigationDelegate.LoadRequest): GeckoResult<AllowOrDeny> =
                GeckoResult.fromValue(if (BrowserUrls.host(request.uri)?.let { Blocklists.get(this@BrowserActivity).isBlocked(it) } == true) AllowOrDeny.DENY else AllowOrDeny.ALLOW)

            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession> {
                if (blocked(uri)) { showBlocked(); return GeckoResult.fromValue(null) }
                val nt = addTab(uri, engineOpens = true)
                nt.opener = t
                show(tabs.lastIndex)
                return GeckoResult.fromValue(nt.session)
            }

            override fun onLoadError(session: GeckoSession, uri: String?, error: WebRequestError): GeckoResult<String> =
                GeckoResult.fromValue(errorPage(uri.orEmpty()))
        }
        s.progressDelegate = object : ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) { t.progress = 5 }
            override fun onProgressChange(session: GeckoSession, progress: Int) { t.progress = progress }
            override fun onPageStop(session: GeckoSession, success: Boolean) {
                t.progress = 100
                if (tab === t) swipe.isRefreshing = false
                // Preview for the tab grid once the page has painted.
                view.postDelayed({ if (tab === t && sheet == Sheet.NONE) captureThumb() }, 800)
            }
            override fun onSecurityChange(session: GeckoSession, info: ProgressDelegate.SecurityInformation) {
                t.secure = info.isSecure
                val dn = info.certificate?.issuerX500Principal?.name
                t.certIssuer = dn?.let { Regex("CN=([^,]+)").find(it)?.groupValues?.get(1) ?: Regex("O=([^,]+)").find(it)?.groupValues?.get(1) }
            }
            override fun onSessionStateChange(session: GeckoSession, sessionState: GeckoSession.SessionState) {
                t.state = sessionState.toString()
                saveSoon()
            }
        }
        s.contentDelegate = object : ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                t.title = title.orEmpty()
                val u = t.url
                lifecycleScope.launch(Dispatchers.IO) { store.retitle(u, title.orEmpty()) }
            }
            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) { setFull(fullScreen) }
            override fun onCloseRequest(session: GeckoSession) { closeTab(t) }
            override fun onContextMenu(session: GeckoSession, screenX: Int, screenY: Int, element: ContentDelegate.ContextElement) {
                val link = element.linkUri?.takeIf { it.startsWith("http") }
                // Only images the filter already showed get here: the add-on cancels the menu on any other image.
                val image = element.srcUri?.takeIf { element.type == ContentDelegate.ContextElement.TYPE_IMAGE && (it.startsWith("http") || it.startsWith("data:image")) }
                if (link != null || image != null) contextTarget = ContextTarget(link, image)
            }
            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                requestDownload(response)
                // A tab opened only for this download (nothing shown in it yet) closes, like Chrome.
                if (t.committed == BrowserUrls.HOME && !t.canBack && tabs.size > 1) closeTab(t)
                else t.cancelPending()
            }
            override fun onCrash(session: GeckoSession) { recover(t) }
            override fun onKill(session: GeckoSession) { recover(t) }
        }
        s.permissionDelegate = permissions(t)
        s.mediaSessionDelegate = media()
        s.printDelegate = object : GeckoSession.PrintDelegate {
            override fun onPrint(session: GeckoSession) { printPage(t) }
        }
        s.promptDelegate = object : PromptDelegate {
            override fun onAlertPrompt(session: GeckoSession, prompt: PromptDelegate.AlertPrompt) = ask { PagePrompt.Alert(prompt, it) }
            override fun onButtonPrompt(session: GeckoSession, prompt: PromptDelegate.ButtonPrompt) = ask { PagePrompt.Confirm(prompt, it) }
            override fun onTextPrompt(session: GeckoSession, prompt: PromptDelegate.TextPrompt) = ask { PagePrompt.Text(prompt, it) }
            override fun onChoicePrompt(session: GeckoSession, prompt: PromptDelegate.ChoicePrompt) = ask { PagePrompt.Choice(prompt, it) }
            override fun onLoginSave(session: GeckoSession, request: PromptDelegate.AutocompleteRequest<org.mozilla.geckoview.Autocomplete.LoginSaveOption>): GeckoResult<PromptResponse>? {
                val option = request.options.firstOrNull()
                val host = option?.value?.origin?.let { BrowserUrls.host(it) }
                if (option == null || !BrowserSettings.ownPasswords(this@BrowserActivity) || host in BrowserSettings.neverSave(this@BrowserActivity)) return GeckoResult.fromValue(request.dismiss())
                return ask { PagePrompt.SaveLogin(request, option, it) }
            }
            override fun onLoginSelect(session: GeckoSession, request: PromptDelegate.AutocompleteRequest<org.mozilla.geckoview.Autocomplete.LoginSelectOption>): GeckoResult<PromptResponse>? {
                if (!BrowserSettings.ownPasswords(this@BrowserActivity) || request.options.isEmpty()) return GeckoResult.fromValue(request.dismiss())
                return ask { PagePrompt.SelectLogin(request, it) }
            }
            override fun onFilePrompt(session: GeckoSession, prompt: PromptDelegate.FilePrompt): GeckoResult<PromptResponse> {
                val r = GeckoResult<PromptResponse>()
                filePrompt = prompt to r
                val types = prompt.mimeTypes?.filter { it.contains('/') }?.toTypedArray()?.takeIf { it.isNotEmpty() } ?: arrayOf("*/*")
                if (prompt.type == PromptDelegate.FilePrompt.Type.MULTIPLE) pickMany.launch(types) else pickOne.launch(types)
                return r
            }
        }
    }

    // ---- site permissions ----

    /** Asks for location, camera or microphone unless the person already answered for this site and chose to keep it. */
    private fun askSite(uri: String, kinds: List<SiteKind>, done: (Boolean) -> Unit) {
        val host = permissionHost(uri)
        if (host == null || Blocklists.get(this).isBlocked(host)) { done(false); return }
        when (sitePermissions.decide(host, kinds)) {
            Decision.ALLOW -> done(true)
            Decision.DENY -> done(false)
            Decision.ASK -> sitePrompts.add(SitePrompt(host, kinds) { allow, remember ->
                if (remember) lifecycleScope.launch(Dispatchers.IO) { sitePermissions.setAll(host, kinds, allow) }
                done(allow)
            })
        }
    }

    private fun permissions(t: Tab): GeckoSession.PermissionDelegate = object : GeckoSession.PermissionDelegate {
        override fun onContentPermissionRequest(session: GeckoSession, perm: GeckoSession.PermissionDelegate.ContentPermission): GeckoResult<Int> {
            val yes = GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
            val no = GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
            return when (perm.permission) {
                GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION -> GeckoResult<Int>().also { r ->
                    askSite(perm.uri, listOf(SiteKind.LOCATION)) { ok -> r.complete(if (ok) yes else no) }
                }
                // Harmless or needed for ordinary pages: remembered storage, muted autoplay, protected video (Netflix…).
                GeckoSession.PermissionDelegate.PERMISSION_PERSISTENT_STORAGE,
                GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE,
                GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS -> GeckoResult.fromValue(yes)
                // Notifications, sound that starts by itself, VR, local network and the rest: refused for now.
                else -> GeckoResult.fromValue(no)
            }
        }

        override fun onMediaPermissionRequest(
            session: GeckoSession, uri: String,
            video: Array<out GeckoSession.PermissionDelegate.MediaSource>?, audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
            callback: GeckoSession.PermissionDelegate.MediaCallback,
        ) {
            val cam = video?.firstOrNull { it.source == GeckoSession.PermissionDelegate.MediaSource.SOURCE_CAMERA }
            val mic = audio?.firstOrNull { it.source == GeckoSession.PermissionDelegate.MediaSource.SOURCE_MICROPHONE }
            val wantsScreen = video?.isNotEmpty() == true && cam == null
            val kinds = listOfNotNull(cam?.let { SiteKind.CAMERA }, mic?.let { SiteKind.MICROPHONE })
            if (kinds.isEmpty() || wantsScreen) { callback.reject(); return } // screen sharing is not offered
            askSite(uri, kinds) { ok -> if (ok) callback.grant(cam, mic) else callback.reject() }
        }

        override fun onAndroidPermissionsRequest(session: GeckoSession, perms: Array<out String>?, callback: GeckoSession.PermissionDelegate.Callback) {
            requestAndroid(perms?.toList().orEmpty(), callback)
        }
    }

    private var androidCallback: GeckoSession.PermissionDelegate.Callback? = null
    private var androidPerms: List<String> = emptyList()
    private val androidLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val cb = androidCallback ?: return@registerForActivityResult
        androidCallback = null
        if (androidGranted(androidPerms)) cb.grant() else cb.reject()
    }

    /** Everything granted, except that for location either the precise or the approximate one is enough. */
    private fun androidGranted(perms: List<String>): Boolean {
        fun ok(p: String) = checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val (loc, rest) = perms.partition { it.contains("LOCATION") }
        return perms.isNotEmpty() && rest.all(::ok) && (loc.isEmpty() || loc.any(::ok))
    }

    /** The phone's own camera, microphone and location permission, asked once, when a site the person allowed first needs it. */
    private fun requestAndroid(perms: List<String>, cb: GeckoSession.PermissionDelegate.Callback) {
        if (androidGranted(perms)) { cb.grant(); return }
        if (perms.isEmpty()) { cb.reject(); return }
        androidCallback?.reject()
        androidCallback = cb
        androidPerms = perms
        androidLauncher.launch(perms.filter { checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }.toTypedArray())
    }

    // ---- sound in the background ----

    private var askedNotifications = false
    private val notificationLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** Android hides the playback controls without this permission (the sound still plays). Asked once. */
    private fun askNotifications() {
        if (Build.VERSION.SDK_INT < 33 || askedNotifications) return
        askedNotifications = true
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            notificationLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun media(): org.mozilla.geckoview.MediaSession.Delegate = object : org.mozilla.geckoview.MediaSession.Delegate {
        override fun onActivated(session: GeckoSession, mediaSession: org.mozilla.geckoview.MediaSession) {
            MediaHub.activated(applicationContext, session, mediaSession)
            askNotifications()
        }
        override fun onDeactivated(session: GeckoSession, mediaSession: org.mozilla.geckoview.MediaSession) { MediaHub.deactivated(applicationContext, session) }
        override fun onMetadata(session: GeckoSession, mediaSession: org.mozilla.geckoview.MediaSession, meta: org.mozilla.geckoview.MediaSession.Metadata) {
            MediaHub.metadata(applicationContext, session, meta)
        }
        override fun onPlay(session: GeckoSession, mediaSession: org.mozilla.geckoview.MediaSession) { MediaHub.playing(applicationContext, session, true) }
        override fun onPause(session: GeckoSession, mediaSession: org.mozilla.geckoview.MediaSession) { MediaHub.playing(applicationContext, session, false) }
        override fun onStop(session: GeckoSession, mediaSession: org.mozilla.geckoview.MediaSession) { MediaHub.deactivated(applicationContext, session) }
    }

    private fun ask(make: (GeckoResult<PromptResponse>) -> PagePrompt): GeckoResult<PromptResponse> {
        val r = GeckoResult<PromptResponse>()
        prompt?.let { old -> old.result.complete(dismissOf(old)) }
        prompt = make(r)
        return r
    }

    fun dismissOf(p: PagePrompt): PromptResponse = when (p) {
        is PagePrompt.Alert -> p.p.dismiss()
        is PagePrompt.Confirm -> p.p.dismiss()
        is PagePrompt.Text -> p.p.dismiss()
        is PagePrompt.Choice -> p.p.dismiss()
        is PagePrompt.SaveLogin -> p.req.dismiss()
        is PagePrompt.SelectLogin -> p.req.dismiss()
    }

    fun answer(response: PromptResponse) {
        prompt?.result?.complete(response)
        prompt = null
    }

    private fun recover(t: Tab) {
        val i = tabs.indexOf(t)
        if (i < 0) return
        if (view.session === t.session) view.releaseSession()
        if (t.session.isOpen) t.session.close()
        val fresh = Tab(GeckoSession(), pendingState = t.state, pendingUrl = t.url)
        wire(fresh)
        tabs[i] = fresh
        if (i == current) show(i)
    }

    private fun setFull(on: Boolean) {
        fullScreen = on
        swipe.isEnabled = !on
        val c = WindowInsetsControllerCompat(window, window.decorView)
        if (on) {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            c.show(WindowInsetsCompat.Type.systemBars())
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
    }

    fun exitFullScreen() { tab?.session?.exitFullScreen() }

    // ---- downloads ----

    /** Downloads in progress, shown at the top of the downloads list. */
    val activeDownloads = mutableStateListOf<DownloadJob>()
    /** The download that just finished: shown as a bar with "Open" for a few seconds. */
    var finished by mutableStateOf<Download?>(null)
    private var nextJob = 100

    /** A download starts only after "yes" (unless the person turned the question off). */
    private fun requestDownload(response: WebResponse) {
        if (!BrowserSettings.askDownload(this)) { download(response); return }
        cancelDownload()
        downloadAsk = DownloadAsk(response, Downloads.fileName(response), Downloads.length(response), BrowserUrls.host(response.uri))
    }

    fun confirmDownload(ask: DownloadAsk) {
        downloadAsk = null
        download(ask.response)
    }

    fun cancelDownload() {
        downloadAsk?.let { runCatching { it.response.body?.close() } }
        downloadAsk = null
    }

    private fun download(response: WebResponse) {
        val name = Downloads.fileName(response)
        val job = DownloadJob(nextJob++, name, Downloads.length(response))
        activeDownloads.add(job)
        val nm = androidx.core.app.NotificationManagerCompat.from(this)
        ensureDownloadChannel()
        var lastPost = 0L
        fun progressNote(bytes: Long) = androidx.core.app.NotificationCompat.Builder(this, DOWNLOAD_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(name)
            .setContentText(if (job.total > 0) "${formatSize(bytes)} / ${formatSize(job.total)}" else formatSize(bytes))
            .setProgress(100, if (job.total > 0) (bytes * 100 / job.total).toInt() else 0, job.total <= 0)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .build()
        runCatching { nm.notify(job.id, progressNote(0)) }
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    Downloads.save(this@BrowserActivity, response, name) { bytes ->
                        job.done = bytes
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (now - lastPost > 500) { lastPost = now; runCatching { nm.notify(job.id, progressNote(bytes)) } }
                    }.also { store.addDownload(it) }
                }.getOrNull()
            }
            activeDownloads.remove(job)
            runCatching { nm.cancel(job.id) }
            if (saved == null) {
                Toast.makeText(this@BrowserActivity, getString(R.string.br_download_failed, name), Toast.LENGTH_SHORT).show()
                return@launch
            }
            showFinished(saved)
            runCatching {
                val open = PendingIntent.getActivity(
                    this@BrowserActivity, job.id, viewIntent(saved),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                nm.notify(job.id, androidx.core.app.NotificationCompat.Builder(this@BrowserActivity, DOWNLOAD_CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle(name).setContentText(getString(R.string.br_download_done))
                    .setContentIntent(open).setAutoCancel(true).build())
            }
        }
    }

    private fun showFinished(d: Download) {
        finished = d
        view.postDelayed({ if (finished === d) finished = null }, 6000)
    }

    private fun ensureDownloadChannel() {
        val nm = getSystemService(android.app.NotificationManager::class.java)
        if (nm.getNotificationChannel(DOWNLOAD_CHANNEL) == null) {
            nm.createNotificationChannel(android.app.NotificationChannel(DOWNLOAD_CHANNEL, getString(R.string.br_downloads), android.app.NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun viewIntent(d: Download) = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(d.uri), d.mime ?: "*/*")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)

    fun shareDownload(d: Download) {
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(d.mime ?: "*/*").putExtra(Intent.EXTRA_STREAM, Uri.parse(d.uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
    }

    /** Deletes the file itself (Awwab created it, so no extra permission is needed) and its entry. */
    fun deleteDownload(d: Download) {
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { contentResolver.delete(Uri.parse(d.uri), null, null) }
            store.removeDownload(d.uri)
        }
    }

    /** A preview for images and videos, shown only if the image filter clears it (downloads aren't filtered otherwise). */
    fun downloadPreview(d: Download, done: (androidx.compose.ui.graphics.ImageBitmap?) -> Unit) {
        val mime = d.mime.orEmpty()
        if (!mime.startsWith("image/") && !mime.startsWith("video/") || Build.VERSION.SDK_INT < 29) { done(null); return }
        lifecycleScope.launch {
            val bmp = withContext(Dispatchers.IO) { runCatching { contentResolver.loadThumbnail(Uri.parse(d.uri), android.util.Size(160, 160), null) }.getOrNull() }
                ?: run { done(null); return@launch }
            val p = policy()
            if (!p.images && !p.people) { done(bmp.asImageBitmap()); return@launch }
            filter.submit("dl:" + d.uri, p, bitmap = { bmp }) { r ->
                runOnUiThread { done(if (r.verdict == ImageFilter.Verdict.SHOW) bmp.asImageBitmap() else null) }
            }
        }
    }

    private fun errorPage(uri: String): String {
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val (bg, fg) = if (dark) "#0f1a17" to "#e8efe9" else "#faf7f0" to "#1d2621"
        val html = """<!doctype html><html dir="rtl" lang="ar"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <style>body{background:$bg;color:$fg;font-family:sans-serif;padding:48px 24px;text-align:center}p{opacity:.7;word-break:break-all}</style></head>
            <body><h2>${getString(R.string.br_error_title)}</h2><p>${getString(R.string.br_error_body)}</p><p dir="ltr">${android.text.Html.escapeHtml(uri)}</p></body></html>"""
        return "data:text/html;charset=utf-8," + Uri.encode(html)
    }

    // ---- menu actions ----

    fun share(url: String) {
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), null))
    }

    fun copy(url: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("url", url))
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.br_link_copied, Toast.LENGTH_SHORT).show()
    }

    // ---- image actions (long-press menu) ----

    /** Gets an image's bytes with the browser's own network stack (same cookies), or decodes a data: URL. */
    private fun fetchImage(src: String, done: (ByteArray, String) -> Unit) {
        if (src.startsWith("data:")) {
            val mime = src.substringAfter("data:").substringBefore(';').ifEmpty { "image/png" }
            val bytes = runCatching { android.util.Base64.decode(src.substringAfter("base64,"), android.util.Base64.DEFAULT) }.getOrNull() ?: return failImage()
            done(bytes, mime); return
        }
        org.mozilla.geckoview.GeckoWebExecutor(runtime).fetch(org.mozilla.geckoview.WebRequest.Builder(src).build()).accept({ r ->
            if (r == null || r.statusCode !in 200..299) { failImage(); return@accept }
            lifecycleScope.launch {
                val got = withContext(Dispatchers.IO) { runCatching { r.setReadTimeoutMillis(30_000); r.body?.readBytes() }.getOrNull() }
                if (got == null) failImage() else done(got, Downloads.mimeOf(r) ?: "image/jpeg")
            }
        }, { failImage() })
    }

    private fun failImage() = runOnUiThread { Toast.makeText(this, R.string.br_image_failed, Toast.LENGTH_SHORT).show() }

    private fun ext(mime: String) = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "jpg"

    /** Writes the image to the app's cache and returns a shareable content:// address. */
    private suspend fun cacheImage(bytes: ByteArray, mime: String): Uri = withContext(Dispatchers.IO) {
        val dir = java.io.File(cacheDir, "shared").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val f = java.io.File(dir, "image." + ext(mime))
        f.writeBytes(bytes)
        androidx.core.content.FileProvider.getUriForFile(this@BrowserActivity, "$packageName.files", f)
    }

    fun openImage(src: String) { addTab(src); show(tabs.lastIndex) }

    fun copyImage(src: String) = fetchImage(src) { bytes, mime ->
        lifecycleScope.launch {
            val uri = cacheImage(bytes, mime)
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newUri(contentResolver, "image", uri))
            if (Build.VERSION.SDK_INT < 33) Toast.makeText(this@BrowserActivity, R.string.br_image_copied, Toast.LENGTH_SHORT).show()
        }
    }

    fun shareImage(src: String) = fetchImage(src) { bytes, mime ->
        lifecycleScope.launch {
            val uri = cacheImage(bytes, mime)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
        }
    }

    fun downloadImage(src: String) = fetchImage(src) { bytes, mime ->
        val base = src.substringBefore('?').substringAfterLast('/').substringBeforeLast('.').filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(40).ifEmpty { "image" }
        val name = "$base.${ext(mime)}"
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) { runCatching { Downloads.saveStream(this@BrowserActivity, name, mime, bytes.inputStream()).also { store.addDownload(it) } }.getOrNull() }
            if (saved != null) showFinished(saved)
            else Toast.makeText(this@BrowserActivity, getString(R.string.br_download_failed, name), Toast.LENGTH_SHORT).show()
        }
    }

    fun openDownload(d: Download) {
        try {
            startActivity(viewIntent(d))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.br_no_app, Toast.LENGTH_SHORT).show()
        }
    }

    fun makeDefault() {
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
                @Suppress("DEPRECATION") startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER), 7)
                return
            }
        }
        startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
    }

    fun toggleBookmark() {
        val t = tab ?: return
        if (!t.url.startsWith("http")) return
        val (u, title) = t.url to t.title
        lifecycleScope.launch(Dispatchers.IO) { store.toggleBookmark(u, title) }
    }

    fun clearHistory() {
        lifecycleScope.launch(Dispatchers.IO) { store.clearHistory() }
    }

    // ---- print, PDF ----

    private fun pdfName(t: Tab): String =
        t.title.ifBlank { BrowserUrls.display(t.url) }.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().take(60).ifBlank { "page" }

    private fun withPdf(t: Tab, use: (java.io.InputStream, String) -> Unit) {
        val name = pdfName(t)
        t.session.saveAsPdf().accept({ stream ->
            if (stream == null) pdfFailed() else use(stream, name)
        }, { pdfFailed() })
    }

    private fun pdfFailed() = runOnUiThread { Toast.makeText(this, R.string.br_pdf_failed, Toast.LENGTH_SHORT).show() }

    /** Android's print dialog (it can also save a PDF, pick a printer, set pages). */
    fun printPage(t: Tab? = tab) {
        val page = t?.takeIf { !it.atHome } ?: return
        withPdf(page) { stream, name ->
            lifecycleScope.launch {
                val file = withContext(Dispatchers.IO) {
                    runCatching {
                        val dir = java.io.File(cacheDir, "print").apply { deleteRecursively(); mkdirs() }
                        java.io.File(dir, "page.pdf").also { f -> stream.use { i -> f.outputStream().use { i.copyTo(it) } } }
                    }.getOrNull()
                }
                if (file == null) pdfFailed()
                else getSystemService(android.print.PrintManager::class.java).print(name, PdfPrintAdapter(file, name), null)
            }
        }
    }

    /** Saves the page as a PDF straight into Downloads. */
    fun savePdf() {
        val page = tab?.takeIf { !it.atHome } ?: return
        withPdf(page) { stream, name ->
            lifecycleScope.launch {
                val saved = withContext(Dispatchers.IO) {
                    runCatching { Downloads.saveStream(this@BrowserActivity, "$name.pdf", "application/pdf", stream).also { store.addDownload(it) } }.getOrNull()
                }
                if (saved != null) showFinished(saved) else pdfFailed()
            }
        }
    }

    // ---- settings, data, passwords ----

    /** Applies the browser's switches (text size, zoom, cookies, passwords) to the engine and the screens. */
    fun settingsChanged() {
        BrowserSettings.apply(this, runtime)
        view.setAutofillEnabled(BrowserSettings.systemAutofill(this))
        settingsVersion++
    }

    fun cookieBehavior(): Int = runtime.settings.contentBlocking.cookieBehavior

    fun clearBrowsingData(o: ClearOptions) {
        var f = 0L
        if (o.cookies) f = f or StorageController.ClearFlags.COOKIES or StorageController.ClearFlags.DOM_STORAGES or StorageController.ClearFlags.AUTH_SESSIONS
        if (o.cache) f = f or StorageController.ClearFlags.ALL_CACHES
        if (o.permissions) f = f or StorageController.ClearFlags.PERMISSIONS or StorageController.ClearFlags.SITE_SETTINGS
        if (f != 0L) runtime.storageController.clearData(f)
        lifecycleScope.launch(Dispatchers.IO) {
            if (o.history) store.clearHistory()
            if (o.downloads) store.clearDownloads()
            if (o.permissions) sitePermissions.clear()
            if (o.passwords) { passwords.clear(); BrowserSettings.clearNeverSave(this@BrowserActivity) }
        }
        Toast.makeText(this, R.string.br_clear_done, Toast.LENGTH_SHORT).show()
    }

    /** Cookies, storage and cached files of one site (and its subdomains). */
    fun clearSiteData(host: String) {
        runtime.storageController.clearDataFromBaseDomain(host, StorageController.ClearFlags.COOKIES or StorageController.ClearFlags.DOM_STORAGES or StorageController.ClearFlags.AUTH_SESSIONS or StorageController.ClearFlags.ALL_CACHES)
        Toast.makeText(this, R.string.br_site_data_cleared, Toast.LENGTH_SHORT).show()
        tab?.takeIf { !it.atHome }?.session?.reload()
    }

    /** Puts a site's saved answers back to "ask" (the engine may have kept its own copy too). */
    fun resetSitePermissions(host: String) {
        runtime.storageController.clearDataFromHost(host, StorageController.ClearFlags.PERMISSIONS)
        lifecycleScope.launch(Dispatchers.IO) { sitePermissions.reset(host) }
    }

    fun setSitePermission(host: String, kind: SiteKind, allow: Boolean?) {
        lifecycleScope.launch(Dispatchers.IO) { sitePermissions.set(host, kind, allow) }
    }

    private var afterConfirm: (() -> Unit)? = null
    private val confirmLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val then = afterConfirm
        afterConfirm = null
        if (r.resultCode == RESULT_OK) then?.invoke()
    }

    /** Asks for the phone's screen lock before showing a saved password (if the phone has one). */
    fun confirmDevice(title: String, then: () -> Unit) {
        val km = getSystemService(android.app.KeyguardManager::class.java)
        @Suppress("DEPRECATION") val intent = if (km.isDeviceSecure) km.createConfirmDeviceCredentialIntent(title, null) else null
        if (intent == null) { then(); return }
        afterConfirm = then
        confirmLauncher.launch(intent)
    }

    /** A password goes to the clipboard marked as sensitive, so keyboards and the paste preview don't show it. */
    fun copySecret(text: String) {
        val clip = ClipData.newPlainText("password", text)
        clip.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.br_pw_copied, Toast.LENGTH_SHORT).show()
    }

    fun deletePassword(guid: String) { lifecycleScope.launch(Dispatchers.IO) { passwords.delete(guid); withContext(Dispatchers.Main) { settingsVersion++ } } }

    /** Back: leave full screen, close a sheet or prompt, go back in the page, then leave. */
    fun back() {
        when {
            fullScreen -> exitFullScreen()
            sheet == Sheet.SITE_SETTINGS || sheet == Sheet.PASSWORDS -> sheet = Sheet.SETTINGS
            sheet != Sheet.NONE -> sheet = Sheet.NONE
            find != null -> closeFind()
            tab?.canBack == true && tab?.homeOverlay != true -> tab?.session?.goBack()
            // A tab a page opened by itself: close it and return to that page, like Chrome.
            tab?.opener?.takeIf { it in tabs && tab?.homeOverlay != true } != null -> {
                val t = tab!!; val o = t.opener!!
                closeTab(t)
                show(tabs.indexOf(o))
            }
            tab != null && !tab!!.atHome -> tab!!.homeOverlay = true
            else -> moveTaskToBack(true)
        }
    }
}
