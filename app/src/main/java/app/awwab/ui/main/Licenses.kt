package app.awwab.ui.main

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.awwab.R

/**
 * Everything Awwab ships or downloads that someone else made, with its licence.
 * The APK is often shared on its own, without the README, so the notices have to travel inside it.
 * Full licence texts live in assets/licenses/. Keep this list in step with the README licence section.
 */
private enum class Licence(val label: String, val file: String) {
    GPL3("GPL-3.0", "GPL-3.0.txt"),
    LGPL3("LGPL-3.0", "LGPL-3.0.txt"),
    MPL2("MPL-2.0", "MPL-2.0.txt"),
    APACHE2("Apache-2.0", "Apache-2.0.txt"),
    MIT("MIT", "MIT.txt"),
    BSD3("BSD-3-Clause", "BSD-3-Clause.txt"),
    OFL("OFL-1.1", "OFL-1.1.txt"),
    CCBY("CC BY", "CC-BY.txt"),
}

private class Component(val name: String, val holder: String, val licences: List<Licence>)

private class Group(@StringRes val title: Int, val items: List<Component>)

private fun c(name: String, holder: String, vararg l: Licence) = Component(name, holder, l.toList())

private val GROUPS = listOf(
    Group(R.string.lic_group_app, listOf(
        c("Awwab", "Awwab contributors", Licence.GPL3),
    )),
    Group(R.string.lic_group_browser, listOf(
        c("GeckoView", "Mozilla Foundation and contributors", Licence.MPL2),
        c("uBlock Origin", "Raymond Hill and contributors", Licence.GPL3),
        c("Music Filter (parts adapted)", "© 2026 Rinat Kirimov", Licence.APACHE2),
        c("ONNX Runtime", "© Microsoft Corporation", Licence.MIT),
        c("DPDFNet models (downloaded on first use)", "© Ceva, Inc.", Licence.APACHE2),
    )),
    Group(R.string.lic_group_images, listOf(
        c("LiteRT", "© Google LLC", Licence.APACHE2),
        c("nsfw_model (MobileNetV2)", "© Gant Laborde", Licence.MIT),
        c("EfficientDet-Lite0", "© The TensorFlow Authors", Licence.APACHE2),
        c("MediaPipe BlazeFace", "© Google LLC", Licence.APACHE2),
        c("gender_age model", "Awwab contributors", Licence.GPL3),
        c("FairFace, Open Images (training data, not shipped)", "Kärkkäinen and Joo; Google", Licence.CCBY),
    )),
    Group(R.string.lic_group_protection, listOf(
        c("HaGeZi DNS blocklists", "© Gerd Hagezi", Licence.GPL3),
        c("libadb-android", "© Muntashir Akon; parts © Cameron Gutman, Sam Palmer", Licence.GPL3, Licence.APACHE2, Licence.BSD3),
        c("spake2-java", "© Muntashir Akon; includes BoringSSL code", Licence.LGPL3),
    )),
    Group(R.string.lic_group_content, listOf(
        c("Tanzil Quran Text", "© Tanzil Project, tanzil.net", Licence.CCBY),
        c("IBM Plex Sans Arabic", "© IBM Corp.", Licence.OFL),
        c("Amiri Quran", "© The Amiri Project Authors", Licence.OFL),
    )),
    Group(R.string.lic_group_libraries, listOf(
        c("AndroidX, Jetpack Compose, Material 3", "© The Android Open Source Project", Licence.APACHE2),
        c("Kotlin, kotlinx.coroutines", "© JetBrains s.r.o. and contributors", Licence.APACHE2),
    )),
)

@Composable
fun LicensesContent() {
    var open by rememberSaveable { mutableStateOf<Licence?>(null) }

    Text(stringResource(R.string.lic_title), style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.lic_intro), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(16.dp))

    for (group in GROUPS) {
        Text(
            stringResource(group.title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
        )
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth()) {
                // Names, holders and licence names are Latin proper nouns: laid out left to right so they read correctly.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    for (item in group.items) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Text(item.name, style = MaterialTheme.typography.titleSmall)
                            Text(item.holder, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            androidx.compose.foundation.layout.Row {
                                for (l in item.licences) {
                                    Text(
                                        l.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.clickable { open = l }.padding(end = 12.dp, top = 4.dp, bottom = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }

    Text(stringResource(R.string.lic_recitation), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.lic_trademarks), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

    open?.let { l -> LicenceDialog(l) { open = null } }
}

@Composable
private fun LicenceDialog(licence: Licence, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val text = remember(licence) {
        runCatching { ctx.assets.open("licenses/${licence.file}").bufferedReader().use { it.readText() } }.getOrDefault("")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(licence.label) },
        text = {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}
