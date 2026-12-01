package app.awwab.protection

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

data class ProtectionState(
    /** True once the user turned protection on; the guard enforces only while this is true. */
    val active: Boolean = false,
    val disableRequest: DisableRequest? = null,
    /** The running request only leaves Fortress; protection itself stays on. */
    val leaveFortressOnly: Boolean = false,
    /** The flag was never written: a fresh install, or the app's data was wiped (for example `pm clear`). */
    val unset: Boolean = false,
)

/** What a completed cooling-off turns off. */
enum class DisableTarget { ALL, FORTRESS_ONLY }

class ProtectionRepository(private val dataStore: DataStore<Preferences>) {
    private object Keys {
        val ACTIVE = booleanPreferencesKey("active")
        val REQ_REQUIRED = longPreferencesKey("req_required_ms")
        val REQ_WAITED = longPreferencesKey("req_waited_ms")
        val REQ_BOOT = intPreferencesKey("req_boot")
        val REQ_ELAPSED = longPreferencesKey("req_elapsed_ms")
        val REQ_FORTRESS_ONLY = booleanPreferencesKey("req_fortress_only")
    }

    val state: Flow<ProtectionState> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p -> ProtectionState(p[Keys.ACTIVE] ?: false, p.request(), p.request() != null && p[Keys.REQ_FORTRESS_ONLY] == true, unset = Keys.ACTIVE !in p) }

    private fun Preferences.request(): DisableRequest? {
        val required = this[Keys.REQ_REQUIRED] ?: return null
        return DisableRequest(required, this[Keys.REQ_WAITED] ?: 0, this[Keys.REQ_BOOT] ?: 0, this[Keys.REQ_ELAPSED] ?: 0)
    }

    private fun androidx.datastore.preferences.core.MutablePreferences.putRequest(r: DisableRequest?) {
        if (r == null) {
            remove(Keys.REQ_REQUIRED); remove(Keys.REQ_WAITED); remove(Keys.REQ_BOOT); remove(Keys.REQ_ELAPSED)
            remove(Keys.REQ_FORTRESS_ONLY)
        } else {
            this[Keys.REQ_REQUIRED] = r.requiredMs; this[Keys.REQ_WAITED] = r.waitedMs
            this[Keys.REQ_BOOT] = r.bootCount; this[Keys.REQ_ELAPSED] = r.elapsedMs
        }
    }

    suspend fun activate() {
        dataStore.edit { it[Keys.ACTIVE] = true; it.putRequest(null) }
    }

    /**
     * Wiping the app's data must not be a way to skip the cooling-off. A wipe leaves the flag unwritten, yet Android
     * keeps the device admin registered. That combination never happens in normal use (a real switch-off writes
     * `false`), so protection is turned back on. A fresh install has no admin yet, so it is left alone.
     */
    suspend fun rearmIfWiped(adminActive: Boolean): Boolean {
        var rearmed = false
        dataStore.edit { p ->
            if (Keys.ACTIVE !in p && adminActive) { p[Keys.ACTIVE] = true; p.putRequest(null); rearmed = true }
        }
        return rearmed
    }

    /** Starts the wait. Does nothing if a request is already running, so the timer can't be restarted shorter. */
    suspend fun requestDisable(hours: Int, bootCount: Int, elapsedMs: Long, target: DisableTarget = DisableTarget.ALL) {
        dataStore.edit { p ->
            if (p.request() == null) {
                p.putRequest(CoolingOffClock.start(hours, bootCount, elapsedMs))
                if (target == DisableTarget.FORTRESS_ONLY) p[Keys.REQ_FORTRESS_ONLY] = true
            }
        }
    }

    suspend fun cancelDisableRequest() {
        dataStore.edit { it.putRequest(null) }
    }

    /** Saves progress on the wait; drops the request once its confirmation window has lapsed. */
    suspend fun checkpoint(bootCount: Int, elapsedMs: Long) {
        dataStore.edit { p ->
            val r = p.request() ?: return@edit
            val next = CoolingOffClock.advance(r, bootCount, elapsedMs)
            p.putRequest(if (CoolingOffClock.phase(next) == DisablePhase.Expired) null else next)
        }
    }

    /**
     * Confirms a finished wait: turns protection off (unless the request only leaves Fortress) and returns what
     * the caller must now turn off, or null while the wait isn't over.
     */
    suspend fun confirmDisable(bootCount: Int, elapsedMs: Long): DisableTarget? {
        var done: DisableTarget? = null
        dataStore.edit { p ->
            val r = p.request() ?: return@edit
            if (CoolingOffClock.phase(CoolingOffClock.advance(r, bootCount, elapsedMs)) is DisablePhase.Ready) {
                val fortressOnly = p[Keys.REQ_FORTRESS_ONLY] == true
                if (!fortressOnly) p[Keys.ACTIVE] = false
                p.putRequest(null)
                done = if (fortressOnly) DisableTarget.FORTRESS_ONLY else DisableTarget.ALL
            }
        }
        return done
    }
}
