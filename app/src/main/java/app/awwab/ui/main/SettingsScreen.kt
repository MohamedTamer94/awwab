package app.awwab.ui.main

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Public
import app.awwab.BuildConfig
import app.awwab.R
import app.awwab.data.CoolingOff
import app.awwab.data.Gender
import app.awwab.data.SettingsRepository
import app.awwab.data.UserSettings
import app.awwab.ui.components.ChoiceCard
import app.awwab.ui.text.toArabicDigits
import kotlinx.coroutines.launch

private enum class SettingsDialog { GENDER, LETTER, COOLING }

@Composable
fun SettingsScreen(
    settings: UserSettings,
    repository: SettingsRepository,
    onProtection: () -> Unit,
    onDisable: () -> Unit,
    onRhythm: () -> Unit,
    onPractice: () -> Unit = {},
    onPage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var dialog by rememberSaveable { mutableStateOf<SettingsDialog?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Text(stringResource(R.string.tab_settings), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(20.dp))

        Section(stringResource(R.string.settings_section_you)) {
            SettingRow(
                icon = Icons.Outlined.Person,
                title = stringResource(R.string.settings_gender),
                value = stringResource(if (settings.gender == Gender.FEMALE) R.string.gender_female else R.string.gender_male),
                onClick = { dialog = SettingsDialog.GENDER },
            )
            SettingRow(
                icon = Icons.Outlined.EditNote,
                title = stringResource(R.string.settings_letter),
                value = settings.letterToSelf.ifBlank { stringResource(R.string.settings_letter_empty) },
                onClick = { dialog = SettingsDialog.LETTER },
            )
            val voiceCount = remember { app.awwab.voice.VoiceNotes.list(ctx).size }
            SettingRow(
                icon = Icons.Outlined.Mic,
                title = app.awwab.ui.text.genderedStringResource(R.string.voice_title_m, R.string.voice_title_f),
                value = if (voiceCount == 0) app.awwab.ui.text.genderedStringResource(R.string.voice_row_empty_m, R.string.voice_row_empty_f)
                else stringResource(R.string.voice_row_count, voiceCount.toArabicDigits()),
                onClick = { onPage("voice") },
            )
            SettingRow(
                icon = Icons.Outlined.Handshake,
                title = app.awwab.ui.text.genderedStringResource(R.string.partner_title_m, R.string.partner_title_f),
                value = if (settings.hasPartner) settings.partnerName.ifBlank { settings.partnerPhone }
                else app.awwab.ui.text.genderedStringResource(R.string.partner_row_empty_m, R.string.partner_row_empty_f),
                onClick = { onPage("partner") },
            )
        }

        Section(stringResource(R.string.settings_rhythm)) {
            SettingRow(
                icon = Icons.Outlined.Bedtime,
                title = stringResource(R.string.rhythm_title),
                value = stringResource(R.string.rhythm_body),
                onClick = onRhythm,
            )
            SettingRow(
                icon = Icons.Outlined.WbSunny,
                title = stringResource(R.string.pr_title),
                value = stringResource(R.string.pr_row),
                onClick = onPractice,
            )
        }

        Section(stringResource(R.string.settings_section_protection)) {
            androidx.compose.foundation.layout.Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                app.awwab.protection.ProtectionLevelPicker((androidx.compose.ui.platform.LocalContext.current.applicationContext as app.awwab.AwwabApp).inAppRepository)
            }
            val fortressCtx = androidx.compose.ui.platform.LocalContext.current
            val fortressOn = androidx.compose.runtime.remember { app.awwab.protection.Fortress.isOn(fortressCtx) }
            SettingRow(
                icon = Icons.Outlined.Lock,
                title = stringResource(R.string.fortress_title),
                value = stringResource(if (fortressOn) R.string.fortress_row_on else R.string.fortress_row_off),
                onClick = { onPage("fortress") },
            )
            SettingRow(
                icon = Icons.Outlined.Shield,
                title = stringResource(R.string.settings_protection_setup),
                value = stringResource(R.string.setup_body),
                onClick = onProtection,
            )
            SettingRow(
                icon = Icons.Outlined.Public,
                title = stringResource(R.string.prot_browser_title),
                value = stringResource(R.string.prot_browser_row),
                onClick = { onPage("browser") },
            )
            SettingRow(
                icon = Icons.Outlined.Apps,
                title = stringResource(R.string.prot_inside_title),
                value = stringResource(R.string.prot_inside_row),
                onClick = { onPage("inside") },
            )
            SettingRow(
                icon = Icons.Outlined.Block,
                title = stringResource(R.string.prot_apps_title),
                value = stringResource(R.string.prot_apps_row),
                onClick = { onPage("apps") },
            )
            SettingRow(
                icon = Icons.Outlined.AccountBalance,
                title = stringResource(R.string.vpn_bypass_title),
                value = stringResource(R.string.prot_bypass_row),
                onClick = { onPage("bypass") },
            )
            SettingRow(
                icon = Icons.Outlined.Timer,
                title = stringResource(R.string.settings_cooling),
                value = stringResource(R.string.hours_format, settings.coolingOffHours.toArabicDigits()),
                onClick = { dialog = SettingsDialog.COOLING },
            )
            SettingRow(
                icon = Icons.Outlined.PowerSettingsNew,
                title = stringResource(R.string.settings_disable),
                value = stringResource(R.string.hours_format, settings.coolingOffHours.toArabicDigits()),
                onClick = onDisable,
            )
        }

        Section(stringResource(R.string.settings_section_about)) {
            SettingRow(
                icon = Icons.Outlined.Info,
                title = stringResource(R.string.settings_about_body),
                value = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), // Western digits: "٠.١.٠" reads as dots,
                onClick = null,
            )
            if (app.awwab.update.Updater.available) {
                app.awwab.update.rememberUpdatesTick()
                SettingRow(
                    icon = Icons.Outlined.SystemUpdate,
                    title = stringResource(R.string.upd_title),
                    value = stringResource(if (app.awwab.update.Updater.isEnabled(ctx)) R.string.ob_sup_on else R.string.upd_row_off),
                    onClick = { onPage("updates") },
                )
            }
            SettingRow(
                icon = Icons.Outlined.Description,
                title = stringResource(R.string.lic_title),
                value = stringResource(R.string.lic_row),
                onClick = { onPage("licenses") },
            )
        }

        if (BuildConfig.DEBUG) {
            // Developer-only; asks first, because it wipes the letter and every setting.
            var confirmReset by remember { mutableStateOf(false) }
            TextButton(onClick = { confirmReset = true }) {
                Text(stringResource(R.string.settings_dev_reset), color = MaterialTheme.colorScheme.error)
            }
            if (confirmReset) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { confirmReset = false },
                    title = { Text("DEV: wipe all settings?") },
                    text = { Text("Deletes gender, letter, check-in and sleep settings, and restarts onboarding.") },
                    confirmButton = {
                        TextButton(onClick = { confirmReset = false; scope.launch { repository.resetForDevelopment() } }) {
                            Text("Wipe", color = MaterialTheme.colorScheme.error)
                        }
                    },
                    dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
                )
            }
            // Developer-only diagnostics, not translated on purpose.
            BedReadoutCard()
            TextButton(onClick = {
                // The browser runs in its own process: it reads this file every few seconds.
                runCatching {
                    java.io.File(ctx.filesDir, "vdebug").deleteRecursively()
                    java.io.File(ctx.filesDir, "vdebug_until").writeText((System.currentTimeMillis() + 5 * 60_000).toString())
                }
                android.widget.Toast.makeText(ctx, "Saving video frames, crops and log for 5 minutes", android.widget.Toast.LENGTH_LONG).show()
            }) {
                Text("DEV: save video judgments for 5 minutes", color = MaterialTheme.colorScheme.error)
            }
        }
    }

    when (dialog) {
        SettingsDialog.GENDER -> GenderDialog(
            current = settings.gender,
            onPick = { scope.launch { repository.setGender(it) }; dialog = null },
            onDismiss = { dialog = null },
        )
        SettingsDialog.LETTER -> LetterDialog(
            current = settings.letterToSelf,
            onSave = { scope.launch { repository.setLetter(it) }; dialog = null },
            onDismiss = { dialog = null },
        )
        SettingsDialog.COOLING -> CoolingDialog(
            current = settings.coolingOffHours,
            onPick = { scope.launch { repository.requestCoolingOff(it) }; dialog = null },
            onDismiss = { dialog = null },
        )
        null -> Unit
    }
}

/** Debug builds only: what in-bed detection sees, updated every second by the guard. Not translated on purpose. */
@Composable
private fun BedReadoutCard() {
    val r by app.awwab.sleep.BedDebug.readout.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text("DEV: in-bed detection (live)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
            val lines = r?.let { x ->
                fun yes(b: Boolean) = if (b) "yes" else "no"
                listOf(
                    "setting on: ${yes(x.settingOn)} · late: ${yes(x.late)} · sensors on: ${yes(x.sensorsOn)}",
                    "gravity x %.1f  y %.1f  z %.1f".format(x.gx, x.gy, x.gz),
                    "light: ${x.lux?.let { "%.0f lux".format(it) } ?: "no sensor (counts as dark)"}",
                    "lying: ${yes(x.lying)} · dark: ${yes(x.dark)}",
                    "last 2 min: ${(x.share * 100).toInt()}% lying+dark over ${x.coveredSeconds}s (needs 80% over 96s)",
                    "IN BED: ${yes(x.inBed)} · card shown tonight: ${yes(x.cardShownTonight)}",
                )
            } ?: listOf("No data yet: the guard must be on (it updates every second while the screen is on).")
            lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace) }
            TextButton(onClick = { app.awwab.sleep.BedDebug.resetTonight(ctx) }) {
                Text("DEV: reset tonight's card and restart detection", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Text(
        title,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
    )
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column { content() }
    }
    Spacer(Modifier.height(20.dp))
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, value: String, onClick: (() -> Unit)?) {
    val base = Modifier.fillMaxWidth()
    ListItem(
        modifier = if (onClick != null) base.clickable(onClick = onClick) else base,
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        headlineContent = { Text(title, style = MaterialTheme.typography.titleSmall) },
        supportingContent = {
            Text(value, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
    )
}

@Composable
private fun GenderDialog(current: Gender, onPick: (Gender) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_gender)) },
        text = {
            Column {
                ChoiceCard(stringResource(R.string.gender_male), current == Gender.MALE, { onPick(Gender.MALE) })
                Spacer(Modifier.height(12.dp))
                ChoiceCard(stringResource(R.string.gender_female), current == Gender.FEMALE, { onPick(Gender.FEMALE) })
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun LetterDialog(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_letter)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(stringResource(R.string.letter_hint)) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun CoolingDialog(current: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_cooling)) },
        text = {
            Column {
                Text(stringResource(R.string.settings_cooling_dialog_body), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(16.dp))
                CoolingOff.allowedChanges(current).forEach { hours ->
                    ChoiceCard(
                        title = stringResource(R.string.hours_format, hours.toArabicDigits()),
                        selected = hours == current,
                        onClick = { onPick(hours) },
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
