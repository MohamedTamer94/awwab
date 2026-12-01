package app.awwab.browser

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File

/** What a site can ask the browser for. Only these are ever shown to the person; everything else is refused. */
enum class SiteKind(val key: String) {
    LOCATION("geo"),
    CAMERA("camera"),
    MICROPHONE("mic"),
}

/** What to do with a request, given what was saved before for each thing it asks for. */
enum class Decision { ALLOW, DENY, ASK }

/** A saved "no" for any part wins, all saved "yes" allows, anything undecided asks. */
fun decide(saved: List<Boolean?>): Decision = when {
    saved.any { it == false } -> Decision.DENY
    saved.isNotEmpty() && saved.all { it == true } -> Decision.ALLOW
    else -> Decision.ASK
}

/** The part of a site address that permissions are saved under ("www.example.com" → "example.com"). */
fun permissionHost(uriOrHost: String): String? =
    (BrowserUrls.host(uriOrHost) ?: uriOrHost.takeIf { it.isNotBlank() && !it.contains('/') })?.removePrefix("www.")?.lowercase()

/**
 * Per-site answers (location, camera, microphone), kept in a small JSON file in the browser's own folder.
 * Only a decision the person asked to remember is saved; "this time only" is never written.
 */
class SitePermissions(private val file: File) {
    private val _sites = MutableStateFlow(read())
    val sites: StateFlow<Map<String, Map<SiteKind, Boolean>>> = _sites.asStateFlow()

    fun get(host: String, kind: SiteKind): Boolean? = _sites.value[host]?.get(kind)

    fun decide(host: String, kinds: List<SiteKind>): Decision = decide(kinds.map { get(host, it) })

    /** [allow] null puts the question back to "ask". */
    @Synchronized fun set(host: String, kind: SiteKind, allow: Boolean?) {
        val now = _sites.value.toMutableMap()
        val site = (now[host] ?: emptyMap()).toMutableMap()
        if (allow == null) site.remove(kind) else site[kind] = allow
        if (site.isEmpty()) now.remove(host) else now[host] = site
        _sites.value = now
        write()
    }

    @Synchronized fun setAll(host: String, kinds: List<SiteKind>, allow: Boolean) {
        val now = _sites.value.toMutableMap()
        now[host] = (now[host] ?: emptyMap()) + kinds.associateWith { allow }
        _sites.value = now
        write()
    }

    @Synchronized fun reset(host: String) {
        _sites.value = _sites.value - host
        write()
    }

    @Synchronized fun clear() {
        _sites.value = emptyMap()
        file.delete()
    }

    private fun write() {
        val o = JSONObject()
        _sites.value.forEach { (host, kinds) ->
            val k = JSONObject()
            kinds.forEach { (kind, allow) -> k.put(kind.key, allow) }
            o.put(host, k)
        }
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(file)
    }

    private fun read(): Map<String, Map<SiteKind, Boolean>> = runCatching {
        val o = JSONObject(file.readText())
        o.keys().asSequence().associateWith { host ->
            val k = o.getJSONObject(host)
            SiteKind.values().mapNotNull { kind -> if (k.has(kind.key)) kind to k.getBoolean(kind.key) else null }.toMap()
        }.filterValues { it.isNotEmpty() }
    }.getOrDefault(emptyMap())
}
