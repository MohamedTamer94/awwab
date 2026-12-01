package app.awwab.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val DayColors = lightColorScheme(
    primary = Green700,
    onPrimary = Sand50,
    primaryContainer = Green100,
    onPrimaryContainer = Mint900,
    secondary = Gold600,
    onSecondary = Sand50,
    secondaryContainer = Gold100,
    onSecondaryContainer = Gold900,
    tertiary = Green600,
    background = Sand50,
    onBackground = Ink900,
    surface = Sand50,
    onSurface = Ink900,
    surfaceVariant = Sand100,
    onSurfaceVariant = Ink600,
    surfaceContainerLowest = Sand50,
    surfaceContainerLow = Sand100,
    surfaceContainer = Sand100,
    surfaceContainerHigh = Sand200,
    outline = Sand200,
    outlineVariant = Sand200,
    error = Clay600,
)

private val NightColors = darkColorScheme(
    primary = Mint300,
    onPrimary = Mint900,
    primaryContainer = Night600,
    onPrimaryContainer = Moon100,
    secondary = Gold300,
    onSecondary = Gold900,
    secondaryContainer = Gold900,
    onSecondaryContainer = Gold300,
    tertiary = Mint300,
    background = Night900,
    onBackground = Moon100,
    surface = Night900,
    onSurface = Moon100,
    surfaceVariant = Night800,
    onSurfaceVariant = Moon400,
    surfaceContainerLowest = Night900,
    surfaceContainerLow = Night800,
    surfaceContainer = Night800,
    surfaceContainerHigh = Night700,
    outline = Night600,
    outlineVariant = Night700,
    error = Clay300,
)

private val AwwabShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/**
 * Awwab is Arabic-only, so the layout is always right-to-left,
 * even when the phone's system language is English or French.
 */
@Composable
fun AwwabTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = if (darkTheme) NightColors else DayColors,
            typography = AwwabTypography,
            shapes = AwwabShapes,
            content = content,
        )
    }
}
