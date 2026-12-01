package app.awwab.browser

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import kotlin.math.abs
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.awwab.R
import app.awwab.ui.text.toArabicDigits

/** Chrome-style tab grid: two columns of cards, each with the site icon, title and a preview of the page. */
@Composable
fun TabGrid(a: BrowserActivity) {
    val c = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    val grid = rememberLazyGridState()
    LaunchedEffect(Unit) { if (a.current in a.tabs.indices) grid.scrollToItem(a.current) }
    Surface(Modifier.fillMaxSize(), color = c.surfaceContainerLowest) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { a.sheet = Sheet.NONE }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.br_back)) }
                Text(stringResource(R.string.br_tabs_count, a.tabs.size.toArabicDigits()), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { a.newTab() }) { Icon(Icons.Filled.Add, stringResource(R.string.br_new_tab)) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.br_menu)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.br_reopen_tab)) }, enabled = a.closedTabs.isNotEmpty(), onClick = { menu = false; a.reopenClosedTab() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.br_close_all)) }, onClick = { menu = false; a.closeAllTabs(); a.sheet = Sheet.NONE })
                    }
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 160.dp),
                state = grid,
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(a.tabs, key = { it.id }) { t -> TabCard(a, t, selected = t === a.tab, modifier = Modifier.animateItem()) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabCard(a: BrowserActivity, t: Tab, selected: Boolean, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    // Swipe a card sideways to close it, like Chrome: it follows the finger, fades, and flies off past 35% of its width.
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var width by remember { mutableFloatStateOf(1f) }
    val home = t.url == BrowserUrls.HOME
    var menu by remember { mutableStateOf(false) }
    Box(
        modifier
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .graphicsLayer {
                translationX = offset.value
                alpha = (1f - abs(offset.value) / width).coerceIn(0f, 1f)
            }
            .pointerInput(t) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (abs(offset.value) > width * 0.35f) {
                                offset.animateTo(if (offset.value > 0) width else -width, tween(160))
                                a.closeTab(t)
                            } else offset.animateTo(0f, spring())
                        }
                    },
                    onDragCancel = { scope.launch { offset.animateTo(0f, spring()) } },
                    onHorizontalDrag = { change, dx -> change.consume(); scope.launch { offset.snapTo(offset.value + dx) } },
                )
            },
    ) {
    Surface(
        modifier = Modifier.clip(RoundedCornerShape(18.dp)).combinedClickable(
            onClick = { a.show(a.tabs.indexOf(t)); a.sheet = Sheet.NONE },
            onLongClick = { menu = true },
        ),
        shape = RoundedCornerShape(18.dp),
        color = if (selected) c.primaryContainer else c.surfaceContainerHigh,
        border = if (selected) BorderStroke(2.dp, c.primary) else null,
    ) {
        Column {
            Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (home) {
                    Box(Modifier.size(16.dp).clip(CircleShape).background(colorResource(R.color.ic_launcher_background)))
                } else SiteIcon(a, t.url, 16.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    t.title.ifBlank { if (home) stringResource(R.string.br_new_tab) else BrowserUrls.display(t.url) },
                    style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { a.closeTab(t) }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.Close, stringResource(R.string.br_close_tab), modifier = Modifier.size(18.dp))
                }
            }
            Box(
                Modifier.fillMaxWidth().aspectRatio(0.8f).padding(start = 4.dp, end = 4.dp, bottom = 4.dp)
                    .clip(RoundedCornerShape(14.dp)).background(c.background),
                contentAlignment = Alignment.Center,
            ) {
                val thumb = t.thumb
                when {
                    home -> {
                        GeometricPattern(c.primary.copy(alpha = 0.08f), Modifier.fillMaxSize())
                        Box(Modifier.size(44.dp).clip(CircleShape).background(colorResource(R.color.ic_launcher_background)), contentAlignment = Alignment.Center) {
                            Image(painterResource(R.drawable.ic_launcher_foreground), null, modifier = Modifier.size(64.dp))
                        }
                    }
                    thumb != null -> Image(thumb, null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize())
                    else -> SiteIcon(a, t.url, 40.dp)
                }
            }
        }
    }
    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
        if (!home) DropdownMenuItem(text = { Text(stringResource(R.string.br_dup_tab)) }, onClick = { menu = false; a.duplicateTab(t) })
        if (!home) DropdownMenuItem(text = { Text(stringResource(R.string.br_share_link)) }, onClick = { menu = false; a.share(t.url) })
        DropdownMenuItem(text = { Text(stringResource(R.string.br_close_others)) }, enabled = a.tabs.size > 1, onClick = { menu = false; a.closeOtherTabs(t); a.sheet = Sheet.NONE })
    }
    }
}
