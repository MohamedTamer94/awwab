package app.awwab.protection.fortress

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import app.awwab.MainActivity
import app.awwab.R
import app.awwab.protection.AwwabVpnService
import app.awwab.protection.Fortress
import app.awwab.protection.FortressPolicy
import io.github.muntashirakon.adb.android.AdbMdns
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.net.InetAddress
import java.util.concurrent.Executors

/**
 * Sets up Fortress from the phone itself (Android 11+), no PC: the user opens Wireless debugging → "Pair with code"
 * and types the code into this service's notification (the notification shade keeps the pairing dialog open; going
 * back to Awwab would close it). Awwab then pairs with its own adb daemon, checks accounts and extra users, runs
 * `dpm set-device-owner`, and forgets its adb key. Nothing leaves the phone: every connection is to this phone.
 */
class SelfSetupService : Service() {
    sealed interface State {
        data object Idle : State
        data object WaitingForCode : State
        data object Working : State
        data class Blocked(val accounts: List<PhoneReadout.Accounts>, val extraUsers: Int, val otherOwner: String?) : State
        data class Failed(val reason: PhoneReadout.Result?, val detail: String) : State
        data object Done : State
    }

    private val worker = Executors.newSingleThreadExecutor()
    private var pairingMdns: AdbMdns? = null
    @Volatile private var pairingHost: InetAddress? = null
    @Volatile private var pairingPort = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> { stop(State.Idle); return START_NOT_STICKY }
            ACTION_CODE -> {
                val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_CODE)?.toString()?.filter(Char::isDigit)
                if (!code.isNullOrEmpty()) worker.execute { pairAndSetUp(code) }
                return START_NOT_STICKY
            }
            ACTION_RETRY -> { worker.execute { setUp() }; return START_NOT_STICKY }
        }
        // ACTION_START
        set(State.WaitingForCode)
        startInForeground(codeNotification())
        pairingMdns = AdbMdns(this, AdbMdns.SERVICE_TYPE_TLS_PAIRING) { host, port ->
            if (host != null && port > 0) { pairingHost = host; pairingPort = port }
        }.also { it.start() }
        return START_NOT_STICKY
    }

    private fun pairAndSetUp(code: String) {
        set(State.Working); notifyStatus(getString(R.string.fortress_self_pairing))
        // The pairing service shows up on mDNS only while the dialog is open; give it a few seconds.
        repeat(20) { if (pairingPort < 0) Thread.sleep(500) }
        val port = pairingPort
        if (port < 0) return fail(null, getString(R.string.fortress_self_no_pairing))
        // Loopback first (what Shizuku uses), then the address mDNS reported for this phone.
        var error: Throwable? = null
        val ok = listOfNotNull(LOCALHOST, pairingHost?.hostAddress).distinct().any { host ->
            runCatching { SelfAdb.get(this).pair(host, port, code) }
                .onFailure { error = it; log("pair $host:$port failed", it) }
                .getOrDefault(false)
        }
        if (!ok) {
            val detail = getString(R.string.fortress_self_bad_code) +
                if (app.awwab.BuildConfig.DEBUG && error != null) "\n[${error!!.javaClass.simpleName}: ${error!!.message?.take(120)}]" else ""
            return fail(null, detail, askCodeAgain = true)
        }
        pairingMdns?.stop()
        setUp()
    }

    /** Connects (already paired), checks the phone, and makes Awwab the owner. Safe to repeat. */
    private fun setUp() {
        set(State.Working); notifyStatus(getString(R.string.fortress_self_checking))
        val adb = SelfAdb.get(this)
        try {
            // Find the connect port on mDNS (this phone only), then connect over the loopback address.
            if (!adb.autoConnect(this, 15_000)) return fail(null, getString(R.string.fortress_self_no_connect))
            val accounts = PhoneReadout.accounts(adb.shell("dumpsys account"))
            val extraUsers = PhoneReadout.extraUsers(adb.shell("pm list users"))
            val owner = PhoneReadout.owner(adb.shell("dumpsys device_policy"))
            if (owner == packageName) return done()
            if (accounts.isNotEmpty() || extraUsers > 0 || owner != null) {
                val blocked = State.Blocked(accounts, extraUsers, owner)
                set(blocked)
                return notifyBlocked(blocked)
            }
            val command = "dpm set-device-owner $packageName/${FortressPolicy.ADMIN_CLASS}"
            var out = adb.shell(command)
            // Right after a boot Android can briefly claim there are accounts when there are none.
            for (attempt in 1..5) {
                if (PhoneReadout.dpm(out) != PhoneReadout.Result.ACCOUNTS) break
                Thread.sleep(10_000)
                if (PhoneReadout.accounts(adb.shell("dumpsys account")).isNotEmpty()) break
                out = adb.shell(command)
            }
            when (val r = PhoneReadout.dpm(out)) {
                PhoneReadout.Result.OK -> done()
                else -> fail(r, out.lineSequence().filterNot { it.trimStart().startsWith("at ") }.take(3).joinToString("\n"))
            }
        } catch (e: io.github.muntashirakon.adb.AdbPairingRequiredException) {
            log("connect: pairing required", e)
            SelfAdb.forget(this)
            fail(null, getString(R.string.fortress_self_no_connect))
        } catch (e: Exception) {
            log("connect failed", e)
            fail(null, getString(R.string.fortress_self_no_connect) +
                if (app.awwab.BuildConfig.DEBUG) "\n[${e.javaClass.simpleName}: ${e.message?.take(120)}]" else "")
        } finally {
            runCatching { adb.disconnect() }
        }
    }

    private fun done() {
        Fortress.ensure(this)
        SelfAdb.forget(this)
        stop(State.Done)
        val n = Notification.Builder(this, AwwabVpnService.CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(getString(R.string.fortress_self_done_title))
            .setStyle(Notification.BigTextStyle().bigText(getString(R.string.fortress_self_done_text)))
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_RESULT, n)
    }

    private fun fail(reason: PhoneReadout.Result?, detail: String, askCodeAgain: Boolean = false) {
        set(State.Failed(reason, detail))
        if (askCodeAgain) {
            set(State.WaitingForCode)
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_SETUP, codeNotification(detail))
        } else {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_SETUP, retryNotification(detail))
        }
    }

    private fun notifyBlocked(b: State.Blocked) {
        val lines = buildList {
            if (b.accounts.isNotEmpty()) add(getString(R.string.fortress_self_blocked_accounts, b.accounts.joinToString("، ") { PhoneReadout.label(it.type) }))
            if (b.extraUsers > 0) add(getString(R.string.fortress_self_blocked_users))
            if (b.otherOwner != null) add(getString(R.string.fortress_self_blocked_owner))
        }
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_SETUP, retryNotification(lines.joinToString("\n")))
    }

    private fun notifyStatus(text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_SETUP, base().setContentText(text).setOngoing(true).build())
    }

    private fun base() = Notification.Builder(this, AwwabVpnService.CHANNEL_ALERTS)
        .setSmallIcon(R.drawable.ic_stat_shield)
        .setContentTitle(getString(R.string.fortress_self_title))
        .setContentIntent(openApp())
        .setOnlyAlertOnce(true)
        .addAction(Notification.Action.Builder(null, getString(R.string.fortress_self_cancel), service(ACTION_CANCEL, 3)).build())

    private fun codeNotification(note: String? = null): Notification {
        val input = RemoteInput.Builder(KEY_CODE).setLabel(getString(R.string.fortress_self_code_label)).build()
        val reply = Notification.Action.Builder(null, getString(R.string.fortress_self_code_action), service(ACTION_CODE, 1, mutable = true))
            .addRemoteInput(input).build()
        val text = listOfNotNull(note, getString(R.string.fortress_self_code_text)).joinToString("\n")
        return base().setContentText(text).setStyle(Notification.BigTextStyle().bigText(text)).setOngoing(true).addAction(reply).build()
    }

    private fun retryNotification(text: String): Notification =
        base().setContentText(text).setStyle(Notification.BigTextStyle().bigText(text)).setOngoing(true)
            .addAction(Notification.Action.Builder(null, getString(R.string.fortress_self_retry), service(ACTION_RETRY, 2)).build())
            .build()

    private fun service(action: String, code: Int, mutable: Boolean = false): PendingIntent = PendingIntent.getService(
        this, code, Intent(this, SelfSetupService::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE,
    )

    private fun openApp() = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).putExtra("awwab.route", "inapp/fortress"),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun startInForeground(n: Notification) {
        AwwabVpnService.ensureChannels(this)
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIFICATION_SETUP, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTIFICATION_SETUP, n)
    }

    private fun stop(state: State) {
        set(state)
        pairingMdns?.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Errors only (no codes, no command output): to logcat, and to files/debug.log in debug builds. */
    private fun log(what: String, e: Throwable) {
        android.util.Log.w("AwwabFortress", what, e)
        if (app.awwab.BuildConfig.DEBUG) runCatching {
            java.io.File(filesDir, "debug.log").appendText("fortress $what: ${android.util.Log.getStackTraceString(e).take(2000)}\n")
        }
    }

    override fun onDestroy() {
        pairingMdns?.stop()
        worker.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val LOCALHOST = "127.0.0.1"
        private const val ACTION_START = "start"
        private const val ACTION_CODE = "code"
        private const val ACTION_RETRY = "retry"
        private const val ACTION_CANCEL = "cancel"
        private const val KEY_CODE = "code"
        private const val NOTIFICATION_SETUP = 51
        private const val NOTIFICATION_RESULT = 52

        private val _state = MutableStateFlow<State>(State.Idle)
        val state: StateFlow<State> = _state
        private fun set(s: State) { _state.value = s }

        /** Available where Wireless debugging exists (Android 11+). */
        val supported: Boolean get() = Build.VERSION.SDK_INT >= 30

        fun start(context: Context) {
            context.startForegroundService(Intent(context, SelfSetupService::class.java).setAction(ACTION_START))
        }
    }
}
