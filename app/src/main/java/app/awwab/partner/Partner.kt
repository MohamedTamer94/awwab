package app.awwab.partner

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.TelephonyManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.awwab.AwwabApp
import app.awwab.R
import app.awwab.data.UserSettings
import app.awwab.protection.Card
import app.awwab.protection.InAppRepository
import app.awwab.protection.Toggle
import app.awwab.protection.rememberInApp
import app.awwab.ui.components.PrimaryButton
import app.awwab.ui.text.genderedStringResource
import app.awwab.ui.text.toArabicDigits
import kotlinx.coroutines.launch

/**
 * One trusted person. Awwab never sends anything itself: every call and message opens in the
 * phone's own dialer, WhatsApp or SMS app, so the user sends it, and nothing passes through us.
 */
object PartnerActions {
    private val WHATSAPP = listOf("com.whatsapp", "com.whatsapp.w4b")

    fun dial(ctx: Context, phone: String) = start(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phone))))

    fun sms(ctx: Context, phone: String, text: String) =
        start(ctx, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(phone))).putExtra("sms_body", text))

    fun whatsappPackage(ctx: Context): String? =
        WHATSAPP.firstOrNull { ctx.packageManager.getLaunchIntentForPackage(it) != null }

    /** Opens a chat with the text typed in, ready to send. Goes straight to WhatsApp, never via a browser. */
    fun whatsapp(ctx: Context, phone: String, text: String): Boolean {
        val pkg = whatsappPackage(ctx) ?: return false
        val uri = Uri.parse("https://wa.me/${internationalDigits(ctx, phone)}?text=" + Uri.encode(text))
        return start(ctx, Intent(Intent.ACTION_VIEW, uri).setPackage(pkg))
    }

    private fun start(ctx: Context, i: Intent): Boolean = runCatching {
        if (ctx !is Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i); true
    }.getOrDefault(false)

    /** WhatsApp links need the number with its country code: "010 1234 5678" in Egypt → "201012345678". */
    fun internationalDigits(ctx: Context, phone: String): String {
        val tm = ctx.getSystemService(TelephonyManager::class.java)
        val iso = (tm?.simCountryIso?.takeIf { it.isNotBlank() } ?: tm?.networkCountryIso).orEmpty()
        return internationalDigits(phone, COUNTRY_CODES[iso.lowercase()])
    }

    fun internationalDigits(phone: String, countryCode: String?): String {
        val t = phone.trim()
        val digits = t.filter(Char::isDigit)
        return when {
            t.startsWith("+") -> digits
            digits.startsWith("00") -> digits.drop(2)
            countryCode == null -> digits
            digits.startsWith(countryCode) && digits.length > 10 -> digits
            digits.startsWith("0") -> countryCode + digits.drop(1)
            digits.length <= 10 -> countryCode + digits
            else -> digits
        }
    }

    /** Calling codes for the countries Awwab is made for first; elsewhere numbers need a "+". */
    private val COUNTRY_CODES = mapOf(
        "eg" to "20", "sa" to "966", "ae" to "971", "kw" to "965", "qa" to "974", "bh" to "973", "om" to "968",
        "jo" to "962", "iq" to "964", "sy" to "963", "lb" to "961", "ps" to "970", "ye" to "967", "sd" to "249",
        "ly" to "218", "tn" to "216", "dz" to "213", "ma" to "212", "mr" to "222", "tr" to "90", "gb" to "44",
        "us" to "1", "ca" to "1", "de" to "49", "fr" to "33", "my" to "60", "id" to "62", "pk" to "92",
    )
}

/** Call / WhatsApp / SMS buttons for the partner, with [message] typed in and ready to send. */
@Composable
fun PartnerButtons(settings: UserSettings, message: String, onUsed: () -> Unit = {}) {
    val ctx = LocalContext.current
    val hasWhatsApp = remember { PartnerActions.whatsappPackage(ctx) != null }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallAction(Icons.Outlined.Call, stringResource(R.string.partner_call), Modifier.weight(1f)) {
            PartnerActions.dial(ctx, settings.partnerPhone); onUsed()
        }
        if (hasWhatsApp) SmallAction(Icons.AutoMirrored.Outlined.Chat, stringResource(R.string.partner_whatsapp), Modifier.weight(1f)) {
            if (PartnerActions.whatsapp(ctx, settings.partnerPhone, message)) onUsed()
        }
        SmallAction(Icons.Outlined.Sms, stringResource(R.string.partner_sms), Modifier.weight(1f)) {
            PartnerActions.sms(ctx, settings.partnerPhone, message); onUsed()
        }
    }
}

@Composable
private fun SmallAction(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 10.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, maxLines = 1)
    }
}

/** A card in a hard moment: "Call <name> now", with buttons. Shows nothing without a partner. */
@Composable
fun PartnerCallCard(settings: UserSettings, onUsed: () -> Unit = {}) {
    if (!settings.hasPartner) return
    Surface(Modifier.fillMaxWidth().padding(vertical = 6.dp), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.padding(16.dp)) {
            Text(
                genderedStringResource(R.string.partner_call_now_m, R.string.partner_call_now_f).format(settings.partnerName.ifBlank { settings.partnerPhone }),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                genderedStringResource(R.string.partner_call_body_m, R.string.partner_call_body_f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(Modifier.height(12.dp))
            PartnerButtons(settings, stringResource(R.string.partner_msg_urge), onUsed)
        }
    }
}

/** Settings page: who the partner is, and whether they hear about a request to stop protection. */
@Composable
fun PartnerContent(settings: UserSettings, inAppRepo: InAppRepository) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as AwwabApp
    val scope = rememberCoroutineScope()
    val inApp = rememberInApp(inAppRepo)
    var name by rememberSaveable { mutableStateOf(settings.partnerName) }
    var phone by rememberSaveable { mutableStateOf(settings.partnerPhone) }
    LaunchedEffect(settings.partnerName, settings.partnerPhone) { name = settings.partnerName; phone = settings.partnerPhone }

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

    val alertsOn = inApp.state.partnerAlerts
    val alertsPending = inApp.state.pending[InAppRepository.PARTNER_ALERTS]
    val locked = alertsOn // removing or changing the person waits until alerts are off
    val dirty = name.trim() != settings.partnerName || phone.trim() != settings.partnerPhone

    Text(genderedStringResource(R.string.partner_title_m, R.string.partner_title_f), style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(4.dp))
    Text(genderedStringResource(R.string.partner_body_m, R.string.partner_body_f), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

    Card {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            OutlinedTextField(
                value = name, onValueChange = { name = it }, enabled = !locked, singleLine = true,
                label = { Text(stringResource(R.string.partner_name)) }, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = phone, onValueChange = { phone = it }, enabled = !locked, singleLine = true,
                label = { Text(stringResource(R.string.partner_phone)) }, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            )
            Spacer(Modifier.height(8.dp))
            if (locked) {
                Text(
                    genderedStringResource(R.string.partner_locked_m, R.string.partner_locked_f),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary,
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        runCatching { pick.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) }
                    }) {
                        Icon(Icons.Outlined.Contacts, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.partner_pick))
                    }
                    if (settings.hasPartner) TextButton(onClick = {
                        name = ""; phone = ""
                        scope.launch { app.settingsRepository.setPartner("", "") }
                    }) { Text(stringResource(R.string.partner_remove), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                if (dirty && phone.any(Char::isDigit)) {
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton(stringResource(R.string.action_save), { scope.launch { app.settingsRepository.setPartner(name, phone) } })
                }
            }
        }
    }

    if (settings.hasPartner) {
        Card {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(stringResource(R.string.partner_try_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    genderedStringResource(R.string.partner_try_body_m, R.string.partner_try_body_f),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                PartnerButtons(settings, stringResource(R.string.partner_msg_hello))
            }
        }
        Card {
            Toggle(
                title = stringResource(R.string.partner_alerts_title),
                body = genderedStringResource(R.string.partner_alerts_body_m, R.string.partner_alerts_body_f),
                on = alertsOn,
                pending = alertsPending,
                onToggle = { inApp.toggle(InAppRepository.PARTNER_ALERTS, it) },
                onCancel = { inApp.cancel(InAppRepository.PARTNER_ALERTS) },
            )
        }
    }
}

/** The alert step before a disable wait starts. [onSent] runs once the user has opened a message to send. */
@Composable
fun PartnerAlertStep(settings: UserSettings, hours: Int, onSent: () -> Unit, onKeep: () -> Unit) {
    var opened by rememberSaveable { mutableStateOf(false) }
    val who = settings.partnerName.ifBlank { settings.partnerPhone }
    Text(genderedStringResource(R.string.partner_alert_title_m, R.string.partner_alert_title_f).format(who), style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(12.dp))
    Text(
        genderedStringResource(R.string.partner_alert_body_m, R.string.partner_alert_body_f).format(who),
        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val msg = stringResource(R.string.partner_msg_disable, hours.toArabicDigits())
    Surface(Modifier.fillMaxWidth().padding(vertical = 12.dp), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Text(msg, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
    }
    PartnerButtons(settings, msg, onUsed = { opened = true })
    Spacer(Modifier.height(24.dp))
    PrimaryButton(genderedStringResource(R.string.disable_keep_m, R.string.disable_keep_f), onKeep)
    Spacer(Modifier.height(8.dp))
    TextButton(onClick = onSent, enabled = opened, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.partner_alert_sent))
    }
}

/** Live partner-alert setting, for screens outside the protection pages. */
@Composable
fun partnerAlertsOn(): Boolean {
    val repo = (LocalContext.current.applicationContext as AwwabApp).inAppRepository
    val st by repo.state.collectAsState(initial = app.awwab.protection.InAppState())
    return st.partnerAlerts
}
