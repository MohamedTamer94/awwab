package app.awwab.ui.protection

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.UserManager
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.awwab.R
import app.awwab.protection.AndroidDpm
import app.awwab.protection.Fortress
import app.awwab.protection.FortressPolicy
import app.awwab.protection.InAppRepository
import app.awwab.protection.InAppState
import app.awwab.protection.ProtectionLevels
import app.awwab.protection.fortress.SelfSetupService
import app.awwab.ui.text.genderedStringResource
import kotlinx.coroutines.delay

/** The adb command that makes this build (release or debug) the device owner. */
fun fortressCommand(context: Context) = "adb shell dpm set-device-owner ${context.packageName}/${FortressPolicy.ADMIN_CLASS}"

/**
 * Fortress («الحصن»): what it is, a live checklist, the one command to run from a PC, and its status once on.
 * Leaving is never here: it goes through «إيقاف الحماية» and its wait, like every other switch-off.
 */
@Composable
fun FortressContent(repo: InAppRepository) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    // While open, watch for the PC step to land (Fortress applies itself in AwwabAdminReceiver.onEnabled).
    LaunchedEffect(Unit) { while (true) { delay(2000); tick++ } }
    val on = remember(tick) { Fortress.isOn(context) }
    LaunchedEffect(on) { if (on) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Fortress.ensure(context) } }

    Text(stringResource(R.string.fortress_title), style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(8.dp))
    if (on) FortressOn(tick) else FortressSetup(repo, tick)
}

@Composable
private fun FortressOn(tick: Int) {
    val context = LocalContext.current
    val missing = remember(tick) { runCatching { Fortress.missing(AndroidDpm(context)) }.getOrDefault(emptyList()) }
    Body(stringResource(R.string.fortress_on_body))
    Card {
        Check(stringResource(R.string.fortress_item_safe_mode), "no_safe_boot" !in missing)
        Check(stringResource(R.string.fortress_item_reset), "no_factory_reset" !in missing)
        Check(stringResource(R.string.fortress_item_uninstall), "uninstall" !in missing)
        Check(stringResource(R.string.fortress_item_vpn), "always_on_vpn" !in missing && "no_config_vpn" !in missing)
        Check(stringResource(R.string.fortress_item_users), "no_add_user" !in missing)
    }
    if (missing.isNotEmpty()) Body(stringResource(R.string.fortress_on_reapplying))
    Spacer(Modifier.height(12.dp))
    Body(genderedStringResource(R.string.fortress_on_after_m, R.string.fortress_on_after_f))
    Body(stringResource(R.string.fortress_on_managed))
    Body(genderedStringResource(R.string.fortress_on_leave_m, R.string.fortress_on_leave_f))
}

@Composable
private fun FortressSetup(repo: InAppRepository, tick: Int) {
    val context = LocalContext.current
    val inApp by repo.state.collectAsState(initial = InAppState())
    val checks = rememberProtectionChecks()
    var passwords by rememberSaveable { mutableStateOf(false) }
    var backup by rememberSaveable { mutableStateOf(false) }
    val strict = ProtectionLevels.current(inApp) == ProtectionLevels.STRICT
    val oneSpace = remember(tick) { runCatching { context.getSystemService(UserManager::class.java).userProfiles.size <= 1 }.getOrDefault(true) }
    val adb = remember(tick) { Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1 }

    Body(genderedStringResource(R.string.fortress_intro_m, R.string.fortress_intro_f))
    Card {
        Text(stringResource(R.string.fortress_blocks_title), style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.fortress_blocks), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.fortress_never_title), style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.fortress_never), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.fortress_cant_title), style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.fortress_cant), style = MaterialTheme.typography.bodyMedium)
    }
    Body(genderedStringResource(R.string.fortress_leave_m, R.string.fortress_leave_f))

    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.fortress_ready_title), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
    Card {
        Check(stringResource(R.string.fortress_check_strict), strict)
        Check(stringResource(R.string.fortress_check_protected), checks.isProtected)
        Check(stringResource(R.string.fortress_check_space), oneSpace, hint = if (!oneSpace) stringResource(R.string.fortress_check_space_hint) else null)
        Tick(genderedStringResource(R.string.fortress_check_passwords_m, R.string.fortress_check_passwords_f), passwords) { passwords = it }
        Tick(genderedStringResource(R.string.fortress_check_backup_m, R.string.fortress_check_backup_f), backup) { backup = it }
    }
    if (!(strict && checks.isProtected && oneSpace && passwords && backup)) return

    // From the phone itself (Android 11+): Wireless debugging, no PC.
    if (SelfSetupService.supported) {
        val devOn = remember(tick) { Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1 }
        val state by SelfSetupService.state.collectAsState()
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.fortress_self_section), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Body(genderedStringResource(R.string.fortress_self_steps_m, R.string.fortress_self_steps_f))
        Card {
            Check(
                stringResource(R.string.fortress_check_devopts), devOn,
                hint = if (!devOn) stringResource(R.string.fortress_check_devopts_hint) else null,
                action = if (!devOn) ({ context.openSettings(Settings.ACTION_DEVICE_INFO_SETTINGS) }) else null,
            )
            Check(stringResource(R.string.fortress_check_notify), checks.notificationsAllowed)
        }
        TextButton(onClick = { context.openSettings(Settings.ACTION_SYNC_SETTINGS) }) {
            Text(stringResource(R.string.fortress_open_accounts))
        }
        when (state) {
            SelfSetupService.State.WaitingForCode -> Body(stringResource(R.string.fortress_self_status_waiting))
            SelfSetupService.State.Working -> Body(stringResource(R.string.fortress_self_status_working))
            else -> Unit
        }
        app.awwab.ui.components.PrimaryButton(stringResource(R.string.fortress_self_start), {
            if (devOn && checks.notificationsAllowed) {
                SelfSetupService.start(context)
                // Open developer options with Wireless debugging highlighted where Settings supports it.
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).putExtra(":settings:fragment_args_key", "toggle_adb_wireless"),
                    )
                }
            }
        })
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.fortress_pc_or), style = MaterialTheme.typography.titleMedium)
    } else {
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.fortress_pc_title), style = MaterialTheme.typography.titleMedium)
    }
    Spacer(Modifier.height(4.dp))
    Card {
        Check(
            stringResource(R.string.fortress_check_adb), adb,
            hint = if (!adb) stringResource(R.string.fortress_check_adb_hint) + oemHint() else null,
            action = if (!adb) ({ context.openSettings(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS) }) else null,
        )
    }
    if (adb) {
        Body(genderedStringResource(R.string.fortress_pc_steps_m, R.string.fortress_pc_steps_f))
        TextButton(onClick = { context.openSettings(Settings.ACTION_SYNC_SETTINGS) }) {
            Text(stringResource(R.string.fortress_open_accounts))
        }
        val command = fortressCommand(context)
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
            SelectionContainer {
                Text(
                    command,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                )
            }
        }
        TextButton(onClick = {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("adb", command))
        }) { Text(stringResource(R.string.fortress_copy)) }
        Body(stringResource(R.string.fortress_waiting))
    }
}

@Composable
private fun oemHint(): String = when (Build.MANUFACTURER.lowercase()) {
    "xiaomi", "redmi", "poco" -> "\n" + genderedStringResource(R.string.fortress_oem_xiaomi_m, R.string.fortress_oem_xiaomi_f)
    "samsung" -> "\n" + genderedStringResource(R.string.fortress_oem_samsung_m, R.string.fortress_oem_samsung_f)
    "honor", "huawei" -> "\n" + genderedStringResource(R.string.fortress_oem_honor_m, R.string.fortress_oem_honor_f)
    else -> ""
}

private fun Context.openSettings(action: String) {
    runCatching { startActivity(Intent(action)) }.onFailure { runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) } }
}

@Composable
private fun Body(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) { Column(Modifier.padding(16.dp)) { content() } }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun Check(label: String, done: Boolean, hint: String? = null, action: (() -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (done) Icons.Filled.CheckCircle else Icons.Outlined.Circle, contentDescription = null,
            tint = if (done) c.primary else c.outline, modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (action != null) FilledTonalButton(onClick = action) { Text(stringResource(R.string.step_action_open), style = MaterialTheme.typography.labelMedium) }
    }
    if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(start = 30.dp, bottom = 4.dp))
}

@Composable
private fun Tick(label: String, done: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Checkbox(checked = done, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}
