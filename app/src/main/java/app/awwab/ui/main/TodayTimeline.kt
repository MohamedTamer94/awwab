package app.awwab.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.awwab.R
import app.awwab.checkin.intentionText
import app.awwab.journal.CheckInKind
import app.awwab.ui.text.genderedStringResource
import app.awwab.ui.text.toArabicDigits

enum class TodayKind { MORNING, NIGHT, INTENTION, JOURNEY, PRACTICE, SUGGESTION }

/** One thing for today, with the card that shows it. Each kind draws its own kind of card. */
class TodayItem(val kind: TodayKind, val content: @Composable () -> Unit)

private data class Node(val icon: ImageVector, val bg: Color, val fg: Color)

@Composable
private fun node(kind: TodayKind): Node {
    val c = MaterialTheme.colorScheme
    return when (kind) {
        TodayKind.MORNING -> Node(Icons.Filled.WbSunny, Color(0xFFF3E6CC), Color(0xFFB8893B))
        TodayKind.NIGHT -> Node(Icons.Filled.Bedtime, Color(0xFF2C4053), Color(0xFFE9E4D8))
        TodayKind.INTENTION -> Node(Icons.Filled.Flag, c.secondaryContainer, c.onSecondaryContainer)
        TodayKind.JOURNEY -> Node(Icons.Filled.Route, c.primaryContainer, c.onPrimaryContainer)
        TodayKind.PRACTICE -> Node(app.awwab.ui.components.AwwabIcons.PrayerRug, c.tertiaryContainer, c.onTertiaryContainer)
        TodayKind.SUGGESTION -> Node(Icons.Filled.Lightbulb, c.surfaceContainerHigh, c.secondary)
    }
}

/**
 * Today's things on one rail, so they read as one flow rather than a stack of boxes: a node for each
 * (sun, moon, path, prayer, idea) joined by a thin line, with a differently shaped card beside it.
 */
@Composable
fun TodayTimeline(items: List<TodayItem>) {
    if (items.isEmpty()) return
    val c = MaterialTheme.colorScheme
    Text(stringResource(R.string.home_today), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 10.dp))
    items.forEachIndexed { i, item ->
        val last = i == items.lastIndex
        val n = node(item.kind)
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Column(Modifier.width(38.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(34.dp).background(n.bg, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(n.icon, null, tint = n.fg, modifier = Modifier.size(18.dp))
                }
                if (!last) Box(Modifier.weight(1f).width(2.dp).padding(vertical = 3.dp).background(c.outlineVariant, RoundedCornerShape(1.dp)))
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f).padding(bottom = if (last) 0.dp else 14.dp)) { item.content() }
        }
    }
}

/**
 * The check-in prompt as a soft banner (a sunrise for the morning, a night sky for the evening) or,
 * once the intention is set, a quiet quote with an accent bar. No box around any of them.
 */
@Composable
fun CheckInBanner(state: HomeCheckIn, onCheckIn: (CheckInKind) -> Unit) {
    val c = MaterialTheme.colorScheme
    when (state) {
        HomeCheckIn.None -> Unit
        HomeCheckIn.MorningDue, HomeCheckIn.NightDue -> {
            val morning = state == HomeCheckIn.MorningDue
            val brush = if (morning) Brush.horizontalGradient(listOf(Color(0xFFF7E3B0), Color(0xFFF7F0DA)))
            else Brush.horizontalGradient(listOf(Color(0xFF1E3347), Color(0xFF2C4053)))
            val fg = if (morning) Color(0xFF3A2E12) else Color(0xFFE9E4D8)
            val text = if (morning) genderedStringResource(R.string.ci_card_morning_m, R.string.ci_card_morning_f) else stringResource(R.string.ci_card_night)
            val shape = RoundedCornerShape(50)
            Row(
                Modifier.fillMaxWidth().background(brush, shape).clickable { onCheckIn(if (morning) CheckInKind.MORNING else CheckInKind.NIGHT) }
                    .padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text, style = MaterialTheme.typography.titleSmall, color = fg, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = fg)
            }
        }
        is HomeCheckIn.Intention -> Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(c.secondary, RoundedCornerShape(2.dp)))
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.ci_card_intention, intentionText(state.stored)), style = MaterialTheme.typography.titleSmall, color = c.onSurface, modifier = Modifier.padding(vertical = 4.dp))
        }
    }
}

/** The garden in four numbers as one strip, with the tasbeeh as its last line, instead of five separate boxes. */
@Composable
fun StatsStrip(
    days: Int, tasbeeh: Long, flowers: Int, badges: Int,
    onTasbeeh: () -> Unit, onBadges: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = c.surfaceContainerLow) {
        Column {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                Cell(days.toArabicDigits(), stringResource(R.string.home_stat_days), Modifier.weight(1f), null)
                Divider()
                Cell(tasbeeh.toInt().toArabicDigits(), stringResource(R.string.home_stat_palms), Modifier.weight(1f), onTasbeeh)
                Divider()
                Cell(flowers.toArabicDigits(), stringResource(R.string.home_stat_flowers), Modifier.weight(1f), null)
                Divider()
                Cell(badges.toArabicDigits(), stringResource(R.string.home_stat_badges), Modifier.weight(1f), onBadges, accent = true)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.outlineVariant.copy(alpha = 0.6f)))
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onTasbeeh).padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(genderedStringResource(R.string.garden_tasbeeh_m, R.string.garden_tasbeeh_f), style = MaterialTheme.typography.labelLarge, color = c.primary)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = c.primary)
            }
        }
    }
}

@Composable
private fun Divider() {
    Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 14.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)))
}

@Composable
private fun Cell(value: String, label: String, modifier: Modifier, onClick: (() -> Unit)?, accent: Boolean = false) {
    val c = MaterialTheme.colorScheme
    Column(
        modifier.then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = if (accent) c.secondary else c.primary)
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
    }
}
