package app.awwab.browser

import android.content.Context
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import java.io.File

/** One Gecko engine per process (GeckoView allows only one). */
object Gecko {
    @Volatile private var runtime: GeckoRuntime? = null
    @Volatile private var passwords: PasswordStore? = null

    fun runtime(context: Context): GeckoRuntime = runtime ?: synchronized(this) {
        runtime ?: GeckoRuntime.create(
            context.applicationContext,
            GeckoRuntimeSettings.Builder()
                .consoleOutput(false)
                .locales(arrayOf("ar", "en"))
                .aboutConfigEnabled(false) // about:config could switch protections off
                .build(),
        ).also {
            it.autocompleteStorageDelegate = PasswordDelegate(context.applicationContext, passwords(context))
            BrowserSettings.apply(context.applicationContext, it)
            runtime = it
        }
    }

    fun passwords(context: Context): PasswordStore = passwords ?: synchronized(this) {
        passwords ?: PasswordStore(File(context.applicationContext.filesDir, "browser/passwords.enc")).also { passwords = it }
    }
}
