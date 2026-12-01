package app.awwab.browser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.util.concurrent.Executors

/**
 * One small PNG per site, collected by the built-in add-on (icons.js) and kept in the app's own storage.
 * Compose reads [icons]; a missing entry is loaded from disk in the background.
 */
class Favicons(private val dir: File) {
    private val io = Executors.newSingleThreadExecutor()
    private val requested = HashSet<String>()
    /** host → icon; present-but-null means "known to have no icon yet". */
    val icons = mutableStateMapOf<String, ImageBitmap?>()

    private fun key(host: String) = host.lowercase().removePrefix("www.")
    private fun file(host: String) = File(dir, key(host).replace(Regex("[^a-z0-9.-]"), "_") + ".png")

    fun get(url: String): ImageBitmap? {
        val host = BrowserUrls.host(url) ?: return null
        val k = key(host)
        if (k !in icons && requested.add(k)) {
            io.execute {
                val bmp = file(host).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
                android.os.Handler(android.os.Looper.getMainLooper()).post { icons[k] = bmp?.asImageBitmap() }
            }
        }
        return icons[k]
    }

    /** The add-on asks before fetching, so each site's icon is fetched about once a week at most. */
    fun needed(host: String): Boolean {
        val f = file(host)
        return !f.exists() || System.currentTimeMillis() - f.lastModified() > WEEK
    }

    /** [dataUrl] is "data:image/png;base64,…" from the add-on's canvas. */
    fun save(host: String, dataUrl: String) {
        val b64 = dataUrl.substringAfter("base64,", "")
        if (b64.isEmpty() || b64.length > 200_000) return
        io.execute {
            runCatching {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                val bmp: Bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@runCatching
                if (isBlank(bmp)) return@runCatching
                dir.mkdirs()
                file(host).writeBytes(bytes)
                val k = key(host)
                android.os.Handler(android.os.Looper.getMainLooper()).post { icons[k] = bmp.asImageBitmap(); requested.add(k) }
            }
        }
    }

    /** Fully transparent icons (failed decodes) are worse than the letter fallback. */
    private fun isBlank(b: Bitmap): Boolean {
        val step = maxOf(1, b.width / 12)
        for (y in 0 until b.height step step) for (x in 0 until b.width step step) if ((b.getPixel(x, y) ushr 24) > 16) return false
        return true
    }

    private companion object { const val WEEK = 7L * 24 * 3600 * 1000 }
}
