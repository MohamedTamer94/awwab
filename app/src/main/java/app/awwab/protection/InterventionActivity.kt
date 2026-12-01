package app.awwab.protection

import app.awwab.journal.Trigger
import android.content.Context
import android.content.Intent
import app.awwab.browser.BrowserActivity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.awwab.AwwabApp
import app.awwab.MainActivity
import app.awwab.R
import app.awwab.data.Gender
import app.awwab.data.UserSettings
import app.awwab.ui.components.AyahBlock
import app.awwab.ui.components.PrimaryButton
import app.awwab.ui.text.LocalGender
import app.awwab.ui.text.genderedStringResource
import app.awwab.ui.theme.AwwabTheme

/**
 * The page shown instead of a blocked site (a choice, not a wall) or a protected settings screen.
 */
class InterventionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_BLOCKED
        val app = application as AwwabApp
        val settingsFlow = app.settingsRepository.settings
        setContent {
            val settings by settingsFlow.collectAsState(initial = UserSettings())
            AwwabTheme {
                CompositionLocalProvider(LocalGender provides settings.gender) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        if (mode == MODE_APP_BLOCKED) {
                            AppBlockedPage(onOk = ::goHome, onHelp = { open(MainActivity.ROUTE_URGE) })
                        } else if (mode == MODE_BROWSER) {
                            BrowserBlockedPage(onOpen = {
                                startActivity(Intent(this, BrowserActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                finish()
                            }, onOk = ::goHome)
                        } else if (mode == MODE_PROTECTED) {
                            ProtectedPage(
                                onOk = { finish() },
                                onRequestDisable = { open(MainActivity.ROUTE_DISABLE) },
                            )
                        } else {
                            BlockedPage(
                                female = settings.gender == Gender.FEMALE,
                                settings = settings,
                                onLeftForAllah = { lifecycleScope.launch { app.progressRepository.recordResisted() } },
                                // The guard closed something on screen, so the chain started with what was seen.
                                onHelp = { open(MainActivity.urgeRoute(Trigger.IMAGE)) },
                                onDone = { finish() },
                            )
                        }
                    }
                }
            }
        }
    }

    private var mode: String = MODE_BLOCKED

    /** For a blocked app, leaving must go home: the app is still underneath. */
    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    @Deprecated("Back from a blocked app goes home")
    override fun onBackPressed() {
        if (mode == MODE_APP_BLOCKED || mode == MODE_BROWSER) goHome() else @Suppress("DEPRECATION") super.onBackPressed()
    }

    private fun open(route: String) {
        startActivity(MainActivity.intent(this, route))
        finish()
    }

    companion object {
        private const val EXTRA_MODE = "mode"
        const val MODE_BLOCKED = "blocked"
        const val MODE_PROTECTED = "protected"
        const val MODE_APP_BLOCKED = "app_blocked"
        const val MODE_BROWSER = "browser"

        fun intent(context: Context, mode: String): Intent =
            Intent(context, InterventionActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(EXTRA_MODE, mode)
    }
}

@Composable
private fun Page(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) { content() }
}

@Composable
private fun BlockedPage(female: Boolean, settings: UserSettings, onLeftForAllah: () -> Unit, onHelp: () -> Unit, onDone: () -> Unit) = Page {
    var thanked by remember { mutableStateOf(false) }
    // An-Nur 30 speaks to believing men, An-Nur 31 to believing women.
    AyahBlock(
        text = stringResource(if (female) R.string.blocked_ayah_f else R.string.blocked_ayah_m),
        reference = stringResource(if (female) R.string.blocked_ayah_ref_f else R.string.blocked_ayah_ref_m),
        audio = listOf(if (female) "024031" else "024030"),
    )
    Spacer(Modifier.height(32.dp))
    if (!thanked) {
        Text(stringResource(R.string.blocked_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.blocked_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(40.dp))
        PrimaryButton(stringResource(R.string.blocked_left_for_allah), onClick = { onLeftForAllah(); thanked = true })
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onHelp) { Text(stringResource(R.string.urge_button)) }
        if (settings.hasPartner) {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            TextButton(onClick = { app.awwab.partner.PartnerActions.dial(ctx, settings.partnerPhone) }) {
                Text(genderedStringResource(R.string.partner_call_short_m, R.string.partner_call_short_f).format(settings.partnerName.ifBlank { settings.partnerPhone }))
            }
        }
    } else {
        Text(
            genderedStringResource(R.string.blocked_thanks_m, R.string.blocked_thanks_f),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.secondary,
            textAlign = TextAlign.Center,
        )
        LaunchedEffect(Unit) { delay(1800); onDone() }
    }
}

@Composable
private fun AppBlockedPage(onOk: () -> Unit, onHelp: () -> Unit) = Page {
    Text(stringResource(R.string.inapp_blocked_title), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
    Spacer(Modifier.height(12.dp))
    Text(
        genderedStringResource(R.string.inapp_blocked_body_m, R.string.inapp_blocked_body_f),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(40.dp))
    PrimaryButton(stringResource(R.string.protected_ok), onClick = onOk)
    Spacer(Modifier.height(8.dp))
    TextButton(onClick = onHelp) { Text(stringResource(R.string.urge_button)) }
}

@Composable
private fun BrowserBlockedPage(onOpen: () -> Unit, onOk: () -> Unit) = Page {
    Text(stringResource(R.string.browser_blocked_title), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
    Spacer(Modifier.height(12.dp))
    Text(
        genderedStringResource(R.string.browser_blocked_body_m, R.string.browser_blocked_body_f),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(40.dp))
    PrimaryButton(stringResource(R.string.browser_blocked_open), onClick = onOpen)
    Spacer(Modifier.height(8.dp))
    TextButton(onClick = onOk) { Text(stringResource(R.string.protected_ok)) }
}

@Composable
private fun ProtectedPage(onOk: () -> Unit, onRequestDisable: () -> Unit) = Page {
    Text(
        stringResource(R.string.protected_title),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.primary,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(12.dp))
    Text(
        genderedStringResource(R.string.protected_body_m, R.string.protected_body_f),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(40.dp))
    PrimaryButton(stringResource(R.string.protected_ok), onClick = onOk)
    Spacer(Modifier.height(8.dp))
    TextButton(onClick = onRequestDisable) {
        Text(stringResource(R.string.protected_request_disable), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
