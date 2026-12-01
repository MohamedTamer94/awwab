package app.awwab.ui.practice

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import app.awwab.data.Gender
import app.awwab.journal.CheckInEntry
import app.awwab.journal.Entry
import app.awwab.journal.SlipEntry
import app.awwab.journal.UrgeEntry
import app.awwab.journal.UrgeOutcome
import app.awwab.journey.JourneyState
import app.awwab.practice.FastReason
import app.awwab.practice.PracticeMath
import app.awwab.practice.PracticeRepository
import app.awwab.practice.PracticeState
import app.awwab.sleep.formatMinute
import app.awwab.ui.components.PrimaryButton
import app.awwab.ui.components.QuoteCard
import app.awwab.ui.text.LocalGender
import app.awwab.ui.text.genderedStringResource
import app.awwab.ui.text.toArabicDigits
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private val FAST_TIMES = listOf(20 * 60, 21 * 60, 22 * 60, 23 * 60)
private val DUHA_TIMES = listOf(8 * 60, 9 * 60, 9 * 60 + 30, 10 * 60, 11 * 60)

/** Settings page «عبادات تعين». */
@Composable
fun PracticeContent(s: PracticeState, repo: PracticeRepository, onFridayReview: () -> Unit) {
    val scope = rememberCoroutineScope()
    val female = LocalGender.current == Gender.FEMALE
    val today = LocalDate.now().toEpochDay()
    val c = MaterialTheme.colorScheme

    Text(stringResource(R.string.pr_title), style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(4.dp))
    Text(genderedStringResource(R.string.pr_body_m, R.string.pr_body_f), style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant)

    Card(stringResource(R.string.pr_fast_title), stringResource(R.string.pr_fast_hadith)) {
        SwitchRow(stringResource(R.string.pr_fast_monthu), s.fastMonThu) { scope.launch { repo.setFasting(it, s.fastWhiteDays, s.fastReminderMinute) } }
        SwitchRow(stringResource(R.string.pr_fast_white), s.fastWhiteDays) { scope.launch { repo.setFasting(s.fastMonThu, it, s.fastReminderMinute) } }
        if (s.fastMonThu || s.fastWhiteDays) {
            Label(stringResource(R.string.pr_fast_reminder))
            TimeChips(FAST_TIMES, s.fastReminderMinute) { scope.launch { repo.setFasting(s.fastMonThu, s.fastWhiteDays, it) } }
        }
        Note(stringResource(R.string.pr_fast_note))
        if (female) {
            val excused = PracticeMath.excused(s, today)
            SwitchRow(
                stringResource(R.string.pr_excuse_title),
                excused,
                body = if (excused) stringResource(R.string.pr_excuse_on, dayLabel(s.excusedSince!!)) else stringResource(R.string.pr_excuse_body),
            ) { scope.launch { repo.setExcused(if (it) today else null) } }
        }
    }

    Card(stringResource(R.string.pr_duha_title), stringResource(R.string.pr_duha_hadith)) {
        SwitchRow(stringResource(R.string.pr_duha_on), s.duhaOn) { scope.launch { repo.setDuha(it, s.duhaMinute) } }
        if (s.duhaOn) {
            Label(stringResource(R.string.pr_duha_time))
            TimeChips(DUHA_TIMES, s.duhaMinute) { scope.launch { repo.setDuha(true, it) } }
        }
    }

    Card(stringResource(R.string.pr_friday_title), genderedStringResource(R.string.pr_friday_body_m, R.string.pr_friday_body_f)) {
        SwitchRow(stringResource(R.string.pr_friday_on), s.fridayOn) { scope.launch { repo.setFriday(it) } }
        TextButton(onClick = onFridayReview) { Text(stringResource(R.string.pr_friday_open)) }
    }
}

@Composable
private fun Card(title: String, subtitle: String, content: @Composable () -> Unit) {
    Spacer(Modifier.height(16.dp))
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun SwitchRow(title: String, on: Boolean, body: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (body != null) Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = on, onCheckedChange = onChange)
    }
}

@Composable
private fun TimeChips(options: List<Int>, current: Int, onPick: (Int) -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { m -> FilterChip(selected = m == current, onClick = { onPick(m) }, label = { Text(formatMinute(m)) }) }
    }
}

@Composable
private fun Label(text: String) {
    Spacer(Modifier.height(4.dp))
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Note(text: String) {
    Spacer(Modifier.height(6.dp))
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun dayLabel(epochDay: Long): String =
    LocalDate.ofEpochDay(epochDay).let { "${it.dayOfMonth}/${it.monthValue}" }.toArabicDigits()

/** What the practice card on Home shows now: at most one thing, the most timely. */
sealed interface PracticeCard {
    data object Friday : PracticeCard
    data class FastToday(val reason: FastReason) : PracticeCard
    data object FastDone : PracticeCard
    data object FastTomorrow : PracticeCard
    data object Duha : PracticeCard

    companion object {
        fun pick(s: PracticeState, date: LocalDate, time: LocalTime): PracticeCard? {
            val day = date.toEpochDay()
            val excused = PracticeMath.excused(s, day)
            val reason = PracticeMath.fastReason(s, date).takeIf { !excused }
            return when {
                s.fridayOn && date.dayOfWeek == DayOfWeek.FRIDAY && time.hour >= 13 && day !in s.fridays -> Friday
                reason != null && s.fasts[day] == null -> FastToday(reason)
                reason != null && s.fasts[day] == true && time.hour < 20 -> FastDone
                !excused && time.hour >= 18 && PracticeMath.fastReason(s, date.plusDays(1)) != null -> FastTomorrow
                s.duhaOn && !excused && day !in s.duhaDays && time.hour in 7..11 -> Duha
                else -> null
            }
        }
    }
}

@Composable
fun HomePracticeCard(s: PracticeState, repo: PracticeRepository, onFriday: () -> Unit) {
    val now = Instant.now().atZone(ZoneId.systemDefault())
    val card = PracticeCard.pick(s, now.toLocalDate(), now.toLocalTime()) ?: return
    val scope = rememberCoroutineScope()
    val day = now.toLocalDate().toEpochDay()
    val c = MaterialTheme.colorScheme
    // Its own shape: one corner pair rounded wide and the other tight, with a faint prayer rug in the corner.
    Surface(
        onClick = { if (card == PracticeCard.Friday) onFriday() },
        enabled = card == PracticeCard.Friday,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 30.dp, topEnd = 8.dp, bottomStart = 8.dp, bottomEnd = 30.dp),
        color = c.tertiaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box {
        androidx.compose.material3.Icon(
            app.awwab.ui.components.AwwabIcons.PrayerRug, null, tint = c.onTertiaryContainer.copy(alpha = 0.08f),
            modifier = Modifier.align(Alignment.CenterEnd).size(110.dp),
        )
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            when (card) {
                PracticeCard.Friday -> {
                    Text(stringResource(R.string.pr_card_friday), style = MaterialTheme.typography.titleSmall, color = c.onTertiaryContainer)
                    Text(genderedStringResource(R.string.pr_card_friday_body_m, R.string.pr_card_friday_body_f), style = MaterialTheme.typography.bodySmall, color = c.onTertiaryContainer)
                }
                is PracticeCard.FastToday -> {
                    Text(
                        stringResource(if (card.reason == FastReason.WHITE_DAYS) R.string.pr_card_fast_white else R.string.pr_card_fast_today),
                        style = MaterialTheme.typography.titleSmall, color = c.onTertiaryContainer,
                    )
                    Text(genderedStringResource(R.string.pr_card_fast_q_m, R.string.pr_card_fast_q_f), style = MaterialTheme.typography.bodySmall, color = c.onTertiaryContainer)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { scope.launch { repo.markFast(day, true) } }) {
                            Text(genderedStringResource(R.string.pr_card_fasting_m, R.string.pr_card_fasting_f))
                        }
                        TextButton(onClick = { scope.launch { repo.markFast(day, false) } }) { Text(stringResource(R.string.pr_card_not_today), color = c.onTertiaryContainer) }
                    }
                }
                PracticeCard.FastDone -> Text(genderedStringResource(R.string.pr_card_fast_done_m, R.string.pr_card_fast_done_f), style = MaterialTheme.typography.titleSmall, color = c.onTertiaryContainer)
                PracticeCard.FastTomorrow -> Text(genderedStringResource(R.string.pr_card_fast_tomorrow_m, R.string.pr_card_fast_tomorrow_f), style = MaterialTheme.typography.titleSmall, color = c.onTertiaryContainer)
                PracticeCard.Duha -> {
                    Text(stringResource(R.string.pr_card_duha), style = MaterialTheme.typography.titleSmall, color = c.onTertiaryContainer)
                    Text(stringResource(R.string.pr_card_duha_q), style = MaterialTheme.typography.bodySmall, color = c.onTertiaryContainer)
                    FilledTonalButton(onClick = { scope.launch { repo.markDuha(day) } }) { Text(stringResource(R.string.pr_card_duha_done)) }
                }
            }
        }
        }
    }
}

/** The weekly review: the last seven days in numbers, last week's intention, Al-Kahf, three questions. */
@Composable
fun FridayReviewContent(s: PracticeState, repo: PracticeRepository, entries: List<Entry>, journey: JourneyState, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val zone = ZoneId.systemDefault()
    val todayDate = LocalDate.now()
    val today = todayDate.toEpochDay()
    val friday = PracticeMath.lastFriday(todayDate).toEpochDay()
    val week = (today - 6)..today
    fun dayOf(t: Long) = Instant.ofEpochMilli(t).atZone(zone).toLocalDate().toEpochDay()
    val inWeek = entries.filter { dayOf(it.time) in week }
    val passed = inWeek.count { it is UrgeEntry && it.outcome == UrgeOutcome.PASSED }
    val slips = inWeek.count { it is SlipEntry }
    val checkIns = inWeek.count { it is CheckInEntry }
    val steps = journey.done.values.count { it in week }
    val fasts = s.fasts.count { (d, f) -> f && d in week }
    val duha = s.duhaDays.count { it in week }
    val saved = s.fridays[friday]
    val previous = s.fridays.keys.filter { it < friday }.maxOrNull()?.let { s.fridays[it]?.getOrNull(2) }?.takeIf { it.isNotBlank() }

    val qs = listOf(
        genderedStringResource(R.string.fr_q1_m, R.string.fr_q1_f),
        genderedStringResource(R.string.fr_q2_m, R.string.fr_q2_f),
        genderedStringResource(R.string.fr_q3_m, R.string.fr_q3_f),
    )
    var a1 by rememberSaveable(friday) { mutableStateOf(saved?.getOrNull(0).orEmpty()) }
    var a2 by rememberSaveable(friday) { mutableStateOf(saved?.getOrNull(1).orEmpty()) }
    var a3 by rememberSaveable(friday) { mutableStateOf(saved?.getOrNull(2).orEmpty()) }
    val c = MaterialTheme.colorScheme

    Text(stringResource(R.string.fr_title), style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(4.dp))
    Text(stringResource(R.string.fr_week), style = MaterialTheme.typography.labelLarge, color = c.secondary)
    Spacer(Modifier.height(8.dp))
    val tiles = buildList {
        add(passed to R.string.fr_urges_passed)
        add(slips to R.string.fr_slips)
        add(steps to R.string.fr_steps)
        add(checkIns to R.string.fr_checkins)
        if (s.fastMonThu || s.fastWhiteDays || fasts > 0) add(fasts to R.string.fr_fasts)
        if (s.duhaOn || duha > 0) add(duha to R.string.fr_duha)
    }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.forEach { (n, label) ->
            Surface(shape = MaterialTheme.shapes.small, color = c.primaryContainer) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(n.toArabicDigits(), style = MaterialTheme.typography.titleLarge, color = c.onPrimaryContainer)
                    Text(stringResource(label), style = MaterialTheme.typography.labelSmall, color = c.onPrimaryContainer)
                }
            }
        }
    }
    if (slips > 0) {
        Spacer(Modifier.height(8.dp))
        Text(genderedStringResource(R.string.fr_slip_note_m, R.string.fr_slip_note_f), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
    }
    if (previous != null) {
        Spacer(Modifier.height(16.dp))
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = c.secondaryContainer) {
            Column(Modifier.padding(14.dp)) {
                Text(genderedStringResource(R.string.fr_last_week_m, R.string.fr_last_week_f), style = MaterialTheme.typography.labelMedium, color = c.onSecondaryContainer)
                Text(previous, style = MaterialTheme.typography.bodyLarge, color = c.onSecondaryContainer)
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    QuoteCard(stringResource(R.string.fr_kahf), stringResource(R.string.fr_kahf_ref))
    Spacer(Modifier.height(8.dp))
    Text(genderedStringResource(R.string.fr_salawat_m, R.string.fr_salawat_f), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)

    listOf(a1 to { v: String -> a1 = v }, a2 to { v: String -> a2 = v }, a3 to { v: String -> a3 = v }).forEachIndexed { i, (value, set) ->
        Spacer(Modifier.height(16.dp))
        Text(qs[i], style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(value = value, onValueChange = set, placeholder = { Text(stringResource(R.string.j_answer_hint)) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp))
    }
    Spacer(Modifier.height(20.dp))
    if (saved != null && listOf(a1, a2, a3).map(String::trim) == saved.map(String::trim)) {
        Text(stringResource(R.string.fr_saved), style = MaterialTheme.typography.bodyMedium, color = c.secondary)
    } else {
        PrimaryButton(stringResource(R.string.fr_finish), { scope.launch { repo.saveFriday(friday, listOf(a1, a2, a3)); onDone() } })
    }
}
