package app.awwab.ui.journey

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.awwab.R
import app.awwab.journey.JourneyContent
import app.awwab.journey.JourneyMath
import app.awwab.journey.JourneyState
import app.awwab.ui.text.toArabicDigits

private val WEEK_TITLES = listOf(
    R.string.les_week_1, R.string.les_week_2, R.string.les_week_3, R.string.les_week_4, R.string.les_week_5, R.string.les_week_6,
)

/** Which week of the six a day belongs to (days 36 to 40 close the sixth). */
internal fun weekOf(n: Int): Int = ((n - 1) / 7).coerceAtMost(WEEK_TITLES.lastIndex)

private enum class LessonStatus { DONE, OPEN, TOMORROW, LOCKED }

/**
 * «دروس الأربعين» on its own page: a progress ring on top, then the six weeks, each a card of its days.
 * Finished and open days can be opened; the rest stay quiet and unspoiled.
 */
@Composable
fun LessonsContent(state: JourneyState, today: Long, onOpen: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    val doneCount = state.done.size
    val open = JourneyMath.open(state, today)
    val next = JourneyMath.reached(state) + 1

    Text(stringResource(R.string.les_title), style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(16.dp))
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = c.primaryContainer) {
        Row(Modifier.padding(22.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(88.dp)) {
                    val sw = 10.dp.toPx()
                    drawArc(c.onPrimaryContainer.copy(alpha = 0.15f), 0f, 360f, false, style = Stroke(sw))
                    drawArc(c.primary, -90f, 360f * doneCount / JourneyMath.DAYS, false, style = Stroke(sw, cap = StrokeCap.Round))
                }
                Text(doneCount.toArabicDigits(), style = MaterialTheme.typography.headlineSmall, color = c.onPrimaryContainer)
            }
            Spacer(Modifier.width(18.dp))
            Column {
                Text(
                    stringResource(R.string.les_progress, doneCount.toArabicDigits(), JourneyMath.DAYS.toArabicDigits()),
                    style = MaterialTheme.typography.titleLarge, color = c.onPrimaryContainer,
                )
                Spacer(Modifier.height(4.dp))
                val sub = when {
                    open != null -> stringResource(JourneyContent.day(open)?.title ?: R.string.les_today)
                    doneCount >= JourneyMath.DAYS -> stringResource(R.string.j_name)
                    else -> stringResource(R.string.les_next_wait)
                }
                Text(sub, style = MaterialTheme.typography.bodyMedium, color = c.onPrimaryContainer)
            }
        }
    }

    JourneyContent.days.groupBy { weekOf(it.n) }.toSortedMap().forEach { (w, days) ->
        val weekDone = days.count { it.n in state.done }
        Spacer(Modifier.height(22.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(WEEK_TITLES[w]), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("${weekDone.toArabicDigits()}/${days.size.toArabicDigits()}", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(progress = { weekDone / days.size.toFloat() }, modifier = Modifier.fillMaxWidth().height(4.dp), color = c.secondary, trackColor = c.surfaceContainerHigh)
        Spacer(Modifier.height(10.dp))
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = c.surfaceContainerLow) {
            Column {
                days.forEachIndexed { i, d ->
                    val status = when {
                        d.n in state.done -> LessonStatus.DONE
                        d.n == open -> LessonStatus.OPEN
                        d.n == next && open == null -> LessonStatus.TOMORROW
                        else -> LessonStatus.LOCKED
                    }
                    LessonRow(d.n, if (status == LessonStatus.LOCKED || status == LessonStatus.TOMORROW) null else d.title, status) { onOpen(d.n) }
                    if (i != days.lastIndex) Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(1.dp).background(c.outlineVariant.copy(alpha = 0.5f)))
                }
            }
        }
    }
}

@Composable
private fun LessonRow(n: Int, title: Int?, status: LessonStatus, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val enabled = status == LessonStatus.DONE || status == LessonStatus.OPEN
    Row(
        Modifier.fillMaxWidth().then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val (bg, fg) = when (status) {
            LessonStatus.DONE -> c.primary to c.onPrimary
            LessonStatus.OPEN -> c.secondary to c.onSecondary
            else -> c.surfaceContainerHigh to c.onSurfaceVariant
        }
        Box(
            Modifier.size(38.dp).background(bg, CircleShape).then(if (status == LessonStatus.OPEN) Modifier.border(3.dp, c.secondaryContainer, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            when (status) {
                LessonStatus.DONE -> Icon(Icons.Filled.Check, null, tint = fg, modifier = Modifier.size(20.dp))
                LessonStatus.LOCKED -> Icon(Icons.Filled.Lock, null, tint = fg.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
                else -> Text(n.toArabicDigits(), style = MaterialTheme.typography.labelLarge, color = fg)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.j_day, n.toArabicDigits()),
                style = MaterialTheme.typography.labelSmall, color = if (status == LessonStatus.OPEN) c.secondary else c.onSurfaceVariant,
            )
            Text(
                when {
                    title != null -> stringResource(title)
                    status == LessonStatus.TOMORROW -> stringResource(R.string.les_next_wait)
                    else -> stringResource(R.string.les_locked)
                },
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) c.onSurface else c.onSurfaceVariant,
            )
        }
        if (status == LessonStatus.OPEN) {
            Text(stringResource(R.string.les_today), style = MaterialTheme.typography.labelMedium, color = c.secondary)
            Spacer(Modifier.width(4.dp))
        }
        if (enabled) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = c.onSurfaceVariant)
    }
}

/** The line on the journey tab that leads to the lessons page. */
@Composable
fun LessonsEntryCard(state: JourneyState, today: Long, onOpenPage: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val done = state.done.size
    val open = JourneyMath.open(state, today)
    Surface(onClick = onOpenPage, shape = MaterialTheme.shapes.large, color = c.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.les_card_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.les_progress, done.toArabicDigits(), JourneyMath.DAYS.toArabicDigits()), style = MaterialTheme.typography.labelMedium, color = c.secondary)
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(progress = { done / JourneyMath.DAYS.toFloat() }, modifier = Modifier.fillMaxWidth().height(8.dp), color = c.primary, trackColor = c.surfaceContainerHigh)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        open != null -> stringResource(JourneyContent.day(open)?.title ?: R.string.les_today)
                        done >= JourneyMath.DAYS -> stringResource(R.string.j_name)
                        done == 0 -> stringResource(R.string.les_empty_hint)
                        else -> stringResource(R.string.les_next_wait)
                    },
                    style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.weight(1f),
                )
                Text(stringResource(R.string.les_card_cta), style = MaterialTheme.typography.labelLarge, color = c.primary)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = c.primary)
            }
        }
    }
}
