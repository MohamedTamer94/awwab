package app.awwab.protection

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import app.awwab.AwwabApp
import app.awwab.checkin.Reminders
import app.awwab.practice.PracticeReminders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Restarts the filter after a reboot or an app update (always-on VPN also does this by itself). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        val app = context.applicationContext as AwwabApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                FortressExit.resumeIfNeeded(context)
                Fortress.ensure(context)
                Reminders.schedule(context, app.settingsRepository.settings.first())
                PracticeReminders.schedule(context, app.practiceRepository.state.first())
                val clock = DeviceClock(context)
                app.protectionRepository.checkpoint(clock.bootCount(), clock.elapsedMs())
                app.inAppRepository.checkpoint(clock.bootCount(), clock.elapsedMs())
                if (app.protectionRepository.state.first().active && VpnService.prepare(context) == null) {
                    AwwabVpnService.start(context)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
