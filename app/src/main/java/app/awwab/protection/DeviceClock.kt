package app.awwab.protection

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/** Boot counter + uptime: the two readings the cooling-off clock trusts. */
class DeviceClock(private val context: Context) {
    fun bootCount(): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
    fun elapsedMs(): Long = SystemClock.elapsedRealtime()
}
