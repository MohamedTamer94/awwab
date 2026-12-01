package app.awwab.ui.recovery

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.awwab.R
import app.awwab.journal.Feeling
import app.awwab.journal.Place
import app.awwab.journal.SlipEntry
import app.awwab.journal.Trigger
import app.awwab.ui.components.AyahBlock
import app.awwab.ui.components.PrimaryButton
import app.awwab.ui.text.genderedStringResource

val TRIGGER_LABELS = listOf(
    Trigger.FEED to R.string.trigger_feed, Trigger.PHONE_IN_BED to R.string.trigger_bed, Trigger.IMAGE to R.string.trigger_image,
    Trigger.THOUGHT to R.string.trigger_thought, Trigger.UNKNOWN to R.string.trigger_unknown,
)

/**
 * «خطوات الشيطان»: four quick questions after a slip, then one concrete lesson aimed at the first
 * step of the chain, where stopping is easiest.
 */
@Composable
fun ChainMap(slipTime: Long, onSave: (SlipEntry) -> Unit, onOpenSleepMode: () -> Unit, onDone: () -> Unit) {
    var trigger by rememberSaveable { mutableStateOf<String?>(null) }
    var place by rememberSaveable { mutableStateOf<String?>(null) }
    var feelings by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var lead by rememberSaveable { mutableStateOf<String?>(null) }
    var saved by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (!saved) {
            Title(stringResource(R.string.chain_title))
            AyahBlock(stringResource(R.string.chain_ayah), stringResource(R.string.chain_ayah_ref))
            Spacer(Modifier.height(12.dp))
            Body(genderedStringResource(R.string.chain_body_m, R.string.chain_body_f))
            Label(stringResource(R.string.chain_q_trigger))
            Chips(TRIGGER_LABELS.map { it.first.name to it.second }, setOfNotNull(trigger)) { trigger = if (trigger == it) null else it }
            Spacer(Modifier.height(14.dp))
            Label(genderedStringResource(R.string.chain_q_place_m, R.string.chain_q_place_f))
            Chips(PLACE_LABELS.map { it.first.name to it.second }, setOfNotNull(place)) { place = if (place == it) null else it }
            Spacer(Modifier.height(14.dp))
            Label(genderedStringResource(R.string.chain_q_feeling_m, R.string.chain_q_feeling_f))
            Chips(FEELING_LABELS.map { it.first.name to it.second }, feelings.toSet()) { k -> feelings = if (k in feelings) feelings - k else feelings + k }
            Spacer(Modifier.height(14.dp))
            Label(stringResource(R.string.chain_q_lead))
            Chips(listOf("10" to R.string.lead_quick, "30" to R.string.lead_half, "60" to R.string.lead_long), setOfNotNull(lead)) { lead = if (lead == it) null else it }
            Spacer(Modifier.height(24.dp))
            PrimaryButton(stringResource(R.string.chain_save), {
                onSave(
                    SlipEntry(
                        time = slipTime,
                        place = place?.let(Place::valueOf),
                        trigger = trigger?.let(Trigger::valueOf),
                        feelings = feelings.map(Feeling::valueOf).toSet(),
                        leadMinutes = lead?.toInt(),
                    ),
                )
                saved = true
            })
            TextButton(onClick = onDone) { Text(stringResource(R.string.chain_skip), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            Title(stringResource(R.string.chain_lesson_title))
            val t = trigger?.let(Trigger::valueOf) ?: Trigger.UNKNOWN
            val (m, f) = when (t) {
                Trigger.FEED -> R.string.lesson_feed_m to R.string.lesson_feed_f
                Trigger.PHONE_IN_BED -> R.string.lesson_bed_m to R.string.lesson_bed_f
                Trigger.IMAGE -> R.string.lesson_image_m to R.string.lesson_image_f
                Trigger.THOUGHT -> R.string.lesson_thought_m to R.string.lesson_thought_f
                Trigger.UNKNOWN -> R.string.lesson_unknown_m to R.string.lesson_unknown_f
            }
            Lesson(genderedStringResource(m, f))
            val p = place?.let(Place::valueOf)
            if (p == Place.ALONE_ROOM || p == Place.BATHROOM) {
                Spacer(Modifier.height(10.dp))
                Lesson(genderedStringResource(R.string.lesson_alone_m, R.string.lesson_alone_f))
            }
            Spacer(Modifier.height(24.dp))
            if (t == Trigger.FEED || t == Trigger.PHONE_IN_BED || p == Place.BED) {
                OutlinedButton(onClick = onOpenSleepMode, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.lesson_open_sleep)) }
                Spacer(Modifier.height(8.dp))
            }
            PrimaryButton(stringResource(R.string.action_next), onDone)
        }
    }
}

@Composable
private fun Lesson(text: String) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(16.dp))
    }
}
