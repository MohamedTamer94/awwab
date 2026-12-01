package app.awwab.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Icons Material does not have. Salah is shown only with a sign that belongs to it, never with a
 * yoga or meditation figure (Material's SelfImprovement and the like).
 */
object AwwabIcons {
    /** A prayer rug (sajjada) with its mihrab arch and fringes. For salah and acts of worship. */
    val PrayerRug: ImageVector by lazy {
        ImageVector.Builder("PrayerRug", 24.dp, 24.dp, 24f, 24f).path(
            fill = SolidColor(Color.Black),
            pathFillType = PathFillType.EvenOdd,
        ) {
            // The rug.
            moveTo(6f, 3f); horizontalLineTo(18f)
            arcTo(1f, 1f, 0f, false, true, 19f, 4f); verticalLineTo(20f)
            arcTo(1f, 1f, 0f, false, true, 18f, 21f); horizontalLineTo(6f)
            arcTo(1f, 1f, 0f, false, true, 5f, 20f); verticalLineTo(4f)
            arcTo(1f, 1f, 0f, false, true, 6f, 3f); close()
            // The pointed mihrab arch, cut out of it.
            moveTo(8f, 18.5f); verticalLineTo(11.5f)
            curveTo(8f, 9.3f, 9.8f, 7.8f, 12f, 6.3f)
            curveTo(14.2f, 7.8f, 16f, 9.3f, 16f, 11.5f)
            verticalLineTo(18.5f); close()
            // Fringes at both ends.
            listOf(7f, 10f, 13f, 16f).forEach { x ->
                moveTo(x, 0.75f); horizontalLineToRelative(1f); verticalLineTo(3f); horizontalLineToRelative(-1f); close()
                moveTo(x, 21f); horizontalLineToRelative(1f); verticalLineTo(23.25f); horizontalLineToRelative(-1f); close()
            }
        }.build()
    }
}
