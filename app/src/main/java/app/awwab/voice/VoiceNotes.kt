package app.awwab.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.awwab.R
import app.awwab.protection.Card
import app.awwab.ui.components.PrimaryButton
import app.awwab.ui.text.genderedStringResource
import app.awwab.ui.text.toArabicDigits
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Voice notes the user records on a good day, played back in a hard moment.
 * Kept in no-backup storage: they never leave the phone.
 */
object VoiceNotes {
    const val MAX_NOTES = 5
    const val MAX_MS = 120_000

    fun dir(ctx: Context): File = File(ctx.noBackupFilesDir, "voice").apply { mkdirs() }

    fun list(ctx: Context): List<File> =
        dir(ctx).listFiles { f -> f.name.endsWith(".m4a") }?.sortedByDescending { it.name }.orEmpty()
}

/** Plays one note at a time; releases the player when the screen goes away. */
private class NotePlayer {
    var playing by mutableStateOf<File?>(null)
    private var mp: MediaPlayer? = null

    fun toggle(f: File) {
        val same = playing == f
        stop()
        if (same) return
        mp = runCatching {
            MediaPlayer().apply {
                setDataSource(f.path)
                setOnCompletionListener { stop() }
                prepare(); start()
            }
        }.getOrNull()
        playing = if (mp != null) f else null
    }

    fun stop() {
        mp?.runCatching { stop(); release() }
        mp = null
        playing = null
    }
}

@Composable
private fun rememberPlayer(): NotePlayer {
    val p = remember { NotePlayer() }
    DisposableEffect(Unit) { onDispose { p.stop() } }
    return p
}

/**
 * "Listen to your message from a strong day": one note, picked at random so it stays fresh.
 * Shows nothing when there are no notes. Never plays on its own (the person may not be alone).
 */
@Composable
fun VoiceListenCard() {
    val ctx = LocalContext.current
    val note = remember { VoiceNotes.list(ctx).randomOrNull() } ?: return
    val player = rememberPlayer()
    val on = player.playing == note
    Surface(Modifier.fillMaxWidth().padding(vertical = 8.dp), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.tertiaryContainer) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                genderedStringResource(R.string.voice_listen_m, R.string.voice_listen_f),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { player.toggle(note) }) {
                Icon(
                    if (on) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                    contentDescription = stringResource(if (on) R.string.voice_stop_play else R.string.voice_play),
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
        }
    }
}

/** Settings page: record, listen, delete. */
@Composable
fun VoiceNotesContent() {
    val ctx = LocalContext.current
    var notes by remember { mutableStateOf(VoiceNotes.list(ctx)) }
    val player = rememberPlayer()
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recFile by remember { mutableStateOf<File?>(null) }
    var seconds by remember { mutableIntStateOf(0) }
    var denied by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<File?>(null) }

    fun stopRecording() {
        val r = recorder ?: return
        val ok = runCatching { r.stop() }.isSuccess
        r.release()
        recorder = null
        val f = recFile
        recFile = null
        // A tap-and-stop (under a second) or a failed recording leaves nothing behind.
        if (f != null && (!ok || seconds < 1)) f.delete()
        notes = VoiceNotes.list(ctx)
    }

    fun startRecording() {
        player.stop()
        val f = File(VoiceNotes.dir(ctx), "${System.currentTimeMillis()}.m4a")
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
        val ok = runCatching {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(44_100)
            r.setAudioEncodingBitRate(64_000)
            r.setMaxDuration(VoiceNotes.MAX_MS)
            r.setOutputFile(f.path)
            r.prepare(); r.start()
        }.isSuccess
        if (!ok) { r.release(); f.delete(); return }
        r.setOnInfoListener { _, what, _ -> if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) stopRecording() }
        seconds = 0
        recFile = f
        recorder = r
    }

    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) startRecording()
    }

    LaunchedEffect(recorder) {
        while (recorder != null) { delay(1000); seconds++ }
    }
    DisposableEffect(Unit) { onDispose { stopRecording() } }

    Text(genderedStringResource(R.string.voice_title_m, R.string.voice_title_f), style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(4.dp))
    Text(genderedStringResource(R.string.voice_body_m, R.string.voice_body_f), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

    Card {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(genderedStringResource(R.string.voice_ideas_m, R.string.voice_ideas_f), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            listOf(
                R.string.voice_idea1_m to R.string.voice_idea1_f,
                R.string.voice_idea2_m to R.string.voice_idea2_f,
                R.string.voice_idea3_m to R.string.voice_idea3_f,
                R.string.voice_idea4_m to R.string.voice_idea4_f,
            ).forEach { (m, f) ->
                Text("• " + genderedStringResource(m, f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 2.dp))
            }
            Spacer(Modifier.height(14.dp))
            when {
                recorder != null -> {
                    Text(
                        stringResource(R.string.voice_recording, timeText(seconds), timeText(VoiceNotes.MAX_MS / 1000)),
                        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton(stringResource(R.string.voice_stop_save), { stopRecording() })
                }
                notes.size >= VoiceNotes.MAX_NOTES -> Text(
                    genderedStringResource(R.string.voice_full_m, R.string.voice_full_f),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary,
                )
                else -> {
                    OutlinedButton(onClick = {
                        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRecording()
                        else askMic.launch(Manifest.permission.RECORD_AUDIO)
                    }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.voice_record))
                    }
                    Text(stringResource(R.string.voice_limits), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    if (denied) Text(
                        genderedStringResource(R.string.voice_mic_denied_m, R.string.voice_mic_denied_f),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }

    if (notes.isNotEmpty()) Card {
        val fmt = remember { SimpleDateFormat("d MMMM", Locale.forLanguageTag("ar")) }
        notes.forEach { f ->
            val on = player.playing == f
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { player.toggle(f) }) {
                    Icon(if (on) Icons.Outlined.Stop else Icons.Outlined.PlayArrow, contentDescription = stringResource(if (on) R.string.voice_stop_play else R.string.voice_play), tint = MaterialTheme.colorScheme.primary)
                }
                val date = f.nameWithoutExtension.toLongOrNull()?.let { fmt.format(Date(it)) }.orEmpty()
                Text(stringResource(R.string.voice_note_label, date), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { confirmDelete = f }) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.voice_delete), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    confirmDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.voice_delete_q)) },
            confirmButton = {
                TextButton(onClick = {
                    if (player.playing == f) player.stop()
                    f.delete(); notes = VoiceNotes.list(ctx); confirmDelete = null
                }) { Text(stringResource(R.string.voice_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

private fun timeText(s: Int): String = "%d:%02d".format(s / 60, s % 60).toArabicDigits()
