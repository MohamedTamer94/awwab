package app.awwab.ui.journey

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.awwab.R
import app.awwab.badges.BadgeCategory
import app.awwab.badges.BadgeInputs
import app.awwab.badges.BadgeRepository
import app.awwab.badges.Badges
import app.awwab.data.CalendarIndex
import app.awwab.data.DayMarks
import app.awwab.data.JourneyStats
import app.awwab.data.Progress
import app.awwab.journal.Entry
import app.awwab.journal.Insight
import app.awwab.journal.InsightEngine
import app.awwab.journal.JournalStats
import app.awwab.journey.JourneyState
import app.awwab.practice.PracticeState
import app.awwab.sleep.formatMinute
import app.awwab.ui.badges.BadgeMedal
import app.awwab.ui.recovery.FEELING_LABELS
import app.awwab.ui.recovery.PLACE_LABELS
import app.awwab.ui.recovery.TRIGGER_LABELS
import app.awwab.ui.text.genderedStringResource
import app.awwab.ui.text.toArabicDigits
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

private val ARABIC = Locale.forLanguageTag("ar")

/**
 * The journey tab: where you stand, the calendar of everything marked in the app, your badges,
 * the forty days, the chain map of what leads to hard moments, and risky-app use.
 */
@Composable
fun JourneyScreen(
    stats: JourneyStats,
    progress: Progress,
    practice: PracticeState,
    journey: JourneyState,
    entries: List<Entry>,
    riskyApps: Set<String>,
    badgeState: BadgeRepository.State,
    badgeInputs: BadgeInputs,
    today: Long,
    onBadges: () -> Unit,
    onLessons: () -> Unit,
) {
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text(stringResource(R.string.journey_title), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(16.dp))
        Hero(stats, badgeInputs, badgeState)
        Spacer(Modifier.height(12.dp))
        StatRow(stats, progress)
        Spacer(Modifier.height(24.dp))
        val index = remember(progress, practice, journey, entries, today) { CalendarIndex(progress, practice, journey, entries, today, ZoneId.systemDefault()) }
        CalendarCard(index, today)
        Spacer(Modifier.height(24.dp))
        BadgesCard(badgeState, badgeInputs, onBadges)
        Spacer(Modifier.height(16.dp))
        LessonsEntryCard(journey, today, onLessons)
        Spacer(Modifier.height(32.dp))
        ChainMapSection(entries)
        Spacer(Modifier.height(32.dp))
        UsageSection(entries, riskyApps, today)
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.journey_hasanat_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
    }
}

// ───────────────────────── hero and stats

@Composable
private fun Hero(stats: JourneyStats, inputs: BadgeInputs, badges: BadgeRepository.State) {
    val c = MaterialTheme.colorScheme
    val next = Badges.nextIn(BadgeCategory.STREAK, inputs, badges.earned.keys)
    val cur = stats.currentStreak
    val prev = Badges.all.filter { it.category == BadgeCategory.STREAK && it.target <= cur }.maxOfOrNull { it.target } ?: 0
    val frac = if (next == null) 1f else ((cur - prev).toFloat() / (next.target - prev)).coerceIn(0f, 1f)
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = c.primaryContainer) {
        Row(Modifier.padding(22.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(116.dp)) {
                    val sw = 11.dp.toPx()
                    drawArc(c.onPrimaryContainer.copy(alpha = 0.14f), 0f, 360f, false, style = Stroke(sw))
                    drawArc(c.primary, -90f, 360f * frac, false, style = Stroke(sw, cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(cur.toArabicDigits(), style = MaterialTheme.typography.displaySmall, color = c.onPrimaryContainer)
                    Text(stringResource(R.string.journey_unit_day), style = MaterialTheme.typography.labelMedium, color = c.onPrimaryContainer)
                }
            }
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                if (cur == 0) {
                    Text(stringResource(R.string.journey_today_zero), style = MaterialTheme.typography.titleMedium, color = c.onPrimaryContainer)
                } else if (next != null) {
                    Text(
                        stringResource(R.string.journey_hero_next, (next.target - cur).toArabicDigits(), stringResource(next.name)),
                        style = MaterialTheme.typography.titleSmall, color = c.onPrimaryContainer,
                    )
                } else {
                    Text(stringResource(R.string.journey_hero_top), style = MaterialTheme.typography.titleSmall, color = c.onPrimaryContainer)
                }
            }
        }
    }
}

@Composable
private fun StatRow(stats: JourneyStats, p: Progress) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MiniStat(stats.bestStreak.toArabicDigits(), stringResource(R.string.journey_stat_best), Modifier.weight(1f))
        MiniStat(stats.totalCleanDays.toArabicDigits(), stringResource(R.string.journey_stat_total), Modifier.weight(1f))
        MiniStat(p.resisted.toArabicDigits(), stringResource(R.string.journey_stat_urge), Modifier.weight(1f))
        MiniStat(p.palms.toInt().toArabicDigits(), stringResource(R.string.journey_stat_palms), Modifier.weight(1f))
    }
}

@Composable
private fun MiniStat(value: String, label: String, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = c.surfaceContainerLow) {
        Column(Modifier.padding(vertical = 14.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleLarge, color = c.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

// ───────────────────────── badges card

@Composable
private fun BadgesCard(state: BadgeRepository.State, inputs: BadgeInputs, onOpen: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val earned = state.earned.entries.mapNotNull { (id, day) -> Badges.byId(id)?.let { it to day } }
        .sortedWith(compareByDescending<Pair<app.awwab.badges.Badge, Long>> { it.second }.thenByDescending { it.first.tier }).take(5)
    val next = Badges.nextIn(BadgeCategory.STREAK, inputs, state.earned.keys)
    Surface(onClick = onOpen, shape = MaterialTheme.shapes.large, color = c.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.badges_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.badges_count, state.earned.size.toArabicDigits(), Badges.all.size.toArabicDigits()), style = MaterialTheme.typography.labelMedium, color = c.secondary)
            }
            Spacer(Modifier.height(14.dp))
            if (earned.isEmpty()) {
                Text(stringResource(R.string.badges_none_yet), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            } else {
                // Five 52dp medals plus gaps need ~300dp, more than the card has on narrow phones,
                // so shrink the medals to whatever width is actually available.
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val gap = 10.dp
                    val medal = minOf(52.dp, (maxWidth - gap * 4) / 5)
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) { earned.forEach { (b, _) -> BadgeMedal(b, true, medal) } }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    next?.let { stringResource(R.string.badge_next_hint, stringResource(it.name)) } ?: "",
                    style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.weight(1f),
                )
                Text(stringResource(R.string.badges_all), style = MaterialTheme.typography.labelLarge, color = c.primary)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = c.primary)
            }
        }
    }
}

// ───────────────────────── calendar

private val FastColor = Color(0xFFC2902F)
private val DuhaColor = Color(0xFF4A90B8)
private val CheckInColor = Color(0xFF8E6BB8)
private val UrgeColor = Color(0xFFE08A97)
private val SlipColor = Color(0xFFB0563F)

private fun dots(m: DayMarks, journeyColor: Color): List<Color> = buildList {
    if (m.fasted) add(FastColor) else if (m.fastPlanned) add(FastColor.copy(alpha = 0.35f))
    if (m.duha) add(DuhaColor)
    if (m.journeyStep != null) add(journeyColor)
    if (m.checkIn) add(CheckInColor)
    if (m.urgesHeld > 0) add(UrgeColor)
}

@Composable
private fun CalendarCard(index: CalendarIndex, today: Long) {
    val c = MaterialTheme.colorScheme
    var monthKey by rememberSaveable { mutableStateOf(YearMonth.from(LocalDate.ofEpochDay(today)).toString()) }
    var selected by rememberSaveable { mutableLongStateOf(today) }
    val month = YearMonth.parse(monthKey)
    val thisMonth = YearMonth.from(LocalDate.ofEpochDay(today))
    val grid = remember(month) { CalendarIndex.monthGrid(month) }
    val letters = stringResource(R.string.cal_week_letters).split('|')
    val cleanInMonth = (1..month.lengthOfMonth()).count { index.marks(month.atDay(it).toEpochDay()).clean }

    Text(stringResource(R.string.cal_title), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(10.dp))
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = c.surfaceContainerLow) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { monthKey = month.minusMonths(1).toString() }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.cal_prev))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        month.month.getDisplayName(TextStyle.FULL_STANDALONE, ARABIC) + " " + month.year.toString().toArabicDigits(),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(stringResource(R.string.cal_month_summary, cleanInMonth.toArabicDigits()), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                }
                IconButton(onClick = { monthKey = month.plusMonths(1).toString() }, enabled = month < thisMonth) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.cal_next))
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                letters.forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant) }
            }
            Spacer(Modifier.height(4.dp))
            grid.forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { date ->
                        if (date == null) Spacer(Modifier.weight(1f).aspectRatio(0.85f))
                        else {
                            val day = date.toEpochDay()
                            val m = index.marks(day)
                            // Join bands only inside a week row (Saturday first, Friday last).
                            val before = m.clean && date.dayOfWeek != DayOfWeek.SATURDAY && index.marks(day - 1).clean
                            val after = m.clean && date.dayOfWeek != DayOfWeek.FRIDAY && index.marks(day + 1).clean
                            DayCell(m, date.dayOfMonth, day == today, day == selected, before, after, Modifier.weight(1f)) { selected = day }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Legend()
            Spacer(Modifier.height(12.dp))
            DayDetail(index.marks(selected))
        }
    }
}

private val StreakMilestones: Set<Int> by lazy { Badges.all.filter { it.category == BadgeCategory.STREAK }.map { it.target }.toSet() }

/**
 * One day. A clean day fills the whole cell, and neighbours in the same week join into one band, so a streak
 * reads as a single ribbon that gets deeper the longer it runs. Days that complete a streak badge turn gold.
 */
@Composable
private fun DayCell(
    m: DayMarks, number: Int, isToday: Boolean, isSelected: Boolean,
    joinBefore: Boolean, joinAfter: Boolean, modifier: Modifier, onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val milestone = m.streakDay in StreakMilestones
    val band = when {
        m.slip -> SlipColor.copy(alpha = 0.22f)
        m.clean -> c.primary.copy(alpha = 0.16f + 0.34f * (minOf(m.streakDay, 40) / 40f))
        else -> Color.Transparent
    }
    val r = 14.dp
    // "Before" is the earlier day, which sits on the right in a right-to-left page: Start corners.
    val shape = RoundedCornerShape(
        topStart = if (joinBefore) 0.dp else r, bottomStart = if (joinBefore) 0.dp else r,
        topEnd = if (joinAfter) 0.dp else r, bottomEnd = if (joinAfter) 0.dp else r,
    )
    Box(modifier.aspectRatio(0.85f).padding(vertical = 2.dp).background(band, shape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        if (isSelected || isToday) Box(Modifier.fillMaxSize().padding(horizontal = if (joinBefore || joinAfter) 1.dp else 0.dp).border(if (isSelected) 2.dp else 1.dp, if (isSelected) c.secondary else c.onSurfaceVariant, RoundedCornerShape(r)))
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(
                Modifier.size(26.dp).then(if (milestone) Modifier.background(c.secondary, CircleShape) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    number.toArabicDigits(), style = MaterialTheme.typography.labelLarge,
                    color = when {
                        milestone -> c.onSecondary
                        m.future -> c.onSurfaceVariant.copy(alpha = 0.45f)
                        m.clean && m.streakDay > 20 -> c.onSurface
                        else -> c.onSurface
                    },
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.height(5.dp)) {
                dots(m, c.primary).take(4).forEach { Box(Modifier.size(5.dp).background(it, CircleShape)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend() {
    val c = MaterialTheme.colorScheme
    val items = listOf(
        c.primary.copy(alpha = 0.5f) to R.string.cal_clean, SlipColor.copy(alpha = 0.6f) to R.string.cal_slip, FastColor to R.string.cal_fast,
        c.secondary to R.string.cal_milestone, DuhaColor to R.string.cal_duha, c.primary to R.string.cal_journey, CheckInColor to R.string.cal_checkin, UrgeColor to R.string.cal_urge,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { (color, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).background(color, CircleShape))
                Spacer(Modifier.width(5.dp))
                Text(stringResource(label), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun DayDetail(m: DayMarks) {
    val c = MaterialTheme.colorScheme
    val date = LocalDate.ofEpochDay(m.day)
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = c.surfaceContainerHigh.copy(alpha = 0.6f)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                date.dayOfWeek.getDisplayName(TextStyle.FULL, ARABIC) + "، " + date.dayOfMonth.toArabicDigits() + " " +
                    date.month.getDisplayName(TextStyle.FULL, ARABIC),
                style = MaterialTheme.typography.titleSmall,
            )
            val lines = buildList<Pair<Color, String>> {
                if (m.clean) add(c.primary to stringResource(R.string.cal_clean))
                if (m.slip) add(SlipColor to stringResource(R.string.cal_slip))
                if (m.fasted) add(FastColor to stringResource(R.string.cal_fast)) else if (m.fastPlanned) add(FastColor.copy(alpha = 0.5f) to stringResource(R.string.cal_fast_planned))
                if (m.duha) add(DuhaColor to stringResource(R.string.cal_duha))
                m.journeyStep?.let { add(c.primary to stringResource(R.string.cal_day_step, it.toArabicDigits())) }
                if (m.checkIn) add(CheckInColor to stringResource(R.string.cal_checkin))
                if (m.urgesHeld > 0) add(UrgeColor to stringResource(R.string.cal_day_urge, m.urgesHeld.toArabicDigits()))
            }
            if (lines.isEmpty()) {
                Text(stringResource(if (m.future) R.string.cal_day_future else R.string.cal_day_empty), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            }
            lines.forEach { (color, text) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).background(color, CircleShape))
                    Spacer(Modifier.width(10.dp))
                    Text(text, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

// ───────────────────────── chain map

@Composable
private fun SectionTitle(title: String, sub: String? = null) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
private fun ChainMapSection(entries: List<Entry>) {
    val c = MaterialTheme.colorScheme
    val zone = ZoneId.systemDefault()
    val hours = remember(entries) { JournalStats.hourHistogram(entries, zone) }
    val triggers = remember(entries) { JournalStats.triggers(entries) }
    val places = remember(entries) { JournalStats.places(entries) }
    val feelings = remember(entries) { JournalStats.feelings(entries) }
    val lead = remember(entries) { JournalStats.averageLeadMinutes(entries) }
    val insights = remember(entries) { InsightEngine.compute(entries, zone) }
    val any = hours.sum() > 0

    SectionTitle(stringResource(R.string.chain_map_title), stringResource(R.string.chain_map_sub))
    if (!any) {
        Card { Text(genderedStringResource(R.string.ins_empty_m, R.string.ins_empty_f), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant) }
        return
    }
    Card {
        Text(stringResource(R.string.chain_hours), style = MaterialTheme.typography.titleSmall)
        val peak = hours.indices.maxByOrNull { hours[it] } ?: 0
        Text(stringResource(R.string.chain_peak, formatMinute(peak * 60)), style = MaterialTheme.typography.labelMedium, color = c.secondary)
        Spacer(Modifier.height(12.dp))
        HourChart(hours)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            // Right to left, like time on an Arabic page: midnight on the right.
            listOf(0, 6, 12, 18).forEach { Text(formatMinute(it * 60), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant) }
        }
    }
    listOf(
        R.string.chain_triggers to triggers.map { stringResource(TRIGGER_LABELS.first { l -> l.first == it.first }.second) to it.second },
        R.string.chain_places to places.map { stringResource(PLACE_LABELS.first { l -> l.first == it.first }.second) to it.second },
        R.string.chain_feelings to feelings.map { stringResource(FEELING_LABELS.first { l -> l.first == it.first }.second) to it.second },
    ).forEach { (title, rows) ->
        if (rows.isEmpty()) return@forEach
        Spacer(Modifier.height(12.dp))
        Card {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(10.dp))
            val max = rows.maxOf { it.second }
            rows.take(5).forEach { (label, n) -> BarRow(label, n, max); Spacer(Modifier.height(8.dp)) }
        }
    }
    if (lead != null) { Spacer(Modifier.height(12.dp)); InsightCard(stringResource(R.string.chain_lead, lead.toArabicDigits())) }
    insights.forEach { Spacer(Modifier.height(12.dp)); InsightCard(insightText(it)) }
}

@Composable
private fun HourChart(hours: IntArray) {
    val c = MaterialTheme.colorScheme
    val max = (hours.maxOrNull() ?: 1).coerceAtLeast(1)
    val low = c.primary.copy(alpha = 0.3f)
    val high = c.secondary
    Canvas(Modifier.fillMaxWidth().height(96.dp)) {
        val slot = size.width / 24f
        val bar = slot * 0.62f
        for (h in 0 until 24) {
            val v = hours[h] / max.toFloat()
            val bh = if (hours[h] == 0) 3.dp.toPx() else (size.height * (0.12f + 0.88f * v))
            // Mirrored: hour 0 at the right edge.
            val x = size.width - (h + 1) * slot + (slot - bar) / 2
            drawRoundRect(if (hours[h] == 0) c.outlineVariant.copy(alpha = 0.5f) else lerp(low, high, v), Offset(x, size.height - bh), Size(bar, bh), CornerRadius(bar / 2))
        }
    }
}

@Composable
private fun BarRow(label: String, count: Int, max: Int) {
    val c = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(96.dp))
        Box(Modifier.weight(1f).height(10.dp).background(c.surfaceContainerHigh, CircleShape)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(count / max.toFloat()).background(c.primary, CircleShape))
        }
        Text(count.toArabicDigits(), style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant, modifier = Modifier.width(34.dp), textAlign = TextAlign.End)
    }
}

@Composable
private fun InsightCard(text: String) {
    val c = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = c.secondaryContainer) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Filled.Lightbulb, null, tint = c.onSecondaryContainer, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Text(text, style = MaterialTheme.typography.bodyLarge, color = c.onSecondaryContainer)
        }
    }
}

@Composable
private fun insightText(i: Insight): String = when (i) {
    is Insight.PeakHours -> genderedStringResource(R.string.ins_peak_m, R.string.ins_peak_f)
        .format(formatMinute(i.fromHour * 60), formatMinute(i.toHour * 60), i.percent.toArabicDigits())
    is Insight.TopPlace -> genderedStringResource(R.string.ins_place_m, R.string.ins_place_f)
        .format(i.percent.toArabicDigits(), stringResource(PLACE_LABELS.first { it.first == i.place }.second))
    is Insight.TopFeeling -> genderedStringResource(R.string.ins_feeling_m, R.string.ins_feeling_f)
        .format(stringResource(FEELING_LABELS.first { it.first == i.feeling }.second), i.percent.toArabicDigits())
    is Insight.TopTrigger -> stringResource(R.string.ins_trigger, stringResource(TRIGGER_LABELS.first { it.first == i.trigger }.second), i.percent.toArabicDigits())
    is Insight.RoutineWorks -> stringResource(R.string.ins_routine, i.passed.toArabicDigits(), i.total.toArabicDigits(), "%.1f".format(i.avgDrop).toArabicDigits())
    is Insight.NightUsage -> stringResource(R.string.ins_night, i.avgMinutes.toArabicDigits())
    is Insight.IntentionHelps -> genderedStringResource(R.string.ins_intention_m, R.string.ins_intention_f)
        .format(i.percentClean.toArabicDigits(), i.percentOther.toArabicDigits())
}

// ───────────────────────── usage

@Composable
private fun UsageSection(entries: List<Entry>, risky: Set<String>, today: Long) {
    val c = MaterialTheme.colorScheme
    SectionTitle(stringResource(R.string.usage_chart_title), stringResource(R.string.usage_chart_sub))
    if (risky.isEmpty()) {
        Card { Text(genderedStringResource(R.string.usage_none_m, R.string.usage_none_f), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant) }
        return
    }
    val week = remember(entries, risky, today) { JournalStats.usageByDay(entries, risky, today, 7) }
    val apps = remember(entries, risky, today) { JournalStats.appsOn(entries, risky, today) }
    val total = week.sumOf { it.minutes }
    Card {
        if (total == 0) {
            Text(stringResource(R.string.usage_quiet), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        } else {
            Text(stringResource(R.string.usage_week_avg, (total / 7).toArabicDigits()), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(12.dp))
            UsageBars(week)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LegendDot(c.primary.copy(alpha = 0.55f), stringResource(R.string.usage_legend_day))
                LegendDot(c.secondary, stringResource(R.string.usage_legend_night))
            }
        }
    }
    if (apps.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        Card {
            Text(stringResource(R.string.usage_today_apps), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(10.dp))
            val maxMs = apps.maxOf { it.ms }.coerceAtLeast(1)
            apps.forEach { a -> AppRow(a, maxMs); Spacer(Modifier.height(10.dp)) }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).background(color, CircleShape))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun UsageBars(week: List<JournalStats.UsageDay>) {
    val c = MaterialTheme.colorScheme
    val max = week.maxOf { it.minutes }.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        // Oldest on the right, today on the left: time runs right to left on an Arabic page.
        week.forEachIndexed { i, d ->
            val isToday = i == week.lastIndex
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                if (d.minutes > 0) Text(d.minutes.toArabicDigits(), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                Spacer(Modifier.height(2.dp))
                val fullH = 84.dp
                val h = if (d.minutes == 0) 3.dp else fullH * (d.minutes / max.toFloat()).coerceAtLeast(0.06f)
                val nightH = if (d.minutes == 0) 0.dp else h * (d.nightMinutes / d.minutes.toFloat())
                Column(Modifier.width(22.dp).height(h).clip(RoundedCornerShape(8.dp)).background(if (d.minutes == 0) c.outlineVariant.copy(alpha = 0.5f) else c.primary.copy(alpha = if (isToday) 0.9f else 0.55f))) {
                    Spacer(Modifier.weight(1f))
                    if (nightH > 0.dp) Box(Modifier.fillMaxWidth().height(nightH).background(c.secondary))
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    LocalDate.ofEpochDay(d.day).dayOfWeek.getDisplayName(TextStyle.NARROW, ARABIC),
                    style = MaterialTheme.typography.labelSmall, color = if (isToday) c.primary else c.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AppRow(a: JournalStats.AppUsage, maxMs: Long) {
    val c = MaterialTheme.colorScheme
    val pm = LocalContext.current.packageManager
    val label = remember(a.pkg) { runCatching { pm.getApplicationLabel(pm.getApplicationInfo(a.pkg, 0)).toString() }.getOrDefault(a.pkg) }
    val icon = remember(a.pkg) { runCatching { pm.getApplicationIcon(a.pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull() }
    val mins = ((a.ms + 59_999) / 60_000).toInt()
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Image(icon, null, Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)))
        else Box(Modifier.size(36.dp).background(c.surfaceContainerHigh, RoundedCornerShape(10.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row {
                Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1)
                Text(stringResource(R.string.usage_min_short, mins.toArabicDigits()), style = MaterialTheme.typography.labelLarge, color = c.primary)
            }
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().height(6.dp).background(c.surfaceContainerHigh, CircleShape)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth((a.ms / maxMs.toFloat()).coerceIn(0.03f, 1f)).background(c.primary.copy(alpha = 0.7f), CircleShape))
            }
            Text(stringResource(R.string.usage_opens, a.opens.toArabicDigits()), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
        }
    }
}
