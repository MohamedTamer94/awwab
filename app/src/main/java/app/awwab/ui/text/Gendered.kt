package app.awwab.ui.text

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.stringResource
import app.awwab.data.Gender

/** The user's chosen form of address, provided once at the root of the UI. */
val LocalGender = staticCompositionLocalOf { Gender.MALE }

/** Picks the masculine or feminine half of a string pair (NAME_m / NAME_f). */
@Composable
fun genderedStringResource(@StringRes male: Int, @StringRes female: Int): String =
    stringResource(if (LocalGender.current == Gender.FEMALE) female else male)
