package app.awwab.ui.garden

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.awwab.R
import app.awwab.ui.text.toArabicDigits

/**
 * The garden on its own page: a wide scene to look across by dragging sideways, with the stage and what it
 * will become next, and (when asked) what each part of the garden stands for.
 */
@Composable
fun GardenPage(scene: GardenScene, onClose: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    val width = LocalConfiguration.current.screenWidthDp.dp * 1.8f
    var details by remember { mutableStateOf(false) }
    // One tap on the garden hides the card so nothing covers the flowers and the path; another brings it back.
    var cardShown by remember { mutableStateOf(true) }
    // Start in the middle, where the main tree is.
    LaunchedEffect(scroll.maxValue) { if (scroll.maxValue > 0) scroll.scrollTo(scroll.maxValue / 2) }

    Box(Modifier.fillMaxSize().background(Color(0xFF0F1A24))) {
        Row(
            Modifier.fillMaxSize()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { cardShown = !cardShown }
                .horizontalScroll(scroll),
        ) {
            GardenCanvas(scene, Modifier.width(width).fillMaxHeight())
        }
        IconButton(
            onClick = onClose,
            modifier = Modifier.statusBarsPadding().padding(8.dp).align(Alignment.TopEnd).size(44.dp).background(Color(0x66000000), CircleShape),
        ) { Icon(Icons.Outlined.Close, stringResource(R.string.action_close), tint = Color.White) }

        AnimatedVisibility(
            visible = cardShown,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
        Surface(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp),
            shape = MaterialTheme.shapes.extraLarge, color = c.surface.copy(alpha = 0.94f),
        ) {
            Column(Modifier.padding(18.dp).heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.gp_title), style = MaterialTheme.typography.labelMedium, color = c.secondary)
                        Text(stringResource(GardenStage.nameFor(scene.cleanDays)), style = MaterialTheme.typography.titleLarge)
                        val next = GardenStage.nextMilestone(scene.cleanDays)
                        Text(
                            if (scene.rain) stringResource(R.string.garden_rain_note)
                            else stringResource(R.string.garden_next, stringResource(GardenStage.nameFor(next)), (next - scene.cleanDays).toArabicDigits()),
                            style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { details = !details }) { Text(stringResource(if (details) R.string.gp_hide else R.string.gp_show)) }
                }
                if (details) {
                    Spacer(Modifier.height(10.dp))
                    Legend(stringResource(R.string.gp_l_tree, scene.cleanDays.toArabicDigits()))
                    Legend(stringResource(R.string.gp_l_flowers, scene.flowers.toArabicDigits()))
                    Legend(stringResource(R.string.gp_l_lanterns, scene.fasts.toArabicDigits()))
                    Legend(stringResource(R.string.gp_l_stones, scene.lessons.toArabicDigits()))
                    Legend(stringResource(R.string.gp_l_rays, scene.duhaDays.toArabicDigits()))
                    Legend(stringResource(R.string.gp_l_rain))
                    Legend(stringResource(R.string.gp_l_clock))
                    Spacer(Modifier.height(14.dp))
                    Text(stringResource(R.string.gp_milestones), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    GardenStage.milestones.forEach { m ->
                        val reached = scene.cleanDays >= m
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                stringResource(GardenStage.nameFor(m)), style = MaterialTheme.typography.bodyMedium,
                                color = if (reached) c.onSurface else c.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                            Text(
                                stringResource(R.string.gp_days, m.toArabicDigits()), style = MaterialTheme.typography.labelMedium,
                                color = if (reached) c.primary else c.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun Legend(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 3.dp))
}
