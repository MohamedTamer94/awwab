package app.awwab.ui.recovery

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.awwab.R
import app.awwab.data.ProgressRepository
import app.awwab.ui.components.QuoteCard
import app.awwab.ui.text.genderedStringResource
import app.awwab.ui.text.toArabicDigits
import app.awwab.ui.theme.AyahStyle
import kotlinx.coroutines.launch

/** Tap-to-count «سبحان الله العظيم وبحمده». Each one is counted (stored as "palms" for history; the garden no longer draws palms). */
@Composable
fun Tasbeeh(totalPalms: Long, progress: ProgressRepository) {
    var session by rememberSaveable { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, spring(), label = "press")

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Title(genderedStringResource(R.string.tasbeeh_title_m, R.string.tasbeeh_title_f))
        QuoteCard(stringResource(R.string.tasbeeh_hadith), stringResource(R.string.tasbeeh_hadith_ref))
        Spacer(Modifier.height(32.dp))
        Surface(
            onClick = {
                session++
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                scope.launch { progress.addPalms(1) }
            },
            interactionSource = source,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(250.dp).scale(scale),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    Text(
                        stringResource(R.string.tasbeeh_phrase),
                        style = AyahStyle.copy(fontSize = 24.sp, lineHeight = 44.sp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        session.toArabicDigits(),
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(
            stringResource(R.string.tasbeeh_total, totalPalms.toInt().toArabicDigits()),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.secondary,
        )
    }
}
