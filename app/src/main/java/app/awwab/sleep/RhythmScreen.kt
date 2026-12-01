package app.awwab.sleep

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.awwab.R
import app.awwab.data.SettingsRepository
import app.awwab.data.UserSettings
import app.awwab.ui.text.genderedStringResource
import app.awwab.ui.text.toArabicDigits
import kotlinx.coroutines.launch
import java.time.LocalTime

/** Apps that commonly start the chain; shown first and marked «مقترح». */
val SUGGESTED_RISKY = setOf(
    "com.instagram.android", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.twitter.android",
    "org.telegram.messenger", "com.snapchat.android", "com.reddit.frontpage", "com.facebook.katana",
    "com.google.android.youtube", "app.revanced.android.youtube", "app.rvx.android.youtube", "com.pinterest",
)


@Composable
fun RhythmContent(settings: UserSettings, repo: SettingsRepository, guardEnabled: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var locked by remember { mutableStateOf(false) }
    var bedLocked by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<String?>(null) } // "morning" | "night" | "start" | "end"

    fun nowMinute() = LocalTime.now().let { it.hour * 60 + it.minute }
    fun sleep(on: Boolean = settings.sleepModeOn, start: Int = settings.sleepStart, end: Int = settings.sleepEnd, risky: Set<String> = settings.riskyApps) {
        scope.launch { locked = !repo.setSleepMode(on, start, end, risky, nowMinute()) }
    }

    val loaded by app.awwab.ui.components.rememberLauncherApps()
    val apps = remember(loaded) { loaded?.sortedWith(compareBy<app.awwab.ui.components.LauncherApp> { it.pkg !in SUGGESTED_RISKY }.thenBy { it.label }) }

    Column(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.rhythm_title), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.rhythm_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Section(stringResource(R.string.rhythm_checkins)) {
            SwitchRow(stringResource(R.string.rhythm_reminders), settings.remindersOn) {
                scope.launch { repo.setReminders(it, settings.morningMinute, settings.nightMinute) }
            }
            TimeRow(stringResource(R.string.rhythm_morning), settings.morningMinute) { picking = "morning" }
            TimeRow(stringResource(R.string.rhythm_night), settings.nightMinute) { picking = "night" }
        }

        Section(stringResource(R.string.rhythm_sleep)) {
            Text(stringResource(R.string.rhythm_sleep_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            if (!guardEnabled) {
                Text(stringResource(R.string.rhythm_needs_guard), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(horizontal = 16.dp))
            }
            SwitchRow(stringResource(R.string.rhythm_sleep_on), settings.sleepModeOn) { sleep(on = it) }
            TimeRow(stringResource(R.string.rhythm_sleep_start), settings.sleepStart) { picking = "start" }
            TimeRow(stringResource(R.string.rhythm_sleep_end), settings.sleepEnd) { picking = "end" }
            SwitchRow(stringResource(R.string.rhythm_bed_on), settings.bedDetectOn) { on ->
                scope.launch { bedLocked = !repo.setBedDetect(on, nowMinute()) }
            }
            Text(
                genderedStringResource(R.string.rhythm_bed_body, R.string.rhythm_bed_body_f),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            if (bedLocked) Text(
                stringResource(R.string.rhythm_bed_locked), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (locked) {
            Spacer(Modifier.height(8.dp))
            Text(genderedStringResource(R.string.rhythm_locked_m, R.string.rhythm_locked_f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
        }

        Section(stringResource(R.string.rhythm_risky)) {
            Text(stringResource(R.string.rhythm_risky_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            if (apps == null) app.awwab.ui.components.AppsLoading()
            apps?.forEach { app ->
                val checked = app.pkg in settings.riskyApps
                Row(
                    Modifier.fillMaxWidth().clickable { sleep(risky = if (checked) settings.riskyApps - app.pkg else settings.riskyApps + app.pkg) }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    app.icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(32.dp)) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(app.label, style = MaterialTheme.typography.bodyLarge)
                        if (app.pkg in SUGGESTED_RISKY) Text(stringResource(R.string.rhythm_suggested), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    }
                    Checkbox(checked = checked, onCheckedChange = null)
                }
            }
        }
    }

    picking?.let { which ->
        val initial = when (which) {
            "morning" -> settings.morningMinute
            "night" -> settings.nightMinute
            "start" -> settings.sleepStart
            else -> settings.sleepEnd
        }
        TimeDialog(initial, onDismiss = { picking = null }) { m ->
            when (which) {
                "morning" -> scope.launch { repo.setReminders(settings.remindersOn, m, settings.nightMinute) }
                "night" -> scope.launch { repo.setReminders(settings.remindersOn, settings.morningMinute, m) }
                "start" -> sleep(start = m)
                else -> sleep(end = m)
            }
            picking = null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeDialog(initial: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val state = rememberTimePickerState(initial / 60, initial % 60, is24Hour = false)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onPick(state.hour * 60 + state.minute) }) { Text(stringResource(R.string.time_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.time_cancel)) } },
        text = { TimePicker(state) },
    )
}

/** "11:00 م" style, Arabic digits. */
fun formatMinute(m: Int): String {
    val h = m / 60
    val suffix = if (h < 12) "ص" else "م"
    val h12 = (h % 12).let { if (it == 0) 12 else it }
    return "%d:%02d %s".format(h12, m % 60, suffix).toArabicDigits()
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Spacer(Modifier.height(20.dp))
    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(8.dp))
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(vertical = 6.dp)) { content() }
    }
}

@Composable
internal fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
internal fun TimeRow(label: String, minute: Int, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(formatMinute(minute), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    }
}
