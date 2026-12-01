package app.awwab.protection

/**
 * The waiting period before protection can be turned off, measured so that changing the
 * phone's date or time cannot skip it.
 *
 * Time is counted with the uptime clock (elapsedRealtime), which the user cannot change.
 * That clock restarts at every boot, so progress is saved at checkpoints; time between the last
 * checkpoint and a shutdown is simply not counted. Errors only ever make the wait longer.
 */
data class DisableRequest(
    val requiredMs: Long,
    val waitedMs: Long,
    val bootCount: Int,
    val elapsedMs: Long,
)

sealed interface DisablePhase {
    data class Waiting(val remainingMs: Long) : DisablePhase
    data class Ready(val windowRemainingMs: Long) : DisablePhase
    data object Expired : DisablePhase
}

object CoolingOffClock {
    /** After the wait ends, the user has this long to confirm; otherwise the request lapses. */
    const val CONFIRM_WINDOW_MS = 24L * 60 * 60 * 1000

    fun start(hours: Int, bootCount: Int, elapsedMs: Long) =
        DisableRequest(hours * 60L * 60 * 1000, 0, bootCount, elapsedMs)

    fun advance(r: DisableRequest, bootCount: Int, elapsedMs: Long): DisableRequest {
        // A reboot counts only when uptime actually restarted. The boot counter alone can be rewritten from adb
        // (`settings put global boot_count`), which would otherwise add the whole uptime since boot at once.
        val rebooted = bootCount != r.bootCount && elapsedMs < r.elapsedMs
        val gained = if (rebooted) elapsedMs else (elapsedMs - r.elapsedMs).coerceAtLeast(0)
        return r.copy(waitedMs = r.waitedMs + gained, bootCount = bootCount, elapsedMs = elapsedMs)
    }

    fun phase(r: DisableRequest): DisablePhase = when {
        r.waitedMs < r.requiredMs -> DisablePhase.Waiting(r.requiredMs - r.waitedMs)
        r.waitedMs < r.requiredMs + CONFIRM_WINDOW_MS -> DisablePhase.Ready(r.requiredMs + CONFIRM_WINDOW_MS - r.waitedMs)
        else -> DisablePhase.Expired
    }
}
