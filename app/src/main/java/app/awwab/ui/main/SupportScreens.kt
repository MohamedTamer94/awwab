package app.awwab.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.awwab.R
import app.awwab.journal.Entry
import app.awwab.journal.Insight
import app.awwab.journal.InsightEngine
import app.awwab.journal.UsageEntry
import app.awwab.sleep.formatMinute
import app.awwab.ui.recovery.FEELING_LABELS
import app.awwab.ui.recovery.PLACE_LABELS
import app.awwab.ui.recovery.TRIGGER_LABELS
import app.awwab.ui.text.genderedStringResource
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDate
import java.time.ZoneId
import app.awwab.sleep.RhythmContent
import app.awwab.data.JourneyStats
import app.awwab.data.ProgressRepository
import app.awwab.journal.JournalRepository
import app.awwab.ui.recovery.Tasbeeh
import app.awwab.ui.recovery.UrgeRoutine
import app.awwab.ui.recovery.WayBack
import app.awwab.ui.text.toArabicDigits
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Surface
import app.awwab.data.UserSettings
import app.awwab.protection.ProtectionRepository
import app.awwab.ui.protection.DisableContent
import app.awwab.ui.protection.ProtectionSetupContent
import app.awwab.ui.protection.rememberProtectionChecks
import app.awwab.ui.components.QuoteCard
import app.awwab.ui.text.genderedStringResource

/** Full-screen, calm layout with a close button; used by the urge and slipped screens. */
@Composable
private fun CalmScreen(onClose: () -> Unit, centered: Boolean = true, content: @Composable () -> Unit) {
    BackHandler(onBack = onClose)
    // imePadding: the app draws edge to edge, so room for the keyboard is made here; the focused field then scrolls into view.
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().padding(horizontal = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
            IconButton(onClick = onClose) {
                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.action_close))
            }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
            verticalArrangement = if (centered) Arrangement.Center else Arrangement.Top,
        ) { content() }
    }
}

@Composable
fun ProtectionScreen(protection: ProtectionRepository, onClose: () -> Unit) = CalmScreen(onClose, centered = false) {
    Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.setup_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(16.dp))
    ProtectionSetupContent(protection, rememberProtectionChecks())
    Spacer(Modifier.height(24.dp))
}

@Composable
fun DisableScreen(
    settings: UserSettings,
    protection: ProtectionRepository,
    onClose: () -> Unit,
    onReenable: () -> Unit,
) = CalmScreen(onClose, centered = false) {
    DisableContent(settings, protection, onKeep = onClose, onReenable = onReenable)
    Spacer(Modifier.height(24.dp))
}

/**
 * «لحظة». Closing in the middle of the wave asks once («أكمل» first), because the urge often
 * peaks just before it breaks. Leaving stays one tap away.
 */
@Composable
fun UrgeScreen(
    letter: String,
    resisted: Int,
    settings: UserSettings,
    progress: ProgressRepository,
    journal: JournalRepository,
    initialTrigger: app.awwab.journal.Trigger?,
    onSlipped: () -> Unit,
    onOpenSleep: () -> Unit,
    onClose: () -> Unit,
) {
    var guarded by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var asking by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    CalmScreen(onClose = { if (guarded) asking = true else onClose() }) {
        UrgeRoutine(
            letter = letter,
            resistedSoFar = resisted,
            settings = settings,
            progress = progress,
            journal = journal,
            initialTrigger = initialTrigger,
            onGuardChange = { guarded = it },
            onSlipped = onSlipped,
            onOpenSleep = onOpenSleep,
            onClose = onClose,
        )
        Spacer(Modifier.height(24.dp))
    }
    if (asking) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.u_leave_title)) },
            text = { Text(genderedStringResource(R.string.u_leave_body_m, R.string.u_leave_body_f)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { asking = false }) { Text(stringResource(R.string.u_leave_stay)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { asking = false; onClose() }) {
                    Text(stringResource(R.string.u_leave_go), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
    }
}

@Composable
fun SlippedScreen(
    totalCleanDays: Int,
    female: Boolean,
    progress: ProgressRepository,
    journal: JournalRepository,
    onOpenSleepMode: () -> Unit,
    onClose: () -> Unit,
) =
    CalmScreen(onClose) {
        WayBack(totalCleanDays, female, progress, journal, onOpenSleepMode, onClose)
        Spacer(Modifier.height(24.dp))
    }

@Composable
fun CheckInScreen(onClose: () -> Unit, content: @Composable () -> Unit) = CalmScreen(onClose, centered = false) {
    content()
    Spacer(Modifier.height(24.dp))
}

@Composable
fun RhythmScreen(settings: UserSettings, repo: app.awwab.data.SettingsRepository, onClose: () -> Unit) = CalmScreen(onClose, centered = false) {
    RhythmContent(settings, repo, rememberProtectionChecks().guardEnabled)
    Spacer(Modifier.height(24.dp))
}

@Composable
fun ProtectionPageScreen(page: String, onClose: () -> Unit) = CalmScreen(onClose, centered = false) {
    val repo = (LocalContext.current.applicationContext as app.awwab.AwwabApp).inAppRepository
    when (page) {
        "browser" -> app.awwab.protection.BrowserProtectionContent(repo)
        "inside" -> app.awwab.protection.InsideAppsContent(repo)
        "apps" -> app.awwab.protection.BlockedAppsContent(repo)
        "bypass" -> app.awwab.protection.VpnBypassContent()
        "voice" -> app.awwab.voice.VoiceNotesContent()
        "fortress" -> app.awwab.ui.protection.FortressContent(repo)
        "licenses" -> LicensesContent()
        "updates" -> app.awwab.update.UpdatesContent()
        "partner" -> {
            val settings by (LocalContext.current.applicationContext as app.awwab.AwwabApp).settingsRepository.settings
                .collectAsState(initial = null)
            settings?.let { app.awwab.partner.PartnerContent(it, repo) }
        }
    }
    Spacer(Modifier.height(24.dp))
}

@Composable
fun JourneyDayScreen(content: @Composable () -> Unit, onClose: () -> Unit) = CalmScreen(onClose, centered = false) {
    content()
    Spacer(Modifier.height(24.dp))
}

@Composable
fun TasbeehScreen(palms: Long, progress: ProgressRepository, onClose: () -> Unit) = CalmScreen(onClose) {
    Tasbeeh(palms, progress)
    Spacer(Modifier.height(24.dp))
}
