package app.awwab.protection

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import app.awwab.AwwabApp
import app.awwab.MainActivity
import app.awwab.R
import app.awwab.filter.Blocklists
import app.awwab.filter.DnsFilter
import app.awwab.filter.IpPacket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Local DNS filter. Only DNS traffic (and known encrypted-DNS servers) is routed into the tunnel,
 * so everything else flows normally and battery cost stays low. Nothing leaves the phone except
 * the DNS queries themselves, which go to a family-safe resolver.
 */
class AwwabVpnService : VpnService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val workers = Executors.newFixedThreadPool(8)
    private var tun: ParcelFileDescriptor? = null
    @Volatile private var running = false

    /**
     * Android can switch the guard (accessibility service) off on its own, e.g. after the app crashes, and
     * nothing on screen says so. The VPN runs all the time, so it watches the setting and warns at once.
     */
    private var guardWasOn = false
    private val guardObserver = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = checkGuard()
    }

    private fun checkGuard() {
        val on = ProtectionChecks.isGuardEnabled(this)
        if (guardWasOn && !on) notifyGuardOff()
        if (on) getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_GUARD)
        guardWasOn = on
    }

    private fun notifyGuardOff() {
        ensureChannels(this)
        val open = PendingIntent.getActivity(
            this, 3, MainActivity.intent(this, MainActivity.ROUTE_PROTECTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = Notification.Builder(this, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(getString(R.string.guard_off_title))
            .setContentText(getString(R.string.guard_off_text))
            .setStyle(Notification.BigTextStyle().bigText(getString(R.string.guard_off_text)))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_GUARD, n)
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        guardWasOn = ProtectionChecks.isGuardEnabled(this)
        contentResolver.registerContentObserver(
            android.provider.Settings.Secure.getUriFor(android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), false, guardObserver,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_RESTART && running) {
            // The list of apps outside the VPN changed: rebuild the tunnel with it.
            running = false
            try { tun?.close() } catch (_: Exception) {}
            tun = null
            start()
            return START_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            shutdown()
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundNotification()
        if (!running) start()
        return START_STICKY
    }

    private fun start() {
        val pfd = try {
            Builder()
                .setSession(getString(R.string.app_name))
                .setBlocking(true)
                .setMtu(1500)
                .addAddress(TUN_V4, 32)
                .addDnsServer(DNS_V4).addRoute(DNS_V4, 32)
                .addAddress(TUN_V6, 128)
                .addDnsServer(DNS_V6).addRoute(DNS_V6, 128)
                .apply {
                    ENCRYPTED_DNS_V4.forEach { addRoute(it, 32) }
                    ENCRYPTED_DNS_V6.forEach { addRoute(it, 128) }
                    if (Build.VERSION.SDK_INT >= 29) setMetered(false)
                    // Banking/government apps the user chose (they refuse to work while a VPN is on).
                    VpnBypass.apps(this@AwwabVpnService).forEach { runCatching { addDisallowedApplication(it) } }
                    setConfigureIntent(openAppIntent())
                }
                .establish()
        } catch (e: Exception) {
            Log.e(TAG, "establish failed", e)
            null
        } ?: run { stopSelf(); return }

        tun = pfd
        running = true
        publishStatus()
        val matcher = Blocklists.get(this)
        val filter = DnsFilter(matcher, ::askUpstream) { blocked.incrementAndGet() }
        Thread({ loop(pfd, filter) }, "awwab-tun").start()

        // Save cooling-off progress regularly (see CoolingOffClock).
        if (checkpointing) return
        checkpointing = true
        scope.launch {
            val app = application as AwwabApp
            val clock = DeviceClock(this@AwwabVpnService)
            while (isActive) {
                app.protectionRepository.checkpoint(clock.bootCount(), clock.elapsedMs())
                app.inAppRepository.checkpoint(clock.bootCount(), clock.elapsedMs())
                checkGuard()
                Fortress.ensure(this@AwwabVpnService)
                publishStatus()
                delay(10 * 60 * 1000L)
            }
        }
    }

    private var checkpointing = false

    private fun loop(pfd: ParcelFileDescriptor, filter: DnsFilter) {
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val buf = ByteArray(32767)
        while (running) {
            val n = try { input.read(buf) } catch (e: Exception) { if (running) Log.w(TAG, "read", e); break }
            if (n <= 0) continue
            val pkt = IpPacket.parse(buf, n) ?: continue
            when (pkt.protocol) {
                IpPacket.UDP -> if (pkt.dstPort == 53) {
                    val query = pkt.udpPayload() ?: continue
                    workers.execute {
                        val answer = filter.handle(query) ?: return@execute
                        write(output, pkt.udpReply(answer))
                    }
                } // UDP to an encrypted-DNS server on other ports (DoQ, HTTP/3) is dropped.
                IpPacket.TCP -> pkt.tcpReset()?.let { write(output, it) } // DoH/DoT: refuse at once
                IpPacket.ICMP, IpPacket.ICMPV6 -> pkt.echoReply()?.let { write(output, it) }
            }
        }
    }

    private fun write(out: FileOutputStream, packet: ByteArray) {
        synchronized(out) {
            try { out.write(packet) } catch (e: Exception) { if (running) Log.w(TAG, "write", e) }
        }
    }

    /** Sends [query] to the family-safe resolvers in order; returns the first answer. */
    private fun askUpstream(query: ByteArray): ByteArray? {
        for (server in UPSTREAM) {
            try {
                DatagramSocket().use { socket ->
                    protect(socket) // keep our own lookups out of the tunnel
                    socket.soTimeout = 2500
                    socket.send(DatagramPacket(query, query.size, InetSocketAddress(InetAddress.getByName(server), 53)))
                    val buf = ByteArray(4096)
                    val reply = DatagramPacket(buf, buf.size)
                    socket.receive(reply)
                    return buf.copyOf(reply.length)
                }
            } catch (_: Exception) {
                // try the next server
            }
        }
        return null
    }

    private fun publishStatus() {
        _status.value = VpnStatus(
            running = running,
            alwaysOn = Build.VERSION.SDK_INT >= 29 && isAlwaysOn,
            lockdown = Build.VERSION.SDK_INT >= 29 && isLockdownEnabled,
            blockedSinceStart = blocked.get(),
        )
    }

    override fun onRevoke() {
        // The user (or another VPN app) took the VPN away.
        shutdown()
        notifyStopped()
        super.onRevoke()
    }

    override fun onDestroy() {
        runCatching { contentResolver.unregisterContentObserver(guardObserver) }
        if (instance === this) instance = null
        shutdown()
        scope.cancel()
        workers.shutdownNow()
        super.onDestroy()
    }

    private fun shutdown() {
        running = false
        try { tun?.close() } catch (_: Exception) {}
        tun = null
        publishStatus()
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun startForegroundNotification() {
        ensureChannels(this)
        val n = Notification.Builder(this, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(getString(R.string.vpn_notification_title))
            .setContentText(getString(R.string.vpn_notification_text))
            .setContentIntent(openAppIntent())
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_STATUS, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_STATUS, n)
        }
    }

    private fun notifyStopped() {
        ensureChannels(this)
        val n = Notification.Builder(this, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(getString(R.string.vpn_stopped_title))
            .setContentText(getString(R.string.vpn_stopped_text))
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ALERT, n)
    }

    companion object {
        private const val TAG = "AwwabVpn"
        const val ACTION_STOP = "app.awwab.STOP_VPN"
        const val ACTION_RESTART = "app.awwab.RESTART_VPN"

        private const val TUN_V4 = "10.111.0.1"
        private const val DNS_V4 = "10.111.0.2"
        private const val TUN_V6 = "fd00:a11a:b::1"
        private const val DNS_V6 = "fd00:a11a:b::2"

        /** CleanBrowsing Family (blocks adult content, forces safe search), then Cloudflare for Families. */
        private val UPSTREAM = listOf("185.228.168.168", "185.228.169.168", "1.1.1.3", "1.0.0.3")

        /** Public encrypted-DNS servers: plain DNS to them is filtered, DoH/DoT connections are refused. */
        private val ENCRYPTED_DNS_V4 = listOf(
            "8.8.8.8", "8.8.4.4", "1.1.1.1", "1.0.0.1", "9.9.9.9", "149.112.112.112",
            "208.67.222.222", "208.67.220.220", "94.140.14.14", "94.140.15.15",
            "76.76.2.0", "76.76.10.0", "45.90.28.0", "45.90.30.0", "185.222.222.222", "45.11.45.11",
            "194.242.2.2", "101.101.101.101", "223.5.5.5", "223.6.6.6", "119.29.29.29",
        )
        private val ENCRYPTED_DNS_V6 = listOf(
            "2001:4860:4860::8888", "2001:4860:4860::8844", "2606:4700:4700::1111", "2606:4700:4700::1001",
            "2620:fe::fe", "2620:fe::9", "2620:119:35::35", "2620:119:53::53",
            "2a10:50c0::ad1:ff", "2a10:50c0::ad2:ff", "2a07:a8c0::", "2a07:a8c1::",
        )

        const val CHANNEL_STATUS = "protection_status"
        const val CHANNEL_ALERTS = "protection_alerts"
        private const val NOTIFICATION_STATUS = 1
        private const val NOTIFICATION_ALERT = 2
        private const val NOTIFICATION_GUARD = 3

        @Volatile private var instance: AwwabVpnService? = null

        /** Re-reads always-on / lockdown, e.g. when the user returns from the VPN settings screen. */
        fun refreshStatus() = instance?.publishStatus()

        /** Rebuilds the tunnel if it's running (e.g. the apps outside it changed). */
        fun restart(context: Context) {
            if (instance?.running == true) context.startService(Intent(context, AwwabVpnService::class.java).setAction(ACTION_RESTART))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, AwwabVpnService::class.java).setAction(ACTION_STOP))
        }

        private val blocked = AtomicLong()
        private val _status = MutableStateFlow(VpnStatus())
        val status: StateFlow<VpnStatus> = _status.asStateFlow()

        fun start(context: Context) {
            context.startForegroundService(Intent(context, AwwabVpnService::class.java))
        }

        fun ensureChannels(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_STATUS, context.getString(R.string.channel_status), NotificationManager.IMPORTANCE_MIN),
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ALERTS, context.getString(R.string.channel_alerts), NotificationManager.IMPORTANCE_HIGH),
            )
        }
    }
}

data class VpnStatus(
    val running: Boolean = false,
    val alwaysOn: Boolean = false,
    val lockdown: Boolean = false,
    val blockedSinceStart: Long = 0,
)
