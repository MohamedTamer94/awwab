package app.awwab.sleep

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.awwab.AwwabApp
import app.awwab.R
import app.awwab.data.UserSettings
import app.awwab.ui.components.AyahBlock
import app.awwab.ui.components.PrimaryButton
import app.awwab.ui.text.LocalGender
import app.awwab.ui.text.genderedStringResource
import app.awwab.ui.text.toArabicDigits
import app.awwab.ui.theme.AwwabTheme

/** Short passes granted after the 33-tasbeeh pause, per app, kept in memory only. */
object GatePass {
    private const val PASS_MS = 10 * 60 * 1000L
    private val until = mutableMapOf<String, Long>()
    @Synchronized fun allowed(pkg: String) = (until[pkg] ?: 0L) > SystemClock.elapsedRealtime()
    @Synchronized fun grant(pkg: String) { until[pkg] = SystemClock.elapsedRealtime() + PASS_MS }
}

/**
 * Shown over a risky app opened during the sleep window. Going back to sleep is the big button;
 * continuing is possible, after 33 «سبحان الله», for ten minutes.
 */
class SleepGateActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val pkg = intent.getStringExtra(EXTRA_PKG).orEmpty()
        val opens = intent.getIntExtra(EXTRA_OPENS, 0)
        val label = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault("")
        val settingsFlow = (application as AwwabApp).settingsRepository.settings
        setContent {
            val settings by settingsFlow.collectAsState(initial = UserSettings())
            AwwabTheme {
                CompositionLocalProvider(LocalGender provides settings.gender) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Gate(label, opens, onSleep = ::goHome, onContinue = { GatePass.grant(pkg); finish() })
                    }
                }
            }
        }
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    @Deprecated("Back goes home, not into the app")
    override fun onBackPressed() = goHome()

    companion object {
        private const val EXTRA_PKG = "pkg"
        private const val EXTRA_OPENS = "opens"
        fun intent(context: Context, pkg: String, opens: Int) = Intent(context, SleepGateActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_PKG, pkg)
            .putExtra(EXTRA_OPENS, opens)
    }
}

private const val TAPS = 33

@androidx.compose.runtime.Composable
private fun Gate(appLabel: String, opens: Int, onSleep: () -> Unit, onContinue: () -> Unit) {
    var taps by rememberSaveable { mutableIntStateOf(0) }
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.gate_title), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(20.dp))
        AyahBlock(stringResource(R.string.gate_ayah), stringResource(R.string.gate_ayah_ref))
        Spacer(Modifier.height(16.dp))
        if (opens > 1 && appLabel.isNotEmpty()) {
            Text(
                stringResource(R.string.gate_opens, appLabel, opens.toArabicDigits()),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
        }
        Text(
            genderedStringResource(R.string.gate_body_m, R.string.gate_body_f),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(32.dp))
        PrimaryButton(stringResource(R.string.gate_sleep), onSleep)
        Spacer(Modifier.height(12.dp))
        if (taps < TAPS) {
            OutlinedButton(onClick = { taps++ }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.gate_tasbeeh, (TAPS - taps).toArabicDigits()))
            }
        } else {
            OutlinedButton(onClick = onContinue, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.gate_continue))
            }
        }
    }
}
