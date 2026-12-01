package app.awwab.ui.text

private const val ARABIC_INDIC_ZERO = '٠'

/** Converts Western digits to Arabic-Indic digits (48 → ٤٨), as most users in Egypt read them. */
fun String.toArabicDigits(): String = buildString(length) {
    for (c in this@toArabicDigits) append(if (c in '0'..'9') ARABIC_INDIC_ZERO + (c - '0') else c)
}

fun Int.toArabicDigits(): String = toString().toArabicDigits()
