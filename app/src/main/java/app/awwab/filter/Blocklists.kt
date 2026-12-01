package app.awwab.filter

import android.content.Context
import android.util.Log
import java.util.zip.GZIPInputStream

/** Loads the bundled lists once per process; shared by the VPN filter and the browser guard. */
object Blocklists {
    @Volatile private var matcher: DomainMatcher? = null

    fun get(context: Context): DomainMatcher = matcher ?: synchronized(this) {
        matcher ?: load(context).also { matcher = it }
    }

    private fun load(context: Context): DomainMatcher {
        val assets = context.applicationContext.assets
        // The build unpacks "*.txt.gz" assets into "*.txt" inside the APK, so accept both.
        val files = assets.list("blocklists").orEmpty().filter { it.endsWith(".txt") || it.endsWith(".txt.gz") }
        val domains = files.asSequence().flatMap { name ->
            val raw = assets.open("blocklists/$name")
            val stream = if (name.endsWith(".gz")) GZIPInputStream(raw) else raw
            stream.bufferedReader().readLines().asSequence()
        }
        val m = DomainMatcher.fromDomains(domains)
        if (m.size == 0) Log.e("AwwabBlocklists", "No blocklist entries loaded from $files")
        return m
    }
}
