package app.awwab.update

import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.awwab.R
import app.awwab.sleep.SwitchRow
import kotlinx.coroutines.launch

/** Bumps whenever the updater's preferences change, so the composables reading them redraw. */
@Composable
fun rememberUpdatesTick(): Int {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val prefs = Updater.prefs(ctx)
        val l = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> tick++ }
        prefs.registerOnSharedPreferenceChangeListener(l)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(l) }
    }
    // Coming back from the "install unknown apps" settings page should refresh the hint.
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    return tick
}

/** The Settings page for updates. */
@Composable
fun UpdatesContent() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    rememberUpdatesTick() // re-reads the values below whenever the updater's preferences change

    val enabled = Updater.isEnabled(ctx)
    val status = Updater.status(ctx)
    val version = Updater.statusVersion(ctx).let { UpdateLogic.parseVersion(it)?.joinToString(".") ?: it }

    Text(stringResource(R.string.upd_title), style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.upd_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(16.dp))
    SwitchRow(stringResource(R.string.upd_switch), enabled) { Updater.setEnabled(ctx, it) }
    if (enabled) {
        SwitchRow(stringResource(R.string.upd_mobile), Updater.mobileData(ctx)) { Updater.setMobileData(ctx, it) }
        Text(stringResource(R.string.upd_mobile_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.height(16.dp))

    // Not needed as device owner (Fortress installs silently), but harmless to offer.
    if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
        Text(stringResource(R.string.upd_unknown_sources), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = {
            runCatching {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")))
            }
        }) { Text(stringResource(R.string.upd_unknown_sources_button)) }
        Spacer(Modifier.height(16.dp))
    }

    val running = Updater.running
    val line = when {
        running && status == Updater.Status.DOWNLOADING -> stringResource(R.string.upd_downloading, version)
        running -> stringResource(R.string.upd_checking)
        status == Updater.Status.UP_TO_DATE -> stringResource(R.string.upd_up_to_date)
        status == Updater.Status.INSTALLING -> stringResource(R.string.upd_ready, version)
        status == Updater.Status.FAILED_VERIFY -> stringResource(R.string.upd_failed_verify)
        status == Updater.Status.FAILED_INSTALL -> stringResource(R.string.upd_failed_install)
        status == Updater.Status.FAILED_NETWORK || status == Updater.Status.CHECKING || status == Updater.Status.DOWNLOADING ->
            stringResource(R.string.upd_failed_network)
        else -> stringResource(R.string.upd_never)
    }
    Text(line, style = MaterialTheme.typography.bodyMedium)
    val last = Updater.lastCheck(ctx)
    if (last > 0) {
        Text(
            stringResource(R.string.upd_last_check, DateUtils.formatDateTime(ctx, last, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.height(12.dp))
    OutlinedButton(enabled = !running, onClick = { scope.launch { Updater.check(ctx.applicationContext, manual = true) } }) {
        Text(stringResource(R.string.upd_check_now))
    }
}
