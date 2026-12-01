package app.awwab.ui.components

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.awwab.R

/** Plays bundled recitation files one after another. One recitation at a time across the app. */
object Recitation {
    var playing by mutableStateOf<List<String>?>(null)
        private set
    private var mp: MediaPlayer? = null

    fun toggle(ctx: Context, files: List<String>) {
        val same = playing == files
        stop()
        if (!same) play(ctx.applicationContext, files, 0)
    }

    private fun play(ctx: Context, files: List<String>, i: Int) {
        if (i >= files.size) { stop(); return }
        val p = runCatching {
            ctx.assets.openFd("quran/${files[i]}.mp3").use { fd ->
                MediaPlayer().apply {
                    setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                    prepare()
                }
            }
        }.getOrNull() ?: run { stop(); return }
        mp?.release()
        mp = p
        playing = files
        p.setOnCompletionListener { if (playing == files) play(ctx, files, i + 1) }
        p.start()
    }

    fun stop() {
        mp?.runCatching { stop(); release() }
        mp = null
        playing = null
    }
}

/** "تلاوة المنشاوي" / "إيقاف التلاوة". Stops when the screen goes away. */
@Composable
fun RecitationButton(files: List<String>) {
    val ctx = LocalContext.current
    val on = Recitation.playing == files
    DisposableEffect(files) { onDispose { if (Recitation.playing == files) Recitation.stop() } }
    TextButton(onClick = { Recitation.toggle(ctx, files) }) {
        Icon(if (on) Icons.Outlined.Stop else Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(if (on) R.string.quran_stop else R.string.quran_listen))
    }
}
