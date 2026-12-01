package app.awwab.ui.protection

import android.Manifest
import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.provider.Settings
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.WarningAmber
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.awwab.R
import app.awwab.protection.AwwabAdminReceiver
import app.awwab.protection.AwwabVpnService
import app.awwab.protection.ProtectionChecks
import app.awwab.protection.ProtectionRepository
import app.awwab.ui.text.genderedStringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Live protection checks: re-read whenever the screen resumes (e.g. back from system settings). */
@Composable
fun rememberProtectionChecks(): ProtectionChecks {
    val context = LocalContext.current
    var checks by remember { mutableStateOf(ProtectionChecks.read(context)) }
    val vpn by AwwabVpnService.status.collectAsState()
    LaunchedEffect(vpn) { checks = ProtectionChecks.read(context) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { checks = ProtectionChecks.read(context) }
    // Settings like accessibility can take a moment to apply after returning; re-check briefly.
    LaunchedEffect(Unit) {
        repeat(5) { delay(1000); checks = ProtectionChecks.read(context) }
    }
    return checks
}

/** The step-by-step list that turns protection on. Used in onboarding and from Home/Settings. */
/** Which steps to show: onboarding splits them into the essentials and the ones that make protection steadier. */
enum class SetupPart { ALL, ESSENTIAL, RECOMMENDED }

@Composable
fun ProtectionSetupContent(protection: ProtectionRepository, checks: ProtectionChecks, part: SetupPart = SetupPart.ALL) {
    val essential = part != SetupPart.RECOMMENDED
    val extras = part != SetupPart.ESSENTIAL
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun startVpn() {
        AwwabVpnService.start(context)
        scope.launch { protection.activate() }
    }

    val vpnConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) startVpn()
    }
    val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    Column {
        if (essential && checks.lockdownBreaksInternet) {
            WarningCard(
                text = genderedStringResource(R.string.lockdown_warning_m, R.string.lockdown_warning_f),
                action = stringResource(R.string.step_action_open),
                onAction = { context.open(Intent(Settings.ACTION_VPN_SETTINGS)) },
            )
            Spacer(Modifier.height(12.dp))
        }
        if (essential && checks.privateDnsBypass) {
            WarningCard(
                text = genderedStringResource(R.string.private_dns_warning_m, R.string.private_dns_warning_f),
                action = stringResource(R.string.private_dns_open),
                onAction = { context.open(Intent(Settings.ACTION_WIRELESS_SETTINGS)) },
            )
            Spacer(Modifier.height(12.dp))
        }

        if (essential) Step(
            title = stringResource(R.string.step_vpn_title),
            body = stringResource(R.string.step_vpn_body),
            done = checks.vpnRunning,
            action = stringResource(R.string.step_action_enable),
            onAction = {
                val consent = VpnService.prepare(context)
                if (consent == null) startVpn() else vpnConsent.launch(consent)
            },
        )
        if (essential) Step(
            title = stringResource(R.string.step_guard_title),
            body = genderedStringResource(R.string.step_guard_body_m, R.string.step_guard_body_f),
            done = checks.guardEnabled,
            action = stringResource(R.string.step_action_open),
            onAction = { context.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
            extra = if (Build.VERSION.SDK_INT >= 33 && !checks.guardEnabled) {
                {
                    Text(
                        genderedStringResource(R.string.step_guard_restricted_m, R.string.step_guard_restricted_f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { context.open(appDetails(context)) }) {
                        Text(stringResource(R.string.step_action_app_info))
                    }
                }
            } else null,
        )
        if (essential) Step(
            title = stringResource(R.string.step_admin_title),
            body = stringResource(R.string.step_admin_body),
            done = checks.adminActive,
            action = stringResource(R.string.step_action_enable),
            onAction = {
                context.open(
                    Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                        .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ComponentName(context, AwwabAdminReceiver::class.java))
                        .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, context.getString(R.string.admin_description)),
                )
            },
        )
        if (extras && checks.vpnRunning) {
            Step(
                title = stringResource(R.string.step_lock_title),
                body = genderedStringResource(R.string.step_lock_body_m, R.string.step_lock_body_f),
                done = checks.vpnLocked,
                action = stringResource(R.string.step_action_open),
                onAction = { context.open(Intent(Settings.ACTION_VPN_SETTINGS)) },
            )
        }
        if (extras) Step(
            title = stringResource(R.string.step_battery_title),
            body = stringResource(R.string.step_battery_body),
            done = checks.batteryUnrestricted,
            action = stringResource(R.string.step_action_enable),
            onAction = {
                context.open(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
                )
            },
        )
        if (extras && Build.VERSION.SDK_INT >= 33) {
            Step(
                title = stringResource(R.string.step_notify_title),
                body = stringResource(R.string.step_notify_body),
                done = checks.notificationsAllowed,
                action = stringResource(R.string.step_action_enable),
                onAction = { notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS) },
            )
        }
    }
}

@Composable
private fun Step(
    title: String,
    body: String,
    done: Boolean,
    action: String,
    onAction: () -> Unit,
    extra: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        shape = MaterialTheme.shapes.medium,
        color = colors.surfaceContainerLow,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (done) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.step_done), style = MaterialTheme.typography.labelMedium, color = colors.primary)
                } else {
                    FilledTonalButton(onClick = onAction) { Text(action, style = MaterialTheme.typography.labelMedium) }
                }
            }
            if (!done) {
                Spacer(Modifier.height(6.dp))
                Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                extra?.let { Spacer(Modifier.height(8.dp)); it() }
            }
        }
    }
}

@Composable
private fun WarningCard(text: String, action: String, onAction: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                Spacer(Modifier.width(12.dp))
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            TextButton(onClick = onAction, modifier = Modifier.align(Alignment.End)) { Text(action) }
        }
    }
}

private fun appDetails(context: Context) =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

private fun Context.open(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: Exception) {
        // Some OEMs lack a settings screen; fall back to the main settings page.
        runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }
}
