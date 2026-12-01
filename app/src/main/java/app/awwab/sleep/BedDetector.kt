package app.awwab.sleep

import app.awwab.data.SleepWindow
import app.awwab.data.UserSettings
import kotlin.math.abs

/**
 * «في السرير»: lying down, in the dark, late at night, with the phone in hand. A heuristic from the phone's own
 * gravity and light sensors, judged on the phone and never stored. Fed about once a second while the screen is on.
 */
class BedDetector(
    private val windowMs: Long = WINDOW_MS,
    private val needShare: Float = NEED_SHARE,
) {
    private data class Sample(val at: Long, val lying: Boolean, val dark: Boolean)
    private val samples = ArrayDeque<Sample>()

    fun feed(at: Long, gx: Float, gy: Float, gz: Float, lux: Float?) {
        samples.addLast(Sample(at, lying(gx, gy, gz), lux == null || lux < DARK_LUX))
        while (samples.isNotEmpty() && samples.first().at < at - windowMs) samples.removeFirst()
    }

    fun reset() = samples.clear()

    /** For the debug readout: share of samples lying and dark, and seconds covered. */
    fun share(): Float = if (samples.isEmpty()) 0f else samples.count { it.lying && it.dark }.toFloat() / samples.size
    fun coveredMs(now: Long): Long = if (samples.isEmpty()) 0 else now - samples.first().at

    /** Lying and dark for most of the last [windowMs], with samples covering most of it. */
    fun inBed(now: Long): Boolean {
        if (samples.isEmpty() || now - samples.first().at < windowMs * needShare) return false
        val ok = samples.count { it.lying && it.dark }
        return ok >= samples.size * needShare
    }

    companion object {
        const val WINDOW_MS = 120_000L
        const val NEED_SHARE = 0.8f
        const val DARK_LUX = 15f
        /** In-bed detection is about the late hours: 9 pm to 5 am, or inside the person's sleep window. */
        private const val LATE_START = 21 * 60
        private const val LATE_END = 5 * 60

        /**
         * Gravity in the phone's axes (m/s²: x right, y up the screen, z out of the screen).
         * Sitting or standing, the phone is held tilted up (y large). Lying on the back, the screen faces down (z
         * negative); lying on the side, the phone is turned (x large) and y is small. Flat on a table (z ≈ +9.8)
         * doesn't count.
         */
        fun lying(gx: Float, gy: Float, gz: Float): Boolean = gy < 4.5f && (gz < -2f || abs(gx) > 6f)

        fun late(minute: Int, s: UserSettings): Boolean = SleepWindow.contains(LATE_START, LATE_END, minute) || s.inSleepWindow(minute)
    }
}
