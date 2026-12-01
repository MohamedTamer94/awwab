package app.awwab.ui.recovery

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.awwab.R
import app.awwab.data.ProgressRepository
import app.awwab.journal.JournalRepository
import app.awwab.journal.SlipEntry
import androidx.compose.runtime.mutableLongStateOf
import app.awwab.ui.components.AyahBlock
import app.awwab.ui.components.PrimaryButton
import app.awwab.ui.text.genderedStringResource
import app.awwab.ui.text.toArabicDigits
import kotlinx.coroutines.launch
import java.time.LocalDate

private enum class WayStep { MERCY, STEPS, CHAIN, DONE }

/**
 * After a slip: mercy first, then «أتبع السيئة الحسنة» as a few concrete steps, then a fresh start.
 * The slip is recorded only when the user chooses to begin the way back.
 */
@Composable
fun WayBack(
    totalCleanDays: Int,
    female: Boolean,
    progress: ProgressRepository,
    journal: JournalRepository,
    onOpenSleepMode: () -> Unit,
    onClose: () -> Unit,
) {
    var slipTime by rememberSaveable { mutableLongStateOf(0L) }
    var step by rememberSaveable { mutableStateOf(WayStep.MERCY) }
    var noPrayer by rememberSaveable { mutableStateOf(false) }
    val done = rememberSaveable(saver = listSaver()) { mutableStateListOf<String>() }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        when (step) {
            WayStep.MERCY -> {
                Text(stringResource(R.string.slipped_title), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(24.dp))
                AyahBlock(stringResource(R.string.slipped_ayah), stringResource(R.string.slipped_ayah_ref), audio = listOf("039053"))
                Spacer(Modifier.height(24.dp))
                if (totalCleanDays > 0) {
                    Body(stringResource(R.string.way_mercy_saved, stringResource(R.string.days_count, totalCleanDays.toArabicDigits())))
                }
                Spacer(Modifier.height(16.dp))
                PrimaryButton(stringResource(R.string.way_start), {
                    slipTime = System.currentTimeMillis()
                    scope.launch {
                        progress.recordSlip(LocalDate.now().toEpochDay())
                        journal.add(SlipEntry(slipTime))
                    }
                    step = WayStep.STEPS
                })
            }
            WayStep.STEPS -> {
                // What the people of taqwa do right after a sin: remember Allah, seek forgiveness, don't persist.
                AyahBlock(stringResource(R.string.way_imran135), stringResource(R.string.way_imran135_ref), audio = listOf("003135"))
                Spacer(Modifier.height(20.dp))
                Title(stringResource(R.string.way_steps_title))
                Body(genderedStringResource(R.string.way_steps_body_m, R.string.way_steps_body_f))
                @Composable fun item(key: String, title: String, body: String) =
                    CheckItem(title, body, key in done) { if (key in done) done.remove(key) else done.add(key) }

                item("ghusl", stringResource(R.string.way_ghusl), genderedStringResource(R.string.way_ghusl_body_m, R.string.way_ghusl_body_f))
                item("wudu", stringResource(R.string.way_wudu), stringResource(R.string.way_wudu_body))
                if (female) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.way_no_prayer), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = noPrayer, onCheckedChange = { noPrayer = it })
                    }
                }
                if (female && noPrayer) {
                    item("dhikr", stringResource(R.string.way_dhikr), stringResource(R.string.way_dhikr_body))
                } else {
                    item("prayer", stringResource(R.string.way_prayer), stringResource(R.string.way_prayer_hadith))
                }
                item("istighfar", stringResource(R.string.way_istighfar), stringResource(R.string.way_istighfar_body))
                item("good", stringResource(R.string.way_good), stringResource(R.string.way_good_body))
                Spacer(Modifier.height(24.dp))
                PrimaryButton(stringResource(R.string.way_done_button), { step = WayStep.CHAIN })
            }
            WayStep.CHAIN -> ChainMap(
                slipTime = slipTime,
                onSave = { e -> scope.launch { journal.upsertLast(e) { it is SlipEntry && it.time == slipTime } } },
                onOpenSleepMode = onOpenSleepMode,
                onDone = { step = WayStep.DONE },
            )
            WayStep.DONE -> {
                Spacer(Modifier.height(48.dp))
                Text(
                    stringResource(R.string.way_done_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Spacer(Modifier.height(16.dp))
                Body(genderedStringResource(R.string.way_done_body_m, R.string.way_done_body_f))
                Spacer(Modifier.height(20.dp))
                AyahBlock(stringResource(R.string.way_furqan70), stringResource(R.string.way_furqan70_ref), audio = listOf("025070"))
                Spacer(Modifier.height(24.dp))
                PrimaryButton(stringResource(R.string.action_finish), onClose)
            }
        }
    }
}

@Composable
private fun CheckItem(title: String, body: String, checked: Boolean, onToggle: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onToggle,
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        shape = MaterialTheme.shapes.medium,
        color = if (checked) c.primaryContainer else c.surfaceContainerLow,
        border = if (checked) BorderStroke(1.5.dp, c.primary) else null,
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(
                if (checked) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                contentDescription = null,
                tint = if (checked) c.primary else c.outline,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(2.dp))
                Text(body, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            }
        }
    }
}

private fun listSaver() = androidx.compose.runtime.saveable.listSaver<MutableList<String>, String>(
    save = { it.toList() },
    restore = { mutableStateListOf(*it.toTypedArray()) },
)
