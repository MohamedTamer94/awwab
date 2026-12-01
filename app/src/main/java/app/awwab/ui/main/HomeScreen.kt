package app.awwab.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.awwab.R
import app.awwab.checkin.intentionText
import app.awwab.journal.CheckInKind
import app.awwab.data.JourneyStats
import app.awwab.ui.garden.GardenCanvas
import app.awwab.ui.garden.GardenScene
import app.awwab.ui.garden.GardenStage
import androidx.compose.material3.FilledTonalButton
import app.awwab.ui.protection.rememberProtectionChecks
import app.awwab.ui.text.genderedStringResource
import app.awwab.ui.text.toArabicDigits

@Composable
fun HomeScreen(
    stats: JourneyStats,
    scene: GardenScene,
    resisted: Int,
    palms: Long,
    badgeCount: Int,
    onGarden: () -> Unit,
    onUrge: () -> Unit,
    onSlipped: () -> Unit,
    onProtection: () -> Unit,
    onTasbeeh: () -> Unit,
    onBadges: () -> Unit,
    checkIn: HomeCheckIn = HomeCheckIn.None,
    onCheckIn: (CheckInKind) -> Unit = {},
    /** Today's other things (journey step, practice, suggestion), in order. The check-in is added first here. */
    items: List<TodayItem> = emptyList(),
) {
    val checks = rememberProtectionChecks()
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize()) {
        // Everything scrolls, so stacked cards can never squeeze the garden: it keeps its own proportions.
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp, bottom = 168.dp),
        ) {
            GardenHero(
                stats, scene, onGarden,
                protected = checks.isProtected,
                partial = checks.vpnRunning || checks.guardEnabled || checks.adminActive,
                onProtection = onProtection,
            )
            Spacer(Modifier.height(12.dp))
            StatsStrip(stats.totalCleanDays, palms, resisted, badgeCount, onTasbeeh, onBadges)
            Spacer(Modifier.height(24.dp))
            val checkInItem = when (checkIn) {
                HomeCheckIn.None -> null
                HomeCheckIn.MorningDue -> TodayItem(TodayKind.MORNING) { CheckInBanner(checkIn, onCheckIn) }
                HomeCheckIn.NightDue -> TodayItem(TodayKind.NIGHT) { CheckInBanner(checkIn, onCheckIn) }
                is HomeCheckIn.Intention -> TodayItem(TodayKind.INTENTION) { CheckInBanner(checkIn, onCheckIn) }
            }
            TodayTimeline(listOfNotNull(checkInItem) + items)
        }
        // The urge button never scrolls away: it is the one thing that must always be a tap away.
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, colors.background, colors.background), endY = 120f))
                .padding(horizontal = 20.dp)
                .padding(top = 24.dp, bottom = 4.dp),
        ) {
            Button(
                onClick = onUrge,
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                shape = MaterialTheme.shapes.large,
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
            ) {
                Text(stringResource(R.string.urge_button), style = MaterialTheme.typography.titleMedium)
            }
            TextButton(onClick = onSlipped, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(stringResource(R.string.slipped_link), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
        }
    }
}

/** The garden as a picture, with the day and the protection status laid over it. */
@Composable
private fun GardenHero(stats: JourneyStats, scene: GardenScene, onGarden: () -> Unit, protected: Boolean, partial: Boolean, onProtection: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    val chipBg = if (dark) Color(0x990F1A24) else Color(0xB3FFFFFF)
    val chipFg = if (dark) Color(0xFFE9E4D8) else Color(0xFF1E2A24)
    Surface(onClick = onGarden, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerLow) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.95f)) {
            GardenCanvas(scene, Modifier.fillMaxSize())
            // Top: the streak on one side, protection on the other.
            Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                Surface(shape = CircleShape, color = chipBg) {
                    Text(
                        if (stats.currentStreak > 0) stringResource(R.string.home_streak_day, stats.currentStreak.toArabicDigits())
                        else stringResource(R.string.journey_today_zero),
                        style = MaterialTheme.typography.titleSmall, color = chipFg,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
                ShieldChip(protected, partial, chipBg, chipFg, onProtection)
            }
            // Bottom: what the garden is now, and how far the next change is.
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(shape = MaterialTheme.shapes.large, color = chipBg) {
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(GardenStage.nameFor(stats.totalCleanDays)), style = MaterialTheme.typography.titleMedium, color = chipFg)
                        val next = GardenStage.nextMilestone(stats.totalCleanDays)
                        Text(
                            if (scene.rain) stringResource(R.string.garden_rain_note)
                            else stringResource(R.string.garden_next, stringResource(GardenStage.nameFor(next)), (next - stats.totalCleanDays).toArabicDigits()),
                            style = MaterialTheme.typography.labelSmall, color = chipFg.copy(alpha = 0.75f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShieldChip(protected: Boolean, partial: Boolean, bg: Color, fg: Color, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = onClick, shape = CircleShape, color = bg) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).background(if (protected) colors.primary else colors.secondary, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(when { protected -> R.string.shield_on; partial -> R.string.shield_partial; else -> R.string.shield_off }),
                style = MaterialTheme.typography.labelLarge, color = fg,
            )
        }
    }
}

/** What the check-in card on Home shows right now. */
sealed interface HomeCheckIn {
    data object None : HomeCheckIn
    data object MorningDue : HomeCheckIn
    data object NightDue : HomeCheckIn
    data class Intention(val stored: String) : HomeCheckIn
}
