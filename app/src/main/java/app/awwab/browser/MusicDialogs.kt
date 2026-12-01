package app.awwab.browser

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.awwab.R
import app.awwab.browser.music.Music
import app.awwab.browser.music.MusicModel
import app.awwab.ui.text.toArabicDigits

/** Turning the music filter on the first time: what it does, then the download and the speed check. */
@Composable
fun MusicDialogs(a: BrowserActivity) {
    if (a.musicAsk) AlertDialog(
        onDismissRequest = { a.musicAsk = false },
        title = { Text(stringResource(R.string.music_title)) },
        text = { Text(stringResource(R.string.music_body, mb(MusicModel.FULL2.bytes))) },
        confirmButton = { TextButton(onClick = { a.startMusicSetup() }) { Text(stringResource(R.string.music_download)) } },
        dismissButton = { TextButton(onClick = { a.musicAsk = false }) { Text(stringResource(R.string.music_cancel)) } },
    )
    val s = a.musicSetup ?: return
    val finished = s is Music.Setup.Ready || s is Music.Setup.Failed
    AlertDialog(
        onDismissRequest = { if (finished) a.closeMusicSetup() },
        title = { Text(stringResource(R.string.music_title)) },
        text = {
            Column {
                when (s) {
                    is Music.Setup.Downloading -> {
                        Text(stringResource(R.string.music_downloading, mb(s.done), mb(s.total)))
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(progress = { (s.done.toFloat() / s.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    }
                    Music.Setup.Testing -> {
                        Text(stringResource(R.string.music_testing))
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    is Music.Setup.Ready -> Text(stringResource(
                        when (s.model) {
                            MusicModel.FULL8 -> R.string.music_ready_strong
                            MusicModel.LITE2 -> R.string.music_ready_light
                            MusicModel.FULL2 -> R.string.music_ready
                        },
                    ))
                    is Music.Setup.Failed -> Text(stringResource(R.string.music_failed), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            when (s) {
                is Music.Setup.Failed -> TextButton(onClick = { a.startMusicSetup() }) { Text(stringResource(R.string.music_retry)) }
                is Music.Setup.Ready -> TextButton(onClick = { a.closeMusicSetup() }) { Text(stringResource(R.string.time_ok)) }
                else -> {}
            }
        },
        dismissButton = {
            if (!finished) TextButton(onClick = { a.closeMusicSetup() }) { Text(stringResource(R.string.music_background)) }
            else if (s is Music.Setup.Failed) TextButton(onClick = { a.closeMusicSetup() }) { Text(stringResource(R.string.music_cancel)) }
        },
    )
}

private fun mb(bytes: Long): String = "%.1f".format(bytes / 1_000_000.0).toArabicDigits()
