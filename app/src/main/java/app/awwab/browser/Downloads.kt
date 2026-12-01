package app.awwab.browser

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import androidx.core.content.FileProvider
import org.mozilla.geckoview.WebResponse
import java.io.File

/** Saves a download to the phone's Downloads folder (or the app's own folder on Android 9 and older). */
object Downloads {
    fun fileName(response: WebResponse): String {
        val disposition = response.headers.entries.firstOrNull { it.key.equals("content-disposition", true) }?.value
        val mime = mimeOf(response)
        return URLUtil.guessFileName(response.uri, disposition, mime).replace(Regex("[\\\\/:*?\"<>|]"), "_")
    }

    fun mimeOf(response: WebResponse): String? =
        response.headers.entries.firstOrNull { it.key.equals("content-type", true) }?.value
            ?.substringBefore(';')?.trim()?.ifEmpty { null }

    /** Blocking; call off the main thread. Returns the saved file's address. */
    fun save(context: Context, response: WebResponse, name: String, onProgress: (Long) -> Unit = {}): Download {
        val body = response.body ?: error("empty response")
        response.setReadTimeoutMillis(60_000)
        return saveStream(context, name, mimeOf(response), body, onProgress)
    }

    fun length(response: WebResponse): Long =
        response.headers.entries.firstOrNull { it.key.equals("content-length", true) }?.value?.trim()?.toLongOrNull() ?: -1

    /** Copies with progress reports (bytes so far), at most every 64 KB. */
    private fun copy(input: java.io.InputStream, out: java.io.OutputStream, onProgress: (Long) -> Unit): Long {
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            total += n
            onProgress(total)
        }
        return total
    }

    fun saveStream(context: Context, name: String, mimeIn: String?, body: java.io.InputStream, onProgress: (Long) -> Unit = {}): Download {
        var size = 0L
        val mime = mimeIn ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
        val uri: Uri = if (Build.VERSION.SDK_INT >= 29) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                if (mime != null) put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val item = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("insert failed")
            try {
                resolver.openOutputStream(item)!!.use { out -> body.use { size = copy(it, out, onProgress) } }
                resolver.update(item, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                resolver.delete(item, null, null)
                throw e
            }
            item
        } else {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: File(context.filesDir, "downloads")
            dir.mkdirs()
            var f = File(dir, name)
            var n = 1
            while (f.exists()) f = File(dir, name.substringBeforeLast('.') + " (${n++})" + name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" })
            f.outputStream().use { out -> body.use { size = copy(it, out, onProgress) } }
            FileProvider.getUriForFile(context, context.packageName + ".files", f)
        }
        return Download(name, uri.toString(), mime, System.currentTimeMillis(), size)
    }
}
