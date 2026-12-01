package app.awwab

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.MultiProcessDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.core.Serializer
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.emptyPreferences
import okio.buffer
import okio.sink
import okio.source
import androidx.datastore.preferences.preferencesDataStore
import app.awwab.data.ProgressRepository
import app.awwab.journal.JournalRepository
import app.awwab.data.SettingsRepository
import app.awwab.protection.ProtectionRepository

private val Context.protectionStore by preferencesDataStore(name = "protection")
private val Context.progressStore by preferencesDataStore(name = "progress")
private val Context.journeyStore by preferencesDataStore(name = "journey")
private val Context.practiceStore by preferencesDataStore(name = "practice")
private val Context.badgeStore by preferencesDataStore(name = "badges")

/**
 * Settings the browser also reads. The browser runs in its own process (so a page crash can't
 * stop the VPN or the guard), so these two stores use DataStore's multi-process mode in every
 * process. Same files as before, so nothing is lost.
 */
private fun Context.sharedStore(name: String): DataStore<Preferences> =
    MultiProcessDataStoreFactory.create(
        serializer = PrefsFileSerializer,
        produceFile = { java.io.File(applicationContext.filesDir, "datastore/$name.preferences_pb") },
    )

/** The standard Preferences file format, read and written through DataStore's own (Okio) serializer. */
private object PrefsFileSerializer : Serializer<Preferences> {
    override val defaultValue: Preferences get() = emptyPreferences()
    override suspend fun readFrom(input: java.io.InputStream): Preferences =
        PreferencesSerializer.readFrom(input.source().buffer())
    override suspend fun writeTo(t: Preferences, output: java.io.OutputStream) {
        val sink = output.sink().buffer()
        PreferencesSerializer.writeTo(t, sink)
        sink.flush()
    }
}

class AwwabApp : Application() {
    private val settingsStore by lazy { sharedStore("settings") }
    private val inAppStore by lazy { sharedStore("inapp") }

    /** Simple manual dependency container; no DI framework needed at this size. */
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(settingsStore) }
    val protectionRepository: ProtectionRepository by lazy { ProtectionRepository(protectionStore) }
    val progressRepository: ProgressRepository by lazy { ProgressRepository(progressStore) }
    val journeyRepository: app.awwab.journey.JourneyRepository by lazy { app.awwab.journey.JourneyRepository(journeyStore) }
    val practiceRepository: app.awwab.practice.PracticeRepository by lazy { app.awwab.practice.PracticeRepository(practiceStore) }
    val suggestionStore: app.awwab.suggest.SuggestionStore by lazy { app.awwab.suggest.SuggestionStore(this) }
    val badgeRepository: app.awwab.badges.BadgeRepository by lazy { app.awwab.badges.BadgeRepository(badgeStore) }
    val inAppRepository: app.awwab.protection.InAppRepository by lazy { app.awwab.protection.InAppRepository(inAppStore) }
    val journalRepository: JournalRepository by lazy { JournalRepository(java.io.File(filesDir, "journal.txt")) }
    val favicons: app.awwab.browser.Favicons by lazy { app.awwab.browser.Favicons(java.io.File(filesDir, "browser/icons")) }
    val sitePermissions: app.awwab.browser.SitePermissions by lazy { app.awwab.browser.SitePermissions(java.io.File(filesDir, "browser/site_permissions.json")) }
    val browserStore: app.awwab.browser.BrowserStore by lazy { app.awwab.browser.BrowserStore(java.io.File(filesDir, "browser")) }

    override fun onCreate() {
        super.onCreate()
        // The browser and its engine run in extra processes of this app; set up only in the main one.
        if (android.os.Build.VERSION.SDK_INT >= 28 && getProcessName() != packageName) return
        app.awwab.quick.QuickAccess.publishShortcut(this)
        app.awwab.update.Updater.schedule(this)
        // Fortress: finish an interrupted exit, else re-apply anything missing (both quick, off the main thread).
        Thread {
            app.awwab.protection.FortressExit.resumeIfNeeded(this)
            app.awwab.protection.Fortress.ensure(this)
        }.start()
    }
}
