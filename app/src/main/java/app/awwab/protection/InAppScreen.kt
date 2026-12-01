package app.awwab.protection

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.Woman
import androidx.compose.material.icons.filled.Man
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.awwab.R
import app.awwab.sleep.SUGGESTED_RISKY
import app.awwab.ui.text.toArabicDigits
import kotlinx.coroutines.launch


/** Apps that are entirely short video; suggested first for full blocking. */
private val SUGGESTED_BLOCK = setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.snapchat.android", "com.lemon.lvoverseas")

/** Shared state for the protection pages: the settings, and on/off that respects the 24-hour wait. */
internal class InApp(val repo: InAppRepository, val state: InAppState, val scope: kotlinx.coroutines.CoroutineScope, val clock: DeviceClock) {
    fun toggle(key: String, on: Boolean) = scope.launch {
        if (on) repo.enable(key) else repo.requestDisable(key, clock.bootCount(), clock.elapsedMs())
    }
    fun cancel(key: String) = scope.launch { repo.cancel(key) }
}

@Composable
internal fun rememberInApp(repo: InAppRepository): InApp {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clock = remember { DeviceClock(context) }
    val state by repo.state.collectAsState(initial = InAppState())
    LaunchedEffect(Unit) { repo.checkpoint(clock.bootCount(), clock.elapsedMs()) }
    return InApp(repo, state, scope, clock)
}

@Composable
private fun PageHeader(title: Int, body: Int) {
    Text(stringResource(title), style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(4.dp))
    Text(stringResource(body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.inapp_rule), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
}

/** The level picker at the top of the protection settings: Basic / Recommended / Strict (or "custom"). */
@Composable
fun ProtectionLevelPicker(repo: InAppRepository) {
    val a = rememberInApp(repo)
    val current = ProtectionLevels.current(a.state)
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            listOf(
                ProtectionLevels.BASIC to R.string.level_basic,
                ProtectionLevels.RECOMMENDED to R.string.level_recommended,
                ProtectionLevels.STRICT to R.string.level_strict,
            ).forEach { (level, label) ->
                val on = current == level
                Surface(
                    onClick = { a.scope.launch { ProtectionLevels.apply(repo, level, a.clock.bootCount(), a.clock.elapsedMs(), a.state) } },
                    modifier = Modifier.weight(1f).height(56.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = if (on) c.primaryContainer else c.surfaceContainerHigh,
                    border = androidx.compose.foundation.BorderStroke(if (on) 2.dp else 1.dp, if (on) c.primary else c.outlineVariant),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(stringResource(label), style = MaterialTheme.typography.titleSmall, color = if (on) c.onPrimaryContainer else c.onSurface)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(when (current) {
                ProtectionLevels.BASIC -> R.string.level_basic_body
                ProtectionLevels.RECOMMENDED -> R.string.level_recommended_body
                ProtectionLevels.STRICT -> R.string.level_strict_body
                else -> R.string.level_custom_body
            }),
            style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
        )
        if (a.state.pending.isNotEmpty()) {
            Text(stringResource(R.string.level_pending), style = MaterialTheme.typography.labelSmall, color = c.secondary)
        }
    }
}

/** Browser and images: other browsers, explicit images, people blurring (where, whom), how hard revealing is. */
@Composable
fun BrowserProtectionContent(repo: InAppRepository) {
    val a = rememberInApp(repo)
    val st = a.state
    PageHeader(R.string.prot_browser_title, R.string.inapp_browser_body)
    Card {
        Toggle(stringResource(R.string.inapp_other_browsers), stringResource(R.string.inapp_other_browsers_body), st.otherBrowsers, st.pending[InAppRepository.BROWSERS],
            onToggle = { a.toggle(InAppRepository.BROWSERS, it) }, onCancel = { a.cancel(InAppRepository.BROWSERS) })
        Toggle(stringResource(R.string.inapp_images), stringResource(R.string.inapp_images_body), st.images, st.pending[InAppRepository.IMAGES],
            onToggle = { a.toggle(InAppRepository.IMAGES, it) }, onCancel = { a.cancel(InAppRepository.IMAGES) })
    }
    Spacer(Modifier.height(20.dp))
    Text(stringResource(R.string.inapp_people), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Text(app.awwab.ui.text.genderedStringResource(R.string.inapp_people_body_m, R.string.inapp_people_body_f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Card {
        MediaPicker(
            current = if (st.people) st.peopleMedia else "none",
            pending = st.pending.entries.firstOrNull { it.key.startsWith("media=") || it.key == InAppRepository.PEOPLE },
            onPick = { a.scope.launch { repo.setPeopleMedia(it, a.clock.bootCount(), a.clock.elapsedMs()) } },
            onCancel = { k -> a.cancel(k) },
        )
        if (st.people) {
            PeopleTargetPicker(st.peopleTarget) { a.scope.launch { repo.setPeopleTarget(it) } }
            RevealPicker(st.reveal, st.pending.entries.firstOrNull { it.key.startsWith("reveal=") },
                onPick = { a.scope.launch { repo.setReveal(it, a.clock.bootCount(), a.clock.elapsedMs()) } },
                onCancel = { k -> a.cancel(k) })
        }
    }
}

/** Inside other apps: blocking words typed or searched, YouTube Shorts, Instagram Reels. */
@Composable
fun InsideAppsContent(repo: InAppRepository) {
    val a = rememberInApp(repo)
    val st = a.state
    PageHeader(R.string.prot_inside_title, R.string.inapp_body)
    Card {
        Toggle(stringResource(R.string.inapp_keywords), stringResource(R.string.inapp_keywords_body), st.keywords, st.pending[InAppRepository.KEYWORDS],
            onToggle = { a.toggle(InAppRepository.KEYWORDS, it) }, onCancel = { a.cancel(InAppRepository.KEYWORDS) })
        Toggle(stringResource(R.string.inapp_shorts), stringResource(R.string.inapp_shorts_body), st.shorts, st.pending[InAppRepository.SHORTS],
            onToggle = { a.toggle(InAppRepository.SHORTS, it) }, onCancel = { a.cancel(InAppRepository.SHORTS) })
        Toggle(stringResource(R.string.inapp_reels), stringResource(R.string.inapp_reels_body), st.reels, st.pending[InAppRepository.REELS],
            onToggle = { a.toggle(InAppRepository.REELS, it) }, onCancel = { a.cancel(InAppRepository.REELS) })
    }
}

/** Blocked apps: social media through Awwab's browser (short, first), then every installed app with a switch. */
@Composable
fun BlockedAppsContent(repo: InAppRepository) {
    val a = rememberInApp(repo)
    val st = a.state
    val loaded by app.awwab.ui.components.rememberLauncherApps()
    val apps = remember(loaded) { loaded?.sortedWith(compareBy<app.awwab.ui.components.LauncherApp> { it.pkg !in SUGGESTED_BLOCK && it.pkg !in SUGGESTED_RISKY }.thenBy { it.label }) }
    PageHeader(R.string.prot_apps_title, R.string.inapp_apps_body)
    WebAppsSection()
    Spacer(Modifier.height(20.dp))
    Text(stringResource(R.string.inapp_apps), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Card {
        if (apps == null) app.awwab.ui.components.AppsLoading()
        apps?.forEach { app ->
            val key = InAppRepository.appKey(app.pkg)
            val blocked = app.pkg in st.blockedApps
            val pending = st.pending[key]
            Row(
                Modifier.fillMaxWidth().clickable { a.toggle(key, !blocked || pending != null) }.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                app.icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(32.dp)) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(app.label, style = MaterialTheme.typography.bodyLarge)
                    if (pending != null) PendingLine(pending)
                }
                Switch(checked = blocked && pending == null, onCheckedChange = { a.toggle(key, it) })
            }
        }
    }
}

/** Apps outside the protection (banks, Nafath): their own page, the full list right away. */
@Composable
fun VpnBypassContent() {
    val loaded by app.awwab.ui.components.rememberLauncherApps()
    VpnBypassSection(loaded, startOpen = true)
}

/** "Use Facebook through Awwab": a home-screen icon that opens the site in Awwab's browser, and the app blocked. */
@Composable
private fun WebAppsSection() {
    val context = LocalContext.current
    Spacer(Modifier.height(20.dp))
    Text(stringResource(R.string.webapps_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Text(stringResource(R.string.webapps_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    // Asking to pin only opens the launcher's dialog: check what is really on the home screen, on every return
    // to this screen and for a few seconds after asking (some launchers add it without leaving the app).
    var pinned by remember { androidx.compose.runtime.mutableStateOf(WebApps.pinnedIds(context)) }
    var asked by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        pinned = WebApps.pinnedIds(context)
        onPauseOrDispose { }
    }
    LaunchedEffect(asked) {
        if (asked == 0) return@LaunchedEffect
        repeat(10) { kotlinx.coroutines.delay(1_000); pinned = WebApps.pinnedIds(context) }
    }
    Card {
        WebApps.ALL.forEach { a ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(a.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                if (a.id in pinned) {
                    Text(
                        stringResource(R.string.webapps_added), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                } else TextButton(onClick = {
                    if (WebApps.pin(context, a)) asked++
                    else android.widget.Toast.makeText(context, R.string.webapps_unsupported, android.widget.Toast.LENGTH_LONG).show()
                }) { Text(stringResource(R.string.webapps_use)) }
            }
        }
    }
}

/** Banking and government apps that refuse to work while a VPN is on: the user lets them run outside it. */
@Composable
private fun VpnBypassSection(loaded: List<app.awwab.ui.components.LauncherApp>?, startOpen: Boolean = false) {
    val context = LocalContext.current
    var open by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(startOpen) }
    var chosen by remember { androidx.compose.runtime.mutableStateOf(VpnBypass.apps(context)) }
    val eligible = remember(loaded) { loaded?.filter { VpnBypass.allowed(context, it.pkg) } }
    Spacer(Modifier.height(20.dp))
    Text(stringResource(R.string.vpn_bypass_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Text(stringResource(R.string.vpn_bypass_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Card {
        val list = eligible?.sortedWith(compareBy<app.awwab.ui.components.LauncherApp> { it.pkg !in chosen }.thenBy { it.label })
        val shown = if (open) list else list?.filter { it.pkg in chosen }
        if (eligible == null) app.awwab.ui.components.AppsLoading()
        shown?.forEach { app ->
            val on = app.pkg in chosen
            val flip = { v: Boolean -> VpnBypass.set(context, app.pkg, v); chosen = VpnBypass.apps(context) }
            Row(
                Modifier.fillMaxWidth().clickable { flip(!on) }.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                app.icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(32.dp)) }
                Spacer(Modifier.width(12.dp))
                Text(app.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = on, onCheckedChange = { flip(it) })
            }
        }
        if (eligible != null) TextButton(onClick = { open = !open }, modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(stringResource(if (open) R.string.vpn_bypass_less else R.string.vpn_bypass_choose))
        }
    }
}

@Composable
internal fun Card(content: @Composable () -> Unit) {
    Spacer(Modifier.height(12.dp))
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(vertical = 6.dp)) { content() }
    }
}

@Composable
internal fun Toggle(title: String, body: String, on: Boolean, pending: DisableRequest?, onToggle: (Boolean) -> Unit, onCancel: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onToggle(!on || pending != null) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (pending != null) {
                PendingLine(pending)
                TextButton(onClick = onCancel, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    Text(stringResource(R.string.inapp_cancel))
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        // While a switch-off is pending the protection is still on: show it as on.
        Switch(checked = on && pending == null, onCheckedChange = onToggle)
    }
}

@Composable
private fun PendingLine(r: DisableRequest) {
    val left = (r.requiredMs - r.waitedMs).coerceAtLeast(0)
    val h = (left / 3_600_000).toInt()
    val m = ((left % 3_600_000) / 60_000).toInt()
    Text(
        stringResource(R.string.inapp_pending, stringResource(R.string.time_hours_minutes, h.toArabicDigits(), m.toArabicDigits())),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.secondary,
    )
}

/** Who people-blurring covers: three big cards. "auto" shows as the suggested one for the user's gender. */
@Composable
private fun PeopleTargetPicker(current: String, onPick: (String) -> Unit) {
    val female = app.awwab.ui.text.LocalGender.current == app.awwab.data.Gender.FEMALE
    val suggested = if (female) "men" else "women"
    val selected = if (current == "auto") suggested else current
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp)) {
        Text(stringResource(R.string.inapp_target_title), style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
            listOf(
                Triple("women", androidx.compose.material.icons.Icons.Filled.Woman, R.string.inapp_target_women),
                Triple("men", androidx.compose.material.icons.Icons.Filled.Man, R.string.inapp_target_men),
                Triple("both", androidx.compose.material.icons.Icons.Filled.Groups, R.string.inapp_target_both),
            ).forEach { (value, icon, label) ->
                val on = selected == value
                androidx.compose.material3.Surface(
                    onClick = { onPick(value) },
                    modifier = Modifier.weight(1f).height(118.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = if (on) c.primaryContainer else c.surfaceContainerHigh,
                    border = androidx.compose.foundation.BorderStroke(if (on) 2.dp else 1.dp, if (on) c.primary else c.outlineVariant),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        Column(Modifier.fillMaxSize().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                            androidx.compose.material3.Icon(icon, null, tint = if (on) c.primary else c.onSurfaceVariant, modifier = Modifier.size(36.dp))
                            Spacer(Modifier.height(6.dp))
                            Text(stringResource(label), style = MaterialTheme.typography.titleSmall, color = if (on) c.onPrimaryContainer else c.onSurface)
                            if (value == suggested) Text(
                                stringResource(R.string.inapp_target_suggested), style = MaterialTheme.typography.labelSmall,
                                color = c.secondary,
                            )
                        }
                        if (on) androidx.compose.material3.Icon(
                            androidx.compose.material.icons.Icons.Filled.CheckCircle, null, tint = c.primary,
                            modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Where people are blurred: none, images, videos or both (covering less waits 24 hours). */
@Composable
private fun MediaPicker(current: String, pending: Map.Entry<String, DisableRequest>?, onPick: (String) -> Unit, onCancel: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 14.dp)) {
        Text(stringResource(R.string.media_title), style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            listOf("none" to R.string.media_none, "images" to R.string.media_images, "videos" to R.string.media_videos, "both" to R.string.media_both)
                .forEach { (value, label) ->
                    val on = current == value
                    Surface(
                        onClick = { onPick(value) },
                        modifier = Modifier.weight(1f).height(52.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = if (on) c.primaryContainer else c.surfaceContainerHigh,
                        border = androidx.compose.foundation.BorderStroke(if (on) 2.dp else 1.dp, if (on) c.primary else c.outlineVariant),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(stringResource(label), style = MaterialTheme.typography.labelLarge, color = if (on) c.onPrimaryContainer else c.onSurface,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                // Video blurring is newer and less steady than photos: say so where it is chosen.
                                if (value == "videos" || value == "both") Text(stringResource(R.string.media_beta), style = MaterialTheme.typography.labelSmall,
                                    color = c.tertiary)
                            }
                        }
                    }
                }
        }
        if (current == "videos" || current == "both") {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.media_video_beta_note), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
        if (pending != null) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { PendingLine(pending.value) }
                TextButton(onClick = { onCancel(pending.key) }) { Text(stringResource(R.string.inapp_cancel)) }
            }
        }
    }
}

/** How hard revealing is: three cards; easing waits 24 hours, shown with a cancel button. */
@Composable
private fun RevealPicker(current: String, pending: Map.Entry<String, DisableRequest>?, onPick: (String) -> Unit, onCancel: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    val context = LocalContext.current
    val count = remember { app.awwab.browser.BrowserStore.revealCount(context.filesDir, java.time.LocalDate.now().toEpochDay()) }
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp)) {
        Text(stringResource(R.string.inapp_reveal_title), style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
            listOf(
                Triple("easy", R.string.inapp_reveal_easy, R.string.inapp_reveal_easy_body),
                Triple("balanced", R.string.inapp_reveal_balanced, R.string.inapp_reveal_balanced_body),
                Triple("strict", R.string.inapp_reveal_strict, R.string.inapp_reveal_strict_body),
            ).forEach { (value, title, body) ->
                val on = current == value
                androidx.compose.material3.Surface(
                    onClick = { onPick(value) },
                    modifier = Modifier.weight(1f).height(104.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = if (on) c.primaryContainer else c.surfaceContainerHigh,
                    border = androidx.compose.foundation.BorderStroke(if (on) 2.dp else 1.dp, if (on) c.primary else c.outlineVariant),
                ) {
                    Column(Modifier.fillMaxSize().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                        Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = if (on) c.onPrimaryContainer else c.onSurface)
                        Spacer(Modifier.height(4.dp))
                        Text(stringResource(body), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
        }
        if (pending != null) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { PendingLine(pending.value) }
                androidx.compose.material3.TextButton(onClick = { onCancel(pending.key) }) { Text(stringResource(R.string.inapp_cancel)) }
            }
        }
        if (count > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                app.awwab.ui.text.genderedStringResource(R.string.inapp_reveal_count_m, R.string.inapp_reveal_count_f).format(count.toArabicDigits()),
                style = MaterialTheme.typography.bodySmall, color = c.secondary,
            )
        }
    }
}

