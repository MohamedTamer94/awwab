package app.awwab.browser

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.IBinder
import androidx.core.content.ContextCompat
import app.awwab.R
import org.mozilla.geckoview.GeckoSession

/**
 * What the page is playing, shared between the tabs and the service. Main thread only.
 * The page that started playing last is the one the notification and lock screen control.
 */
object MediaHub {
    class Entry(val session: GeckoSession, val media: org.mozilla.geckoview.MediaSession) {
        var title: String = ""
        var artist: String = ""
        var playing = false
        var artwork: Bitmap? = null
    }

    @Volatile var current: Entry? = null
        private set

    fun activated(c: Context, s: GeckoSession, m: org.mozilla.geckoview.MediaSession) {
        current = Entry(s, m)
        changed(c)
    }

    fun deactivated(c: Context, s: GeckoSession) {
        if (current?.session !== s) return
        current = null
        c.stopService(Intent(c, MediaService::class.java))
    }

    fun metadata(c: Context, s: GeckoSession, meta: org.mozilla.geckoview.MediaSession.Metadata) {
        val e = current?.takeIf { it.session === s } ?: return
        e.title = meta.title.orEmpty()
        e.artist = meta.artist.orEmpty()
        changed(c)
        meta.artwork?.getBitmap(256)?.accept({ bmp ->
            if (bmp != null && current === e) { e.artwork = bmp; changed(c) }
        }, { })
    }

    fun playing(c: Context, s: GeckoSession, on: Boolean) {
        val e = current?.takeIf { it.session === s } ?: return
        e.playing = on
        changed(c)
    }

    private fun changed(c: Context) {
        // A playing page keeps the browser alive in the background; that needs the service in the foreground.
        runCatching { ContextCompat.startForegroundService(c, Intent(c, MediaService::class.java)) }
    }
}

/**
 * Keeps sound playing when the person leaves the browser, with a notification and lock-screen controls
 * (play, pause, stop). Runs in the browser's own process, next to the page.
 */
class MediaService : Service() {
    private lateinit var session: MediaSession
    private var focus: AudioFocusRequest? = null
    private var resumeOnGain = false

    override fun onCreate() {
        super.onCreate()
        session = MediaSession(this, "awwab-browser").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { MediaHub.current?.media?.play() }
                override fun onPause() { MediaHub.current?.media?.pause() }
                override fun onStop() { MediaHub.current?.media?.stop() }
            })
            isActive = true
        }
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.br_media_channel), NotificationManager.IMPORTANCE_LOW))
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val media = MediaHub.current?.media
        when (intent?.action) {
            ACT_PLAY -> media?.play()
            ACT_PAUSE -> media?.pause()
            ACT_STOP -> { media?.stop(); stopSelf(); return START_NOT_STICKY }
        }
        refresh()
        return START_NOT_STICKY
    }

    private fun refresh() {
        val e = MediaHub.current
        if (e == null) {
            // Started but nothing to show: still must enter the foreground once, then leave.
            startForegroundCompat(note(null))
            stopSelf()
            return
        }
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, e.title.ifBlank { getString(R.string.br_media_untitled) })
                .putString(MediaMetadata.METADATA_KEY_ARTIST, e.artist)
                .apply { e.artwork?.let { putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) } }
                .build(),
        )
        val actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP
        session.setPlaybackState(
            PlaybackState.Builder().setActions(actions)
                .setState(if (e.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f)
                .build(),
        )
        if (e.playing) requestFocus()
        val n = note(e)
        if (e.playing) startForegroundCompat(n)
        else {
            // Paused: the notification stays but can be swiped away, and the service is no longer pinned to the foreground.
            stopForeground(STOP_FOREGROUND_DETACH)
            getSystemService(NotificationManager::class.java).notify(ID, n)
        }
    }

    private fun startForegroundCompat(n: Notification) {
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 29) startForeground(ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            else startForeground(ID, n)
        }
    }

    private fun action(icon: Int, label: Int, act: String): Notification.Action {
        val pi = PendingIntent.getService(this, act.hashCode(), Intent(this, MediaService::class.java).setAction(act), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Action.Builder(Icon.createWithResource(this, icon), getString(label), pi).build()
    }

    private fun note(e: MediaHub.Entry?): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, BrowserActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(if (e?.playing == false) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
            .setContentTitle(e?.title?.ifBlank { null } ?: getString(R.string.br_media_untitled))
            .setContentText(e?.artist?.ifBlank { null })
            .setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setOngoing(e?.playing == true)
        e?.artwork?.let { b.setLargeIcon(it) }
        if (e != null) {
            b.addAction(if (e.playing) action(android.R.drawable.ic_media_pause, R.string.br_media_pause, ACT_PAUSE) else action(android.R.drawable.ic_media_play, R.string.br_media_play, ACT_PLAY))
            b.addAction(action(android.R.drawable.ic_menu_close_clear_cancel, R.string.br_media_stop, ACT_STOP))
            b.setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1))
        }
        return b.build()
    }

    private fun requestFocus() {
        if (focus != null) return
        val am = getSystemService(AudioManager::class.java)
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
            .setOnAudioFocusChangeListener { change ->
                val m = MediaHub.current?.media
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS -> { resumeOnGain = false; m?.pause() }
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> { resumeOnGain = MediaHub.current?.playing == true; m?.pause() }
                    AudioManager.AUDIOFOCUS_GAIN -> if (resumeOnGain) { resumeOnGain = false; m?.play() }
                }
            }.build()
        if (am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) focus = req
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        MediaHub.current?.media?.stop()
        stopSelf()
    }

    override fun onDestroy() {
        focus?.let { getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        focus = null
        session.release()
        getSystemService(NotificationManager::class.java).cancel(ID)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private companion object {
        const val CHANNEL = "media"
        const val ID = 7001
        const val ACT_PLAY = "app.awwab.browser.MEDIA_PLAY"
        const val ACT_PAUSE = "app.awwab.browser.MEDIA_PAUSE"
        const val ACT_STOP = "app.awwab.browser.MEDIA_STOP"
    }
}
