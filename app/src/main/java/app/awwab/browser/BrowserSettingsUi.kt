package app.awwab.browser

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.awwab.R
import app.awwab.ui.text.toArabicDigits
import org.mozilla.geckoview.ContentBlocking
import kotlin.math.roundToInt

// ---------------------------------------------------------------- labels

@Composable
private fun kindLabel(k: SiteKind) = stringResource(
    when (k) {
        SiteKind.LOCATION -> R.string.br_perm_location
        SiteKind.CAMERA -> R.string.br_perm_camera
        SiteKind.MICROPHONE -> R.string.br_perm_mic
    },
)

@Composable
private fun stateLabel(v: Boolean?) = stringResource(
    when (v) {
        true -> R.string.br_perm_state_allow
        false -> R.string.br_perm_state_deny
        null -> R.string.br_perm_state_ask
    },
)

// ---------------------------------------------------------------- one-place dialogs

/** Everything that asks the person a question, drawn over the browser. */
@Composable
fun BrowserDialogs(a: BrowserActivity) {
    a.sitePrompts.firstOrNull()?.let { SitePromptDialog(a, it) }
    a.downloadAsk?.let { DownloadAskDialog(a, it) }
    a.externalAsk?.let { ExternalAskDialog(a, it) }
    if (a.clearDialog) ClearDataDialog(a)
    if (a.cookieDialog) CookieDialog(a)
    if (a.siteInfo) SiteInfoSheet(a)
}

@Composable
private fun SitePromptDialog(a: BrowserActivity, p: SitePrompt) {
    fun done(allow: Boolean, remember: Boolean) {
        a.sitePrompts.remove(p)
        p.answer(allow, remember)
    }
    val what = p.kinds.map { stringResource(kindName(it)) }.joinToString(" و")
    AlertDialog(
        onDismissRequest = { done(false, false) },
        title = { Text(p.host, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr)) },
        text = { Text(stringResource(R.string.br_perm_body, what)) },
        confirmButton = {
            Row {
                TextButton(onClick = { done(true, false) }) { Text(stringResource(R.string.br_perm_once)) }
                TextButton(onClick = { done(true, true) }) { Text(stringResource(R.string.br_perm_allow)) }
            }
        },
        dismissButton = { TextButton(onClick = { done(false, true) }) { Text(stringResource(R.string.br_perm_block)) } },
    )
}

/** The resource of a kind's name. */
private fun kindName(k: SiteKind) = when (k) {
    SiteKind.LOCATION -> R.string.br_perm_location
    SiteKind.CAMERA -> R.string.br_perm_camera
    SiteKind.MICROPHONE -> R.string.br_perm_mic
}

@Composable
private fun DownloadAskDialog(a: BrowserActivity, d: DownloadAsk) {
    val apk = d.name.endsWith(".apk", true)
    AlertDialog(
        onDismissRequest = { a.cancelDownload() },
        title = { Text(stringResource(R.string.br_dl_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(d.name, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr), fontWeight = FontWeight.SemiBold)
                val size = if (d.size > 0) formatSize(d.size) else ""
                val from = d.host?.let { stringResource(R.string.br_dl_from, it) }.orEmpty()
                val line = listOf(size, from).filter { it.isNotEmpty() }.joinToString("  ·  ")
                if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (apk) Text(stringResource(R.string.br_dl_apk), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = { TextButton(onClick = { a.confirmDownload(d) }) { Text(stringResource(R.string.br_dl_go)) } },
        dismissButton = { TextButton(onClick = { a.cancelDownload() }) { Text(stringResource(R.string.time_cancel)) } },
    )
}

@Composable
private fun ExternalAskDialog(a: BrowserActivity, e: ExternalAsk) {
    AlertDialog(
        onDismissRequest = { a.externalAsk = null },
        title = { Text(stringResource(R.string.br_ext_title)) },
        text = {
            Text(
                (e.intent.dataString ?: e.uri).take(160),
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr), maxLines = 4, overflow = TextOverflow.Ellipsis,
            )
        },
        confirmButton = { TextButton(onClick = { a.launchExternal(e) }) { Text(stringResource(R.string.br_open)) } },
        dismissButton = { TextButton(onClick = { a.externalAsk = null }) { Text(stringResource(R.string.time_cancel)) } },
    )
}

// ---------------------------------------------------------------- saved passwords prompts

@Composable
fun SaveLoginDialog(a: BrowserActivity, p: PagePrompt.SaveLogin) {
    val ctx = LocalContext.current
    val entry = p.option.value
    val host = BrowserUrls.host(entry.origin.orEmpty()).orEmpty()
    AlertDialog(
        onDismissRequest = { a.answer(p.req.dismiss()) },
        title = { Text(stringResource(R.string.br_pw_save_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(host, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr), fontWeight = FontWeight.SemiBold)
                Text(entry.username.orEmpty().ifBlank { stringResource(R.string.br_pw_no_user) }, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr), color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { BrowserSettings.addNeverSave(ctx, host); a.answer(p.req.dismiss()) }) { Text(stringResource(R.string.br_pw_never)) }
            }
        },
        confirmButton = { TextButton(onClick = { a.answer(p.req.confirm(p.option)) }) { Text(stringResource(R.string.br_pw_save)) } },
        dismissButton = { TextButton(onClick = { a.answer(p.req.dismiss()) }) { Text(stringResource(R.string.br_pw_not_now)) } },
    )
}

@Composable
fun SelectLoginDialog(a: BrowserActivity, p: PagePrompt.SelectLogin) {
    AlertDialog(
        onDismissRequest = { a.answer(p.req.dismiss()) },
        title = { Text(stringResource(R.string.br_pw_select_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                p.req.options.forEach { o ->
                    val e = o.value
                    Column(Modifier.fillMaxWidth().clickable { a.answer(p.req.confirm(o)) }.padding(vertical = 10.dp)) {
                        Text(e.username.orEmpty().ifBlank { stringResource(R.string.br_pw_no_user) }, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr))
                        Text(BrowserUrls.host(e.origin.orEmpty()).orEmpty(), style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { a.answer(p.req.dismiss()) }) { Text(stringResource(R.string.time_cancel)) } },
    )
}

// ---------------------------------------------------------------- site info (the lock)

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SiteInfoSheet(a: BrowserActivity) {
    val tab = a.tab
    val url = tab?.url.orEmpty()
    val web = url.startsWith("http")
    val host = if (web) permissionHost(url) else null
    val c = MaterialTheme.colorScheme
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = { a.siteInfo = false }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 28.dp).verticalScroll(rememberScrollState())) {
            Text(host ?: stringResource(R.string.br_site_local), style = MaterialTheme.typography.titleLarge.copy(textDirection = TextDirection.Ltr))
            Spacer(Modifier.size(10.dp))
            val (icon, text, tint) = when {
                !web -> Triple(Icons.Filled.Lock, null, c.onSurfaceVariant)
                url.startsWith("http://") -> Triple(Icons.Filled.Warning, R.string.br_site_insecure, c.error)
                tab?.connectionBroken == true -> Triple(Icons.Filled.Warning, R.string.br_site_broken, c.error)
                else -> Triple(Icons.Filled.Lock, R.string.br_site_secure, c.primary)
            }
            if (text != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(stringResource(text), style = MaterialTheme.typography.bodyLarge)
                    tab?.certIssuer?.takeIf { url.startsWith("https") && tab.secure }?.let {
                        Text(stringResource(R.string.br_site_cert, it), style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr), color = c.onSurfaceVariant)
                    }
                }
            }
            if (host != null) {
                HorizontalDivider(Modifier.padding(vertical = 14.dp))
                Text(stringResource(R.string.br_site_perms), style = MaterialTheme.typography.titleSmall, color = c.primary)
                SitePermissionEditor(a, host)
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                TextButton(onClick = { a.siteInfo = false; a.clearSiteData(host) }) {
                    Icon(Icons.Filled.DeleteSweep, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.br_site_clear_data))
                }
            }
        }
    }
}

/** Location, camera and microphone for one site: ask, allow or block. */
@Composable
private fun SitePermissionEditor(a: BrowserActivity, host: String) {
    val sites by a.sitePermissions.sites.collectAsState()
    SiteKind.values().forEach { kind ->
        val v = sites[host]?.get(kind)
        var menu by remember { mutableStateOf(false) }
        Box {
            Row(Modifier.fillMaxWidth().clickable { menu = true }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(kindLabel(kind), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(stateLabel(v), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                listOf<Boolean?>(null, true, false).forEach { opt ->
                    DropdownMenuItem(text = { Text(stateLabel(opt)) }, onClick = { menu = false; a.setSitePermission(host, kind, opt) })
                }
            }
        }
    }
}

// ---------------------------------------------------------------- settings screens

@Composable
private fun SettingRow(icon: ImageVector?, title: String, sub: String? = null, onClick: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(18.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 2.dp))
}

@Composable
fun SettingsSheet(a: BrowserActivity) {
    val ctx = LocalContext.current
    SheetFrame(a, stringResource(R.string.br_settings)) {
        // Read inside the content (not outside it) so a change redraws the switches at once.
        val version = a.settingsVersion
        Column(Modifier.verticalScroll(rememberScrollState())) {
            SectionTitle(stringResource(R.string.br_set_privacy))
            SettingRow(Icons.Filled.DeleteSweep, stringResource(R.string.br_clear_data), stringResource(R.string.br_clear_data_sub), onClick = { a.clearDialog = true })
            SettingRow(Icons.Filled.Cookie, stringResource(R.string.br_cookies), cookieLabel(a.cookieBehavior()), onClick = { a.cookieDialog = true })
            SettingRow(Icons.Filled.LocationOn, stringResource(R.string.br_site_settings), stringResource(R.string.br_site_settings_sub), onClick = { a.sheet = Sheet.SITE_SETTINGS })

            SectionTitle(stringResource(R.string.br_passwords))
            SettingRow(Icons.Filled.Key, stringResource(R.string.br_passwords), stringResource(R.string.br_pw_manage_sub), onClick = { a.sheet = Sheet.PASSWORDS })
            SettingRow(null, stringResource(R.string.br_pw_own), stringResource(R.string.br_pw_own_sub), trailing = {
                Switch(checked = BrowserSettings.ownPasswords(ctx), onCheckedChange = { BrowserSettings.setOwnPasswords(ctx, it); a.settingsChanged() })
            }, onClick = { BrowserSettings.setOwnPasswords(ctx, !BrowserSettings.ownPasswords(ctx)); a.settingsChanged() })
            SettingRow(null, stringResource(R.string.br_pw_system), stringResource(R.string.br_pw_system_sub), trailing = {
                Switch(checked = BrowserSettings.systemAutofill(ctx), onCheckedChange = { BrowserSettings.setSystemAutofill(ctx, it); a.settingsChanged() })
            }, onClick = { BrowserSettings.setSystemAutofill(ctx, !BrowserSettings.systemAutofill(ctx)); a.settingsChanged() })

            SectionTitle(stringResource(R.string.br_set_display))
            TextSize(a, version)
            SettingRow(null, stringResource(R.string.br_force_zoom), stringResource(R.string.br_force_zoom_sub), trailing = {
                Switch(checked = BrowserSettings.forceZoom(ctx), onCheckedChange = { BrowserSettings.setForceZoom(ctx, it); a.settingsChanged() })
            }, onClick = { BrowserSettings.setForceZoom(ctx, !BrowserSettings.forceZoom(ctx)); a.settingsChanged() })

            SectionTitle(stringResource(R.string.br_downloads))
            SettingRow(null, stringResource(R.string.br_ask_download), trailing = {
                Switch(checked = BrowserSettings.askDownload(ctx), onCheckedChange = { BrowserSettings.setAskDownload(ctx, it); a.settingsChanged() })
            }, onClick = { BrowserSettings.setAskDownload(ctx, !BrowserSettings.askDownload(ctx)); a.settingsChanged() })
        }
    }
}

@Composable
private fun cookieLabel(behavior: Int) = stringResource(
    when (behavior) {
        ContentBlocking.CookieBehavior.ACCEPT_ALL -> R.string.br_cookies_all
        ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY -> R.string.br_cookies_third
        else -> R.string.br_cookies_trackers
    },
)

@Composable
private fun TextSize(a: BrowserActivity, version: Int) {
    val ctx = LocalContext.current
    val auto = remember(version) { BrowserSettings.textAuto(ctx) }
    var scale by remember { mutableFloatStateOf(BrowserSettings.textScale(ctx)) }
    SettingRow(null, stringResource(R.string.br_text_size), stringResource(R.string.br_text_system), trailing = {
        Switch(checked = auto, onCheckedChange = { BrowserSettings.setText(ctx, it, scale); a.settingsChanged() })
    }, onClick = { BrowserSettings.setText(ctx, !auto, scale); a.settingsChanged() })
    if (!auto) Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Slider(
            value = scale, onValueChange = { scale = (it * 10).roundToInt() / 10f },
            onValueChangeFinished = { BrowserSettings.setText(ctx, false, scale); a.settingsChanged() },
            valueRange = 0.5f..2f, steps = 14, modifier = Modifier.weight(1f),
        )
        Text((scale * 100).roundToInt().toArabicDigits() + "٪", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
fun SiteSettingsSheet(a: BrowserActivity) {
    val sites by a.sitePermissions.sites.collectAsState()
    var editing by remember { mutableStateOf<String?>(null) }
    SheetFrame(a, stringResource(R.string.br_site_settings), onBack = { a.sheet = Sheet.SETTINGS }, actions = {
        if (sites.isNotEmpty()) TextButton(onClick = { sites.keys.toList().forEach(a::resetSitePermissions) }) { Text(stringResource(R.string.br_perm_reset_all)) }
    }) {
        if (sites.isEmpty()) {
            Text(stringResource(R.string.br_perm_none), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))
        } else LazyColumn {
            items(sites.entries.sortedBy { it.key }.toList(), key = { it.key }) { (host, kinds) ->
                Row(Modifier.fillMaxWidth().clickable { editing = host }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    SiteIcon(a, "https://$host", 32.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(host, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            SiteKind.values().filter { it in kinds }.map { k -> stringResource(kindName(k)) + ": " + stringResource(if (kinds[k] == true) R.string.br_perm_state_allow else R.string.br_perm_state_deny) }.joinToString("  ·  "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.Filled.ChevronLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    editing?.let { host ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(host, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr)) },
            text = { Column { SitePermissionEditor(a, host) } },
            confirmButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.time_ok)) } },
            dismissButton = { TextButton(onClick = { a.resetSitePermissions(host); editing = null }) { Text(stringResource(R.string.br_perm_reset_site)) } },
        )
    }
}

@Composable
fun PasswordsSheet(a: BrowserActivity) {
    val logins = remember(a.settingsVersion) { a.passwords.all().sortedBy { it.origin } }
    var open by remember { mutableStateOf<Login?>(null) }
    SheetFrame(a, stringResource(R.string.br_passwords), onBack = { a.sheet = Sheet.SETTINGS }) {
        if (logins.isEmpty()) {
            Text(stringResource(R.string.br_pw_empty), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))
        } else LazyColumn {
            items(logins, key = { it.guid }) { l ->
                Row(Modifier.fillMaxWidth().clickable { open = l }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    SiteIcon(a, l.origin, 32.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(BrowserUrls.display(l.origin).ifBlank { l.origin }, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(l.username.ifBlank { stringResource(R.string.br_pw_no_user) }, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
        }
    }
    open?.let { l ->
        var shown by remember(l.guid) { mutableStateOf(false) }
        val title = stringResource(R.string.br_pw_confirm)
        AlertDialog(
            onDismissRequest = { open = null },
            title = { Text(BrowserUrls.display(l.origin).ifBlank { l.origin }, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.br_pw_user), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(l.username.ifBlank { stringResource(R.string.br_pw_no_user) }, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr))
                    Text(stringResource(R.string.br_pw_pass), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(if (shown) l.password else "••••••••", style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr))
                    Row {
                        TextButton(onClick = { if (shown) shown = false else a.confirmDevice(title) { shown = true } }) {
                            Text(stringResource(if (shown) R.string.br_pw_hide else R.string.br_pw_show))
                        }
                        TextButton(onClick = { a.confirmDevice(title) { a.copySecret(l.password) } }) { Text(stringResource(R.string.br_pw_copy)) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = null }) { Text(stringResource(R.string.time_ok)) } },
            dismissButton = { TextButton(onClick = { a.deletePassword(l.guid); open = null }) { Text(stringResource(R.string.br_delete), color = MaterialTheme.colorScheme.error) } },
        )
    }
}

// ---------------------------------------------------------------- clear data, cookies

@Composable
private fun ClearDataDialog(a: BrowserActivity) {
    var o by remember { mutableStateOf(ClearOptions()) }
    @Composable fun row(label: Int, checked: Boolean, set: (Boolean) -> Unit) =
        Row(Modifier.fillMaxWidth().clickable { set(!checked) }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = checked, onCheckedChange = set)
            Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
        }
    AlertDialog(
        onDismissRequest = { a.clearDialog = false },
        title = { Text(stringResource(R.string.br_clear_data)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                row(R.string.br_clear_history_item, o.history) { o = o.copy(history = it) }
                row(R.string.br_clear_cookies, o.cookies) { o = o.copy(cookies = it) }
                row(R.string.br_clear_cache, o.cache) { o = o.copy(cache = it) }
                row(R.string.br_clear_perms, o.permissions) { o = o.copy(permissions = it) }
                row(R.string.br_clear_passwords, o.passwords) { o = o.copy(passwords = it) }
                row(R.string.br_clear_downloads, o.downloads) { o = o.copy(downloads = it) }
                Text(stringResource(R.string.br_clear_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(
                enabled = o != ClearOptions(false, false, false, false, false, false),
                onClick = { a.clearDialog = false; a.clearBrowsingData(o) },
            ) { Text(stringResource(R.string.br_clear)) }
        },
        dismissButton = { TextButton(onClick = { a.clearDialog = false }) { Text(stringResource(R.string.time_cancel)) } },
    )
}

@Composable
private fun CookieDialog(a: BrowserActivity) {
    val ctx = LocalContext.current
    val current = a.cookieBehavior()
    AlertDialog(
        onDismissRequest = { a.cookieDialog = false },
        title = { Text(stringResource(R.string.br_cookies)) },
        text = {
            Column {
                BrowserSettings.cookieChoices.forEach { b ->
                    // Anything the engine reports that isn't offered counts as the recommended choice.
                    val selected = if (current in BrowserSettings.cookieChoices) current == b else b == ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS
                    Row(Modifier.fillMaxWidth().clickable { BrowserSettings.setCookies(ctx, b); a.settingsChanged(); a.cookieDialog = false }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selected, onClick = { BrowserSettings.setCookies(ctx, b); a.settingsChanged(); a.cookieDialog = false })
                        Text(cookieLabel(b), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { a.cookieDialog = false }) { Text(stringResource(R.string.time_ok)) } },
    )
}
