package app.awwab.filter

/**
 * Forces safe modes on search engines and YouTube by answering their DNS
 * with the addresses of each provider's official "safe" endpoint.
 */
object SafeSearch {
    private val google = Regex("""^(www\.)?google\.(com|[a-z]{2}|co\.[a-z]{2}|com\.[a-z]{2})$""")
    private val exact = mapOf(
        "images.google.com" to "forcesafesearch.google.com",
        "www.youtube.com" to "restrict.youtube.com",
        "youtube.com" to "restrict.youtube.com",
        "m.youtube.com" to "restrict.youtube.com",
        "music.youtube.com" to "restrict.youtube.com",
        "youtubei.googleapis.com" to "restrict.youtube.com",
        "youtube.googleapis.com" to "restrict.youtube.com",
        "www.youtube-nocookie.com" to "restrict.youtube.com",
        "www.bing.com" to "strict.bing.com",
        "bing.com" to "strict.bing.com",
        "duckduckgo.com" to "safe.duckduckgo.com",
        "www.duckduckgo.com" to "safe.duckduckgo.com",
        "start.duckduckgo.com" to "safe.duckduckgo.com",
    )

    /** Returns the safe endpoint to resolve instead, or null if [domain] needs no rewrite. */
    fun targetFor(domain: String): String? {
        val d = DomainMatcher.normalize(domain)
        exact[d]?.let { return it }
        if (d.matches(google) && d != "forcesafesearch.google.com") return "forcesafesearch.google.com"
        return null
    }
}
