package app.awwab.protection

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * Protections inside apps: keyword blocking, YouTube Shorts, Instagram Reels, fully blocked apps.
 * Turning one on is instant; turning one off waits [WAIT_HOURS] (uptime-based, like the
 * cooling-off lock) and then applies by itself. The wait can be cancelled at any time.
 */
data class InAppState(
    val keywords: Boolean = true,
    val shorts: Boolean = false,
    val reels: Boolean = false,
    val blockedApps: Set<String> = emptySet(),
    /** Other browsers are closed: the web is used through Awwab's browser (filtered). */
    val otherBrowsers: Boolean = false,
    /** Awwab browser: block explicit and very revealing images. */
    val images: Boolean = true,
    /** Awwab browser: blur people of [peopleTarget] (tap to reveal). Off by default. */
    val people: Boolean = false,
    /** "auto" (the other gender from the user's), "women", "men" or "both". */
    val peopleTarget: String = "auto",
    /** Where people-blurring applies: "both" (images and videos), "images" or "videos". */
    val peopleMedia: String = "both",
    /** How hard it is to reveal a blurred image: "easy", "balanced" or "strict". */
    val reveal: String = "balanced",
    /** The user's partner gets a message (sent by the user) when protection is asked to stop. */
    val partnerAlerts: Boolean = false,
    /** Pending switch-offs by key: "keywords", "shorts", "reels", "images", "people", "app:<package>". */
    val pending: Map<String, DisableRequest> = emptyMap(),
)

class InAppRepository(private val dataStore: DataStore<Preferences>) {
    companion object {
        const val WAIT_HOURS = 24
        const val KEYWORDS = "keywords"
        const val SHORTS = "shorts"
        const val REELS = "reels"
        const val IMAGES = "images"
        const val PEOPLE = "people"
        const val BROWSERS = "browsers"
        const val PARTNER_ALERTS = "partner_alerts"
        val REVEAL_LEVELS = listOf("easy", "balanced", "strict") // weakest → strongest
        fun revealKey(level: String) = "reveal=$level"
        fun mediaKey(media: String) = "media=$media"
        fun appKey(pkg: String) = "app:$pkg"
    }

    private object Keys {
        val KEYWORDS = booleanPreferencesKey("keywords")
        val SHORTS = booleanPreferencesKey("shorts")
        val REELS = booleanPreferencesKey("reels")
        val APPS = stringSetPreferencesKey("blocked_apps")
        val IMAGES = booleanPreferencesKey("images")
        val PEOPLE = booleanPreferencesKey("people")
        val BROWSERS = booleanPreferencesKey("other_browsers")
        val TARGET = androidx.datastore.preferences.core.stringPreferencesKey("people_target")
        val MEDIA = androidx.datastore.preferences.core.stringPreferencesKey("people_media")
        val REVEAL = androidx.datastore.preferences.core.stringPreferencesKey("reveal")
        val PARTNER_ALERTS = booleanPreferencesKey("partner_alerts")
        val PENDING = stringSetPreferencesKey("pending")
    }

    val state: Flow<InAppState> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { it.toState() }

    private fun Preferences.toState() = InAppState(
        keywords = this[Keys.KEYWORDS] ?: true,
        shorts = this[Keys.SHORTS] ?: false,
        reels = this[Keys.REELS] ?: false,
        blockedApps = this[Keys.APPS].orEmpty(),
        otherBrowsers = this[Keys.BROWSERS] ?: false,
        images = this[Keys.IMAGES] ?: true,
        people = this[Keys.PEOPLE] ?: false,
        peopleTarget = this[Keys.TARGET] ?: "auto",
        peopleMedia = this[Keys.MEDIA] ?: "both",
        reveal = this[Keys.REVEAL] ?: "balanced",
        partnerAlerts = this[Keys.PARTNER_ALERTS] ?: false,
        pending = this[Keys.PENDING].orEmpty().mapNotNull(::decode).toMap(),
    )

    private fun decode(s: String): Pair<String, DisableRequest>? = runCatching {
        val f = s.split('|')
        f[0] to DisableRequest(f[1].toLong(), f[2].toLong(), f[3].toInt(), f[4].toLong())
    }.getOrNull()

    private fun encode(key: String, r: DisableRequest) = "$key|${r.requiredMs}|${r.waitedMs}|${r.bootCount}|${r.elapsedMs}"

    private fun MutablePreferences.putPending(map: Map<String, DisableRequest>) {
        this[Keys.PENDING] = map.map { (k, r) -> encode(k, r) }.toSet()
    }

    /** Turns a protection on now (and cancels any pending switch-off for it). */
    suspend fun enable(key: String) = dataStore.edit { p ->
        when {
            key == KEYWORDS -> p[Keys.KEYWORDS] = true
            key == SHORTS -> p[Keys.SHORTS] = true
            key == REELS -> p[Keys.REELS] = true
            key == IMAGES -> p[Keys.IMAGES] = true
            key == PEOPLE -> p[Keys.PEOPLE] = true
            key == BROWSERS -> p[Keys.BROWSERS] = true
            key == PARTNER_ALERTS -> p[Keys.PARTNER_ALERTS] = true
            key.startsWith("app:") -> p[Keys.APPS] = p[Keys.APPS].orEmpty() + key.removePrefix("app:")
        }
        p.putPending(p.toState().pending - key)
    }

    /** Starts the wait to switch [key] off. A running wait is never restarted. */
    suspend fun requestDisable(key: String, bootCount: Int, elapsedMs: Long) = dataStore.edit { p ->
        val pending = p.toState().pending
        if (key !in pending) p.putPending(pending + (key to CoolingOffClock.start(WAIT_HOURS, bootCount, elapsedMs)))
    }

    /**
     * Reveal strictness. Stricter applies at once; easier waits [WAIT_HOURS] like any switch-off.
     * Only one change can be waiting at a time.
     */
    suspend fun setReveal(level: String, bootCount: Int, elapsedMs: Long) = dataStore.edit { p ->
        val st = p.toState()
        val pending = st.pending.filterKeys { !it.startsWith("reveal=") }
        if (REVEAL_LEVELS.indexOf(level) >= REVEAL_LEVELS.indexOf(st.reveal)) {
            p[Keys.REVEAL] = level
            p.putPending(pending)
        } else {
            p.putPending(pending + (revealKey(level) to CoolingOffClock.start(WAIT_HOURS, bootCount, elapsedMs)))
        }
    }

    /**
     * Where people are blurred: "none", "images", "videos" or "both". Covering more applies at once; covering less
     * (or none) waits [WAIT_HOURS] like any switch-off. Only one change can be waiting at a time.
     */
    suspend fun setPeopleMedia(choice: String, bootCount: Int, elapsedMs: Long) = dataStore.edit { p ->
        val st = p.toState()
        val pending = st.pending.filterKeys { !it.startsWith("media=") && it != PEOPLE }
        fun wait(key: String) = p.putPending(pending + (key to CoolingOffClock.start(WAIT_HOURS, bootCount, elapsedMs)))
        when {
            choice == "none" -> if (st.people) wait(PEOPLE) else p.putPending(pending)
            !st.people -> { p[Keys.PEOPLE] = true; p[Keys.MEDIA] = choice; p.putPending(pending) }
            choice == st.peopleMedia || choice == "both" -> { p[Keys.MEDIA] = choice; p.putPending(pending) }
            else -> wait(mediaKey(choice))
        }
    }

    /** Who people-blurring covers. Changing it applies at once. */
    suspend fun setPeopleTarget(target: String) = dataStore.edit { p -> p[Keys.TARGET] = target }

    suspend fun cancel(key: String) = dataStore.edit { p -> p.putPending(p.toState().pending - key) }

    /** Saves progress on every wait and applies the ones that are over. */
    suspend fun checkpoint(bootCount: Int, elapsedMs: Long) = dataStore.edit { p ->
        val next = mutableMapOf<String, DisableRequest>()
        for ((key, r) in p.toState().pending) {
            val adv = CoolingOffClock.advance(r, bootCount, elapsedMs)
            if (CoolingOffClock.phase(adv) is DisablePhase.Waiting) { next[key] = adv; continue }
            when {
                key == KEYWORDS -> p[Keys.KEYWORDS] = false
                key == SHORTS -> p[Keys.SHORTS] = false
                key == REELS -> p[Keys.REELS] = false
                key == IMAGES -> p[Keys.IMAGES] = false
                key == PEOPLE -> p[Keys.PEOPLE] = false
                key == BROWSERS -> p[Keys.BROWSERS] = false
                key == PARTNER_ALERTS -> p[Keys.PARTNER_ALERTS] = false
                key.startsWith("reveal=") -> p[Keys.REVEAL] = key.removePrefix("reveal=")
                key.startsWith("media=") -> p[Keys.MEDIA] = key.removePrefix("media=")
                key.startsWith("app:") -> p[Keys.APPS] = p[Keys.APPS].orEmpty() - key.removePrefix("app:")
            }
        }
        p.putPending(next)
    }
}
