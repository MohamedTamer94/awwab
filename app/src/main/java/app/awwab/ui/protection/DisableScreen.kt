package app.awwab.ui.protection

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.awwab.R
import app.awwab.data.UserSettings
import app.awwab.protection.AndroidDpm
import app.awwab.protection.AwwabAdminReceiver
import app.awwab.protection.AwwabVpnService
import app.awwab.protection.CoolingOffClock
import app.awwab.protection.DeviceClock
import app.awwab.protection.DisablePhase
import app.awwab.protection.DisableTarget
import app.awwab.protection.Fortress
import app.awwab.protection.FortressExit
import app.awwab.protection.ProtectionRepository
import app.awwab.protection.ProtectionState
import app.awwab.ui.components.PrimaryButton
import app.awwab.ui.text.genderedStringResource
import app.awwab.ui.text.toArabicDigits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Turning protection off: always possible, never instant. The user's own letter comes first,
 * staying protected is always the big button, and the wait can be cancelled at any moment.
 */
@Composable
fun DisableContent(
    settings: UserSettings,
    protection: ProtectionRepository,
    onKeep: () -> Unit,
    onReenable: () -> Unit,
) {
    val context = LocalContext.current
    val clock = remember { DeviceClock(context) }
    val scope = rememberCoroutineScope()
    val state by protection.state.collectAsState(initial = null)
    var tick by remember { mutableLongStateOf(0L) }
    var tellPartner by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    // Which request the partner step leads to: leave Fortress only, or turn protection off.
    var fortressOnly by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val alerts = app.awwab.partner.partnerAlertsOn() && settings.hasPartner
    fun startWait() = scope.launch {
        val target = if (fortressOnly) DisableTarget.FORTRESS_ONLY else DisableTarget.ALL
        protection.requestDisable(settings.coolingOffHours, clock.bootCount(), clock.elapsedMs(), target)
    }
    fun begin(onlyFortress: Boolean) {
        fortressOnly = onlyFortress
        if (alerts) tellPartner = true else startWait()
    }
    val fortressOn = remember(tick) { Fortress.isOn(context) }
    // An exit that stopped half-way (see FortressExit): finishing it needs no new wait.
    var exitStuck by remember { androidx.compose.runtime.mutableStateOf(FortressExit.marker(context).exists()) }

    /** After a confirmed wait: leave Fortress if in it, then (for ALL) stop the filter. */
    suspend fun finish(target: DisableTarget) {
        val done = withContext(Dispatchers.IO) {
            val marker = FortressExit.marker(context)
            if (Fortress.isOn(context) || marker.exists()) {
                FortressExit.run(AndroidDpm(context), marker, keepAdmin = target == DisableTarget.FORTRESS_ONLY) ==
                    FortressExit.Result.Done
            } else {
                if (target == DisableTarget.ALL) runCatching {
                    context.getSystemService(DevicePolicyManager::class.java)
                        .removeActiveAdmin(ComponentName(context, AwwabAdminReceiver::class.java))
                }
                true
            }
        }
        exitStuck = !done
        if (!done) return
        if (target == DisableTarget.ALL) {
            AwwabVpnService.stop(context)
        } else {
            // Out of Fortress, protection stays on; Android has dropped the admin and VPN consent with ownership,
            // so restart what it allows and show the setup steps for the rest.
            if (android.net.VpnService.prepare(context) == null) AwwabVpnService.start(context)
            onReenable()
        }
    }

    // Save progress and refresh the countdown every 30 seconds while open.
    LaunchedEffect(Unit) {
        while (true) {
            protection.checkpoint(clock.bootCount(), clock.elapsedMs())
            tick++
            delay(30_000)
        }
    }

    val s: ProtectionState = state ?: return
    Column {
        if (exitStuck) {
            Title(stringResource(R.string.fortress_exit_stuck_title))
            Body(genderedStringResource(R.string.fortress_exit_stuck_body_m, R.string.fortress_exit_stuck_body_f))
            Spacer(Modifier.height(24.dp))
            PrimaryButton(genderedStringResource(R.string.fortress_exit_retry_m, R.string.fortress_exit_retry_f), {
                scope.launch {
                    val all = runCatching { FortressExit.marker(context).readText() == "all" }.getOrDefault(false)
                    finish(if (all) DisableTarget.ALL else DisableTarget.FORTRESS_ONLY)
                }
            })
            return@Column
        }
        when {
            !s.active -> {
                Title(stringResource(R.string.disable_off_title))
                Body(genderedStringResource(R.string.disable_off_body_m, R.string.disable_off_body_f))
                Spacer(Modifier.height(24.dp))
                PrimaryButton(genderedStringResource(R.string.disable_reenable_m, R.string.disable_reenable_f), onReenable)
            }
            s.disableRequest == null && tellPartner -> app.awwab.partner.PartnerAlertStep(
                settings, settings.coolingOffHours,
                onSent = { tellPartner = false; startWait() },
                onKeep = { tellPartner = false; onKeep() },
            )
            s.disableRequest == null -> {
                Title(stringResource(R.string.disable_title))
                Body(genderedStringResource(R.string.disable_intro_m, R.string.disable_intro_f))
                Letter(settings.letterToSelf)
                app.awwab.voice.VoiceListenCard()
                Body(
                    genderedStringResource(R.string.disable_explain_m, R.string.disable_explain_f)
                        .format(stringResource(R.string.hours_format, settings.coolingOffHours.toArabicDigits())),
                )
                Spacer(Modifier.height(24.dp))
                PrimaryButton(genderedStringResource(R.string.disable_keep_m, R.string.disable_keep_f), onKeep)
                Spacer(Modifier.height(8.dp))
                if (fortressOn) {
                    TextButton(onClick = { begin(onlyFortress = true) }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            genderedStringResource(R.string.fortress_leave_only_m, R.string.fortress_leave_only_f),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TextButton(
                    onClick = { begin(onlyFortress = false) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(genderedStringResource(R.string.disable_start_m, R.string.disable_start_f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            else -> {
                // Advance locally with the live clock so the countdown moves between checkpoints.
                val now = tick.let { clock.elapsedMs() }
                val live = CoolingOffClock.advance(s.disableRequest, clock.bootCount(), now)
                val cancel = genderedStringResource(R.string.disable_cancel_m, R.string.disable_cancel_f)
                when (val phase = CoolingOffClock.phase(live)) {
                    is DisablePhase.Waiting -> {
                        Title(stringResource(R.string.disable_waiting_title))
                        Text(
                            stringResource(R.string.disable_remaining, duration(phase.remainingMs)),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Spacer(Modifier.height(16.dp))
                        Letter(settings.letterToSelf)
                        app.awwab.voice.VoiceListenCard()
                        Body(genderedStringResource(R.string.disable_waiting_body_m, R.string.disable_waiting_body_f))
                        Spacer(Modifier.height(24.dp))
                        PrimaryButton(cancel, { scope.launch { protection.cancelDisableRequest(); onKeep() } })
                    }
                    is DisablePhase.Ready -> {
                        Title(stringResource(R.string.disable_ready_title))
                        Body(
                            (if (s.leaveFortressOnly) genderedStringResource(R.string.fortress_leave_ready_m, R.string.fortress_leave_ready_f)
                            else genderedStringResource(R.string.disable_ready_body_m, R.string.disable_ready_body_f))
                                .format(duration(phase.windowRemainingMs)),
                        )
                        Letter(settings.letterToSelf)
                        Spacer(Modifier.height(24.dp))
                        PrimaryButton(cancel, { scope.launch { protection.cancelDisableRequest(); onKeep() } })
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    protection.confirmDisable(clock.bootCount(), clock.elapsedMs())?.let { finish(it) }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (s.leaveFortressOnly) genderedStringResource(R.string.fortress_leave_confirm_m, R.string.fortress_leave_confirm_f)
                                else genderedStringResource(R.string.disable_confirm_m, R.string.disable_confirm_f),
                            )
                        }
                    }
                    DisablePhase.Expired -> Unit // the next checkpoint clears it
                }
            }
        }
    }
}

@Composable
private fun duration(ms: Long): String {
    val totalMinutes = (ms + 59_999) / 60_000
    return stringResource(R.string.time_hours_minutes, (totalMinutes / 60).toInt().toArabicDigits(), (totalMinutes % 60).toInt().toArabicDigits())
}

@Composable
private fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun Body(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun Letter(letter: String) {
    Surface(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Text(
            letter.ifBlank { genderedStringResource(R.string.disable_letter_empty_m, R.string.disable_letter_empty_f) },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(20.dp),
        )
    }
    Spacer(Modifier.height(8.dp))
}
