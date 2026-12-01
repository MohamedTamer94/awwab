package app.awwab.ui.badges

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Nightlight
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.awwab.R
import app.awwab.badges.Badge
import app.awwab.badges.BadgeCategory
import app.awwab.badges.BadgeInputs
import app.awwab.badges.BadgeRepository
import app.awwab.badges.Badges
import app.awwab.ui.components.PrimaryButton
import app.awwab.ui.text.toArabicDigits
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private fun categoryIcon(c: BadgeCategory): ImageVector = when (c) {
    BadgeCategory.STREAK -> Icons.Filled.LocalFireDepartment
    BadgeCategory.DAYS -> Icons.Filled.CalendarMonth
    BadgeCategory.MERCY -> Icons.Filled.Favorite
    BadgeCategory.URGE -> Icons.Filled.Shield
    BadgeCategory.PALMS -> Icons.Filled.Park
    BadgeCategory.JOURNEY -> Icons.Filled.Route
    BadgeCategory.CHECKIN -> Icons.Filled.EditNote
    BadgeCategory.PRACTICE -> Icons.Filled.Nightlight
    BadgeCategory.SETUP -> Icons.Filled.Lock
}

@androidx.annotation.StringRes
private fun categoryName(c: BadgeCategory): Int = when (c) {
    BadgeCategory.STREAK -> R.string.badge_cat_streak
    BadgeCategory.DAYS -> R.string.badge_cat_days
    BadgeCategory.MERCY -> R.string.badge_cat_mercy
    BadgeCategory.URGE -> R.string.badge_cat_urge
    BadgeCategory.PALMS -> R.string.badge_cat_palms
    BadgeCategory.JOURNEY -> R.string.badge_cat_journey
    BadgeCategory.CHECKIN -> R.string.badge_cat_checkin
    BadgeCategory.PRACTICE -> R.string.badge_cat_practice
    BadgeCategory.SETUP -> R.string.badge_cat_setup
}

/** The metal of a medal by tier: bronze, silver, gold, and a jade-and-gold one for the long road. */
private fun metal(tier: Int): Pair<Color, Color> = when (tier) {
    1 -> Color(0xFFE0A877) to Color(0xFF9C6234)
    2 -> Color(0xFFF1F3F5) to Color(0xFF9AA5B1)
    3 -> Color(0xFFFFE08A) to Color(0xFFC2902F)
    else -> Color(0xFF8FE0B4) to Color(0xFF2F7A57)
}

@Composable
fun badgeDesc(b: Badge): String = if (b.numbered) stringResource(b.desc, b.target.toArabicDigits()) else stringResource(b.desc)

/** A round medal. Locked ones are flat and quiet, with a faint icon. */
@Composable
fun BadgeMedal(badge: Badge, earned: Boolean, size: Dp = 72.dp, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val (light, deep) = metal(badge.tier)
    val shape = CircleShape
    Box(
        modifier
            .size(size)
            .then(
                if (earned) Modifier.background(Brush.linearGradient(listOf(light, deep)), shape)
                else Modifier.background(c.surfaceContainerHigh, shape).border(1.dp, c.outlineVariant, shape),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (earned) {
            Box(
                Modifier.size(size * 0.78f).background(Brush.linearGradient(listOf(deep, light)), shape)
                    .border(size * 0.02f, Color.White.copy(alpha = 0.55f), shape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(categoryIcon(badge.category), null, tint = Color.White, modifier = Modifier.size(size * 0.42f))
            }
        } else {
            Icon(categoryIcon(badge.category), null, tint = c.onSurfaceVariant.copy(alpha = 0.35f), modifier = Modifier.size(size * 0.4f))
        }
    }
}

/** The badges page: a count, then every badge by theme. Tap one for what it asks and how far along you are. */
@Composable
fun BadgesContent(state: BadgeRepository.State, inputs: BadgeInputs) {
    val c = MaterialTheme.colorScheme
    val total = Badges.all.size
    val have = state.earned.keys.filter { Badges.byId(it) != null }.toSet()
    var open by remember { mutableStateOf<Badge?>(null) }

    Text(stringResource(R.string.badges_title), style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(16.dp))
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = c.primaryContainer) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(72.dp)) {
                    val sw = 8.dp.toPx()
                    drawArc(c.onPrimaryContainer.copy(alpha = 0.15f), 0f, 360f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
                    drawArc(c.primary, -90f, 360f * have.size / total, false, style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                }
                Text(have.size.toArabicDigits(), style = MaterialTheme.typography.titleLarge, color = c.onPrimaryContainer)
            }
            Spacer(Modifier.size(16.dp))
            Column {
                Text(stringResource(R.string.badges_count, have.size.toArabicDigits(), total.toArabicDigits()), style = MaterialTheme.typography.titleMedium, color = c.onPrimaryContainer)
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.badges_hint), style = MaterialTheme.typography.bodySmall, color = c.onPrimaryContainer)
            }
        }
    }
    BadgeCategory.entries.forEach { cat ->
        val list = Badges.all.filter { it.category == cat }
        if (list.isEmpty()) return@forEach
        Spacer(Modifier.height(24.dp))
        Text(stringResource(categoryName(cat)), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(10.dp))
        list.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                row.forEach { b ->
                    Column(
                        Modifier.weight(1f).clickable { open = b }.padding(horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        BadgeMedal(b, b.id in have)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(b.name), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                            color = if (b.id in have) c.onSurface else c.onSurfaceVariant, maxLines = 2,
                        )
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    open?.let { b -> BadgeDetail(b, b.id in have, inputs) { open = null } }
}

@Composable
private fun BadgeDetail(b: Badge, earned: Boolean, inputs: BadgeInputs, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_close)) } },
        icon = { BadgeMedal(b, earned, 88.dp) },
        title = { Text(stringResource(b.name), textAlign = TextAlign.Center) },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(badgeDesc(b), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(12.dp))
                if (earned) {
                    Text(stringResource(R.string.badges_earned), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                } else {
                    val v = b.value(inputs).coerceIn(0, b.target)
                    if (b.target > 1) {
                        LinearProgressIndicator(progress = { v / b.target.toFloat() }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        Text(stringResource(R.string.badges_progress, v.toArabicDigits(), b.target.toArabicDigits()), style = MaterialTheme.typography.labelMedium)
                    } else {
                        Text(stringResource(R.string.badges_locked), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        },
    )
}

/**
 * The small celebration when badges are newly earned: the medal pops in, confetti falls, a short buzz.
 * [ids] come most important first; the rest are mentioned, then the person taps on to the next.
 */
@Composable
fun BadgeCelebration(ids: List<String>, onSeen: (String) -> Unit, onDone: () -> Unit) {
    val badges = remember(ids) { Badges.byImportance(ids) }
    var index by remember(ids) { mutableStateOf(0) }
    val badge = badges.getOrNull(index)
    if (badge == null) { LaunchedEffect(Unit) { onDone() }; return }
    val haptic = LocalHapticFeedback.current
    val pop = remember(badge.id) { Animatable(0f) }
    val fall = remember(badge.id) { Animatable(0f) }
    LaunchedEffect(badge.id) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    LaunchedEffect(badge.id) { fall.animateTo(1f, tween(2800, easing = LinearEasing)) }
    val c = MaterialTheme.colorScheme
    val (light, _) = metal(badge.tier)

    Dialog(onDismissRequest = {}) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = c.surface) {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        stringResource(if (badges.size > 1 && index == 0) R.string.badge_new_title_many else R.string.badge_new_title),
                        style = MaterialTheme.typography.labelLarge, color = c.secondary,
                    )
                    Spacer(Modifier.height(18.dp))
                    Box(contentAlignment = Alignment.Center) {
                        Box(Modifier.size(150.dp).scale(0.8f + 0.5f * pop.value).graphicsLayer { alpha = 0.35f * pop.value }
                            .background(Brush.radialGradient(listOf(light, Color.Transparent)), CircleShape))
                        BadgeMedal(badge, true, 112.dp, Modifier.scale(pop.value.coerceAtLeast(0.01f)))
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(stringResource(badge.name), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(6.dp))
                    Text(badgeDesc(badge), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
                    if (badges.size - index > 1) {
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.badge_more, (badges.size - index - 1).toArabicDigits()), style = MaterialTheme.typography.labelMedium, color = c.primary)
                    }
                    Spacer(Modifier.height(20.dp))
                    PrimaryButton(stringResource(R.string.badge_celebrate_btn), {
                        onSeen(badge.id)
                        if (index + 1 < badges.size) index++ else onDone()
                    })
                }
            }
            Confetti(fall.value, Modifier.matchParentSizeCompat())
        }
    }
}

private fun Modifier.matchParentSizeCompat(): Modifier = this.fillMaxSize()

private val ConfettiColors = listOf(Color(0xFFF2C94C), Color(0xFF6FCF97), Color(0xFFE8A0A8), Color(0xFF7CC1D6), Color(0xFFB79AE0), Color(0xFFFFFFFF))

/** Paper falling for a couple of seconds. Positions come from the index, so there is no state to keep. */
@Composable
private fun Confetti(t: Float, modifier: Modifier) {
    if (t >= 1f) return
    Canvas(modifier) {
        for (i in 0 until 48) {
            val a = sin(i * 12.9898f) * 43758.547f; val r1 = a - kotlin.math.floor(a)
            val b = sin(i * 78.233f) * 12345.678f; val r2 = b - kotlin.math.floor(b)
            val x0 = size.width * (0.1f + 0.8f * r1)
            val speed = 0.7f + 0.8f * r2
            val y = -20f + (size.height * 1.15f) * (t * speed) // falls from above the card
            val x = x0 + sin((t * 6f + i) * 1.7f) * 24f
            val spin = t * 720f * (if (i % 2 == 0) 1f else -1f)
            val w = 7.dp.toPx(); val h = 11.dp.toPx()
            val rad = spin * PI.toFloat() / 180f
            val dx = cos(rad) * w / 2; val dy = sin(rad) * w / 2
            drawLine(
                ConfettiColors[i % ConfettiColors.size].copy(alpha = (1f - t * 0.6f)),
                androidx.compose.ui.geometry.Offset(x - dx, y - dy), androidx.compose.ui.geometry.Offset(x + dx, y + dy), h * 0.5f,
            )
        }
    }
}
