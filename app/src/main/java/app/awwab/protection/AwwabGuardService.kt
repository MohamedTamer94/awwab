package app.awwab.protection

import android.accessibilityservice.AccessibilityService
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import app.awwab.BuildConfig
import app.awwab.filter.Keywords
import app.awwab.data.UserSettings
import app.awwab.journal.UsageEntry
import app.awwab.sleep.GatePass
import app.awwab.sleep.SleepGateActivity
import app.awwab.sleep.UsageTracker
import java.time.Instant
import java.time.ZoneId
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import app.awwab.AwwabApp
import app.awwab.MainActivity
import app.awwab.R
import app.awwab.filter.Blocklists
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Watches for screens that would weaken protection (Awwab's app info, its accessibility and
 * device-admin pages, uninstall dialogs, other VPN apps, locked VPN settings) and for blocked sites
 * in browser address bars. Acts only while protection is active.
 */
class AwwabGuardService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var active = false
    private var connectedAt = 0L
    private var lastActionAt = 0L
    private var lastBrowserCheckAt = 0L
    private var lastBrowserHost: String? = null
    @Volatile private var settings = UserSettings()
    @Volatile private var inApp = InAppState()
    private val main = Handler(Looper.getMainLooper())
    /** Class of the last window that opened, and the app it belongs to (see GuardRules.Screen.windowClass). */
    private var windowClass = ""
    private var windowClassPkg = ""
    private var pendingKeywordCheck: Runnable? = null
    private var lastShortsCheckAt = 0L
    private var lastGateAt = 0L
    // In-bed detection: sensors run only while the screen is on, late at night, with the setting on.
    private val bed = app.awwab.sleep.BedDetector()
    private var bedSensorsOn = false
    @Volatile private var inBed = false
    private val gravity = FloatArray(3)
    private var hasGravity = false
    private var lux: Float? = null
    private val sensorListener = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(e: android.hardware.SensorEvent) {
            when (e.sensor.type) {
                android.hardware.Sensor.TYPE_GRAVITY -> { e.values.copyInto(gravity, 0, 0, 3); hasGravity = true }
                // No gravity sensor: smooth the accelerometer to get the same direction.
                android.hardware.Sensor.TYPE_ACCELEROMETER -> {
                    for (i in 0..2) gravity[i] = if (hasGravity) 0.8f * gravity[i] + 0.2f * e.values[i] else e.values[i]
                    hasGravity = true
                }
                android.hardware.Sensor.TYPE_LIGHT -> lux = e.values[0]
            }
        }
        override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) = Unit
    }
    private val bedTick = object : Runnable {
        override fun run() { onBedTick(); main.postDelayed(this, 1_000) }
    }
    private val zone get() = ZoneId.systemDefault()
    private val journal by lazy { (application as AwwabApp).journalRepository }
    private val tracker by lazy {
        UsageTracker(
            dayOf = { Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toEpochDay() },
            inSleepWindow = { settings.inSleepWindow(minuteOfDay(it)) },
            seed = { day, pkg ->
                journal.entries.value.lastOrNull { it is UsageEntry && it.day == day && it.pkg == pkg }
                    ?.let { it as UsageEntry; UsageTracker.Totals(it.opens, it.ms, it.nightMs) }
            },
        )
    }
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val prev = tracker.foreground
            tracker.pause(System.currentTimeMillis(), settings.riskyApps)
            prev?.let(::flush)
            stopBedWatch()
        }
    }
    private val screenOn = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = startBedWatch()
    }

    private val rulesContext by lazy {
        GuardRules.Context(
            appLabel = getString(R.string.app_name),
            guardMarker = getString(R.string.guard_marker),
            adminMarker = getString(R.string.admin_marker),
            vpnLocked = false,
            adminActive = false,
            guardLabel = getString(R.string.guard_label),
            appPackage = packageName,
        )
    }

    override fun onServiceConnected() {
        connectedAt = SystemClock.elapsedRealtime()
        val repo = (application as AwwabApp).protectionRepository
        scope.launch {
            repo.state.collect {
                // Data wiped but the admin is still registered: protection comes back on, see rearmIfWiped.
                if (it.unset && repo.rearmIfWiped(isAdminActive())) return@collect
                active = it.active
            }
        }
        val app = application as AwwabApp
        scope.launch { app.settingsRepository.settings.collect { settings = it } }
        scope.launch { app.inAppRepository.state.collect { inApp = it } }
        scope.launch { journal.load() }
        registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
        registerReceiver(screenOn, IntentFilter(Intent.ACTION_SCREEN_ON))
        if (getSystemService(android.os.PowerManager::class.java).isInteractive) startBedWatch()
        // The first time the user switches the guard on, bring them back to the setup screen.
        // Later reconnects (app update, process restart) must not pop the app up.
        val prefs = getSharedPreferences("guard", MODE_PRIVATE)
        if (!prefs.getBoolean("welcomed", false)) {
            prefs.edit().putBoolean("welcomed", true).apply()
            startActivity(MainActivity.intent(this, MainActivity.ROUTE_PROTECTION))
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            onAppInFront(pkg)
            windowClass = event.className?.toString().orEmpty()
            windowClassPkg = pkg
        }
        if (!active) return
        if (pkg == packageName) return
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) { onTyping(event); return }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg in inApp.blockedApps) {
            startActivity(InterventionActivity.intent(this, InterventionActivity.MODE_APP_BLOCKED))
            return
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && inApp.otherBrowsers && Browsers.isOther(this, pkg)) {
            startActivity(InterventionActivity.intent(this, InterventionActivity.MODE_BROWSER))
            return
        }
        if (pkg in SHORT_VIDEO_APPS) checkShortVideo(pkg)
        val now = SystemClock.elapsedRealtime()
        if (now - connectedAt < GRACE_MS) return

        GuardRules.BROWSER_URL_BARS[pkg]?.let { viewId ->
            if (now - lastActionAt < DEBOUNCE_MS) return
            if (now - lastBrowserCheckAt >= BROWSER_THROTTLE_MS) {
                lastBrowserCheckAt = now
                checkBrowser(viewId)
            }
            return
        }

        if (!GuardRules.watches(pkg)) return
        val root = rootInActiveWindow ?: return
        val screenPkg = root.packageName?.toString() ?: pkg
        val reason = GuardRules.check(
            GuardRules.Screen(screenPkg, collectTexts(root), if (windowClassPkg == screenPkg) windowClass else ""),
            rulesContext.copy(vpnLocked = isVpnLocked(), adminActive = isAdminActive()),
        ) ?: return
        // Back, not Home: after Home, Android briefly blocks background apps from opening screens,
        // so the explanation page would not appear. Back happens EVERY time a protected screen shows —
        // no quiet period, or going straight back to it would slip through. Only the explanation is rate-limited.
        if (now - lastActionAt >= DEBOUNCE_MS) {
            lastActionAt = now
            backThenExplain(InterventionActivity.MODE_PROTECTED)
        } else {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
    }

    /**
     * Back is delivered asynchronously. If the explanation page opened at once (it does in a fast release
     * build), the Back landed on the page and closed it again within a second, so the person saw nothing.
     * Waiting a moment lets Back leave the protected screen first.
     */
    private fun backThenExplain(mode: String) {
        performGlobalAction(GLOBAL_ACTION_BACK)
        main.postDelayed({ startActivity(InterventionActivity.intent(this, mode)) }, EXPLAIN_DELAY_MS)
    }

    private fun checkBrowser(viewId: String) {
        val root = rootInActiveWindow ?: return debug("no root")
        val bar = root.findAccessibilityNodeInfosByViewId(viewId).firstOrNull() ?: return debug("no bar in ${root.packageName}")
        if (bar.isFocused) return debug("bar focused") // the user is still typing
        val barText = bar.text?.toString().orEmpty()
        if (inApp.keywords && Keywords.get(this).matches(GuardRules.searchText(barText))) {
            lastActionAt = SystemClock.elapsedRealtime()
            backThenExplain(InterventionActivity.MODE_BLOCKED)
            return
        }
        when (GuardRules.shortVideo(barText)) {
            "shorts" -> if (inApp.shorts) { closeShortPage(); return }
            "reels" -> if (inApp.reels) { closeShortPage(); return }
        }
        val host = GuardRules.hostOf(barText) ?: return debug("no host in '${bar.text}'")
        if (host == lastBrowserHost) return
        lastBrowserHost = host
        if (Blocklists.get(this).isBlocked(host)) {
            lastActionAt = SystemClock.elapsedRealtime()
            lastBrowserHost = null
            backThenExplain(InterventionActivity.MODE_BLOCKED)
        }
    }

    /** A Shorts/Reels page in a browser: go back, like in the apps. */
    private fun closeShortPage() {
        lastActionAt = SystemClock.elapsedRealtime()
        performGlobalAction(GLOBAL_ACTION_BACK)
        main.post { Toast.makeText(this, R.string.inapp_short_closed, Toast.LENGTH_SHORT).show() }
    }

    /** Typed text in any app's field. Checks now (unfinished last word ignored), then again after a pause. */
    private fun onTyping(event: AccessibilityEvent) {
        if (!inApp.keywords || event.isPassword) return
        val source = event.source
        if (source?.isPassword == true) return
        val text = event.text.joinToString(" ").ifEmpty { source?.text?.toString().orEmpty() }
        pendingKeywordCheck?.let(main::removeCallbacks)
        if (text.isBlank()) return
        val matcher = Keywords.get(this)
        if (matcher.matches(text, complete = false)) { blockTyping(source); return }
        pendingKeywordCheck = Runnable { if (matcher.matches(text, complete = true)) blockTyping(source) }
            .also { main.postDelayed(it, 1200) }
    }

    private fun blockTyping(field: AccessibilityNodeInfo?) {
        lastActionAt = SystemClock.elapsedRealtime()
        field?.performAction(
            AccessibilityNodeInfo.ACTION_SET_TEXT,
            Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "") },
        )
        startActivity(InterventionActivity.intent(this, InterventionActivity.MODE_BLOCKED))
    }

    /** YouTube Shorts / Instagram Reels: leave the screen as soon as it shows. */
    private fun checkShortVideo(pkg: String) {
        val wantShorts = inApp.shorts && pkg in YOUTUBE_APPS
        val wantReels = inApp.reels && pkg == INSTAGRAM
        if (!wantShorts && !wantReels && !BuildConfig.DEBUG) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastShortsCheckAt < 600) return
        lastShortsCheckAt = now
        val root = rootInActiveWindow ?: return debug("shorts: no root")
        val markers = if (pkg == INSTAGRAM) REELS_IDS else SHORTS_IDS
        // Patched builds (ReVanced) keep YouTube's original resource package in view IDs.
        val prefixes = if (pkg == INSTAGRAM) listOf(pkg) else listOf(pkg, "com.google.android.youtube")
        val found = markers.firstOrNull { id -> prefixes.any { root.findAccessibilityNodeInfosByViewId("$it:id/$id").isNotEmpty() } }
        if (BuildConfig.DEBUG) logShortIds(root, pkg, found)
        if (found == null || (!wantShorts && !wantReels)) return
        lastActionAt = now
        performGlobalAction(GLOBAL_ACTION_BACK)
        main.post { Toast.makeText(this, R.string.inapp_short_closed, Toast.LENGTH_SHORT).show() }
    }

    private var lastLoggedIds: String? = null
    private fun logShortIds(root: AccessibilityNodeInfo, pkg: String, found: String?) {
        val ids = sortedSetOf<String>()
        val q = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
        var n = 0
        while (q.isNotEmpty() && n++ < 800) {
            val node = q.removeFirst()
            node.viewIdResourceName?.substringAfter(":id/")?.let { if (Regex("reel|short|clips", RegexOption.IGNORE_CASE).containsMatchIn(it)) ids += it }
            for (i in 0 until node.childCount) node.getChild(i)?.let(q::add)
        }
        val line = "$pkg found=$found ids=$ids"
        if (line != lastLoggedIds) { lastLoggedIds = line; debugFile(line) }
    }

    /** Usage awareness and sleep mode, for the apps the person marked as risky. Works even if protection is off. */
    private fun onAppInFront(pkg: String) {
        if (pkg.startsWith("com.android.systemui") || pkg == currentKeyboard()) return
        val now = System.currentTimeMillis()
        val risky = settings.riskyApps
        val prev = tracker.foreground
        tracker.onForeground(pkg, now, risky)
        if (prev != null && prev != pkg && prev in risky) flush(prev)

        if (pkg in risky && (settings.inSleepWindow(minuteOfDay(now)) || inBed) && !GatePass.allowed(pkg)) showGate(pkg, now)
    }

    /** Sleep mode's pause over a risky app. */
    private fun showGate(pkg: String, now: Long) {
        val since = SystemClock.elapsedRealtime()
        if (since - lastGateAt < 2_000) return
        lastGateAt = since
        val day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()
        val opens = tracker.todayFor(day)[pkg]?.opens ?: 1
        startActivity(SleepGateActivity.intent(this, pkg, opens))
    }

    /** Starts the once-a-second check; it switches the sensors on only when the setting is on and it's late. */
    private fun startBedWatch() {
        main.removeCallbacks(bedTick)
        main.post(bedTick)
    }

    private fun stopBedWatch() {
        main.removeCallbacks(bedTick)
        setBedSensors(false)
    }

    private fun setBedSensors(on: Boolean) {
        if (on == bedSensorsOn) return
        val sm = getSystemService(android.hardware.SensorManager::class.java) ?: return
        bedSensorsOn = on
        if (on) {
            val g = sm.getDefaultSensor(android.hardware.Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER)
            g?.let { sm.registerListener(sensorListener, it, android.hardware.SensorManager.SENSOR_DELAY_NORMAL) }
            sm.getDefaultSensor(android.hardware.Sensor.TYPE_LIGHT)?.let { sm.registerListener(sensorListener, it, android.hardware.SensorManager.SENSOR_DELAY_NORMAL) }
        } else {
            sm.unregisterListener(sensorListener)
            bed.reset(); hasGravity = false; lux = null; inBed = false
        }
    }

    private fun onBedTick() {
        val now = System.currentTimeMillis()
        val late = app.awwab.sleep.BedDetector.late(minuteOfDay(now), settings)
        val watch = settings.bedDetectOn && late
        if (app.awwab.sleep.BedDebug.takeReset()) { bed.reset(); inBed = false }
        setBedSensors(watch)
        if (watch && hasGravity) {
            bed.feed(now, gravity[0], gravity[1], gravity[2], lux)
            val was = inBed
            inBed = bed.inBed(now)
            if (inBed && !was) onEnteredBed(now)
        }
        if (app.awwab.BuildConfig.DEBUG) publishBedReadout(now, late)
    }

    private fun publishBedReadout(now: Long, late: Boolean) {
        val l = lux
        app.awwab.sleep.BedDebug.publish(
            app.awwab.sleep.BedDebug.Readout(
                settingOn = settings.bedDetectOn, late = late, sensorsOn = bedSensorsOn,
                gx = gravity[0], gy = gravity[1], gz = gravity[2], lux = l,
                lying = hasGravity && app.awwab.sleep.BedDetector.lying(gravity[0], gravity[1], gravity[2]),
                dark = l == null || l < app.awwab.sleep.BedDetector.DARK_LUX,
                share = bed.share(), coveredSeconds = (bed.coveredMs(now) / 1000).toInt(), inBed = inBed,
                cardShownTonight = getSharedPreferences(app.awwab.sleep.BedDebug.NUDGE_PREFS, MODE_PRIVATE)
                    .getLong(app.awwab.sleep.BedDebug.NUDGE_KEY, -1) == nightOf(now),
            ),
        )
    }

    /** Nights run noon to noon, so 1 am still belongs to the evening before. */
    private fun nightOf(now: Long): Long = Instant.ofEpochMilli(now - 12 * 3_600_000L).atZone(zone).toLocalDate().toEpochDay()

    /** Just detected: pause a risky app that's open, and offer the night card once a night. */
    private fun onEnteredBed(now: Long) {
        val fg = tracker.foreground
        if (fg != null && fg in settings.riskyApps && !GatePass.allowed(fg)) { showGate(fg, now); return }
        val prefs = getSharedPreferences(app.awwab.sleep.BedDebug.NUDGE_PREFS, MODE_PRIVATE)
        val night = nightOf(now)
        if (prefs.getLong(app.awwab.sleep.BedDebug.NUDGE_KEY, -1) == night) return
        val audio = getSystemService(android.media.AudioManager::class.java)
        val inCall = audio.mode == android.media.AudioManager.MODE_IN_CALL || audio.mode == android.media.AudioManager.MODE_IN_COMMUNICATION
        if (inCall || fg == packageName) return
        prefs.edit().putLong(app.awwab.sleep.BedDebug.NUDGE_KEY, night).apply()
        startActivity(app.awwab.sleep.BedNudgeActivity.intent(this))
    }

    private fun flush(pkg: String) {
        val now = System.currentTimeMillis()
        val day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()
        val t = tracker.todayFor(day)[pkg] ?: return
        val entry = UsageEntry(now, day, pkg, t.opens, t.ms, t.nightMs)
        scope.launch { journal.upsertLast(entry) { it is UsageEntry && it.day == day && it.pkg == pkg } }
    }

    private fun minuteOfDay(ms: Long): Int = Instant.ofEpochMilli(ms).atZone(zone).let { it.hour * 60 + it.minute }

    private fun currentKeyboard(): String? =
        Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')

    /** All visible text and content descriptions, breadth-first, capped to stay fast. */
    private fun collectTexts(root: AccessibilityNodeInfo): List<String> {
        val out = ArrayList<String>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_NODES) {
            val n = queue.removeFirst()
            visited++
            n.text?.let { if (it.isNotBlank()) out += it.toString() }
            n.contentDescription?.let { if (it.isNotBlank()) out += it.toString() }
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.add(it) }
        }
        return out
    }

    /** Always-on is set and lockdown is off. With lockdown on the user must be able to reach VPN settings to fix it. */
    private fun isVpnLocked(): Boolean = AwwabVpnService.status.value.let { it.alwaysOn && !it.lockdown }

    private fun isAdminActive(): Boolean =
        getSystemService(DevicePolicyManager::class.java)
            .isAdminActive(ComponentName(this, AwwabAdminReceiver::class.java))

    private fun debug(msg: String) {
        if (app.awwab.BuildConfig.DEBUG) debugFile(msg)
    }

    /** Debug builds only: this phone encrypts logcat, so debug lines go to files/debug.log. */
    private fun debugFile(msg: String) {
        runCatching { java.io.File(filesDir, "debug.log").appendText("${System.currentTimeMillis() % 100000} $msg\n") }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        stopBedWatch()
        runCatching { unregisterReceiver(screenOn) }
        runCatching { unregisterReceiver(screenOff) }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val INSTAGRAM = "com.instagram.android"
        private val YOUTUBE_APPS = setOf("com.google.android.youtube", "app.revanced.android.youtube", "app.rvx.android.youtube")
        private val SHORT_VIDEO_APPS = YOUTUBE_APPS + INSTAGRAM
        /** View IDs present only on the Shorts player. */
        private val SHORTS_IDS = listOf("reel_recycler", "reel_player_page_container", "reel_watch_player", "reel_time_bar")
        /** View IDs of Instagram's Reels viewer (not verified on a device yet). */
        private val REELS_IDS = listOf("clips_viewer_view_pager", "clips_viewer_container", "clips_video_container")
        private const val GRACE_MS = 5_000L
        private const val DEBOUNCE_MS = 1_500L
        private const val EXPLAIN_DELAY_MS = 350L
        private const val BROWSER_THROTTLE_MS = 700L
        private const val MAX_NODES = 600
    }
}
