package app.awwab.browser

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Page(val url: String, val title: String, val time: Long)
data class SavedTab(val url: String, val title: String, val state: String?, val key: String? = null)
data class Site(val host: String, val url: String, val title: String)
data class Download(val name: String, val uri: String, val mime: String?, val time: Long, val size: Long = -1)

/**
 * Bookmarks, history, downloads and open tabs, kept in small JSON files inside the app's own
 * storage. Nothing is synced or sent anywhere. Call from a background thread.
 */
class BrowserStore(private val dir: File) {
    private val bookmarksFile get() = File(dir, "bookmarks.json")
    private val historyFile get() = File(dir, "history.json")
    private val downloadsFile get() = File(dir, "downloads.json")
    private val tabsFile get() = File(dir, "tabs.json")

    private val _bookmarks = MutableStateFlow(readPages(bookmarksFile))
    val bookmarks: StateFlow<List<Page>> = _bookmarks.asStateFlow()
    private val _history = MutableStateFlow(readPages(historyFile))
    val history: StateFlow<List<Page>> = _history.asStateFlow()
    private val _downloads = MutableStateFlow(readDownloads())
    val downloads: StateFlow<List<Download>> = _downloads.asStateFlow()

    @Synchronized fun toggleBookmark(url: String, title: String) {
        val now = _bookmarks.value
        _bookmarks.value = if (now.any { it.url == url }) now.filter { it.url != url }
        else listOf(Page(url, title, System.currentTimeMillis())) + now
        writePages(bookmarksFile, _bookmarks.value)
    }

    @Synchronized fun removeBookmark(url: String) {
        _bookmarks.value = _bookmarks.value.filter { it.url != url }
        writePages(bookmarksFile, _bookmarks.value)
    }

    /** Newest first; a page visited again moves to the top instead of repeating. */
    @Synchronized fun visit(url: String, title: String) {
        if (!url.startsWith("http")) return
        val rest = _history.value.filter { it.url != url }
        _history.value = (listOf(Page(url, title, System.currentTimeMillis())) + rest).take(MAX_HISTORY)
        writePages(historyFile, _history.value)
    }

    @Synchronized fun retitle(url: String, title: String) {
        val h = _history.value
        if (h.firstOrNull()?.url != url || h.first().title == title) return
        _history.value = listOf(h.first().copy(title = title)) + h.drop(1)
        writePages(historyFile, _history.value)
    }

    @Synchronized fun removeHistory(url: String) {
        _history.value = _history.value.filter { it.url != url }
        writePages(historyFile, _history.value)
    }

    @Synchronized fun clearHistory() {
        _history.value = emptyList()
        historyFile.delete()
    }

    @Synchronized fun clearDownloads() {
        _downloads.value = emptyList()
        downloadsFile.delete()
    }

    @Synchronized fun addDownload(d: Download) {
        _downloads.value = (listOf(d) + _downloads.value).take(MAX_DOWNLOADS)
        writeDownloads()
    }

    @Synchronized fun removeDownload(uri: String) {
        _downloads.value = _downloads.value.filter { it.uri != uri }
        writeDownloads()
    }

    private fun writeDownloads() {
        val arr = JSONArray()
        _downloads.value.forEach {
            arr.put(JSONObject().put("name", it.name).put("uri", it.uri).put("mime", it.mime ?: "").put("time", it.time).put("size", it.size))
        }
        write(downloadsFile, arr.toString())
    }

    /** Each tab's address and title, plus the engine's back/forward list when there is one. */
    @Synchronized fun saveTabs(tabs: List<SavedTab>, selected: Int) {
        val arr = JSONArray()
        tabs.forEach { arr.put(JSONObject().put("url", it.url).put("title", it.title).put("state", it.state ?: "").put("key", it.key ?: "")) }
        write(tabsFile, JSONObject().put("selected", selected).put("tabs", arr).toString())
    }

    @Synchronized fun loadTabs(): Pair<List<SavedTab>, Int> = runCatching {
        val o = JSONObject(tabsFile.readText())
        val arr = o.getJSONArray("tabs")
        List(arr.length()) { i ->
            when (val e = arr.get(i)) {
                is JSONObject -> SavedTab(e.optString("url"), e.optString("title"), e.optString("state").ifEmpty { null }, e.optString("key").ifEmpty { null })
                else -> SavedTab("", "", e.toString()) // older format: state only
            }
        } to o.optInt("selected")
    }.getOrDefault(emptyList<SavedTab>() to 0)

    /** Revealed images per day (counts only — never which images), for the user's own awareness. */
    @Synchronized fun addReveal(day: Long) {
        val f = File(dir, REVEALS)
        val o = runCatching { JSONObject(f.readText()) }.getOrDefault(JSONObject())
        o.put(day.toString(), o.optInt(day.toString()) + 1)
        // keep two months
        o.keys().asSequence().toList().filter { (it.toLongOrNull() ?: 0) < day - 60 }.forEach { o.remove(it) }
        write(f, o.toString())
    }

    private val hiddenFile get() = File(dir, "hidden_sites.json")
    private val _hidden = MutableStateFlow(runCatching { JSONArray(hiddenFile.readText()).let { a -> List(a.length()) { a.getString(it) }.toSet() } }.getOrDefault(emptySet()))
    val hidden: StateFlow<Set<String>> = _hidden.asStateFlow()

    /** Removes a site from the new-tab shortcuts (it can come back if it's visited a lot later). */
    @Synchronized fun hideSite(host: String) {
        _hidden.value = _hidden.value + host
        write(hiddenFile, JSONArray(_hidden.value.toList()).toString())
    }

    private fun readPages(f: File): List<Page> = runCatching {
        val arr = JSONArray(f.readText())
        List(arr.length()) { i -> arr.getJSONObject(i).let { Page(it.getString("url"), it.optString("title"), it.optLong("time")) } }
    }.getOrDefault(emptyList())

    private fun writePages(f: File, pages: List<Page>) {
        val arr = JSONArray()
        pages.forEach { arr.put(JSONObject().put("url", it.url).put("title", it.title).put("time", it.time)) }
        write(f, arr.toString())
    }

    private fun readDownloads(): List<Download> = runCatching {
        val arr = JSONArray(downloadsFile.readText())
        List(arr.length()) { i ->
            arr.getJSONObject(i).let { Download(it.getString("name"), it.getString("uri"), it.optString("mime").ifEmpty { null }, it.optLong("time"), it.optLong("size", -1)) }
        }
    }.getOrDefault(emptyList())

    /** Write to a temp file, then rename, so a crash never leaves half a file. */
    private fun write(f: File, text: String) {
        dir.mkdirs()
        val tmp = File(dir, f.name + ".tmp")
        tmp.writeText(text)
        tmp.renameTo(f)
    }

    companion object {
        const val REVEALS = "reveals.json"
        /** Reveals in the last [days] days; readable from Awwab's main screens too. */
        fun revealCount(filesDir: File, today: Long, days: Int = 7): Int = runCatching {
            val o = JSONObject(File(File(filesDir, "browser"), REVEALS).readText())
            o.keys().asSequence().filter { (it.toLongOrNull() ?: -1) > today - days }.sumOf { o.optInt(it) }
        }.getOrDefault(0)
        const val MAX_HISTORY = 2000
        const val MAX_DOWNLOADS = 200
    }
}

/** Most-visited sites for the new-tab shortcuts: hosts with the most distinct pages in history. */
fun topSites(history: List<Page>, hidden: Set<String>, max: Int = 8): List<Site> =
    history.filter { it.url.startsWith("http") }
        .groupBy { BrowserUrls.host(it.url)?.removePrefix("www.") ?: "" }
        .filterKeys { it.isNotEmpty() && it !in hidden && !isUtilityHost(it) }
        .entries.sortedWith(compareByDescending<Map.Entry<String, List<Page>>> { it.value.size }.thenByDescending { it.value.first().time })
        .take(max)
        .map { (host, pages) ->
            val home = pages.firstOrNull { it.url.trimEnd('/').substringAfter("://").removePrefix("www.") == host } ?: pages.first()
            Site(host, "https://" + BrowserUrls.host(home.url) + "/", siteName(host))
        }

/** IP addresses, localhost and sign-in/redirect hosts don't make useful shortcuts. */
fun isUtilityHost(host: String): Boolean =
    Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(host) || host == "localhost" ||
        Regex("^(auth|accounts|login|signin|sso|id|oauth|consent)\\.").containsMatchIn(host)

/** "m.youtube.com" → "YouTube"-ish label: the main name part, capitalised. */
fun siteName(host: String): String {
    val parts = host.split('.').filter { it !in setOf("www", "m", "mobile", "ar", "en") }.toMutableList()
    // Drop the ending: ".com", ".com.eg", ".co.uk", ".info"…
    while (parts.size > 1 && (parts.last().length <= 3 || parts.last() in setOf("info", "app", "dev", "site", "online"))) parts.removeAt(parts.lastIndex)
    return (parts.lastOrNull() ?: host).replaceFirstChar { it.uppercase() }
}
