package app.awwab.protection

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import app.awwab.R

/**
 * Device admin with no policies at all: it only makes uninstalling take an extra, guarded step. In Fortress, the same
 * component is the device owner (set from a PC); it must never be renamed or moved (see [FortressPolicy.ADMIN_CLASS]).
 */
class AwwabAdminReceiver : DeviceAdminReceiver() {
    /**
     * Also fires when `dpm set-device-owner` makes Awwab the owner, but a moment before ownership is recorded
     * (seen on Android 16): wait for it briefly, then put Fortress in place.
     */
    override fun onEnabled(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            try {
                repeat(15) {
                    if (Fortress.isOn(context)) { Fortress.ensure(context); return@Thread }
                    Thread.sleep(1000)
                }
            } finally {
                pending.finish()
            }
        }.start()
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        context.getString(R.string.admin_disable_warning)
}
