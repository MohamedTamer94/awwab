package app.awwab.sleep

import android.content.Context
import android.content.Intent
import android.os.Bundle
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.awwab.AwwabApp
import app.awwab.MainActivity
import app.awwab.R
import app.awwab.data.UserSettings
import app.awwab.ui.components.AyahBlock
import app.awwab.ui.components.PrimaryButton
import app.awwab.ui.components.QuoteCard
import app.awwab.ui.components.Recitation
import app.awwab.ui.text.LocalGender
import app.awwab.ui.text.genderedStringResource
import app.awwab.ui.theme.AwwabTheme

/**
 * Shown once a night when Awwab notices the person lying down in the dark, late, with the phone (in-bed detection).
 * Gentle: put the phone down, the sleep adhkar, or «لحظة». "Not now" always closes it.
 */
class BedNudgeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settingsFlow = (application as AwwabApp).settingsRepository.settings
        setContent {
            val settings by settingsFlow.collectAsState(initial = UserSettings())
            AwwabTheme {
                CompositionLocalProvider(LocalGender provides settings.gender) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Nudge(
                            onPutAway = ::goHome,
                            onMoment = { startActivity(MainActivity.intent(this, MainActivity.urgeRoute(app.awwab.journal.Trigger.PHONE_IN_BED))); finish() },
                            onNotNow = ::finish,
                        )
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        Recitation.stop()
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        fun intent(context: Context) = Intent(context, BedNudgeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}

@Composable
private fun Nudge(onPutAway: () -> Unit, onMoment: () -> Unit, onNotNow: () -> Unit) {
    var adhkar by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = if (adhkar) Arrangement.Top else Arrangement.Center,
    ) {
        Text(genderedStringResource(R.string.bed_title_m, R.string.bed_title_f), style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text(genderedStringResource(R.string.bed_body_m, R.string.bed_body_f), style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(28.dp))
        PrimaryButton(genderedStringResource(R.string.bed_put_away_m, R.string.bed_put_away_f), onPutAway)
        Spacer(Modifier.height(8.dp))
        if (!adhkar) {
            OutlinedButton(onClick = { adhkar = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.bed_adhkar)) }
            Spacer(Modifier.height(8.dp))
        }
        OutlinedButton(onClick = onMoment, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.bed_moment)) }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onNotNow) { Text(stringResource(R.string.bed_not_now), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (adhkar) {
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.bed_adhkar), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            AyahBlock(stringResource(R.string.bed_kursi), stringResource(R.string.bed_kursi_ref), audio = listOf("002255"))
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.bed_kursi_note), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            QuoteCard(stringResource(R.string.bed_tasbeeh), stringResource(R.string.bed_tasbeeh_ref))
            Spacer(Modifier.height(12.dp))
            QuoteCard(stringResource(R.string.bed_bismika), stringResource(R.string.bed_bismika_ref))
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.bed_more), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}
