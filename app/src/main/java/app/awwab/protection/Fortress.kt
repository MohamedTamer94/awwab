package app.awwab.protection

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.UserManager
import android.provider.Settings
import java.io.File

/**
 * Fortress («الحصن»): Awwab as the phone's device owner, set up once from a PC (see docs/fortress-mode-plan.md).
 * It blocks what a normal app can't: safe mode, factory reset from Settings, uninstalling Awwab, switching the VPN
 * off, and unfiltered extra users or profiles. Leaving is always possible, only through the cooling-off
 * ([FortressExit]). Nothing here locks, wipes or watches the phone.
 */
object FortressPolicy {
    data class Restriction(val key: String, val minSdk: Int)

    /** Each one closes a way around protection; see the plan, §1, for why each is in and what stays out. */
    val RESTRICTIONS = listOf(
        Restriction(UserManager.DISALLOW_SAFE_BOOT, 23),
        Restriction(UserManager.DISALLOW_FACTORY_RESET, 22),
        Restriction(UserManager.DISALLOW_CONFIG_VPN, 21),
        Restriction(UserManager.DISALLOW_ADD_USER, 21),
        Restriction(UserManager.DISALLOW_ADD_MANAGED_PROFILE, 26),
        Restriction("disallow_config_private_dns", 29), // UserManager.DISALLOW_CONFIG_PRIVATE_DNS
        Restriction("no_add_clone_profile", 34), // UserManager.DISALLOW_ADD_CLONE_PROFILE
        Restriction("no_add_private_profile", 35), // UserManager.DISALLOW_ADD_PRIVATE_PROFILE
    )

    fun restrictionsFor(sdk: Int): List<String> = RESTRICTIONS.filter { sdk >= it.minSdk }.map { it.key }

    /**
     * The device-owner component. Never rename or move this class: every phone in Fortress points at this name,
     * and an update without it would leave Awwab owner of the phone with no receiver.
     */
    const val ADMIN_CLASS = "app.awwab.protection.AwwabAdminReceiver"
}

/** The parts of [DevicePolicyManager] Fortress uses, so the logic can be tested without a phone. */
interface DpmGateway {
    val sdk: Int
    fun isDeviceOwner(): Boolean
    fun isAdminActive(): Boolean
    fun hasRestriction(key: String): Boolean
    fun addRestriction(key: String)
    fun clearRestriction(key: String)
    fun isUninstallBlocked(): Boolean
    fun setUninstallBlocked(blocked: Boolean)
    fun alwaysOnVpnIsMine(): Boolean
    /** Always-on VPN for Awwab, without lockdown (Awwab's VPN carries only DNS; lockdown would cut the internet). */
    fun setAlwaysOnVpn(on: Boolean)
    fun privateDnsIsHostname(): Boolean
    fun setPrivateDnsOpportunistic()
    fun clearDeviceOwner()
    fun removeAdmin()
}

class AndroidDpm(private val context: Context) : DpmGateway {
    private val dpm = context.getSystemService(DevicePolicyManager::class.java)
    private val um = context.getSystemService(UserManager::class.java)
    private val admin = ComponentName(context, AwwabAdminReceiver::class.java)
    override val sdk = Build.VERSION.SDK_INT
    override fun isDeviceOwner() = dpm.isDeviceOwnerApp(context.packageName)
    override fun isAdminActive() = dpm.isAdminActive(admin)
    override fun hasRestriction(key: String) = um.hasUserRestriction(key)
    override fun addRestriction(key: String) = dpm.addUserRestriction(admin, key)
    override fun clearRestriction(key: String) = dpm.clearUserRestriction(admin, key)
    override fun isUninstallBlocked() = dpm.isUninstallBlocked(admin, context.packageName)
    override fun setUninstallBlocked(blocked: Boolean) = dpm.setUninstallBlocked(admin, context.packageName, blocked)
    override fun alwaysOnVpnIsMine() = dpm.getAlwaysOnVpnPackage(admin) == context.packageName
    override fun setAlwaysOnVpn(on: Boolean) = dpm.setAlwaysOnVpnPackage(admin, if (on) context.packageName else null, false)
    override fun privateDnsIsHostname() =
        Settings.Global.getString(context.contentResolver, "private_dns_mode") == "hostname"
    override fun setPrivateDnsOpportunistic() {
        if (Build.VERSION.SDK_INT >= 29) dpm.setGlobalPrivateDnsModeOpportunistic(admin)
    }
    @Suppress("DEPRECATION") // still the device owner's own way out on every version we support (tested 26–36)
    override fun clearDeviceOwner() = dpm.clearDeviceOwnerApp(context.packageName)
    override fun removeAdmin() = dpm.removeActiveAdmin(admin)
}

object Fortress {
    /** What is not in place while Awwab is device owner (empty = all good). */
    fun missing(g: DpmGateway): List<String> = buildList {
        FortressPolicy.restrictionsFor(g.sdk).filterNot(g::hasRestriction).forEach(::add)
        if (!runCatching { g.isUninstallBlocked() }.getOrDefault(false)) add("uninstall")
        if (!runCatching { g.alwaysOnVpnIsMine() }.getOrDefault(false)) add("always_on_vpn")
        if (g.sdk >= 29 && g.privateDnsIsHostname()) add("private_dns")
    }

    /**
     * Puts every protection in place. Safe to call any number of times; does nothing unless Awwab is device owner
     * and no exit is under way. Returns what could not be applied.
     */
    fun apply(g: DpmGateway, exiting: Boolean): List<String> {
        if (exiting || !g.isDeviceOwner()) return emptyList()
        val failed = mutableListOf<String>()
        fun step(name: String, f: () -> Unit) { runCatching(f).onFailure { failed += name } }
        // Private DNS first: once its restriction is on, the setting can't change any more.
        if (g.sdk >= 29 && g.privateDnsIsHostname()) step("private_dns") { g.setPrivateDnsOpportunistic() }
        FortressPolicy.restrictionsFor(g.sdk).forEach { r -> if (!g.hasRestriction(r)) step(r) { g.addRestriction(r) } }
        step("uninstall") { g.setUninstallBlocked(true) }
        step("always_on_vpn") { g.setAlwaysOnVpn(true) }
        return failed
    }

    /**
     * Re-applies Fortress if this phone is in it; for boot, app updates, app start and the VPN's checkpoints.
     * If ownership vanished without our exit (an OEM update, a reset tool), tells the user once, calmly.
     */
    fun ensure(context: Context) {
        runCatching {
            val g = AndroidDpm(context)
            val seen = seenFile(context)
            val exiting = FortressExit.marker(context).exists()
            if (g.isDeviceOwner()) {
                if (!seen.exists()) seen.writeText("1")
                apply(g, exiting)
            } else if (seen.exists()) {
                seen.delete()
                if (!exiting) notifyLost(context)
            }
        }
    }

    private fun notifyLost(context: Context) {
        AwwabVpnService.ensureChannels(context)
        val open = android.app.PendingIntent.getActivity(
            context, 0, android.content.Intent(context, app.awwab.MainActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        val n = android.app.Notification.Builder(context, AwwabVpnService.CHANNEL_ALERTS)
            .setSmallIcon(app.awwab.R.drawable.ic_stat_shield)
            .setContentTitle(context.getString(app.awwab.R.string.fortress_lost_title))
            .setContentText(context.getString(app.awwab.R.string.fortress_lost_text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        context.getSystemService(android.app.NotificationManager::class.java).notify(NOTIFICATION_LOST, n)
    }

    private const val NOTIFICATION_LOST = 41

    /** Present while this phone is in Fortress, to notice ownership vanishing without our exit. */
    fun seenFile(context: Context) = File(context.noBackupFilesDir, SEEN)
    const val SEEN = "fortress_on"

    fun isOn(context: Context): Boolean =
        runCatching { AndroidDpm(context).isDeviceOwner() }.getOrDefault(false)
}

/**
 * Leaving Fortress, after a completed cooling-off. The steps are ordered so a stop half-way is harmless: everything
 * is lifted first and device ownership is given up last, so the worst stuck state is "owner with no restrictions",
 * which behaves like normal protection. Progress is marked by a file, so an interrupted exit resumes at the next
 * app start or boot without another wait.
 */
object FortressExit {
    fun marker(context: Context) = File(context.noBackupFilesDir, "fortress_exiting")

    sealed interface Result {
        data object Done : Result
        data class Failed(val step: String) : Result
    }

    /**
     * Runs (or resumes) the exit. [keepAdmin]: leaving Fortress but keeping protection, so don't remove the admin
     * ourselves. (Android itself drops the admin and the VPN consent a few seconds after ownership is cleared, seen
     * on API 34 and 36, so the caller sends the user through the normal setup steps again.) Deletes [marker] when
     * done, with the "in Fortress" file beside it, so the exit isn't mistaken for Fortress vanishing.
     */
    fun run(g: DpmGateway, marker: File, keepAdmin: Boolean): Result {
        runCatching { marker.parentFile?.mkdirs(); marker.writeText(if (keepAdmin) "keep_admin" else "all") }
        val owner = g.isDeviceOwner()
        if (owner) {
            fun step(name: String, f: () -> Unit): Result? =
                runCatching(f).fold({ null }, { Result.Failed(name) })
            // Android clears restrictions and the uninstall block with ownership, but not always-on VPN (tested on
            // API 36); do each explicitly so nothing depends on that.
            step("always_on_vpn") { g.setAlwaysOnVpn(false) }?.let { return it }
            for (r in FortressPolicy.RESTRICTIONS) {
                if (g.sdk >= r.minSdk) step(r.key) { g.clearRestriction(r.key) }?.let { return it }
            }
            step("uninstall") { g.setUninstallBlocked(false) }?.let { return it }
            step("owner") { g.clearDeviceOwner() }?.let { return it }
            if (g.isDeviceOwner()) return Result.Failed("owner")
        }
        if (!keepAdmin && g.isAdminActive()) {
            runCatching { g.removeAdmin() }.onFailure { return Result.Failed("admin") }
        }
        marker.parentFile?.resolve(Fortress.SEEN)?.delete()
        marker.delete()
        return Result.Done
    }

    /** Resumes an exit that was interrupted (crash, reboot, failure). Called at app start and boot. */
    fun resumeIfNeeded(context: Context): Result? {
        val m = marker(context)
        if (!m.exists()) return null
        val keepAdmin = runCatching { m.readText() == "keep_admin" }.getOrDefault(true)
        return runCatching { run(AndroidDpm(context), m, keepAdmin) }.getOrElse { Result.Failed("exception") }
    }
}
