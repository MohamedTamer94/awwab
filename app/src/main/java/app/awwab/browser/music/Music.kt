package app.awwab.browser.music

import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** The DPDFNet variants Awwab can use, from Hugging Face (Ceva-IP/DPDFNet, Apache-2.0), pinned by commit and hash. */
enum class MusicModel(val file: String, val sha256: String, val bytes: Long) {
    /** Full band (48 kHz), the default: smooth and accurate on mid-range phones. */
    FULL2("dpdfnet2_48khz_hr.onnx", "7f0575a5cec0ba4ffd8f8bd657e06d007e4ccdd955d76faab922b9d3291dc14b", 10_493_337),
    /** Full band, bigger: removes a little more music; for strong phones. */
    FULL8("dpdfnet8_48khz_hr.onnx", "7b3afbb260a08fe9af3d16e3bda992971be1e7e951d1dee7c2d235f5c43f5631", 14_857_107),
    /** 16 kHz: the lightest; voices sound a little duller. For weak phones. */
    LITE2("dpdfnet2.onnx", "4f0ee28935b4a32abecc717d745416976565834d839601acf43031094b4dc94c", 10_178_747);

    val url get() = "https://huggingface.co/Ceva-IP/DPDFNet/resolve/$REVISION/onnx/$file"

    companion object { const val REVISION = "dd6818d00f50c836fed43a6243ebe49116de5964" }
}

/**
 * The browser's music filter, an optional add-on: off by default, switched on and off at once (it isn't a
 * protection, so no waiting period). The model is downloaded once when it's first switched on, and a short
 * speed check picks the variant for the phone. Everything runs on the phone.
 */
object Music {
    private const val PREFS = "browser_settings"
    private const val KEY_ON = "music"
    private const val KEY_MODEL = "music_model"

    fun isOn(c: Context) = prefs(c).getBoolean(KEY_ON, false) && installed(c) != null
    fun setOn(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_ON, on).apply()

    /** The chosen model if it's downloaded and intact (size checked; the hash was checked when it arrived). */
    fun installed(c: Context): MusicModel? {
        val m = prefs(c).getString(KEY_MODEL, null)?.let { runCatching { MusicModel.valueOf(it) }.getOrNull() } ?: return null
        return m.takeIf { file(c, it).length() == it.bytes }
    }

    private fun dir(c: Context) = File(c.filesDir, "music").apply { mkdirs() }
    fun file(c: Context, m: MusicModel) = File(dir(c), m.file)
    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---- engine: one per process, started when a page needs it, stopped a minute after the last one leaves ----

    @Volatile private var engine: MusicEngine? = null

    /** Debug builds: where the filter writes what it does (Honor phones silence logcat). */
    @Volatile var logFile: File? = null
    private val t0 = SystemClock.elapsedRealtime()
    fun log(msg: String) {
        val f = logFile ?: return
        val line = "music %.2f %s\n".format((SystemClock.elapsedRealtime() - t0) / 1000.0, msg)
        synchronized(this) { runCatching { f.appendText(line) } }
    }

    fun engine(c: Context): MusicEngine? = synchronized(this) {
        engine?.takeIf { it.isRunning }?.let { return it }
        val m = installed(c) ?: return null
        // Two full-band workers compete and throttle; one long lane stays under real time and has no reset seams.
        val threads = if (m == MusicModel.LITE2) MusicEngine.defaultThreads() else 1
        MusicEngine(file(c, m), threads).also { e ->
            e.onStopped = { synchronized(this) { if (engine === e) engine = null } }
            engine = e
        }
    }

    // ---- setup: download, check, speed test ----

    sealed interface Setup {
        data class Downloading(val done: Long, val total: Long) : Setup
        data object Testing : Setup
        data class Ready(val model: MusicModel, val msPerHop: Double) : Setup
        data class Failed(val why: String) : Setup
    }

    /**
     * Gets the filter ready (blocking; call off the main thread): the default model, then a speed check on one
     * thread; strong phones get the bigger model, weak ones the 16 kHz one. Old model files are removed.
     */
    fun setup(c: Context, progress: (Setup) -> Unit): Setup = try {
        download(c, MusicModel.FULL2, progress)
        progress(Setup.Testing)
        val ms = speed(file(c, MusicModel.FULL2))
        val threads = MusicEngine.defaultThreads()
        // FULL2 on the Honor (A715): 4.6 ms per 10 ms hop on one thread; two full-band workers compete and
        // throttle to 13 ms each, so 48 kHz filtering runs one long lane instead of two short ones.
        val pick = when {
            ms <= 3.0 && threads >= 3 -> MusicModel.FULL8
            ms > 7.5 -> MusicModel.LITE2
            else -> MusicModel.FULL2
        }
        if (pick != MusicModel.FULL2) download(c, pick, progress)
        prefs(c).edit().putString(KEY_MODEL, pick.name).apply()
        dir(c).listFiles()?.forEach { if (it.name != pick.file) it.delete() }
        Setup.Ready(pick, ms).also(progress)
    } catch (t: Throwable) {
        Log.w(MusicEngine.TAG, "setup failed", t)
        Setup.Failed(t.message ?: t.javaClass.simpleName).also(progress)
    }

    private fun download(c: Context, m: MusicModel, progress: (Setup) -> Unit) {
        val target = file(c, m)
        if (target.length() == m.bytes && sha256(target) == m.sha256) return
        val tmp = File(target.path + ".part")
        val conn = URL(m.url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000; conn.readTimeout = 30_000
        conn.instanceFollowRedirects = true
        try {
            if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
            val md = MessageDigest.getInstance("SHA-256")
            var done = 0L
            var last = 0L
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        out.write(buf, 0, n); md.update(buf, 0, n); done += n
                        if (done > m.bytes) error("larger than expected")
                        val now = SystemClock.elapsedRealtime()
                        if (now - last > 150) { last = now; progress(Setup.Downloading(done, m.bytes)) }
                    }
                }
            }
            val hash = md.digest().joinToString("") { "%02x".format(it) }
            if (hash != m.sha256) error("checksum mismatch")
            if (!tmp.renameTo(target)) error("could not save")
        } finally {
            conn.disconnect()
            tmp.delete()
        }
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Milliseconds per 10 ms hop on one thread, after a warm-up. */
    private fun speed(model: File): Double = Dpdf(model.path).use { d ->
        val x = FloatArray(d.hop) { (it % 97) / 970f }; val y = FloatArray(d.hop)
        repeat(60) { d.processHop(x, 0, y, 0) }
        val t = System.nanoTime()
        repeat(200) { d.processHop(x, 0, y, 0) }
        (System.nanoTime() - t) / 1e6 / 200
    }
}

