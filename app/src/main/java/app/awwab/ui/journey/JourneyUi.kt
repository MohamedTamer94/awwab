package app.awwab.ui.journey

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import app.awwab.data.Gender
import app.awwab.ui.text.LocalGender
import app.awwab.journey.JourneyContent
import app.awwab.journey.JourneyDay
import app.awwab.journey.JourneyLink
import app.awwab.journey.JourneyMath
import app.awwab.journey.JourneyRepository
import app.awwab.journey.JourneyState
import app.awwab.ui.components.AyahBlock
import app.awwab.ui.components.PrimaryButton
import app.awwab.ui.components.QuoteCard
import app.awwab.ui.text.genderedStringResource
import app.awwab.ui.text.toArabicDigits
import kotlinx.coroutines.launch

/** One day: the text, the lesson, today's action, and a question answered on the phone only. */
@Composable
fun JourneyDayContent(
    day: JourneyDay,
    state: JourneyState,
    today: Long,
    repo: JourneyRepository,
    onLink: (JourneyLink) -> Unit,
    onFinished: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val saved = state.answers[day.n].orEmpty()
    var answer by rememberSaveable(day.n) { mutableStateOf(saved) }
    val isOpen = JourneyMath.open(state, today) == day.n
    val c = MaterialTheme.colorScheme

    Text(stringResource(R.string.j_day_of, day.n.toArabicDigits()), style = MaterialTheme.typography.labelLarge, color = c.secondary)
    Spacer(Modifier.height(4.dp))
    Text(stringResource(day.title), style = MaterialTheme.typography.headlineSmall)
    Spacer(Modifier.height(20.dp))
    val female = LocalGender.current == Gender.FEMALE
    val text = stringResource(if (female) day.textF ?: day.text else day.text)
    val ref = stringResource(if (female) day.refF ?: day.ref else day.ref)
    val audio = if (female) day.audioF ?: day.audio else day.audio
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (day.ayah) AyahBlock(text, ref, audio = audio) else QuoteCard(text, ref)
    }
    Spacer(Modifier.height(20.dp))
    Text(genderedStringResource(day.lessonM, day.lessonF), style = MaterialTheme.typography.bodyLarge, color = c.onSurface)
    Spacer(Modifier.height(20.dp))

    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = c.primaryContainer) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.j_action), style = MaterialTheme.typography.labelLarge, color = c.onPrimaryContainer)
            Spacer(Modifier.height(4.dp))
            Text(genderedStringResource(day.actionM, day.actionF), style = MaterialTheme.typography.bodyLarge, color = c.onPrimaryContainer)
            day.link?.let { link ->
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { onLink(link) }) { Text(stringResource(linkLabel(link))) }
            }
        }
    }

    if (day.answersOf.isNotEmpty()) {
        Spacer(Modifier.height(16.dp))
        Text(genderedStringResource(R.string.j_week_answers_m, R.string.j_week_answers_f), style = MaterialTheme.typography.titleSmall)
        day.answersOf.mapNotNull(JourneyContent::day).forEach { d ->
            Spacer(Modifier.height(8.dp))
            Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small, color = c.surfaceContainerLow) {
                Column(Modifier.padding(12.dp)) {
                    Text(genderedStringResource(d.questionM, d.questionF), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                    Text(state.answers[d.n] ?: stringResource(R.string.j_no_answer), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }

    Spacer(Modifier.height(20.dp))
    Text(stringResource(R.string.j_question), style = MaterialTheme.typography.labelLarge, color = c.secondary)
    Spacer(Modifier.height(4.dp))
    Text(genderedStringResource(day.questionM, day.questionF), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = answer,
        onValueChange = { answer = it },
        placeholder = { Text(stringResource(R.string.j_answer_hint)) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
    )
    Spacer(Modifier.height(20.dp))
    if (isOpen) {
        PrimaryButton(genderedStringResource(R.string.j_finish_m, R.string.j_finish_f), {
            scope.launch {
                repo.setAnswer(day.n, answer)
                repo.complete(day.n, today)
                onFinished()
            }
        })
    } else if (answer.trim() != saved) {
        PrimaryButton(stringResource(R.string.action_save), { scope.launch { repo.setAnswer(day.n, answer) } })
    }
}

private fun linkLabel(l: JourneyLink): Int = when (l) {
    JourneyLink.SLEEP -> R.string.j_open_sleep
    JourneyLink.PROTECTION -> R.string.j_open_protection
    JourneyLink.INSIDE_APPS -> R.string.j_open_inside
    JourneyLink.PARTNER -> R.string.j_open_partner
    JourneyLink.VOICE -> R.string.j_open_voice
    JourneyLink.TASBEEH -> R.string.j_open_tasbeeh
}

/**
 * The journey on Home: a ring of how many of the forty are done, today's step, and the week as a row of dots.
 * It is the one card with a ring, so it is not mistaken for the others.
 */
@Composable
fun HomeJourneyCard(state: JourneyState, today: Long, slippedToday: Boolean, onOpen: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    val open = JourneyMath.open(state, today)
    val reached = JourneyMath.reached(state)
    val openDay = open?.let(JourneyContent::day)
    val (title, body, target) = when {
        openDay != null -> Triple(stringResource(R.string.j_day_of, open.toArabicDigits()), stringResource(openDay.title), open)
        open != null -> Triple(stringResource(R.string.j_name), stringResource(R.string.j_coming, open.toArabicDigits()), null)
        reached >= JourneyMath.DAYS -> Triple(stringResource(R.string.j_name), genderedStringResource(R.string.j_all_done_m, R.string.j_all_done_f), null)
        else -> Triple(
            stringResource(R.string.j_name),
            genderedStringResource(R.string.j_done_today_m, R.string.j_done_today_f).format(reached.toArabicDigits(), (reached + 1).toArabicDigits()),
            reached,
        )
    }
    val active = openDay != null
    val fg = if (active) c.onPrimaryContainer else c.onSurface
    val done = state.done.size
    Surface(
        onClick = { target?.let(onOpen) },
        enabled = target != null,
        shape = RoundedCornerShape(28.dp),
        color = if (active) c.primaryContainer else c.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(56.dp)) {
                        val sw = 6.dp.toPx()
                        drawArc(fg.copy(alpha = 0.15f), 0f, 360f, false, style = Stroke(sw))
                        drawArc(c.primary, -90f, 360f * done / JourneyMath.DAYS, false, style = Stroke(sw, cap = StrokeCap.Round))
                    }
                    Text((open ?: done).toArabicDigits(), style = MaterialTheme.typography.titleMedium, color = fg)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.labelMedium, color = if (active) c.onPrimaryContainer else c.secondary)
                    Text(body, style = MaterialTheme.typography.titleSmall, color = if (active) c.onPrimaryContainer else c.onSurfaceVariant)
                }
                if (target != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = fg)
            }
            if (active) {
                // The week this day belongs to: done, today, still to come.
                val week = (open!! - 1) / 7
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    for (n in (week * 7 + 1)..minOf(JourneyMath.DAYS, week * 7 + 7)) {
                        when {
                            n in state.done -> Box(Modifier.size(10.dp).background(c.primary, CircleShape))
                            n == open -> Box(Modifier.size(14.dp).border(2.5.dp, c.primary, CircleShape))
                            else -> Box(Modifier.size(10.dp).background(fg.copy(alpha = 0.2f), CircleShape))
                        }
                    }
                }
            }
            if (slippedToday) {
                Spacer(Modifier.height(8.dp))
                Text(genderedStringResource(R.string.j_slip_note_m, R.string.j_slip_note_f), style = MaterialTheme.typography.bodySmall, color = if (active) c.onPrimaryContainer else c.onSurfaceVariant)
            }
        }
    }
}
