package app.awwab.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.awwab.R

/** Interface font: IBM Plex Sans Arabic (SIL Open Font License). */
val PlexArabic = FontFamily(
    Font(R.font.ibm_plex_sans_arabic_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_sans_arabic_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_sans_arabic_semibold, FontWeight.SemiBold),
    Font(R.font.ibm_plex_sans_arabic_bold, FontWeight.Bold),
)

/** Quran text only: Amiri Quran (SIL Open Font License). */
val AmiriQuran = FontFamily(Font(R.font.amiri_quran, FontWeight.Normal))

private fun plex(size: Int, weight: FontWeight, line: Int) = TextStyle(
    fontFamily = PlexArabic,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
)

val AwwabTypography = Typography(
    displaySmall = plex(34, FontWeight.Bold, 48),
    headlineLarge = plex(30, FontWeight.Bold, 44),
    headlineMedium = plex(26, FontWeight.SemiBold, 38),
    headlineSmall = plex(22, FontWeight.SemiBold, 34),
    titleLarge = plex(20, FontWeight.SemiBold, 30),
    titleMedium = plex(17, FontWeight.Medium, 26),
    titleSmall = plex(15, FontWeight.Medium, 22),
    bodyLarge = plex(17, FontWeight.Normal, 28),
    bodyMedium = plex(15, FontWeight.Normal, 25),
    bodySmall = plex(13, FontWeight.Normal, 21),
    labelLarge = plex(16, FontWeight.SemiBold, 22),
    labelMedium = plex(14, FontWeight.Medium, 20),
    labelSmall = plex(12, FontWeight.Medium, 18),
)

/** Ayat get generous size and line height so diacritics never collide. */
val AyahStyle = TextStyle(
    fontFamily = AmiriQuran,
    fontSize = 26.sp,
    lineHeight = 52.sp,
)
