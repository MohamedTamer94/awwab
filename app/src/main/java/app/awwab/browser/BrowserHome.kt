package app.awwab.browser

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.awwab.R
import app.awwab.ui.text.genderedStringResource
import app.awwab.ui.theme.AmiriQuran
import kotlin.math.cos
import kotlin.math.sin

/** Shortcuts shown until the user has visited enough sites of their own. */
private val STARTER_SITES = listOf(
    Site("quran.com", "https://quran.com/ar", "القرآن الكريم"),
    Site("dorar.net", "https://dorar.net/", "الدرر السنية"),
    Site("ar.wikipedia.org", "https://ar.wikipedia.org/", "ويكيبيديا"),
    Site("google.com", "https://www.google.com/", "Google"),
)

/** The new-tab page: Awwab's mark, a search box, site shortcuts and a quiet reminder, over a faint geometric pattern. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomePage(a: BrowserActivity, store: BrowserStore, female: Boolean) {
    val history by store.history.collectAsState()
    val hidden by store.hidden.collectAsState()
    val sites = remember(history, hidden) {
        val own = topSites(history, hidden).map { o -> STARTER_SITES.firstOrNull { it.host == o.host }?.copy(url = o.url) ?: o }
        (own + STARTER_SITES.filter { s -> own.none { it.host == s.host } && s.host !in hidden }).take(8)
    }
    val c = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().background(c.background)) {
        GeometricPattern(c.primary.copy(alpha = 0.06f), Modifier.fillMaxSize())
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(56.dp))
            Box(Modifier.size(76.dp).clip(CircleShape).background(colorResource(R.color.ic_launcher_background)), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.size(110.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, color = c.primary, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(24.dp))

            // Like Chrome: tapping the box moves the cursor to the address bar.
            Surface(
                onClick = { a.focusAddress++ },
                shape = RoundedCornerShape(28.dp),
                color = c.surfaceContainerHigh,
                shadowElevation = 1.dp,
                modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp).height(54.dp),
            ) {
                Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Search, null, tint = c.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp))
                    Text(genderedStringResource(R.string.br_hint_m, R.string.br_hint_f), color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                }
            }
            Spacer(Modifier.height(28.dp))

            sites.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth().widthIn(max = 560.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { site ->
                        var menu by remember { mutableStateOf(false) }
                        Box(Modifier.weight(1f)) {
                            Column(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                    .combinedClickable(onClick = { a.load(site.url) }, onLongClick = { menu = true })
                                    .padding(vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(Modifier.size(54.dp).clip(CircleShape).background(c.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                                    SiteIcon(a, site.url, 30.dp)
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(site.title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 4.dp))
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.br_shortcut_remove)) }, onClick = { menu = false; a.hideSite(site.host) })
                            }
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            Spacer(Modifier.height(28.dp))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = c.surfaceContainerLow,
                border = androidx.compose.foundation.BorderStroke(1.dp, c.secondary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
            ) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        stringResource(if (female) R.string.br_ayah_f else R.string.br_ayah_m),
                        fontFamily = AmiriQuran, fontSize = 19.sp, lineHeight = 36.sp, textAlign = TextAlign.Center, color = c.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(if (female) R.string.br_ayah_ref_f else R.string.br_ayah_ref_m), style = MaterialTheme.typography.labelSmall, color = c.secondary)
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

/** A site's icon, or a coloured letter until the add-on has collected one (like Chrome's fallback tiles). */
@Composable
fun SiteIcon(a: BrowserActivity, url: String, size: Dp) {
    val icon = a.favicons.get(url)
    if (icon != null) {
        Image(icon, contentDescription = null, modifier = Modifier.size(size).clip(RoundedCornerShape(size / 5)))
        return
    }
    val host = BrowserUrls.host(url)?.removePrefix("www.").orEmpty()
    val palette = listOf(Color(0xFF2F6B4F), Color(0xFFB8893B), Color(0xFF3D6E8F), Color(0xFF8A4F6D), Color(0xFF5B6E2F), Color(0xFF6B4F2F))
    val bg = palette[(host.hashCode() and 0x7fffffff) % palette.size]
    Box(Modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Text(siteName(host).take(1).uppercase(), color = Color.White, fontSize = (size.value * 0.5f).sp, fontWeight = FontWeight.SemiBold)
    }
}

/** A light eight-pointed-star lattice, the classic khatam pattern, drawn as thin lines. */
@Composable
fun GeometricPattern(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cell = 72.dp.toPx()
        val r = cell * 0.36f
        val stroke = Stroke(width = 1.dp.toPx())
        fun star(cx: Float, cy: Float) {
            for (rot in listOf(0f, 45f)) {
                rotate(rot, Offset(cx, cy)) {
                    val p = Path().apply {
                        moveTo(cx - r, cy - r); lineTo(cx + r, cy - r); lineTo(cx + r, cy + r); lineTo(cx - r, cy + r); close()
                    }
                    drawPath(p, color, style = stroke)
                }
            }
            val ring = Path()
            for (i in 0..8) {
                val ang = Math.toRadians(i * 45.0 + 22.5)
                val x = cx + (r * 0.55f * cos(ang)).toFloat(); val y = cy + (r * 0.55f * sin(ang)).toFloat()
                if (i == 0) ring.moveTo(x, y) else ring.lineTo(x, y)
            }
            drawPath(ring, color, style = stroke)
        }
        var y = 0f
        var row = 0
        while (y < size.height + cell) {
            var x = if (row % 2 == 0) 0f else cell / 2
            while (x < size.width + cell) { star(x, y); x += cell }
            y += cell * 0.5f; row++
        }
    }
}
