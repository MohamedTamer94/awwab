package app.awwab.checkin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.awwab.R
import app.awwab.journal.CheckInEntry
import app.awwab.journal.CheckInKind
import app.awwab.journal.Entry
import app.awwab.journal.JournalRepository
import app.awwab.journal.Kept
import app.awwab.ui.components.PrimaryButton
import app.awwab.ui.components.QuoteCard
import app.awwab.ui.recovery.Body
import app.awwab.ui.recovery.Label
import app.awwab.ui.recovery.Title
import app.awwab.ui.text.genderedStringResource
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Preset intentions, stored by key so they read correctly if wording changes. */
val INTENTIONS = listOf(
    "gaze" to R.string.ci_int_gaze,
    "bed" to R.string.ci_int_bed,
    "fajr" to R.string.ci_int_fajr,
    "dhikr" to R.string.ci_int_dhikr,
    "leave" to R.string.ci_int_leave,
)

@Composable
fun intentionText(stored: String): String =
    INTENTIONS.firstOrNull { it.first == stored }?.let { stringResource(it.second) } ?: stored

fun todaysCheckIn(entries: List<Entry>, kind: CheckInKind, today: Long = LocalDate.now().toEpochDay()): CheckInEntry? =
    entries.lastOrNull { it is CheckInEntry && it.day == today && it.kind == kind } as CheckInEntry?

@Composable
fun MorningCheckIn(journal: JournalRepository, onDone: () -> Unit) {
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var own by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Title(stringResource(R.string.ci_morning_title))
        Body(genderedStringResource(R.string.ci_morning_body_m, R.string.ci_morning_body_f))
        INTENTIONS.forEach { (key, label) ->
            Option(stringResource(label), chosen == key) { chosen = key; own = "" }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = own,
            onValueChange = { own = it.take(80); if (it.isNotBlank()) chosen = null },
            label = { Text(genderedStringResource(R.string.ci_int_own_m, R.string.ci_int_own_f)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(24.dp))
        val intention = chosen ?: own.trim().ifEmpty { null }
        PrimaryButton(stringResource(R.string.ci_save), {
            if (intention != null) {
                scope.launch {
                    val now = System.currentTimeMillis()
                    journal.add(CheckInEntry(now, LocalDate.now().toEpochDay(), CheckInKind.MORNING, intention = intention))
                }
                onDone()
            }
        }, enabled = intention != null)
        Spacer(Modifier.height(20.dp))
        QuoteCard(stringResource(R.string.ci_morning_dua), "")
    }
}

@Composable
fun NightCheckIn(journal: JournalRepository, intention: String?, onSlipped: () -> Unit, onDone: () -> Unit) {
    var mood by rememberSaveable { mutableStateOf<Int?>(null) }
    var kept by rememberSaveable { mutableStateOf<Kept?>(null) }
    var saved by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (saved) {
            Spacer(Modifier.height(48.dp))
            Body(genderedStringResource(R.string.ci_night_done_m, R.string.ci_night_done_f))
            QuoteCard(stringResource(R.string.ci_sleep_dua), "")
            Spacer(Modifier.height(24.dp))
            PrimaryButton(stringResource(R.string.action_finish), onDone)
            return@Column
        }
        Title(stringResource(R.string.ci_night_title))
        val moods = listOf(R.string.ci_mood_1, R.string.ci_mood_2, R.string.ci_mood_3, R.string.ci_mood_4, R.string.ci_mood_5)
        Row(moods.mapIndexed { i, r -> (i + 1) to stringResource(r) }, mood) { mood = it }
        if (intention != null) {
            Spacer(Modifier.height(24.dp))
            Label(genderedStringResource(R.string.ci_kept_q_m, R.string.ci_kept_q_f))
            Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(intentionText(intention), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(14.dp))
            }
            Spacer(Modifier.height(10.dp))
            Row(
                listOf(Kept.YES to stringResource(R.string.ci_kept_yes), Kept.PARTLY to stringResource(R.string.ci_kept_partly), Kept.NO to stringResource(R.string.ci_kept_no)),
                kept,
            ) { kept = it }
        }
        Spacer(Modifier.height(28.dp))
        PrimaryButton(stringResource(R.string.ci_save), {
            scope.launch {
                journal.add(CheckInEntry(System.currentTimeMillis(), LocalDate.now().toEpochDay(), CheckInKind.NIGHT, mood = mood, kept = kept))
            }
            saved = true
        }, enabled = mood != null)
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onSlipped) { Text(stringResource(R.string.ci_slipped_today), color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun <T> Row(options: List<Pair<T, String>>, selected: T?, onSelect: (T) -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        options.forEach { (v, label) -> FilterChip(selected = selected == v, onClick = { onSelect(v) }, label = { Text(label) }) }
    }
}

@Composable
private fun Option(text: String, selected: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        shape = MaterialTheme.shapes.medium,
        color = if (selected) c.primaryContainer else c.surfaceContainerLow,
        border = if (selected) androidx.compose.foundation.BorderStroke(1.5.dp, c.primary) else null,
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
    }
}
