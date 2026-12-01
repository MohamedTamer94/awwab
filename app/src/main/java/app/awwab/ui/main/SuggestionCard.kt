package app.awwab.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.awwab.R
import app.awwab.suggest.Suggestion

/** One thing the person may not know the app can do, with a way to open it or to put it off for a week. */
@Composable
fun SuggestionCard(s: Suggestion, onOpen: () -> Unit, onLater: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val dash = c.secondary.copy(alpha = 0.6f)
    Box(
        Modifier.fillMaxWidth().drawBehind {
            drawRoundRect(dash, cornerRadius = CornerRadius(22.dp.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 12f))))
        },
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.sg_label), style = MaterialTheme.typography.labelMedium, color = c.secondary)
            }
            Spacer(Modifier.height(6.dp))
            Text(stringResource(s.title), style = MaterialTheme.typography.titleMedium, color = c.onSurface)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(s.body), style = MaterialTheme.typography.bodyMedium, color = c.onSurface)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = onOpen) { Text(stringResource(s.action)) }
                TextButton(onClick = onLater) { Text(stringResource(R.string.sg_later), color = c.onSurface) }
            }
        }
    }
}
