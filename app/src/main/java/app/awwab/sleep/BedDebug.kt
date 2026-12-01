package app.awwab.sleep

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Debug builds only: what in-bed detection sees right now, for the DEV section in Settings.
 * In memory only (the guard and Settings share the main process); never written anywhere.
 */
object BedDebug {
    data class Readout(
        val settingOn: Boolean,
        val late: Boolean,
        val sensorsOn: Boolean,
        val gx: Float, val gy: Float, val gz: Float,
        /** Null when the phone has no light sensor (then it counts as dark). */
        val lux: Float?,
        val lying: Boolean,
        val dark: Boolean,
        /** Share of the last two minutes that was lying and dark, and how many seconds are covered. */
        val share: Float,
        val coveredSeconds: Int,
        val inBed: Boolean,
        val cardShownTonight: Boolean,
    )

    private val _readout = MutableStateFlow<Readout?>(null)
    val readout: StateFlow<Readout?> = _readout
    internal fun publish(r: Readout) { _readout.value = r }

    private val resetAsked = AtomicBoolean(false)
    internal fun takeReset(): Boolean = resetAsked.getAndSet(false)

    /** Lets tonight's card show again and restarts the two-minute detection. */
    fun resetTonight(context: Context) {
        context.getSharedPreferences(NUDGE_PREFS, Context.MODE_PRIVATE).edit().remove(NUDGE_KEY).apply()
        resetAsked.set(true)
    }

    const val NUDGE_PREFS = "guard"
    const val NUDGE_KEY = "bed_nudge_night"
}
