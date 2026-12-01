package app.awwab.update

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import app.awwab.BuildConfig
import app.awwab.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Opt-in self-updater (docs/updates-plan.md, part B1).
 *
 * About once a day it asks GitHub's API for the latest release. GitHub rather than Awwab's own site, for sitr:
 * the network only sees "github.com", which says nothing about the person. Nothing about the person is sent.
 * The APK is checked against the release's SHA256SUMS and against this app's package name, version and signing key
 * before PackageInstaller sees it; Android itself also refuses an update signed with another key.
 * As device owner (Fortress) the install is silent; otherwise Android 12+ may skip the prompt for a self-update,
 * and older phones show the system's confirmation through a notification.
 *
 * Switching it off is instant: it is not a protection.
 */
object Updater {
    private const val TAG = "AwwabUpdater"
    private const val JOB_ID = 4201
    private const val CHANNEL = "updates"
    private const val NOTIFY_ID = 4202
    private const val APK_NAME = "update.apk"

    /** False in builds for stores that forbid self-updaters (F-Droid), and until the release repo is set. */
    val available: Boolean get() = BuildConfig.UPDATER_ENABLED && BuildConfig.UPDATE_REPO.isNotBlank()

    enum class Status { NEVER, CHECKING, DOWNLOADING, UP_TO_DATE, INSTALLING, FAILED_NETWORK, FAILED_VERIFY, FAILED_INSTALL }

    // ---- preferences (local switches, not protections: plain SharedPreferences, changed instantly) ----

    fun prefs(ctx: Context): SharedPreferences = ctx.getSharedPreferences("updates", Context.MODE_PRIVATE)

    /** Null until the person has been asked (onboarding), so upgrades from older builds stay off. */
    fun enabledChoice(ctx: Context): Boolean? = prefs(ctx).let { if (it.contains(K_ENABLED)) it.getBoolean(K_ENABLED, false) else null }
    fun isEnabled(ctx: Context): Boolean = available && enabledChoice(ctx) == true
    fun mobileData(ctx: Context): Boolean = prefs(ctx).getBoolean(K_MOBILE, false)

    fun setEnabled(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(K_ENABLED, on).apply()
        schedule(ctx)
    }

    fun setMobileData(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(K_MOBILE, on).apply()
        schedule(ctx)
    }

    fun status(ctx: Context): Status = prefs(ctx).getString(K_STATUS, null)
        ?.let { runCatching { Status.valueOf(it) }.getOrNull() } ?: Status.NEVER
    fun lastCheck(ctx: Context): Long = prefs(ctx).getLong(K_LAST, 0)
    fun statusVersion(ctx: Context): String = prefs(ctx).getString(K_VERSION, "").orEmpty()

    private fun setStatus(ctx: Context, s: Status, version: String? = null) {
        val e = prefs(ctx).edit().putString(K_STATUS, s.name)
        if (version != null) e.putString(K_VERSION, version)
        e.apply()
    }

    private const val K_ENABLED = "enabled"
    private const val K_MOBILE = "mobile_data"
    private const val K_STATUS = "status"
    private const val K_VERSION = "status_version"
    private const val K_LAST = "last_check"

    // ---- scheduling ----

    /** Called at app start and on every switch change; JobScheduler keeps the job across reboots. */
    fun schedule(ctx: Context) {
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        if (!isEnabled(ctx)) { js.cancel(JOB_ID); return }
        val network = if (mobileData(ctx)) JobInfo.NETWORK_TYPE_ANY else JobInfo.NETWORK_TYPE_UNMETERED
        val existing = js.getPendingJob(JOB_ID)
        if (existing != null && existing.networkType == network) return
        js.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(ctx, UpdateJobService::class.java))
                .setRequiredNetworkType(network)
                .setPeriodic(24L * 60 * 60 * 1000)
                .setPersisted(true)
                .build(),
        )
    }

    // ---- the check ----

    private val lock = Mutex()

    /** True while a check runs in this process. A stored CHECKING/DOWNLOADING without it means the process died mid-way. */
    val running: Boolean get() = lock.isLocked

    /**
     * One full pass: ask, download, verify, hand to the installer. [manual] is a tap on "check now", which skips the
     * once-a-day limit and opens the system confirmation directly, since the person is looking at the screen.
     */
    suspend fun check(ctx: Context, manual: Boolean) = withContext(Dispatchers.IO) {
        if (!available) return@withContext
        if (!lock.tryLock()) return@withContext
        try {
            val p = prefs(ctx)
            if (!manual && (!isEnabled(ctx) || !UpdateLogic.isDue(System.currentTimeMillis(), lastCheck(ctx)))) return@withContext
            setStatus(ctx, Status.CHECKING)
            val release = runCatching { fetchLatest() }.getOrElse {
                Log.w(TAG, "check failed", it); setStatus(ctx, Status.FAILED_NETWORK); return@withContext
            }
            p.edit().putLong(K_LAST, System.currentTimeMillis()).apply()
            if (!UpdateLogic.isNewer(release.tag, BuildConfig.VERSION_NAME)) { setStatus(ctx, Status.UP_TO_DATE); return@withContext }

            val apkAsset = UpdateLogic.pickApk(release.assets.keys.toList(), BuildConfig.FLAVOR)
            val sumsUrl = release.assets[UpdateLogic.SUMS_ASSET]
            if (apkAsset == null || sumsUrl == null) { setStatus(ctx, Status.FAILED_VERIFY, release.tag); return@withContext }

            setStatus(ctx, Status.DOWNLOADING, release.tag)
            val file = File(File(ctx.cacheDir, "update").apply { mkdirs() }, APK_NAME)
            val digest = runCatching {
                val sums = UpdateLogic.parseSums(httpText(sumsUrl))
                val expected = sums[apkAsset] ?: error("no checksum for $apkAsset")
                val actual = download(release.assets.getValue(apkAsset), file)
                expected to actual
            }.getOrElse {
                Log.w(TAG, "download failed", it); file.delete(); setStatus(ctx, Status.FAILED_NETWORK, release.tag); return@withContext
            }
            if (digest.first != digest.second || !matchesThisApp(ctx, file)) {
                Log.w(TAG, "verification failed for ${release.tag}")
                file.delete(); setStatus(ctx, Status.FAILED_VERIFY, release.tag); return@withContext
            }
            setStatus(ctx, Status.INSTALLING, release.tag)
            runCatching { install(ctx, file, manual, release.tag) }.onFailure {
                Log.w(TAG, "install failed", it); file.delete(); setStatus(ctx, Status.FAILED_INSTALL, release.tag)
            }
        } finally {
            lock.unlock()
        }
    }

    private class Release(val tag: String, val assets: Map<String, String>)

    private fun fetchLatest(): Release {
        val json = JSONObject(httpText("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest"))
        val assets = json.getJSONArray("assets")
        val map = buildMap {
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                put(a.getString("name"), a.getString("browser_download_url"))
            }
        }
        return Release(json.getString("tag_name"), map)
    }

    private fun open(url: String): HttpURLConnection {
        require(url.startsWith("https://")) { "https only" }
        return (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true // release assets redirect to GitHub's download host (https to https)
            // A generic name: GitHub requires a User-Agent, and nothing about the phone or person goes in it.
            setRequestProperty("User-Agent", "Awwab-Updater")
            setRequestProperty("Accept", "application/vnd.github+json")
        }
    }

    private fun httpText(url: String): String {
        val c = open(url)
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    /** Downloads to [file] and returns its SHA-256 as hex. */
    private fun download(url: String, file: File): String {
        val c = open(url)
        c.setRequestProperty("Accept", "application/octet-stream")
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            val md = MessageDigest.getInstance("SHA-256")
            c.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        md.update(buf, 0, n)
                        out.write(buf, 0, n)
                    }
                }
            }
            return UpdateLogic.hex(md.digest())
        } finally { c.disconnect() }
    }

    // ---- verifying the APK is really Awwab ----

    private fun matchesThisApp(ctx: Context, file: File): Boolean {
        val pm = ctx.packageManager
        val apk = archiveInfo(pm, file.path) ?: return false
        val own = ownInfo(ctx) ?: return false
        return UpdateLogic.acceptable(
            apk.packageName, ctx.packageName,
            versionCode(apk), versionCode(own),
            signers(apk), signers(own),
        )
    }

    @Suppress("DEPRECATION")
    private fun signingFlag(): Int =
        if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    private fun archiveInfo(pm: PackageManager, path: String): PackageInfo? =
        if (Build.VERSION.SDK_INT >= 33) pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(signingFlag().toLong()))
        else @Suppress("DEPRECATION") pm.getPackageArchiveInfo(path, signingFlag())

    private fun ownInfo(ctx: Context): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= 33) ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.PackageInfoFlags.of(signingFlag().toLong()))
        else @Suppress("DEPRECATION") ctx.packageManager.getPackageInfo(ctx.packageName, signingFlag())
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun versionCode(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()

    /** SHA-256 of the signing certificate(s) the APK is signed with now. */
    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo): Set<String> {
        val certs = if (Build.VERSION.SDK_INT >= 28) {
            val si = info.signingInfo ?: return emptySet()
            // With key rotation the history also holds old keys; the current one is the last entry.
            if (si.hasMultipleSigners()) si.apkContentsSigners.toList() else si.signingCertificateHistory.takeLast(1)
        } else info.signatures?.toList().orEmpty()
        return certs.map { UpdateLogic.hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }.toSet()
    }

    // ---- installing ----

    @SuppressLint("RequestInstallPackagesPolicy")
    private fun install(ctx: Context, file: File, manual: Boolean, tag: String) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            setSize(file.length())
            // Android 12+: an app updating itself may skip the confirmation (needs UPDATE_PACKAGES_WITHOUT_USER_ACTION).
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite(APK_NAME, 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(ctx, UpdateInstallReceiver::class.java)
                .putExtra(EXTRA_MANUAL, manual)
                .putExtra(EXTRA_TAG, tag)
            // Mutable: the installer adds the status and, when it needs the person, the confirmation intent.
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getBroadcast(ctx, id, intent, flags).intentSender)
        }
    }

    internal const val EXTRA_MANUAL = "manual"
    internal const val EXTRA_TAG = "tag"

    internal fun onInstallResult(ctx: Context, intent: Intent) {
        val tag = intent.getStringExtra(EXTRA_TAG).orEmpty()
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                // After a tap on "check now" the app is on screen, so the confirmation can open straight away.
                val opened = intent.getBooleanExtra(EXTRA_MANUAL, false) && runCatching { ctx.startActivity(confirm) }.isSuccess
                if (!opened) notifyReady(ctx, confirm, tag)
            }
            PackageInstaller.STATUS_SUCCESS -> {
                // The process is replaced by the new version; nothing left to do but tidy up.
                File(File(ctx.cacheDir, "update"), APK_NAME).delete()
                setStatus(ctx, Status.UP_TO_DATE, tag)
            }
            else -> {
                Log.w(TAG, "install status $status: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                File(File(ctx.cacheDir, "update"), APK_NAME).delete()
                // Dismissing the confirmation is a choice, not a failure: try again at the next daily check.
                setStatus(ctx, if (status == PackageInstaller.STATUS_FAILURE_ABORTED) Status.NEVER else Status.FAILED_INSTALL, tag)
                prefs(ctx).edit().putLong(K_LAST, 0).apply()
            }
        }
    }

    private fun notifyReady(ctx: Context, confirm: Intent, tag: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.upd_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val version = UpdateLogic.parseVersion(tag)?.joinToString(".") ?: tag
        val pi = PendingIntent.getActivity(ctx, NOTIFY_ID, confirm, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(ctx.getString(R.string.upd_notif_title))
            .setContentText(ctx.getString(R.string.upd_notif_body, version))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIFY_ID, n) } // no notification permission: the Settings page still shows the status
    }
}

/** The daily job. Runs in the main process; the check itself is a short network call plus, rarely, a download. */
class UpdateJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        job = scope.launch {
            try { Updater.check(applicationContext, manual = false) } finally { jobFinished(params, false) }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        job?.cancel()
        return true
    }
}

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Updater.onInstallResult(context, intent)
}
