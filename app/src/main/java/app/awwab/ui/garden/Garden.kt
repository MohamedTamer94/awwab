package app.awwab.ui.garden

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import app.awwab.R
import kotlinx.coroutines.delay
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Everything the garden shows. Nothing here ever stops growing, and a slip only pauses it:
 * - [cleanDays] grow the main tree (fruit from day 40, spreading after it), a grove from day 60, a stream from day 90.
 * - [flowers]: each urge left for Allah. Butterflies come to a garden with many.
 * - [fasts]: each fast hangs a lantern in the tree.
 * - [duhaDays]: soft morning light rays.
 * - [lessons]: stepping stones of the path up to the tree, one per finished day of the forty.
 * - [rain]: a gentle rain on a day with a slip. The garden is watered, not punished.
 */
data class GardenScene(
    val cleanDays: Int,
    val flowers: Int = 0,
    val fasts: Int = 0,
    val duhaDays: Int = 0,
    val lessons: Int = 0,
    val rain: Boolean = false,
)

enum class GardenStyle { CLASSIC, PAPER }

/** How the garden is drawn. Fixed now that the debug stage panel is gone; kept as one place to switch the look. */
object GardenLook {
    val style = GardenStyle.PAPER
    /** Hour of the day (0..24) to show instead of the real clock; null follows the clock. */
    val hour: Float? = null
}

/** The light of the day as numbers, so the sky can change smoothly through it. */
object DayCycle {
    private fun smooth(a: Float, b: Float, x: Float): Float {
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    private fun bump(h: Float, center: Float, width: Float): Float {
        val d = (h - center) / width
        return exp(-d * d)
    }

    /** 0 at night, 1 in full day; dawn around 5 to 7 and dusk around 17:30 to 19:30. */
    fun daylight(hour: Float): Float = smooth(5f, 7f, hour) * (1f - smooth(17.5f, 19.5f, hour))

    /** The orange glow near sunrise and sunset, 0..1. */
    fun warmth(hour: Float): Float = max(bump(hour, 6f, 0.9f), bump(hour, 18.4f, 1.0f))

    /** How far the sun is across its arc, 0 at 6:00 and 1 at 18:00 (outside that it is below the horizon). */
    fun sunProgress(hour: Float): Float = (hour - 6f) / 12f

    /** The moon crosses between 18:00 and 6:00. */
    fun moonProgress(hour: Float): Float = ((hour - 18f + 24f) % 24f) / 12f

    fun now(): Float = LocalTime.now().let { it.hour + it.minute / 60f }
}

object GardenStage {
    const val FRUIT_DAY = 40

    /** Days at which the garden changes, in order. After the last one, every full year does. */
    val milestones = listOf(1, 3, 7, 14, 30, FRUIT_DAY, 60, 90, 180, 365)

    @StringRes
    fun nameFor(cleanDays: Int): Int = when {
        cleanDays <= 0 -> R.string.garden_stage_seed
        cleanDays < 3 -> R.string.garden_stage_sprout
        cleanDays < 7 -> R.string.garden_stage_seedling
        cleanDays < 14 -> R.string.garden_stage_sapling
        cleanDays < 30 -> R.string.garden_stage_young
        cleanDays < FRUIT_DAY -> R.string.garden_stage_tree
        cleanDays < 60 -> R.string.garden_stage_fruit
        cleanDays < 180 -> R.string.garden_stage_grove
        cleanDays < 365 -> R.string.garden_stage_garden
        else -> R.string.garden_stage_rawda
    }

    /** The next day the garden visibly changes (never null: past a year it is the next anniversary). */
    fun nextMilestone(cleanDays: Int): Int =
        milestones.firstOrNull { it > cleanDays } ?: ((cleanDays / 365) + 1) * 365

    /** Extra trees around the main one, which grow in number for as long as the person keeps going. */
    fun groveTrees(cleanDays: Int): Int = when {
        cleanDays < 60 -> 0
        cleanDays < 90 -> 2
        cleanDays < 180 -> 4
        cleanDays < 365 -> 6
        cleanDays < 730 -> 8
        else -> 10
    }

    fun hasStream(cleanDays: Int) = cleanDays >= 90
}

private const val MAX_FLOWERS_DRAWN = 40
private const val MAX_LANTERNS = 12
private const val MAX_STONES = 40

private val SkyTopDay = Color(0xFF8CCBE3)
private val SkyBottomDay = Color(0xFFF7EBCB)
private val SkyTopNight = Color(0xFF08131D)
private val SkyBottomNight = Color(0xFF254258)
private val SkyTopDusk = Color(0xFF5C5C9C)
private val SkyBottomDusk = Color(0xFFF6A56B)
private val Trunk = Color(0xFF8A6A4A)
private val Gold = Color(0xFFE0A93B)
private val LeafDay = Color(0xFF3D8062)
private val LeafNight = Color(0xFF2B6B54)

/** The colours of one moment: lerped between night and day, then warmed toward dusk or dawn. */
private class Palette(hour: Float, rain: Boolean) {
    val day: Float = DayCycle.daylight(hour) * (if (rain) 0.7f else 1f)
    val warm: Float = DayCycle.warmth(hour) * (if (rain) 0.4f else 1f)
    val night: Float = 1f - day
    val skyTop: Color = lerp(lerp(SkyTopNight, SkyTopDay, day), SkyTopDusk, warm * 0.55f).let { if (rain) lerp(it, Color(0xFF6C7C88), 0.45f) else it }
    val skyBottom: Color = lerp(lerp(SkyBottomNight, SkyBottomDay, day), SkyBottomDusk, warm * 0.85f).let { if (rain) lerp(it, Color(0xFFB9C4C8), 0.45f) else it }
    val far: Color = lerp(Color(0xFF16352E), Color(0xFFB5D6BE), day).let { lerp(it, Color(0xFFD9A08A), warm * 0.25f) }
    val mid: Color = lerp(Color(0xFF1B4236), Color(0xFF93C4A2), day).let { lerp(it, Color(0xFFC98E6E), warm * 0.2f) }
    val near: Color = lerp(Color(0xFF1F4A3A), Color(0xFF7DB893), day)
    val nearDeep: Color = lerp(Color(0xFF173A2E), Color(0xFF5E9D79), day)
    val leaf: Color = lerp(LeafNight, LeafDay, day)
    val water: Color = lerp(Color(0xFF3F6F86), Color(0xFF7CC1D6), day)
    val cloud: Color = lerp(Color.White, Color(0xFFFFD3B0), warm)
}

@Composable
fun GardenCanvas(scene: GardenScene, modifier: Modifier = Modifier) {
    val paper = GardenLook.style == GardenStyle.PAPER
    val clock = rememberInfiniteTransition(label = "garden")
    val sway = clock.animateFloat(0f, 1f, infiniteRepeatable(tween(7000, easing = LinearEasing), RepeatMode.Restart), label = "sway")
    val drift = clock.animateFloat(0f, 1f, infiniteRepeatable(tween(70_000, easing = LinearEasing), RepeatMode.Restart), label = "drift")
    val twinkle = clock.animateFloat(0f, 1f, infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Reverse), label = "twinkle")
    val flap = clock.animateFloat(0f, 1f, infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse), label = "flap")
    val flutter = clock.animateFloat(0f, 1f, infiniteRepeatable(tween(26_000, easing = LinearEasing), RepeatMode.Restart), label = "flutter")
    val fall = clock.animateFloat(0f, 1f, infiniteRepeatable(tween(16_000, easing = LinearEasing), RepeatMode.Restart), label = "fall")
    val rainT = clock.animateFloat(0f, 1f, infiniteRepeatable(tween(850, easing = LinearEasing), RepeatMode.Restart), label = "rain")

    // The real clock, checked every minute; a debug override can hold any hour still.
    var live by remember { mutableFloatStateOf(DayCycle.now()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); live = DayCycle.now() } }

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val hour = GardenLook.hour ?: live
        val pal = Palette(hour, scene.rain)
        val baseY = h * 0.80f
        val days = scene.cleanDays

        // Sky: a smooth gradient, or flat paper bands.
        if (paper) {
            val bands = 6
            for (i in 0 until bands) {
                drawRect(lerp(pal.skyTop, pal.skyBottom, i / (bands - 1f)), Offset(0f, baseY * i / bands), Size(w, baseY / bands + 2f))
            }
        } else {
            drawRect(Brush.verticalGradient(listOf(pal.skyTop, pal.skyBottom), endY = baseY))
        }
        drawStars(w, h, pal.night * 0.9f, twinkle.value)
        val sun = skyPoint(w, h, DayCycle.sunProgress(hour))
        val moon = skyPoint(w, h, DayCycle.moonProgress(hour))
        if (pal.day > 0.02f) drawSun(sun, h, pal, paper, scene.duhaDays)
        if (pal.night > 0.4f) drawMoon(moon, h, pal, paper)
        drawClouds(w, h, drift.value, pal, paper)

        if (days >= 14 && !scene.rain) drawBirds(w, h, drift.value, if (days >= 90) 4 else if (days >= 30) 3 else 2, pal)

        // Hills: far, middle, near.
        val farHill = hillPath(w, h, h * 0.58f, h * 0.46f, 0.3f)
        val midHill = hillPath(w, h, h * 0.68f, h * 0.58f, 0.7f)
        val nearHill = hillPath(w, h, baseY + h * 0.06f, baseY - h * 0.08f, 0.5f)
        if (paper) paperShadow(farHill, h)
        drawPath(farHill, pal.far)
        if (paper) paperShadow(midHill, h)
        drawPath(midHill, pal.mid)
        if (paper) paperShadow(nearHill, h)
        drawPath(nearHill, if (paper) Brush.verticalGradient(listOf(pal.near, pal.near), 0f, h) else Brush.verticalGradient(listOf(pal.near, pal.nearDeep), startY = baseY - h * 0.1f, endY = h))

        if (GardenStage.hasStream(days)) drawStream(w, h, baseY, pal, paper)
        if (scene.lessons > 0) drawStones(w, h, baseY, min(scene.lessons, MAX_STONES), pal, paper)

        // The grove: farther trees first, so nearer ones overlap them.
        val extra = GardenStage.groveTrees(days)
        for (i in 0 until extra) {
            val side = if (i % 2 == 0) -1 else 1
            val slot = i / 2
            val x = w / 2 + side * (w * 0.2f + slot * w * 0.085f + pseudo(i * 5 + 2) * w * 0.02f)
            val s = (0.55f - slot * 0.04f).coerceAtLeast(0.32f) * (0.9f + 0.2f * pseudo(i * 7 + 1))
            drawTree(Offset(x, hillY(x, w, baseY, h) + h * 0.01f), h * s, 0.8f, 0f, pal, sway.value + i * 0.13f, fruit = days >= 180 && i % 2 == 0, lanterns = 0, paper = paper)
        }

        // Flowers in fixed spots so they don't jump between frames.
        val petals = listOf(Color(0xFFE8A0A8), Gold, Color(0xFFF2F0E8), Color(0xFFB79AE0))
        for (i in 0 until min(scene.flowers, MAX_FLOWERS_DRAWN)) {
            val x = w * (0.04f + 0.92f * pseudo(i * 7 + 3))
            val y = hillY(x, w, baseY, h) + h * (0.035f + 0.1f * pseudo(i * 13 + 5))
            drawFlower(Offset(x, y), h * 0.0165f, petals[i % petals.size], paper)
        }

        // The main tree in front, with a lantern for each fast.
        val growthDays = (days - GardenStage.FRUIT_DAY).coerceAtLeast(0)
        val spread = ln(1f + growthDays / 60f) // keeps spreading, ever more slowly
        drawTree(
            Offset(w / 2, hillY(w / 2, w, baseY, h)), h, min(days, GardenStage.FRUIT_DAY) / GardenStage.FRUIT_DAY.toFloat(),
            spread, pal, sway.value, fruit = true, days = days, lanterns = min(scene.fasts, MAX_LANTERNS), paper = paper,
        )

        // Life: butterflies over the flowers by day, petals drifting from an older tree, fireflies at night.
        if (pal.day > 0.4f && !scene.rain) drawButterflies(w, h, baseY, min(scene.flowers / 6, 4), flutter.value, flap.value, petals)
        if (days >= 30) drawPetals(w, h, 6 + min((days - 30) / 30, 6), fall.value, pal.day)
        if (pal.night > 0.5f && days >= 7) drawFireflies(w, h, baseY, twinkle.value, 4 + min(days / 30, 8), pal.night)
        if (scene.rain) drawRain(w, h, rainT.value)
    }
}

/** Where the sun or moon is at [t] (0..1 along its arc): rising on the left, high in the middle, setting on the right. */
private fun skyPoint(w: Float, h: Float, t: Float): Offset {
    val c = t.coerceIn(-0.1f, 1.1f)
    return Offset(w * (0.12f + 0.76f * c), h * (0.52f - 0.40f * sin(PI.toFloat() * c)))
}

/** A hill from the left edge to the right edge; [edgeY] at the sides and [peakY] near [peakAt] (0..1). */
private fun hillPath(w: Float, h: Float, edgeY: Float, peakY: Float, peakAt: Float) = Path().apply {
    moveTo(0f, edgeY)
    cubicTo(w * peakAt * 0.5f, peakY, w * (peakAt + 0.25f), peakY, w, edgeY + h * 0.02f)
    lineTo(w, h); lineTo(0f, h); close()
}

private fun hillY(x: Float, w: Float, baseY: Float, h: Float): Float {
    // y on the near hill's quadratic approximation: endpoints at baseY + 0.06h, control at baseY - 0.08h.
    val t = x / w
    val y0 = baseY + h * 0.06f
    val yc = baseY - h * 0.08f
    return (1 - t) * (1 - t) * y0 + 2 * (1 - t) * t * yc + t * t * y0
}

/** Deterministic 0..1 value for index-based placement. */
private fun pseudo(n: Int): Float {
    val x = sin(n * 12.9898f) * 43758.547f
    return x - floor(x)
}

/** The soft shadow a paper layer casts on the one behind it: a few faint copies stepping up. */
private fun DrawScope.paperShadow(path: Path, h: Float) {
    for (k in 1..3) translate(top = -h * 0.006f * k) { drawPath(path, Color.Black.copy(alpha = 0.07f)) }
}

private fun DrawScope.drawSun(sun: Offset, h: Float, pal: Palette, paper: Boolean, duhaDays: Int) {
    val a = pal.day
    // Morning light rays: more days of Duha make them stronger.
    if (duhaDays > 0) {
        val strength = (0.05f + 0.13f * min(duhaDays, 30) / 30f) * a
        for (i in 0 until 9) {
            val ang = (PI * (0.12 + 0.76 * i / 8.0)).toFloat() // fanned downward
            val len = h * 0.9f
            val spread = 0.045f
            val p = Path().apply {
                moveTo(sun.x, sun.y)
                lineTo(sun.x + cos(ang - spread) * len, sun.y + sin(ang - spread) * len)
                lineTo(sun.x + cos(ang + spread) * len, sun.y + sin(ang + spread) * len)
                close()
            }
            drawPath(p, Color(0xFFFFF1B8).copy(alpha = strength * (if (i % 2 == 0) 1f else 0.6f)))
        }
    }
    val color = lerp(Color(0xFFFFE08A), Color(0xFFFFB26B), pal.warm)
    if (paper) {
        drawCircle(color.copy(alpha = 0.25f * a), h * 0.13f, sun)
        drawCircle(color.copy(alpha = 0.4f * a), h * 0.095f, sun)
        drawCircle(color.copy(alpha = a), h * 0.065f, sun)
    } else {
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.4f * a), color.copy(alpha = 0f)), sun, h * 0.3f), h * 0.3f, sun)
        drawCircle(color.copy(alpha = a), h * 0.065f, sun)
    }
}

private fun DrawScope.drawMoon(moon: Offset, h: Float, pal: Palette, paper: Boolean) {
    val a = ((pal.night - 0.4f) / 0.6f).coerceIn(0f, 1f)
    val glow = Color(0xFFF4E9C8)
    if (paper) {
        drawCircle(glow.copy(alpha = 0.16f * a), h * 0.1f, moon)
    } else {
        drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.27f * a), glow.copy(alpha = 0f)), moon, h * 0.28f), h * 0.28f, moon)
    }
    // A real crescent: the moon's disc with a second disc cut out of it, so it is one shape and nothing is drawn over the sky.
    val r = h * 0.06f
    val disc = Path().apply { addOval(Rect(Offset(moon.x - r, moon.y - r), Size(r * 2, r * 2))) }
    val bite = Path().apply {
        val c = Offset(moon.x + r * 0.5f, moon.y - r * 0.18f)
        val br = r * 0.86f
        addOval(Rect(Offset(c.x - br, c.y - br), Size(br * 2, br * 2)))
    }
    val crescent = Path.combine(PathOperation.Difference, disc, bite)
    if (paper) translate(left = r * 0.06f, top = r * 0.1f) { drawPath(crescent, Color.Black.copy(alpha = 0.12f * a)) }
    drawPath(crescent, Color(0xFFF3EBD0).copy(alpha = a))
}

private fun DrawScope.drawStars(w: Float, h: Float, alpha: Float, twinkle: Float) {
    if (alpha < 0.05f) return
    for (i in 0 until 26) {
        val a = (0.35f + 0.5f * (if (i % 2 == 0) twinkle else 1f - twinkle)) * alpha
        drawCircle(Color.White.copy(alpha = a), h * (0.003f + 0.003f * pseudo(i)), Offset(w * pseudo(i * 3 + 11), h * 0.5f * pseudo(i * 5 + 7)))
    }
}

private fun DrawScope.drawClouds(w: Float, h: Float, drift: Float, pal: Palette, paper: Boolean) {
    val a = if (pal.day > 0.05f) (pal.day * 0.8f).coerceAtLeast(0f) else return
    for (i in 0 until 3) {
        val x = ((pseudo(i * 4 + 1) + drift * (1f + i * 0.4f)) % 1f) * (w * 1.4f) - w * 0.2f
        val y = h * (0.1f + 0.12f * i + 0.04f * pseudo(i))
        val r = h * (0.04f + 0.012f * i)
        fun cloud(color: Color, dy: Float) {
            drawCircle(color, r, Offset(x, y + dy)); drawCircle(color, r * 1.25f, Offset(x + r * 1.1f, y - r * 0.2f + dy))
            drawCircle(color, r * 0.9f, Offset(x + r * 2.2f, y + r * 0.1f + dy))
            drawRect(color, Offset(x - r * 0.6f, y + dy), Size(r * 3.8f, r * 0.7f))
        }
        if (paper) cloud(Color.Black.copy(alpha = 0.06f * a), r * 0.25f)
        cloud(pal.cloud.copy(alpha = a), 0f)
    }
}

private fun DrawScope.drawStream(w: Float, h: Float, baseY: Float, pal: Palette, paper: Boolean) {
    val p = Path().apply {
        moveTo(w * 0.16f, h * 1.02f)
        cubicTo(w * 0.1f, h * 0.93f, w * 0.34f, h * 0.88f, w * 0.3f, baseY + h * 0.04f)
    }
    if (paper) drawPath(p, Color.Black.copy(alpha = 0.12f), style = Stroke(width = h * 0.056f, cap = StrokeCap.Round))
    drawPath(p, pal.water.copy(alpha = 0.9f), style = Stroke(width = h * 0.05f, cap = StrokeCap.Round))
    drawPath(p, Color.White.copy(alpha = 0.25f * pal.day + 0.08f), style = Stroke(width = h * 0.012f, cap = StrokeCap.Round))
}

/** One stone for each finished day of the forty, laid from the front edge up to the foot of the tree. */
private fun DrawScope.drawStones(w: Float, h: Float, baseY: Float, count: Int, pal: Palette, paper: Boolean) {
    val p0 = Offset(w * 0.8f, h * 1.01f)
    val p1 = Offset(w * 0.28f, h * 0.9f)
    val p2 = Offset(w * 0.52f, hillY(w / 2, w, baseY, h) + h * 0.02f)
    val stone = lerp(Color(0xFF9FA6A0), Color(0xFFEFE6D2), pal.day)
    for (i in 0 until count) {
        val t = i / (MAX_STONES - 1f)
        val x = (1 - t) * (1 - t) * p0.x + 2 * (1 - t) * t * p1.x + t * t * p2.x
        val y = (1 - t) * (1 - t) * p0.y + 2 * (1 - t) * t * p1.y + t * t * p2.y
        val sw = w * (0.05f - 0.032f * t) * (0.9f + 0.2f * pseudo(i * 3 + 1))
        val sh = sw * 0.46f
        if (paper) drawOval(Color.Black.copy(alpha = 0.16f), Offset(x - sw / 2, y - sh / 2 + sh * 0.22f), Size(sw, sh))
        drawOval(stone, Offset(x - sw / 2, y - sh / 2), Size(sw, sh))
        if (!paper) drawOval(Color.White.copy(alpha = 0.25f), Offset(x - sw * 0.35f, y - sh * 0.4f), Size(sw * 0.5f, sh * 0.3f))
    }
}

private fun DrawScope.drawBirds(w: Float, h: Float, drift: Float, count: Int, pal: Palette) {
    val ink = lerp(Color(0xFFCBD3D8), Color(0xFF3F5A52), pal.day)
    for (i in 0 until count) {
        val x = ((1f - drift * (1f + i * 0.3f) + pseudo(i * 9 + 2)) % 1f) * (w * 1.2f) - w * 0.1f
        val y = h * (0.16f + 0.1f * i) + sin((drift * 30f + i) * 1.3f) * h * 0.008f
        val s = h * 0.014f
        val p = Path().apply {
            moveTo(x - s * 1.6f, y)
            quadraticTo(x - s * 0.6f, y - s * 1.2f, x, y)
            quadraticTo(x + s * 0.6f, y - s * 1.2f, x + s * 1.6f, y)
        }
        drawPath(p, ink, style = Stroke(width = h * 0.004f, cap = StrokeCap.Round))
    }
}

private fun DrawScope.drawFireflies(w: Float, h: Float, baseY: Float, twinkle: Float, count: Int, night: Float) {
    for (i in 0 until count) {
        val x = w * (0.08f + 0.84f * pseudo(i * 6 + 4))
        val y = baseY - h * (0.02f + 0.3f * pseudo(i * 8 + 3))
        val a = (0.2f + 0.8f * (if (i % 2 == 0) twinkle else 1f - twinkle)) * night
        drawCircle(Color(0xFFF4E58A).copy(alpha = a * 0.25f), h * 0.014f, Offset(x, y))
        drawCircle(Color(0xFFF4E58A).copy(alpha = a), h * 0.0045f, Offset(x, y))
    }
}

/** Butterflies wander over the flowers: one for about every six urges left for Allah, up to four. */
private fun DrawScope.drawButterflies(w: Float, h: Float, baseY: Float, count: Int, t: Float, flap: Float, colors: List<Color>) {
    for (k in 0 until count) {
        val cx = w * (0.2f + 0.6f * pseudo(k * 5 + 1))
        val cy = baseY - h * (0.04f + 0.1f * pseudo(k * 3 + 2))
        val x = cx + sin((t * (1f + k * 0.35f) + k * 0.2f) * 2 * PI.toFloat()) * w * 0.08f
        val y = cy + sin((t * 2f * (1f + k * 0.3f) + k * 0.4f) * 2 * PI.toFloat()) * h * 0.035f
        val s = h * 0.012f
        val wing = (0.25f + 0.75f * abs(sin(flap * PI.toFloat() * 0.5f + 0.6f)))
        val col = colors[(k + 1) % colors.size]
        drawOval(col, Offset(x - s * 1.7f * wing, y - s), Size(s * 1.7f * wing, s * 1.5f))
        drawOval(col, Offset(x, y - s), Size(s * 1.7f * wing, s * 1.5f))
        drawLine(Color(0xFF4A3B32), Offset(x, y - s * 0.7f), Offset(x, y + s * 0.8f), s * 0.3f, StrokeCap.Round)
    }
}

/** Blossom petals loosening from the tree and drifting down. */
private fun DrawScope.drawPetals(w: Float, h: Float, count: Int, t: Float, day: Float) {
    for (i in 0 until count) {
        val phase = (t * (0.8f + 0.5f * pseudo(i * 2 + 1)) + pseudo(i * 7 + 5)) % 1f
        val x = w * (0.3f + 0.4f * pseudo(i * 3 + 2)) + sin((phase * 3f + i) * 2f) * w * 0.04f
        val y = h * (0.28f + 0.55f * phase)
        val fade = if (phase > 0.85f) (1f - phase) / 0.15f else 1f
        drawOval(Color(0xFFF6C1CB).copy(alpha = 0.85f * fade * (0.5f + 0.5f * day)), Offset(x, y), Size(h * 0.011f, h * 0.007f))
    }
}

private fun DrawScope.drawRain(w: Float, h: Float, t: Float) {
    for (i in 0 until 70) {
        val speed = 1f + 0.5f * pseudo(i * 2 + 3)
        val x = w * pseudo(i * 5 + 1)
        val y = (((t * speed) + pseudo(i * 9 + 4)) % 1f) * h * 1.1f - h * 0.05f
        drawLine(Color.White.copy(alpha = 0.45f), Offset(x, y), Offset(x - h * 0.008f, y + h * 0.035f), 1.5f, StrokeCap.Round)
    }
}

/**
 * A tree rooted at [base], [h] being the scene height it is scaled from. [g] (0..1) is the growth up to day 40;
 * [spread] (>= 0) the extra spreading after it. With [days] below 7 it draws a seed or a sprout instead.
 * A lantern hangs in the canopy for each of [lanterns].
 */
private fun DrawScope.drawTree(
    base: Offset, h: Float, g: Float, spread: Float, pal: Palette,
    sway: Float, fruit: Boolean, lanterns: Int, paper: Boolean, days: Int = 99,
) {
    val leaf = pal.leaf
    if (days <= 0) {
        drawOval(Trunk, topLeft = Offset(base.x - h * 0.025f, base.y - h * 0.018f), size = Size(h * 0.05f, h * 0.034f))
        return
    }
    if (days < 7) {
        val stemH = h * (0.12f + 0.03f * days)
        val stem = Path().apply {
            moveTo(base.x, base.y)
            cubicTo(base.x, base.y - stemH * 0.4f, base.x + h * 0.016f, base.y - stemH * 0.7f, base.x, base.y - stemH)
        }
        drawPath(stem, leaf, style = Stroke(width = h * 0.02f, cap = StrokeCap.Round))
        val pairs = if (days < 3) 1 else 2
        for (k in 0 until pairs) {
            val y = base.y - stemH * (1f - k * 0.4f)
            val size = h * (0.1f - k * 0.02f)
            drawLeaf(Offset(base.x, y), size, -1, leaf)
            drawLeaf(Offset(base.x, y - h * 0.01f), size * 1.05f, 1, leaf)
        }
        return
    }
    val wob = sin(sway * 2 * PI.toFloat())
    val big = 1f + 0.16f * spread.coerceAtMost(2.2f)
    val trunkH = h * (0.18f + 0.22f * g) * (1f + 0.05f * spread)
    val trunkW = h * (0.022f + 0.04f * g) * (1f + 0.1f * spread)
    val top = Offset(base.x, base.y - trunkH)
    val trunkPath = Path().apply {
        moveTo(base.x - trunkW, base.y)
        quadraticTo(base.x - trunkW * 0.35f, base.y - trunkH * 0.5f, top.x - trunkW * 0.3f, top.y)
        lineTo(top.x + trunkW * 0.3f, top.y)
        quadraticTo(base.x + trunkW * 0.35f, base.y - trunkH * 0.5f, base.x + trunkW, base.y)
        close()
    }
    val trunk = lerp(Color(0xFF4F3F33), Trunk, pal.day * 0.6f + 0.4f)
    drawPath(trunkPath, trunk)
    if (paper) translate(left = -trunkW * 0.35f) { drawPath(trunkPath, Color.White.copy(alpha = 0.1f)) } // a lighter strip, like a second paper layer
    // Roots flare out a little on an older tree.
    if (spread > 0.3f) {
        drawLine(trunk, Offset(base.x - trunkW * 0.7f, base.y - trunkW * 0.3f), Offset(base.x - trunkW * 1.9f, base.y + trunkW * 0.15f), trunkW * 0.5f, StrokeCap.Round)
        drawLine(trunk, Offset(base.x + trunkW * 0.7f, base.y - trunkW * 0.3f), Offset(base.x + trunkW * 1.9f, base.y + trunkW * 0.15f), trunkW * 0.5f, StrokeCap.Round)
    }
    val r = h * (0.1f + 0.14f * g) * big
    val shade = lerp(leaf, Color.Black, 0.22f)
    val blobs = listOf(Offset(0f, -0.35f) to 1f, Offset(-0.7f, 0.05f) to 0.75f, Offset(0.7f, 0.05f) to 0.75f, Offset(0f, 0.25f) to 0.85f,
        Offset(-0.45f, -0.2f) to 0.6f, Offset(0.45f, -0.2f) to 0.6f)
    fun at(o: Offset, extraX: Float = 0f, extraY: Float = 0f) = Offset(top.x + o.x * r + extraX, top.y + o.y * r + extraY)
    // Paper: the whole canopy casts a soft shadow on the hill behind it.
    if (paper) blobs.forEach { (o, s) -> drawCircle(Color.Black.copy(alpha = 0.12f), r * s, at(o, r * 0.06f, r * 0.14f)) }
    // Shadowed layer first, then the lit canopy a little higher and swaying.
    blobs.forEach { (o, s) -> drawCircle(shade, r * s, at(o, 0f, r * 0.07f)) }
    blobs.forEachIndexed { i, (o, s) ->
        drawCircle(leaf.copy(alpha = if (i == 0) 1f else 0.94f), r * s * 0.97f, at(o, wob * r * 0.02f * (1 + o.y)))
    }
    // Paper: a third, lighter layer of leaves on top gives the stacked cut-out look.
    if (paper) {
        val light = lerp(leaf, Color.White, 0.2f)
        blobs.take(4).forEach { (o, s) -> drawCircle(light, r * s * 0.55f, at(o, wob * r * 0.025f - r * 0.08f, -r * 0.1f)) }
    }
    if (fruit && days >= GardenStage.FRUIT_DAY) {
        val fruits = min(32, 3 + (days - GardenStage.FRUIT_DAY) / 8)
        for (i in 0 until fruits) {
            val a = pseudo(i * 5 + 1) * 6.283f
            val d = r * (0.3f + 0.65f * pseudo(i * 11 + 2))
            val c = Offset(top.x + cos(a) * d + wob * r * 0.02f, top.y - r * 0.05f + sin(a) * d * 0.8f)
            drawCircle(Gold, r * 0.085f, c)
            if (!paper) drawCircle(Color.White.copy(alpha = 0.35f), r * 0.025f, c + Offset(-r * 0.025f, -r * 0.025f))
        }
    }
    // A lantern for every fast: hung from the canopy, glowing more as the light goes.
    for (i in 0 until lanterns) {
        val a = (PI * (0.12 + 0.76 * pseudo(i * 4 + 1))).toFloat()
        val d = r * (0.45f + 0.5f * pseudo(i * 6 + 3))
        val x = top.x + cos(a) * d + wob * r * 0.03f
        val y = top.y + sin(a) * d * 0.85f + r * 0.1f
        val lw = r * 0.075f
        val lh = r * 0.11f
        drawLine(Color(0xFF5A4636), Offset(x, y - lh * 0.9f), Offset(x, y), r * 0.012f)
        drawCircle(Color(0xFFFFD27A).copy(alpha = 0.12f + 0.38f * pal.night), r * 0.16f, Offset(x, y + lh * 0.5f))
        if (paper) drawRoundRect(Color.Black.copy(alpha = 0.15f), Offset(x - lw / 2 + lw * 0.1f, y + lh * 0.1f), Size(lw, lh), androidx.compose.ui.geometry.CornerRadius(lw * 0.4f))
        drawRoundRect(Color(0xFFE9A83A), Offset(x - lw / 2, y), Size(lw, lh), androidx.compose.ui.geometry.CornerRadius(lw * 0.4f))
        drawRoundRect(Color(0xFFFFF0B5).copy(alpha = 0.5f + 0.5f * pal.night), Offset(x - lw * 0.25f, y + lh * 0.2f), Size(lw * 0.5f, lh * 0.55f), androidx.compose.ui.geometry.CornerRadius(lw * 0.25f))
    }
}

private fun DrawScope.drawLeaf(at: Offset, size: Float, dir: Int, color: Color) {
    val p = Path().apply {
        moveTo(at.x, at.y)
        quadraticTo(at.x + dir * size * 0.9f, at.y - size * 0.75f, at.x + dir * size * 1.1f, at.y - size * 0.05f)
        quadraticTo(at.x + dir * size * 0.5f, at.y + size * 0.2f, at.x, at.y)
    }
    drawPath(p, color)
}

private fun DrawScope.drawFlower(at: Offset, r: Float, petal: Color, paper: Boolean) {
    if (paper) drawCircle(Color.Black.copy(alpha = 0.14f), r * 1.9f, at + Offset(r * 0.3f, r * 0.5f))
    for (k in 0 until 5) {
        val a = k * 1.2566f
        drawCircle(petal, radius = r, center = Offset(at.x + cos(a) * r, at.y + sin(a) * r))
    }
    drawCircle(Color(0xFFF4D35E), radius = r * 0.8f, center = at)
}
