package app.awwab.protection

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock

/** Which installed apps are web browsers (apps that open any web link), other than Awwab itself. */
object Browsers {
    private val memo = HashMap<String, Boolean>()
    private var memoAt = 0L

    fun isOther(context: Context, pkg: String): Boolean {
        if (pkg == context.packageName) return false
        synchronized(memo) {
            val now = SystemClock.elapsedRealtime()
            if (now - memoAt > 60 * 60 * 1000L) { memo.clear(); memoAt = now } // apps get installed and removed
            return memo.getOrPut(pkg) { opensWebLinks(context, pkg) }
        }
    }

    fun opensWebLinks(context: Context, pkg: String): Boolean {
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(pkg)
        return context.packageManager.queryIntentActivities(web, 0).isNotEmpty()
    }
}
