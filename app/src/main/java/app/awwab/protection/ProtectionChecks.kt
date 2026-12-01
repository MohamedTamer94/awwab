package app.awwab.protection

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/** A snapshot of every piece protection depends on, read fresh each time the user returns to the app. */
data class ProtectionChecks(
    val vpnRunning: Boolean,
    val vpnLocked: Boolean,
    /**
     * "Block connections without VPN" is on. Awwab only routes DNS through its VPN, so lockdown
     * blocks the whole internet. Must be off until Awwab carries all traffic (planned).
     */
    val lockdownBreaksInternet: Boolean,
    val guardEnabled: Boolean,
    val adminActive: Boolean,
    val batteryUnrestricted: Boolean,
    val notificationsAllowed: Boolean,
    /** "Private DNS" set to a specific provider sends DNS around Awwab's filter. */
    val privateDnsBypass: Boolean,
    /** Fortress: Awwab is the device owner. */
    val fortress: Boolean = false,
) {
    /** The core three are on and nothing is bypassing the filter. */
    val isProtected: Boolean get() = vpnRunning && guardEnabled && adminActive && !privateDnsBypass
    val isComplete: Boolean get() = isProtected && vpnLocked && batteryUnrestricted

    companion object {
        fun read(context: Context): ProtectionChecks {
            AwwabVpnService.refreshStatus()
            val vpn = AwwabVpnService.status.value
            return ProtectionChecks(
                vpnRunning = vpn.running && VpnService.prepare(context) == null,
                vpnLocked = vpn.alwaysOn && !vpn.lockdown,
                lockdownBreaksInternet = vpn.lockdown,
                guardEnabled = isGuardEnabled(context),
                adminActive = context.getSystemService(DevicePolicyManager::class.java)
                    .isAdminActive(ComponentName(context, AwwabAdminReceiver::class.java)),
                batteryUnrestricted = context.getSystemService(PowerManager::class.java)
                    .isIgnoringBatteryOptimizations(context.packageName),
                notificationsAllowed = Build.VERSION.SDK_INT < 33 ||
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
                privateDnsBypass = Settings.Global.getString(context.contentResolver, "private_dns_mode") == "hostname",
                fortress = Fortress.isOn(context),
            )
        }

        fun isGuardEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?: return false
            val me = ComponentName(context, AwwabGuardService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
