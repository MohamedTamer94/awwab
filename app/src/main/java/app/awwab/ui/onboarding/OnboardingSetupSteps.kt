package app.awwab.ui.onboarding

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.awwab.R
import app.awwab.data.UserSettings
import app.awwab.data.SettingsRepository
import app.awwab.protection.InAppRepository
import app.awwab.protection.ProtectionChecks
import app.awwab.protection.ProtectionLevels
import app.awwab.protection.ProtectionRepository
import app.awwab.protection.rememberInApp
import app.awwab.sleep.SUGGESTED_RISKY
import app.awwab.sleep.SwitchRow
import app.awwab.sleep.TimeDialog
import app.awwab.sleep.TimeRow
import app.awwab.sleep.formatMinute
import app.awwab.ui.components.ChoiceCard
import app.awwab.ui.components.LauncherApps
import app.awwab.ui.components.PrimaryButton
import app.awwab.ui.protection.ProtectionSetupContent
import app.awwab.ui.protection.SetupPart
import app.awwab.ui.protection.rememberProtectionChecks
import app.awwab.ui.text.genderedStringResource
import app.awwab.ui.text.toArabicDigits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime

private fun levelLabel(level: String): Int = when (level) {
    ProtectionLevels.BASIC -> R.string.level_basic
    ProtectionLevels.STRICT -> R.string.level_strict
    else -> R.string.level_recommended
}

private fun levelBody(level: String): Int = when (level) {
    ProtectionLevels.BASIC -> R.string.level_basic_body
    ProtectionLevels.STRICT -> R.string.level_strict_body
    else -> R.string.level_recommended_body
}

@Composable
internal fun LevelStep(state: OnboardingState, vm: OnboardingViewModel, inAppRepo: InAppRepository) {
    val a = rememberInApp(inAppRepo)
    StepFrame(OnboardingStep.LEVEL, vm::back, stringResource(R.string.action_next), onButton = {
        // Applied on "next", not on every tap, so trying the cards never starts a 24-hour wait to weaken a switch.
        a.scope.launch {
            ProtectionLevels.apply(inAppRepo, state.level, a.clock.bootCount(), a.clock.elapsedMs(), a.state)
            vm.next()
        }
    }) {
        StepTitle(
            stringResource(R.string.ob_level_title),
            genderedStringResource(R.string.ob_level_body_m, R.string.ob_level_body_f),
        )
        listOf(ProtectionLevels.BASIC, ProtectionLevels.RECOMMENDED, ProtectionLevels.STRICT).forEach { level ->
            ChoiceCard(
                title = stringResource(levelLabel(level)),
                body = stringResource(levelBody(level)),
                selected = state.level == level,
                onClick = { vm.chooseLevel(level) },
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
internal fun PermissionsStep(state: OnboardingState, vm: OnboardingViewModel, protection: ProtectionRepository) {
    val checks = rememberProtectionChecks()
    val c = MaterialTheme.colorScheme
    StepFrame(
        step = OnboardingStep.PERMISSIONS,
        onBack = vm::back,
        buttonText = stringResource(if (checks.isProtected) R.string.action_next else R.string.setup_finish_later),
        onButton = vm::next,
    ) {
        StepTitle(
            stringResource(R.string.ob_perm_title),
            genderedStringResource(R.string.ob_perm_body_m, R.string.ob_perm_body_f),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (checks.isProtected) Icons.Filled.CheckCircle else Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = if (checks.isProtected) c.primary else c.secondary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(if (checks.isProtected) R.string.ob_perm_status_ok else R.string.ob_perm_status_missing),
                style = MaterialTheme.typography.titleSmall,
                color = if (checks.isProtected) c.primary else c.secondary,
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.ob_perm_essential_title), style = MaterialTheme.typography.titleMedium, color = c.primary)
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.ob_perm_guard_privacy), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        ProtectionSetupContent(protection, checks, SetupPart.ESSENTIAL)

        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.ob_perm_recommended_title), style = MaterialTheme.typography.titleMedium, color = c.primary)
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.ob_perm_recommended_body), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        ProtectionSetupContent(protection, checks, SetupPart.RECOMMENDED)

        Spacer(Modifier.height(16.dp))
        InfoCard(stringResource(R.string.fortress_title), stringResource(R.string.ob_perm_fortress))
    }
}

@Composable
internal fun WhereStep(state: OnboardingState, vm: OnboardingViewModel) {
    val days = OnboardingStart.parseDays(state.daysText)
    StepFrame(
        step = OnboardingStep.WHERE,
        onBack = vm::back,
        buttonText = stringResource(R.string.action_next),
        onButton = { vm.nextFromWhere(LocalDate.now().toEpochDay()) },
        buttonEnabled = state.where != WhereChoice.DAYS || days != null,
    ) {
        StepTitle(
            stringResource(R.string.ob_where_title),
            genderedStringResource(R.string.ob_where_body_m, R.string.ob_where_body_f),
        )
        ChoiceCard(stringResource(R.string.ob_where_new), state.where == WhereChoice.NEW, { vm.chooseWhere(WhereChoice.NEW) })
        Spacer(Modifier.height(12.dp))
        ChoiceCard(stringResource(R.string.ob_where_days), state.where == WhereChoice.DAYS, { vm.chooseWhere(WhereChoice.DAYS) })
        if (state.where == WhereChoice.DAYS) {
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = state.daysText,
                onValueChange = vm::editDays,
                label = { Text(stringResource(R.string.ob_where_days_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            if (days != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.ob_where_preview, days.toArabicDigits()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        ChoiceCard(stringResource(R.string.ob_where_skip), state.where == WhereChoice.SKIP, { vm.chooseWhere(WhereChoice.SKIP) })
        Spacer(Modifier.height(20.dp))
        Text(
            stringResource(R.string.ob_where_mercy),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.secondary,
        )
    }
}

private enum class Sheet { REMINDERS, SLEEP, PARTNER }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SupportsStep(state: OnboardingState, vm: OnboardingViewModel, repo: SettingsRepository) {
    val settings by repo.settings.collectAsStateWithLifecycle(initialValue = UserSettings())
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    val on = stringResource(R.string.ob_sup_on)
    val off = stringResource(R.string.ob_sup_off)

    StepFrame(OnboardingStep.SUPPORTS, vm::back, stringResource(R.string.action_next), vm::next) {
        StepTitle(stringResource(R.string.ob_sup_title), stringResource(R.string.ob_sup_body))
        SupportRow(
            Icons.Outlined.Notifications, stringResource(R.string.rhythm_reminders),
            if (settings.remindersOn) "${formatMinute(settings.morningMinute)} · ${formatMinute(settings.nightMinute)}" else off,
        ) { sheet = Sheet.REMINDERS }
        Spacer(Modifier.height(12.dp))
        SupportRow(
            Icons.Outlined.Bedtime, stringResource(R.string.rhythm_sleep),
            if (settings.sleepModeOn) "${formatMinute(settings.sleepStart)} – ${formatMinute(settings.sleepEnd)}" else off,
        ) { sheet = Sheet.SLEEP }
        Spacer(Modifier.height(12.dp))
        SupportRow(
            Icons.Outlined.Handshake, genderedStringResource(R.string.partner_title_m, R.string.partner_title_f),
            if (settings.hasPartner) settings.partnerName.ifBlank { settings.partnerPhone } else off,
        ) { sheet = Sheet.PARTNER }
        if (app.awwab.update.Updater.available) {
            Spacer(Modifier.height(12.dp))
            UpdatesRow()
        }
    }

    sheet?.let { which ->
        ModalBottomSheet(onDismissRequest = { sheet = null }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
            ) {
                when (which) {
                    Sheet.REMINDERS -> RemindersSheet(settings, repo)
                    Sheet.SLEEP -> SleepSheet(settings, repo)
                    Sheet.PARTNER -> PartnerSheet(settings, repo)
                }
                Spacer(Modifier.height(16.dp))
                PrimaryButton(stringResource(R.string.time_ok), { sheet = null })
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SupportRow(icon: ImageVector, title: String, value: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Automatic updates, asked once here (docs/updates-plan.md B1). On by default, with what it sends visible on the row
 * itself, so the choice is made in view of it; upgrades from builds without this question stay off.
 */
@Composable
private fun UpdatesRow() {
    val ctx = LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (app.awwab.update.Updater.enabledChoice(ctx) == null) app.awwab.update.Updater.setEnabled(ctx, true)
    }
    app.awwab.update.rememberUpdatesTick()
    val on = app.awwab.update.Updater.isEnabled(ctx)
    Surface(
        onClick = { app.awwab.update.Updater.setEnabled(ctx, !on) },
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(androidx.compose.material.icons.Icons.Outlined.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.upd_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.ob_sup_updates_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(8.dp))
            androidx.compose.material3.Switch(checked = on, onCheckedChange = { app.awwab.update.Updater.setEnabled(ctx, it) })
        }
    }
}

private fun nowMinute() = LocalTime.now().let { it.hour * 60 + it.minute }

@Composable
private fun RemindersSheet(settings: UserSettings, repo: SettingsRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf<String?>(null) }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    Text(stringResource(R.string.rhythm_reminders), style = MaterialTheme.typography.titleLarge)
    Spacer(Modifier.height(8.dp))
    SwitchRow(stringResource(R.string.ob_sup_reminders_switch), settings.remindersOn) { v ->
        scope.launch { repo.setReminders(v, settings.morningMinute, settings.nightMinute) }
        if (v && Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    if (settings.remindersOn) {
        TimeRow(stringResource(R.string.rhythm_morning), settings.morningMinute) { picking = "morning" }
        TimeRow(stringResource(R.string.rhythm_night), settings.nightMinute) { picking = "night" }
    }
    picking?.let { which ->
        val morning = which == "morning"
        TimeDialog(if (morning) settings.morningMinute else settings.nightMinute, onDismiss = { picking = null }) { m ->
            scope.launch {
                if (morning) repo.setReminders(settings.remindersOn, m, settings.nightMinute)
                else repo.setReminders(settings.remindersOn, settings.morningMinute, m)
            }
            picking = null
        }
    }
}

@Composable
private fun SleepSheet(settings: UserSettings, repo: SettingsRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf<String?>(null) }

    fun sleep(on: Boolean = settings.sleepModeOn, start: Int = settings.sleepStart, end: Int = settings.sleepEnd) {
        scope.launch {
            // Switching it on for the first time picks the common risky apps that are installed; the Settings page edits them.
            val risky = if (on && !settings.sleepModeOn) {
                withContext(Dispatchers.Default) {
                    LauncherApps.load(context.applicationContext).map { it.pkg }.filter { it in SUGGESTED_RISKY }.toSet()
                }
            } else settings.riskyApps
            repo.setSleepMode(on, start, end, risky, nowMinute())
        }
    }

    Text(stringResource(R.string.rhythm_sleep), style = MaterialTheme.typography.titleLarge)
    Spacer(Modifier.height(4.dp))
    Text(stringResource(R.string.rhythm_sleep_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(8.dp))
    SwitchRow(stringResource(R.string.rhythm_sleep_on), settings.sleepModeOn) { sleep(on = it) }
    if (settings.sleepModeOn) {
        TimeRow(stringResource(R.string.rhythm_sleep_start), settings.sleepStart) { picking = "start" }
        TimeRow(stringResource(R.string.rhythm_sleep_end), settings.sleepEnd) { picking = "end" }
        Spacer(Modifier.height(8.dp))
        Text(
            genderedStringResource(R.string.ob_sup_sleep_apps_m, R.string.ob_sup_sleep_apps_f),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!ProtectionChecks.isGuardEnabled(context)) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.rhythm_needs_guard), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        }
    }
    picking?.let { which ->
        val start = which == "start"
        TimeDialog(if (start) settings.sleepStart else settings.sleepEnd, onDismiss = { picking = null }) { m ->
            if (start) sleep(start = m) else sleep(end = m)
            picking = null
        }
    }
}

@Composable
private fun PartnerSheet(settings: UserSettings, repo: SettingsRepository) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(settings.partnerName) }
    var phone by rememberSaveable { mutableStateOf(settings.partnerPhone) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val uri = res.data?.data ?: return@rememberLauncherForActivityResult
        runCatching {
            ctx.contentResolver.query(
                uri,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null, null, null,
            )?.use { c -> if (c.moveToFirst()) { name = c.getString(0).orEmpty(); phone = c.getString(1).orEmpty() } }
        }
    }

    Text(genderedStringResource(R.string.partner_title_m, R.string.partner_title_f), style = MaterialTheme.typography.titleLarge)
    Spacer(Modifier.height(4.dp))
    Text(
        genderedStringResource(R.string.partner_body_m, R.string.partner_body_f),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(12.dp))
    OutlinedTextField(
        value = name, onValueChange = { name = it }, singleLine = true,
        label = { Text(stringResource(R.string.partner_name)) }, modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = phone, onValueChange = { phone = it }, singleLine = true,
        label = { Text(stringResource(R.string.partner_phone)) }, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = {
            runCatching { pick.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) }
        }) {
            Icon(Icons.Outlined.Contacts, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.partner_pick))
        }
    }
    val dirty = name.trim() != settings.partnerName || phone.trim() != settings.partnerPhone
    if (dirty && phone.any(Char::isDigit)) {
        PrimaryButton(stringResource(R.string.action_save), { scope.launch { repo.setPartner(name, phone) } })
    }
}

@Composable
internal fun DoneStep(state: OnboardingState, vm: OnboardingViewModel) {
    val checks = rememberProtectionChecks()
    val c = MaterialTheme.colorScheme
    StepFrame(
        step = OnboardingStep.DONE,
        onBack = vm::back,
        buttonText = stringResource(R.string.done_cta),
        onButton = vm::finish,
        buttonEnabled = !state.saving,
    ) {
        Text(
            stringResource(R.string.done_title),
            style = MaterialTheme.typography.headlineLarge,
            color = c.primary,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            genderedStringResource(R.string.done_body_m, R.string.done_body_f),
            style = MaterialTheme.typography.bodyLarge,
            color = c.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))

        Text(stringResource(R.string.ob_done_summary), style = MaterialTheme.typography.titleMedium, color = c.primary)
        Spacer(Modifier.height(8.dp))
        SummaryLine(stringResource(if (checks.isProtected) R.string.ob_done_protection_on else R.string.ob_done_protection_off), checks.isProtected)
        SummaryLine(stringResource(R.string.ob_done_level, stringResource(levelLabel(state.level))), true)
        SummaryLine(stringResource(R.string.ob_done_cooling, stringResource(R.string.hours_format, state.coolingOffHours.toArabicDigits())), true)
        if (!checks.isProtected) {
            Spacer(Modifier.height(4.dp))
            Text(
                genderedStringResource(R.string.ob_done_pending_m, R.string.ob_done_pending_f),
                style = MaterialTheme.typography.bodySmall,
                color = c.secondary,
            )
        }

        Spacer(Modifier.height(24.dp))
        InfoCard(stringResource(R.string.ob_tip_moment_title), stringResource(R.string.ob_tip_moment_body))
        Spacer(Modifier.height(12.dp))
        InfoCard(stringResource(R.string.ob_tip_browser_title), stringResource(R.string.ob_tip_browser_body))
        Spacer(Modifier.height(12.dp))
        InfoCard(
            stringResource(R.string.ob_tip_slip_title),
            genderedStringResource(R.string.ob_tip_slip_body_m, R.string.ob_tip_slip_body_f),
        )
    }
}

@Composable
private fun SummaryLine(text: String, ok: Boolean) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (ok) Icons.Filled.CheckCircle else Icons.Outlined.WarningAmber,
            contentDescription = null,
            tint = if (ok) c.primary else c.secondary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}
