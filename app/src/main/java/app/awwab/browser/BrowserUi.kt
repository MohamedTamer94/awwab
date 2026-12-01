package app.awwab.browser

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.positionChange
import kotlin.math.hypot
import kotlin.math.abs
import kotlin.math.sign
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.Info
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.awwab.R
import app.awwab.ui.text.genderedStringResource
import app.awwab.ui.text.toArabicDigits
import org.mozilla.geckoview.GeckoSession.PromptDelegate
import org.mozilla.geckoview.GeckoView

@Composable
fun BrowserUi(a: BrowserActivity, view: android.view.View, store: BrowserStore, female: Boolean) {
    val tab = a.tab
    var editing by remember { mutableStateOf(false) }
    var field by remember { mutableStateOf(TextFieldValue("")) }
    BackHandler { a.back() }
    // While typing in the address bar, back closes it and returns to the page (it's hidden under the suggestions).
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    BackHandler(enabled = editing) { focus.clearFocus(); editing = false }

    Surface(color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().then(if (a.fullScreen) Modifier else Modifier.systemBarsPadding().imePadding())) {
            Column(Modifier.fillMaxSize()) {
                if (!a.fullScreen) {
                    if (a.find != null) FindBar(a)
                    else TopBar(a, tab, store, editing, field, onEditing = { editing = it }, onField = { field = it })
                    val p = tab?.progress ?: 100
                    if (p < 100 && !editing && tab?.atHome != true) LinearProgressIndicator(progress = { p / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp))
                    else Spacer(Modifier.height(2.dp))
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
                    if (tab != null && tab.atHome) HomePage(a, store, female)
                    if (editing) Suggestions(a, store, field.text, onFill = { field = TextFieldValue(it, TextRange(it.length)) })
                }
            }
            a.finished?.let { d -> FinishedBar(a, d, Modifier.align(Alignment.BottomCenter)) }
            // The grid fades and scales in from the page, and back out, instead of snapping.
            androidx.compose.animation.AnimatedVisibility(
                visible = a.sheet == Sheet.TABS,
                enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)) + androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(220), initialScale = 0.9f),
                exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140)) + androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(180), targetScale = 0.92f),
            ) { TabGrid(a) }
            when (a.sheet) {
                Sheet.NONE, Sheet.TABS -> {}
                Sheet.BOOKMARKS -> BookmarksSheet(a, store)
                Sheet.HISTORY -> HistorySheet(a, store)
                Sheet.DOWNLOADS -> DownloadsSheet(a, store)
                Sheet.SETTINGS -> SettingsSheet(a)
                Sheet.SITE_SETTINGS -> SiteSettingsSheet(a)
                Sheet.PASSWORDS -> PasswordsSheet(a)
            }
        }
    }
    if (a.revealPause) AlertDialog(
        onDismissRequest = { a.revealPause = false },
        title = { Text(stringResource(R.string.br_pause_title)) },
        text = { Text(genderedStringResource(R.string.br_pause_body_m, R.string.br_pause_body_f)) },
        confirmButton = { TextButton(onClick = { a.openMoment() }) { Text(stringResource(R.string.br_pause_moment)) } },
        dismissButton = { TextButton(onClick = { a.revealPause = false }) { Text(stringResource(R.string.time_ok)) } },
    )
    a.prompt?.let { PromptDialog(a, it) }
    a.contextTarget?.let { t -> ContextSheet(a, t) }
    MusicDialogs(a)
    BrowserDialogs(a)
}

// ---------------------------------------------------------------- top bar

@Composable
private fun TopBar(
    a: BrowserActivity, tab: Tab?, store: BrowserStore,
    editing: Boolean, field: TextFieldValue, onEditing: (Boolean) -> Unit, onField: (TextFieldValue) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val requester = remember { FocusRequester() }
    val url = if (tab?.atHome == true) BrowserUrls.HOME else tab?.url.orEmpty()
    LaunchedEffect(url, editing) { if (!editing) onField(TextFieldValue(BrowserUrls.shown(url))) }
    LaunchedEffect(a.focusAddress) { if (a.focusAddress > 0) runCatching { requester.requestFocus(); keyboard?.show() } }

    fun go(target: String) {
        a.load(target)
        keyboard?.hide()
        focus.clearFocus(force = true)
        a.focusPage()
    }

    val appRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Drag anywhere on the bar down to open the tab grid, or sideways to switch tabs, like Chrome.
    // The bar follows the finger a little, then springs back (a switch slides it in from the other side).
    val pullY = remember { androidx.compose.animation.core.Animatable(0f) }
    val pullX = remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val trigger = with(androidx.compose.ui.platform.LocalDensity.current) { 56.dp.toPx() }
    Row(
        Modifier.fillMaxWidth()
            .graphicsLayer { translationY = pullY.value * 0.4f; translationX = pullX.value * 0.5f }
            .pointerInput(editing, appRtl) {
                if (editing) return@pointerInput
                // Watches on the Initial pass so the text field and buttons underneath can't swallow the drag;
                // nothing is consumed until the finger passes touch slop, so taps still work.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var x = 0f
                    var y = 0f
                    var dragging = false
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        val d = ch.positionChange()
                        x += d.x; y += d.y
                        if (!dragging && hypot(x, y) > viewConfiguration.touchSlop) dragging = true
                        if (dragging) {
                            ch.consume()
                            val fx = x; val fy = y
                            scope.launch {
                                if (abs(fx) > abs(fy)) { pullX.snapTo(fx.coerceIn(-trigger * 1.5f, trigger * 1.5f)); pullY.snapTo(0f) }
                                else { pullX.snapTo(0f); pullY.snapTo(fy.coerceIn(0f, trigger * 1.5f)) }
                            }
                        }
                    }
                    if (!dragging) return@awaitEachGesture
                    val side = abs(x) > abs(y)
                    // Finger left reveals the next tab in an LTR app, the previous one in an RTL app.
                    val step = if ((x < 0) != appRtl) 1 else -1
                    val target = a.current + step
                    val fx = x; val fy = y
                    scope.launch {
                        if (side && abs(fx) > trigger && target in a.tabs.indices) {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            a.show(target)
                            pullX.snapTo(-sign(fx) * trigger * 2f)
                        } else if (!side && fy > trigger) {
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            a.openTabs()
                        }
                        launch { pullY.animateTo(0f, androidx.compose.animation.core.spring()) }
                        pullX.animateTo(0f, androidx.compose.animation.core.spring())
                    }
                }
            }
            .padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Addresses read left to right even in an Arabic app; an Arabic search keeps the app's direction.
        val latin = field.text.firstOrNull { it.isLetter() }?.let { it.code < 0x590 } ?: false
        CompositionLocalProvider(LocalLayoutDirection provides if (latin) LayoutDirection.Ltr else LayoutDirection.Rtl) {
            Surface(
                shape = RoundedCornerShape(24.dp), color = c.surfaceContainerHigh,
                modifier = Modifier.weight(1f).height(46.dp),
            ) {
                Row(Modifier.padding(start = 6.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    SecurityChip(a, tab, url, editing)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (field.text.isEmpty()) {
                            Text(genderedStringResource(R.string.br_hint_m, R.string.br_hint_f), color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                        }
                        BasicTextField(
                            value = field,
                            onValueChange = onField,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = if (editing) c.onSurface else c.onSurfaceVariant, textDirection = TextDirection.Content),
                            visualTransformation = if (editing) VisualTransformation.None else remember(c.onSurface, c.onSurfaceVariant) { UrlStyle(c.onSurface, c.onSurfaceVariant) },
                            cursorBrush = SolidColor(c.primary),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                            keyboardActions = KeyboardActions(onGo = { if (field.text.isNotBlank()) go(BrowserUrls.fromInput(field.text)) }),
                            modifier = Modifier.fillMaxWidth().focusRequester(requester).onFocusChanged { f ->
                                if (f.isFocused && !editing) {
                                    val full = if (url == BrowserUrls.HOME) "" else url
                                    onField(TextFieldValue(full, TextRange(0, full.length)))
                                }
                                onEditing(f.isFocused)
                            },
                        )
                    }
                    if (editing && field.text.isNotEmpty()) {
                        IconButton(onClick = { onField(TextFieldValue("")) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.Close, stringResource(R.string.br_clear), modifier = Modifier.size(18.dp))
                        }
                    } else if (!editing) {
                        IconButton(onClick = { a.newTab() }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.Add, stringResource(R.string.br_new_tab), tint = c.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
        if (!editing) {
            IconButton(onClick = { a.openTabs() }) { TabCount(a.tabs.size) }
            BrowserMenu(a, tab, store)
        } else {
            TextButton(onClick = { keyboard?.hide(); focus.clearFocus(force = true); a.focusPage() }) { Text(stringResource(R.string.time_cancel)) }
        }
    }
}

/** The host in the address bar reads stronger than the path after it, so a long address can't pass for another site. */
private class UrlStyle(private val host: androidx.compose.ui.graphics.Color, private val rest: androidx.compose.ui.graphics.Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val t = text.text
        val start = if (t.startsWith("http://")) 7 else 0
        val end = BrowserUrls.hostEnd(t)
        val styled = buildAnnotatedString {
            append(t)
            if (start > 0) addStyle(SpanStyle(color = rest), 0, start)
            addStyle(SpanStyle(color = host, fontWeight = FontWeight.Medium), start, end)
            if (end < t.length) addStyle(SpanStyle(color = rest), end, t.length)
        }
        return TransformedText(styled, OffsetMapping.Identity)
    }
}

/**
 * Left of the address: a lock when the connection is secure, a warning (with "Not secure") when it isn't,
 * a magnifier while typing or on the new-tab page. Tapping a lock or warning opens the site's info and permissions.
 */
@Composable
private fun SecurityChip(a: BrowserActivity, tab: Tab?, url: String, editing: Boolean) {
    val c = MaterialTheme.colorScheme
    val web = url.startsWith("http")
    if (editing || url == BrowserUrls.HOME || url.isEmpty()) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Search, null, tint = c.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
        return
    }
    val bad = web && (url.startsWith("http://") || tab?.connectionBroken == true)
    val icon = when {
        !web -> Icons.Filled.Info
        url.startsWith("http://") -> Icons.Filled.LockOpen
        tab?.connectionBroken == true -> Icons.Filled.Warning
        else -> Icons.Filled.Lock
    }
    val tint = if (bad) c.error else if (web) c.primary else c.onSurfaceVariant
    Row(
        Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).clickable { a.siteInfo = true }.padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, stringResource(R.string.br_site_info), tint = tint, modifier = Modifier.size(18.dp))
        if (bad) {
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.br_not_secure), style = MaterialTheme.typography.labelMedium, color = c.error, maxLines = 1)
        }
        Spacer(Modifier.width(4.dp))
    }
}

@Composable
private fun TabCount(n: Int) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.8.dp, MaterialTheme.colorScheme.onSurface),
        modifier = Modifier.size(22.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(if (n > 99) "∞" else n.toArabicDigits(), style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** Chrome-style menu: a row of quick actions, then the rest with icons. */
@Composable
private fun BrowserMenu(a: BrowserActivity, tab: Tab?, store: BrowserStore) {
    var open by remember { mutableStateOf(false) }
    val bookmarks by store.bookmarks.collectAsState()
    val url = tab?.url.orEmpty()
    val web = url.startsWith("http")
    val marked = web && bookmarks.any { it.url == url }
    val loading = (tab?.progress ?: 100) < 100
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.br_menu)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = { open = false; tab?.session?.goForward() }, enabled = tab?.canForward == true) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.br_forward))
                }
                IconButton(onClick = { open = false; a.toggleBookmark() }, enabled = web) {
                    Icon(
                        if (marked) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        stringResource(if (marked) R.string.br_remove_bookmark else R.string.br_add_bookmark),
                        tint = if (marked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(onClick = { open = false; a.sheet = Sheet.DOWNLOADS }) { Icon(Icons.Filled.Download, stringResource(R.string.br_downloads)) }
                IconButton(onClick = { open = false; if (loading) tab?.session?.stop() else tab?.session?.reload() }) {
                    if (loading) Icon(Icons.Filled.Close, stringResource(R.string.br_stop))
                    else Icon(Icons.Filled.Refresh, stringResource(R.string.br_reload))
                }
            }
            HorizontalDivider()
            @Composable fun item(icon: ImageVector, text: String, enabled: Boolean = true, trailing: (@Composable () -> Unit)? = null, action: () -> Unit) =
                DropdownMenuItem(
                    text = { Text(text) }, enabled = enabled,
                    leadingIcon = { Icon(icon, null) }, trailingIcon = trailing,
                    onClick = { open = false; action() },
                )
            item(Icons.Filled.Add, stringResource(R.string.br_new_tab)) { a.newTab() }
            item(Icons.Filled.RestoreFromTrash, stringResource(R.string.br_reopen_tab), enabled = a.closedTabs.isNotEmpty()) { a.reopenClosedTab() }
            item(Icons.Filled.History, stringResource(R.string.br_history)) { a.sheet = Sheet.HISTORY }
            item(Icons.Filled.Bookmarks, stringResource(R.string.br_bookmarks)) { a.sheet = Sheet.BOOKMARKS }
            item(Icons.Filled.Download, stringResource(R.string.br_downloads)) { a.sheet = Sheet.DOWNLOADS }
            HorizontalDivider()
            item(Icons.Filled.Share, stringResource(R.string.br_share), enabled = web) { a.share(url) }
            item(Icons.Filled.Search, stringResource(R.string.br_find), enabled = web) { a.openFind() }
            item(Icons.Filled.Print, stringResource(R.string.br_print), enabled = web) { a.printPage() }
            item(Icons.Filled.PictureAsPdf, stringResource(R.string.br_save_pdf), enabled = web) { a.savePdf() }
            item(Icons.Filled.Computer, stringResource(R.string.br_desktop), enabled = web,
                trailing = { Checkbox(checked = tab?.desktop == true, onCheckedChange = null) }) { a.toggleDesktop() }
            item(Icons.Filled.Block, stringResource(R.string.br_adblock),
                trailing = { Checkbox(checked = a.adBlock, onCheckedChange = null) }) { a.toggleAdBlock() }
            item(Icons.Filled.MusicOff, stringResource(R.string.br_music),
                trailing = { Checkbox(checked = a.music, onCheckedChange = null) }) { a.toggleMusic() }
            HorizontalDivider()
            item(Icons.Filled.Settings, stringResource(R.string.br_settings)) { a.sheet = Sheet.SETTINGS }
            if (!a.isDefault) {
                item(Icons.Filled.Stars, genderedStringResource(R.string.br_set_default_m, R.string.br_set_default_f)) { a.makeDefault() }
            }
        }
    }
}

// ---------------------------------------------------------------- suggestions while typing

private data class Suggestion(val url: String, val title: String, val search: Boolean = false)

/** Typed text → a search, an address, and matching pages from history and bookmarks (all local). */
@Composable
private fun Suggestions(a: BrowserActivity, store: BrowserStore, query: String, onFill: (String) -> Unit) {
    val history by store.history.collectAsState()
    val bookmarks by store.bookmarks.collectAsState()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val q = query.trim()
    val rows = remember(q, history, bookmarks) {
        val out = mutableListOf<Suggestion>()
        if (q.isNotEmpty()) {
            val target = BrowserUrls.fromInput(q)
            out += Suggestion(target, q, search = target.startsWith("https://www.google.com/search"))
            val lower = q.lowercase()
            (bookmarks + history).asSequence()
                .filter { it.url.lowercase().contains(lower) || it.title.lowercase().contains(lower) }
                .distinctBy { it.url }.take(7)
                .forEach { out += Suggestion(it.url, it.title) }
        } else {
            history.take(8).forEach { out += Suggestion(it.url, it.title) }
        }
        out
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn {
            items(rows) { s ->
                Row(
                    Modifier.fillMaxWidth().clickable {
                        a.load(s.url); keyboard?.hide(); focus.clearFocus(force = true); a.focusPage()
                    }.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (s.search) Icon(Icons.Filled.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                    else SiteIcon(a, s.url, 22.dp)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (s.search) stringResource(R.string.br_search_for, s.title) else s.title.ifBlank { BrowserUrls.display(s.url) },
                            style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        if (!s.search) Text(
                            s.url.substringAfter("://").removePrefix("www."),
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    // Copies the suggestion into the bar to edit it, like Chrome's arrow.
                    IconButton(onClick = { onFill(if (s.search) s.title else s.url) }) {
                        Icon(Icons.Filled.NorthWest, stringResource(R.string.br_suggest_fill), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- find in page

@Composable
private fun FindBar(a: BrowserActivity) {
    val f = a.find ?: return
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { requester.requestFocus() } }
    Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.weight(1f).height(46.dp)) {
            Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(
                    value = f.query,
                    onValueChange = { a.findText(it) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface, textDirection = TextDirection.Content),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { a.findText(f.query, again = true) }),
                    modifier = Modifier.weight(1f).focusRequester(requester),
                )
                if (f.query.isNotEmpty()) Text(
                    if (f.total == 0) stringResource(R.string.br_no_results) else stringResource(R.string.br_find_count, f.current.toArabicDigits(), f.total.toArabicDigits()),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = { a.findText(f.query, backwards = true, again = true) }) { Icon(Icons.Filled.KeyboardArrowUp, null) }
        IconButton(onClick = { a.findText(f.query, again = true) }) { Icon(Icons.Filled.KeyboardArrowDown, null) }
        IconButton(onClick = { a.closeFind() }) { Icon(Icons.Filled.Close, stringResource(R.string.br_clear)) }
    }
}

// ---------------------------------------------------------------- bookmarks, history, downloads

@Composable
internal fun SheetFrame(a: BrowserActivity, title: String, onBack: () -> Unit = { a.sheet = Sheet.NONE }, actions: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.br_back)) }
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                actions()
            }
            content()
        }
    }
}

@Composable
private fun Empty(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 40.dp).fillMaxWidth(), textAlign = TextAlign.Center)
}

@Composable
private fun PageRow(a: BrowserActivity, page: Page, onClick: () -> Unit, onRemove: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 18.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.size(40.dp)) {
            Box(contentAlignment = Alignment.Center) { SiteIcon(a, page.url, 22.dp) }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(page.title.ifBlank { BrowserUrls.display(page.url) }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                BrowserUrls.display(page.url), style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (onRemove != null) IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, stringResource(R.string.br_remove), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun BookmarksSheet(a: BrowserActivity, store: BrowserStore) {
    val bookmarks by store.bookmarks.collectAsState()
    SheetFrame(a, stringResource(R.string.br_bookmarks)) {
        if (bookmarks.isEmpty()) Empty(stringResource(R.string.br_empty_bookmarks))
        LazyColumn {
            items(bookmarks, key = { it.url }) { p ->
                PageRow(a, p, onClick = { a.sheet = Sheet.NONE; a.load(p.url) }, onRemove = { kotlin.concurrent.thread { store.removeBookmark(p.url) } })
            }
        }
    }
}

@Composable
private fun HistorySheet(a: BrowserActivity, store: BrowserStore) {
    val history by store.history.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    SheetFrame(a, stringResource(R.string.br_history), actions = {
        if (history.isNotEmpty()) TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.br_clear_history)) }
    }) {
        if (history.isEmpty()) Empty(stringResource(R.string.br_empty_history))
        LazyColumn {
            items(history, key = { it.url + it.time }) { p ->
                PageRow(a, p, onClick = { a.sheet = Sheet.NONE; a.load(p.url) }, onRemove = { kotlin.concurrent.thread { store.removeHistory(p.url) } })
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        text = { Text(stringResource(R.string.br_clear_history_q)) },
        confirmButton = { TextButton(onClick = { a.clearHistory(); confirm = false }) { Text(stringResource(R.string.br_clear)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.time_cancel)) } },
    )
}

/** Chrome-style bar when a download finishes: file name and "Open". */
@Composable
private fun FinishedBar(a: BrowserActivity, d: Download, modifier: Modifier) {
    Surface(
        modifier = modifier.padding(12.dp).fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 6.dp,
    ) {
        Row(Modifier.padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.DownloadDone, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text(d.name, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            TextButton(onClick = { a.finished = null; a.openDownload(d) }) {
                Text(stringResource(R.string.br_open), color = MaterialTheme.colorScheme.primary, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun DownloadsSheet(a: BrowserActivity, store: BrowserStore) {
    val downloads by store.downloads.collectAsState()
    SheetFrame(a, stringResource(R.string.br_downloads)) {
        if (downloads.isEmpty() && a.activeDownloads.isEmpty()) Empty(stringResource(R.string.br_empty_downloads))
        LazyColumn {
            items(a.activeDownloads, key = { "job" + it.id }) { j ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    FileTile(null, null)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(j.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(6.dp))
                        if (j.total > 0) LinearProgressIndicator(progress = { (j.done.toFloat() / j.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (j.total > 0) "${formatSize(j.done)} / ${formatSize(j.total)}" else formatSize(j.done),
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            items(downloads, key = { it.uri + it.time }) { d -> DownloadRow(a, d) }
        }
    }
}

@Composable
private fun DownloadRow(a: BrowserActivity, d: Download) {
    var preview by remember(d.uri) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(d.uri) { a.downloadPreview(d) { preview = it } }
    var menu by remember { mutableStateOf(false) }
    val date = remember(d.time) {
        java.time.Instant.ofEpochMilli(d.time).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            .format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.forLanguageTag("ar")))
    }
    Row(
        Modifier.fillMaxWidth().clickable { a.openDownload(d) }.padding(start = 18.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileTile(d.mime, preview)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(d.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                // Sizes are left-to-right ("10.0 MB"); isolate them so the Arabic line doesn't scramble them.
                listOf(formatSize(d.size).takeIf { it.isNotEmpty() }?.let { "\u2066$it\u2069" }.orEmpty(), date).filter { it.isNotEmpty() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.br_menu)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.br_open)) }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null) }, onClick = { menu = false; a.openDownload(d) })
                DropdownMenuItem(text = { Text(stringResource(R.string.br_share)) }, leadingIcon = { Icon(Icons.Filled.Share, null) }, onClick = { menu = false; a.shareDownload(d) })
                DropdownMenuItem(text = { Text(stringResource(R.string.br_delete)) }, leadingIcon = { Icon(Icons.Filled.Delete, null) }, onClick = { menu = false; a.deleteDownload(d) })
            }
        }
    }
}

/** A square preview, or an icon for the file's kind. */
@Composable
private fun FileTile(mime: String?, preview: androidx.compose.ui.graphics.ImageBitmap?) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.size(48.dp)) {
        if (preview != null) {
            androidx.compose.foundation.Image(preview, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else Box(contentAlignment = Alignment.Center) {
            val m = mime.orEmpty()
            Icon(
                when {
                    m.startsWith("image/") -> Icons.Filled.Image
                    m.startsWith("video/") -> Icons.Filled.Movie
                    m.startsWith("audio/") -> Icons.Filled.MusicNote
                    m == "application/pdf" -> Icons.Filled.PictureAsPdf
                    m.contains("zip") || m.contains("compressed") -> Icons.Filled.FolderZip
                    mime == null -> Icons.Filled.Download
                    else -> Icons.Filled.Description
                },
                null, tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

// ---------------------------------------------------------------- link menu, page prompts

/** Chrome-style long-press sheet for links and images. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ContextSheet(a: BrowserActivity, t: ContextTarget) {
    val close = { a.contextTarget = null }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                (t.link ?: t.image?.takeIf { it.startsWith("http") }).orEmpty(),
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            @Composable fun item(icon: ImageVector, text: String, action: () -> Unit) =
                Row(
                    Modifier.fillMaxWidth().clickable { close(); action() }.padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(20.dp))
                    Text(text, style = MaterialTheme.typography.bodyLarge)
                }
            t.link?.let { link ->
                item(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.br_open_new_tab)) { a.addTab(link) }
                item(Icons.Filled.Link, stringResource(R.string.br_copy_link)) { a.copy(link) }
                item(Icons.Filled.Share, stringResource(R.string.br_share_link)) { a.share(link) }
            }
            t.image?.let { img ->
                if (t.link != null) HorizontalDivider(Modifier.padding(vertical = 4.dp))
                item(Icons.Filled.Image, stringResource(R.string.br_open_image)) { a.openImage(img) }
                item(Icons.Filled.ContentCopy, stringResource(R.string.br_copy_image)) { a.copyImage(img) }
                item(Icons.Filled.Download, stringResource(R.string.br_download_image)) { a.downloadImage(img) }
                item(Icons.Filled.Share, stringResource(R.string.br_share_image)) { a.shareImage(img) }
            }
        }
    }
}

@Composable
private fun PromptDialog(a: BrowserActivity, p: PagePrompt) {
    val dismiss = { a.answer(a.dismissOf(p)) }
    when (p) {
        is PagePrompt.Alert -> AlertDialog(
            onDismissRequest = dismiss,
            title = p.p.title?.takeIf { it.isNotBlank() }?.let { { Text(it) } },
            text = { Text(p.p.message.orEmpty()) },
            confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.time_ok)) } },
        )
        is PagePrompt.Confirm -> AlertDialog(
            onDismissRequest = dismiss,
            title = p.p.title?.takeIf { it.isNotBlank() }?.let { { Text(it) } },
            text = { Text(p.p.message.orEmpty()) },
            confirmButton = { TextButton(onClick = { a.answer(p.p.confirm(PromptDelegate.ButtonPrompt.Type.POSITIVE)) }) { Text(stringResource(R.string.time_ok)) } },
            dismissButton = { TextButton(onClick = { a.answer(p.p.confirm(PromptDelegate.ButtonPrompt.Type.NEGATIVE)) }) { Text(stringResource(R.string.time_cancel)) } },
        )
        is PagePrompt.Text -> {
            var value by remember(p) { mutableStateOf(p.p.defaultValue.orEmpty()) }
            AlertDialog(
                onDismissRequest = dismiss,
                title = p.p.title?.takeIf { it.isNotBlank() }?.let { { Text(it) } },
                text = {
                    Column {
                        p.p.message?.let { Text(it) }
                        OutlinedTextField(value, { value = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                },
                confirmButton = { TextButton(onClick = { a.answer(p.p.confirm(value)) }) { Text(stringResource(R.string.time_ok)) } },
                dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.time_cancel)) } },
            )
        }
        is PagePrompt.Choice -> ChoiceDialog(a, p, dismiss)
        is PagePrompt.SaveLogin -> SaveLoginDialog(a, p)
        is PagePrompt.SelectLogin -> SelectLoginDialog(a, p)
    }
}

@Composable
private fun ChoiceDialog(a: BrowserActivity, p: PagePrompt.Choice, dismiss: () -> Unit) {
    val multiple = p.p.type == PromptDelegate.ChoicePrompt.Type.MULTIPLE
    val flat = remember(p) {
        fun walk(cs: Array<PromptDelegate.ChoicePrompt.Choice>): List<PromptDelegate.ChoicePrompt.Choice> =
            cs.flatMap { c -> if (c.items != null) listOf(c) + walk(c.items!!) else listOf(c) }
        walk(p.p.choices)
    }
    var picked by remember(p) { mutableStateOf(flat.filter { it.selected && it.items == null }.map { it.id }.toSet()) }
    AlertDialog(
        onDismissRequest = dismiss,
        text = {
            LazyColumn {
                items(flat) { c ->
                    when {
                        c.separator -> HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        c.items != null -> Text(c.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
                        else -> Row(
                            Modifier.fillMaxWidth().clickable(enabled = !c.disabled) {
                                if (multiple) picked = if (c.id in picked) picked - c.id else picked + c.id
                                else a.answer(p.p.confirm(c))
                            }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (multiple) Checkbox(checked = c.id in picked, onCheckedChange = null, enabled = !c.disabled)
                            else RadioButton(selected = c.selected, onClick = null, enabled = !c.disabled)
                            Spacer(Modifier.width(10.dp))
                            Text(c.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (multiple) TextButton(onClick = { a.answer(p.p.confirm(picked.toTypedArray())) }) { Text(stringResource(R.string.time_ok)) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.time_cancel)) } },
    )
}
