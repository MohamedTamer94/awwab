package app.awwab.browser

import java.net.URLEncoder

object BrowserUrls {
    const val HOME = "about:blank"

    /** Searches go to Google with SafeSearch on (the DNS filter forces it too). */
    fun search(query: String): String =
        "https://www.google.com/search?safe=active&q=" + URLEncoder.encode(query, "UTF-8")

    /**
     * What the user typed in the address bar → the address to load.
     * "example.com", "example.com/x", "http://…" and "localhost:8080" are addresses; anything with
     * a space or without a dot is a search.
     */
    fun fromInput(input: String): String {
        val t = input.trim()
        if (t.isEmpty()) return HOME
        if (Regex("^(https?|about|file|data):", RegexOption.IGNORE_CASE).containsMatchIn(t)) return t
        if (t.contains(' ')) return search(t)
        val host = t.substringBefore('/').substringBefore('?').substringBefore('#')
        val looksLikeHost = Regex("^[\\p{L}\\p{N}-]+(\\.[\\p{L}\\p{N}-]+)+(:\\d+)?$").matches(host) &&
            !host.substringAfterLast('.').substringBefore(':').all { it.isDigit() } ||
            Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?$").matches(host) ||
            Regex("^localhost(:\\d+)?$", RegexOption.IGNORE_CASE).matches(host)
        return if (looksLikeHost) "https://$t" else search(t)
    }

    /**
     * The address bar's text when it isn't being edited: the whole address, minus what only adds noise
     * ("https://", "www.", a lone trailing "/"). Plain "http://" is kept so an insecure page can't look secure.
     */
    fun shown(url: String): String {
        if (url == HOME || url.isEmpty()) return ""
        if (url.startsWith("https://", true)) return url.substring(8).removePrefix("www.").removeSuffix("/")
        if (url.startsWith("http://", true)) return "http://" + url.substring(7).removePrefix("www.").removeSuffix("/")
        return url
    }

    /** Where the host ends inside [shown]'s text, so the host can be drawn stronger than the path. */
    fun hostEnd(shown: String): Int {
        val start = if (shown.startsWith("http://")) 7 else 0
        val i = (start until shown.length).firstOrNull { shown[it] == '/' || shown[it] == '?' || shown[it] == '#' }
        return i ?: shown.length.coerceAtLeast(start)
    }

    /** "https://www.example.com/a?b" → "example.com": short labels (lists, tab titles). */
    fun display(url: String): String {
        if (url == HOME || url.isEmpty()) return ""
        if (!url.startsWith("http")) return url
        return url.substringAfter("://").substringBefore('/').substringBefore('?').removePrefix("www.")
    }

    fun host(url: String): String? =
        url.substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore('#')
            .substringAfter('@').substringBefore(':').lowercase().ifEmpty { null }
}
