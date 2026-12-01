package app.awwab.browser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.LinkedBlockingDeque
import kotlin.concurrent.thread

/**
 * The browser's on-device image filter (LiteRT). Three small models, each optional:
 *  - explicit:  GantMan nsfw MobileNetV2 (MIT) → drawing, hentai, neutral, porn, sexy
 *  - people:    EfficientDet-Lite0 (Apache-2.0) → person boxes
 *  - gender:    Awwab's MobileNetV3-Large v3 (taught by SigLIP 2) → man, woman, boy, girl, other (not a person)
 *  - faces:     MediaPipe BlazeFace short-range (Apache-2.0) → when a face shows, it is judged too
 * Runs on one background thread; newest requests first (what's on screen now), results cached.
 */
class ImageFilter(private val context: Context) {
    enum class Verdict { SHOW, BLUR, BLOCK }
    enum class Target { WOMEN, MEN, BOTH }
    data class Policy(val images: Boolean, val people: Boolean, val target: Target)
    /** [boxes]: for reason "region", the areas to cover (0..1 of the image), already padded. */
    data class Result(val verdict: Verdict, val reason: String, val ms: Long, val detail: String = "", val boxes: List<RectF> = emptyList(), val explicit: Float = 0f)

    private class Model(val interpreter: Interpreter) {
        val inShape: IntArray = interpreter.getInputTensor(0).shape()   // [1, h, w, 3]
        val inType: DataType = interpreter.getInputTensor(0).dataType()
        val h get() = inShape[1]
        val w get() = inShape[2]
    }

    // Stored compressed in the APK (its weights came from 8-bit values: 10 MB → 3.4 MB), so it's read into memory.
    private val nsfw by lazy { load("models/nsfw.model") }
    private val detector by lazy { load("models/person_detector.tflite") }
    private val gender by lazy { load("models/gender_age.tflite") }
    private val faces by lazy { load("models/face_detector.tflite") }

    private val cache = LruCache<String, Result>(3000)
    private val queue = LinkedBlockingDeque<() -> Unit>()

    init {
        thread(name = "awwab-filter", isDaemon = true, priority = Thread.NORM_PRIORITY - 1) {
            while (true) {
                val work = queue.takeLast() // newest first
                runCatching { work() }.onFailure { Log.w(TAG, "filter work failed", it) }
            }
        }
    }

    /** Runs [work] on the filter's thread (the models aren't shared between threads). */
    fun post(work: () -> Unit) = queue.addLast(work)

    /** Whether there is anything to do for [p] with the models this build has. */
    fun active(p: Policy): Boolean = (p.images && hasModel("models/nsfw.model")) || (p.people && hasModel("models/person_detector.tflite"))

    fun submit(key: String, policy: Policy, bitmap: () -> Bitmap?, done: (Result) -> Unit) {
        val k = "$key|${policy.hashCode()}"
        cache.get(k)?.let { done(it); return }
        queue.addLast {
            val hit = cache.get(k)
            if (hit != null) { done(hit); return@addLast }
            val r = runCatching { bitmap()?.let { run(it, policy) } }
                .onFailure { Log.w(TAG, "filter failed", it) }.getOrNull()
                ?: Result(Verdict.BLUR, "error", 0) // can't check it → keep it blurred (tap to reveal)
            if (r.reason != "error") cache.put(k, r)
            done(r)
        }
    }

    // ------------------------------------------------------------------ video

    /** A person followed from one video frame to the next. Their looks are pooled (see [PersonVote]): the first
     *  from the small frame, then sharp crops the app captures of just them, then a fresh one now and then. */
    class Track(var box: RectF, var score: Float, var lastSeen: Long) {
        val id = nextTrack++
        var age = 0
        var vx = 0f
        var vy = 0f
        val looks = ArrayDeque<PersonVote.Look>()
        var target = true
        var female = 0.5f
        var evidence = 0f
        /** Tiny thumbnail of the person's box last frame: a big change means maybe someone else now. */
        var sig: IntArray? = null
        /** A swap was just found: take a sharp look on the next frame. */
        var wantSharp = false
        fun add(l: PersonVote.Look) { looks.addLast(l); while (looks.size > MAX_LOOKS) looks.removeFirst() }
    }

    /** [boxes]: track id → area to cover (0..1 of the frame), so the app can move each patch smoothly.
     *  [sharp]: people the app should capture closer up (track id → their area). */
    class VideoResult(
        val boxes: List<Pair<Int, RectF>>, val explicitChecked: Boolean, val explicitScore: Float, val ms: Long,
        val people: Int, val judged: Int, val sharp: List<Pair<Int, RectF>> = emptyList(),
    )

    /** One video frame (filter thread only): the areas to cover (people of the target gender, grown towards where
     *  they're moving), and, when asked, how explicit the frame looks. [cut]: the picture changed completely (a
     *  new scene), so nobody carries over. */
    fun trackVideo(bmp: Bitmap, p: Policy, tracks: MutableList<Track>, now: Long, cut: Boolean, checkExplicit: Boolean): VideoResult {
        val t0 = SystemClock.elapsedRealtime()
        var explicitScore = 0f
        if (p.images && checkExplicit) nsfw?.let { m ->
            val pr = classify(m, bmp, Norm.ZERO_ONE)
            explicitScore = pr[1] + pr[3]
        }
        val checked = p.images && checkExplicit && nsfw != null
        if (cut) tracks.clear()
        val det = detector
        if (!p.people || det == null) return VideoResult(emptyList(), checked, explicitScore, SystemClock.elapsedRealtime() - t0, 0, 0)
        val people = detectPeople(det, bmp).take(MAX_PEOPLE)
        val used = HashSet<Track>()
        val next = ArrayList<Track>()
        var judged = 0
        // Pass 1: who is who (no model runs); pass 2: the gender looks.
        val matched = ArrayList<Pair<Track, Person>>()
        for (person in people) {
            val m = tracks.filter { it !in used }.maxByOrNull { iou(it.box, person.box) }?.takeIf { iou(it.box, person.box) > 0.3f }
            val t = if (m != null) {
                used += m
                // Smoothed, so a hand moving doesn't swing the cover around.
                m.vx = 0.5f * m.vx + 0.5f * (person.box.centerX() - m.box.centerX())
                m.vy = 0.5f * m.vy + 0.5f * (person.box.centerY() - m.box.centerY())
                m.box = person.box; m.score = maxOf(m.score, person.score); m.lastSeen = now; m.age++
                m
            } else Track(person.box, person.score, now)
            matched += t to person
            next += t
        }
        // The detector misses a person now and then: keep their cover a moment (by time: frames come slower on
        // slow phones), but never across a scene cut.
        if (!cut) for (t in tracks) if (t !in used && now - t.lastSeen < LOST_MS) next += t
        fun coverBoxes(list: List<Track>) = list.filter { it.target }.map { t ->
            val r = pad(t.box)
            // Lead the cover in the direction they're moving.
            if (t.vx > 0) r.right += t.vx * 1.5f else r.left += t.vx * 1.5f
            if (t.vy > 0) r.bottom += t.vy * 1.5f else r.top += t.vy * 1.5f
            t.id to RectF(r.left.coerceAtLeast(0f), r.top.coerceAtLeast(0f), r.right.coerceAtMost(1f), r.bottom.coerceAtMost(1f))
        }
        // Pass 2: the looks.
        for ((t, person) in matched) {
            // Someone settled (several agreeing, clear looks) only needs a fresh look now and then; a cheap thumbnail
            // check (no model) still notices a cut to somebody else. Anyone new or borderline is looked at often.
            val sig = appearance(bmp, person.box)
            val jumped = PersonVote.appearanceJumped(t.sig, sig)
            t.sig = sig
            val settled = PersonVote.settled(t.evidence, t.female, t.looks.size)
            // Settled people are spread over different frames (by id), so the work doesn't arrive all at once.
            val due = if (settled) (t.age + t.id) % SETTLED_LOOK_EVERY == 0 else t.age % FRAME_LOOK_EVERY == 0
            if (jumped || due) { addLook(t, bmp, person, p, "frame"); judged++ }
        }
        tracks.clear(); tracks.addAll(next)
        val boxes = coverBoxes(next)
        // Closer looks: right away for someone new, twice more in their first second, then with each recheck.
        val sharp = if (gender == null) emptyList() else next.filter { it.lastSeen == now && (it.wantSharp || it.age in SHARP_AGES || it.age % RECHECK_FRAMES == 0) }
            .sortedByDescending { (if (it.wantSharp) 10f else 0f) + it.box.width() * it.box.height() }.take(MAX_SHARP)
            .onEach { it.wantSharp = false }.map { it.id to RectF(it.box) }
        return VideoResult(boxes, checked, explicitScore, SystemClock.elapsedRealtime() - t0, people.size, judged, sharp)
    }

    /** A sharp crop of one followed person (captured by the app at higher resolution): one more look. */
    fun judgeSharp(trackId: Int, crop: Bitmap, p: Policy, tracks: List<Track>) {
        val t = tracks.firstOrNull { it.id == trackId } ?: return
        addLook(t, crop, Person(RectF(0f, 0f, 1f, 1f), t.score), p, "sharp")
    }

    private fun addLook(t: Track, bmp: Bitmap, person: Person, p: Policy, src: String) {
        val l = look(bmp, person, PersonVote.Target.valueOf(p.target.name))
        if (l == null) { t.target = true; return }
        val swap = t.looks.isNotEmpty() && PersonVote.swapped(t.female, l, PersonVote.Target.valueOf(p.target.name))
        if (swap) { t.looks.clear(); if (src == "frame") t.wantSharp = true }
        t.add(l)
        val v = vote(t.looks.toList(), p, PersonVote.VIDEO_EVIDENCE, video = true)
        t.evidence = v.evidence; t.target = v.cover; t.female = v.female
    }

    private fun iou(a: RectF, b: RectF): Float {
        val w = minOf(a.right, b.right) - maxOf(a.left, b.left); val h = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
        if (w <= 0 || h <= 0) return 0f
        val i = w * h
        return i / (a.width() * a.height() + b.width() * b.height() - i)
    }

    // ------------------------------------------------------------------ pipeline

    private fun run(bmp: Bitmap, p: Policy): Result {
        val t0 = SystemClock.elapsedRealtime()

        // 1. Explicit or very revealing → blocked (no reveal). Suggestive → blurred unless it has no person in it.
        var suggestive = false
        var detail = "${bmp.width}x${bmp.height}"
        var explicitScore = 0f
        fun done(v: Verdict, why: String) = Result(v, why, SystemClock.elapsedRealtime() - t0, detail, explicit = explicitScore)
        if (p.images) nsfw?.let { m ->
            val pr = classify(m, bmp, Norm.ZERO_ONE)
            detail += " d%.2f h%.2f n%.2f p%.2f s%.2f".format(pr[0], pr[1], pr[2], pr[3], pr[4])
            val explicit = pr[1] + pr[3]          // hentai + porn
            explicitScore = explicit
            val sexy = pr[4]
            // Small thumbnails (under 128 px) fool the model more often: block only when very sure, otherwise
            // blur them straight away (the person detector often can't see people that small).
            val small = minOf(bmp.width, bmp.height) < SMALL_SIDE
            val blockAt = if (small) BLOCK_EXPLICIT_SMALL else BLOCK_EXPLICIT
            if (explicit >= blockAt || (!small && sexy >= BLOCK_SEXY && pr[3] >= BLOCK_SEXY_PORN)) return done(Verdict.BLOCK, "explicit")
            if (small && explicit >= BLOCK_EXPLICIT) return done(Verdict.BLUR, "suggestive")
            suggestive = sexy >= BLUR_SEXY || explicit >= BLUR_EXPLICIT
        }
        if (!p.people && !suggestive) return done(Verdict.SHOW, "clear")

        // 2. People: no person → shown (this also clears animals and objects the explicit model found "sexy").
        val det = detector ?: return done(if (suggestive) Verdict.BLUR else Verdict.SHOW, "no-detector")
        val people = detectPeople(det, bmp)
        if (people.isEmpty()) return done(Verdict.SHOW, "no-people")
        if (suggestive) return done(Verdict.BLUR, "suggestive")
        if (!p.people) return done(Verdict.SHOW, "clear")

        // 3. Each person: gender and age. Unsure counts as the target gender; only clear children pass.
        val hits = people.take(MAX_PEOPLE).filter { judge(bmp, it, p) }.map { it.box }
        detail += " people=${people.size}"
        if (hits.isEmpty()) return done(Verdict.SHOW, "others")
        // Cover just those people when that leaves a meaningful part of the picture; otherwise blur it all.
        val padded = hits.map { pad(it) }
        val covered = padded.sumOf { (it.width() * it.height()).toDouble() }
        if (people.size <= MAX_PEOPLE && padded.size <= MAX_REGIONS && covered < MAX_REGION_COVER) {
            return Result(Verdict.BLUR, "region", SystemClock.elapsedRealtime() - t0, detail, padded)
        }
        return done(Verdict.BLUR, "person")
    }

    /** Is this person to be covered? One look (a picture); unsure counts as the target gender, only clear children pass. */
    private fun judge(bmp: Bitmap, person: Person, p: Policy): Boolean {
        val l = look(bmp, person, PersonVote.Target.valueOf(p.target.name)) ?: return true // no gender model yet: every person counts as unsure
        return vote(listOf(l), p, 0f).cover
    }

    /** One look at a person: the body crop, averaged with the face when one shows (tested on 1,400 body photos:
     *  fewer men blurred and fewer women passing than the body alone). */
    private fun look(bmp: Bitmap, person: Person, target: PersonVote.Target): PersonVote.Look? {
        val g = gender ?: return null
        val body = crop(bmp, person.box)
        val face = faces?.let { faceIn(it, body) }
        if (face == null) return PersonVote.Look(classify(g, body, Norm.IMAGENET), false, body.width, person.score)
        val half = face[2] * FACE_CROP / 2 * body.width
        val cx = face[0] * body.width; val cy = face[1] * body.height
        val pf = classify(g, squareCrop(body, cx - half, cy - half, cx + half, cy + half), Norm.IMAGENET)
        // A face that already says "covered" with great certainty doesn't need the body: half the model runs for
        // close-ups. A face that says "not the target" always gets the body too (that's where a mistake lets someone by).
        val faceLook = PersonVote.Look(pf, true, body.width, person.score)
        if (PersonVote.faceAloneSuffices(faceLook, target)) return faceLook
        val pb = classify(g, body, Norm.IMAGENET)
        return PersonVote.Look(FloatArray(pb.size) { (pb[it] + pf[it]) / 2 }, true, body.width, person.score)
    }

    private fun vote(looks: List<PersonVote.Look>, p: Policy, minEvidence: Float, video: Boolean = false) = PersonVote.decide(
        looks, PersonVote.Target.valueOf(p.target.name), minEvidence,
        childSure = CHILD_SURE, genderSure = GENDER_SURE,
        // Video: masks, surgical caps and side views fool the model with a face showing too; ask for more certainty.
        genderSureFace = if (video) GENDER_SURE else GENDER_SURE_FACE,
        otherSure = OTHER_SURE, personSure = PERSON_SURE, allowNotPerson = !video,
    )

    /** A person's box grown a little (hair, hands, shadows), kept inside the image. */
    private fun pad(r: RectF): RectF {
        val dx = r.width() * 0.12f; val dy = r.height() * 0.08f
        return RectF((r.left - dx).coerceAtLeast(0f), (r.top - dy).coerceAtLeast(0f), (r.right + dx).coerceAtMost(1f), (r.bottom + dy).coerceAtMost(1f))
    }

    /** An 8×8 gray thumbnail of a person's box: cheap (no model), to notice a cut to somebody else between looks. */
    private fun appearance(bmp: Bitmap, box: RectF): IntArray {
        val l = (box.left * bmp.width).toInt().coerceIn(0, bmp.width - 1)
        val t = (box.top * bmp.height).toInt().coerceIn(0, bmp.height - 1)
        val r = (box.right * bmp.width).toInt().coerceIn(l + 1, bmp.width)
        val b = (box.bottom * bmp.height).toInt().coerceIn(t + 1, bmp.height)
        val small = Bitmap.createScaledBitmap(Bitmap.createBitmap(bmp, l, t, r - l, b - t), 8, 8, true)
        val px = IntArray(64)
        small.getPixels(px, 0, 8, 0, 0, 8, 8)
        return IntArray(64) { val c = px[it]; ((c shr 16 and 0xff) * 3 + (c shr 8 and 0xff) * 6 + (c and 0xff)) / 10 }
    }

    private enum class Norm { ZERO_ONE, IMAGENET }

    /** Runs a float32 classifier. */
    private fun classify(m: Model, src: Bitmap, norm: Norm): FloatArray {
        val bmp = Bitmap.createScaledBitmap(src, m.w, m.h, true)
        val input = ByteBuffer.allocateDirect(m.w * m.h * 3 * 4).order(ByteOrder.nativeOrder())
        fun put(v: Float) { input.putFloat(v) }
        val px = IntArray(m.w * m.h)
        bmp.getPixels(px, 0, m.w, 0, 0, m.w, m.h)
        for (c in px) {
            val r = (c shr 16 and 0xff) / 255f; val gg = (c shr 8 and 0xff) / 255f; val b = (c and 0xff) / 255f
            if (norm == Norm.IMAGENET) {
                put((r - 0.485f) / 0.229f); put((gg - 0.456f) / 0.224f); put((b - 0.406f) / 0.225f)
            } else { put(r); put(gg); put(b) }
        }
        input.rewind()
        val n = m.interpreter.getOutputTensor(0).shape().last()
        val out = Array(1) { FloatArray(n) }
        m.interpreter.run(input, out)
        return out[0]
    }

    private data class Person(val box: RectF, val score: Float)

    /** EfficientDet-Lite0: uint8 320×320 in; boxes, classes, scores, count out (order found by shape/values). */
    private fun detectPeople(m: Model, src: Bitmap): List<Person> {
        val bmp = Bitmap.createScaledBitmap(src, m.w, m.h, true)
        val px = IntArray(m.w * m.h)
        bmp.getPixels(px, 0, m.w, 0, 0, m.w, m.h)
        val input = ByteBuffer.allocateDirect(m.w * m.h * 3).order(ByteOrder.nativeOrder())
        for (c in px) { input.put((c shr 16 and 0xff).toByte()); input.put((c shr 8 and 0xff).toByte()); input.put((c and 0xff).toByte()) }
        input.rewind()
        val it = m.interpreter
        val outs = HashMap<Int, Any>()
        val shapes = (0 until it.outputTensorCount).map { i -> it.getOutputTensor(i).shape() }
        shapes.forEachIndexed { i, s ->
            outs[i] = when (s.size) {
                3 -> Array(s[0]) { Array(s[1]) { FloatArray(s[2]) } }
                2 -> Array(s[0]) { FloatArray(s[1]) }
                else -> FloatArray(s[0])
            }
        }
        it.runForMultipleInputsOutputs(arrayOf(input), outs)
        @Suppress("UNCHECKED_CAST")
        val boxes = outs[shapes.indexOfFirst { it.size == 3 }] as Array<Array<FloatArray>>
        val pairs = shapes.indices.filter { shapes[it].size == 2 }.map { (outs[it] as Array<FloatArray>)[0] }
        if (pairs.size < 2) return emptyList()
        // Class ids are whole numbers; scores are not (almost surely).
        val (classes, scores) = if (pairs[0].all { v -> v == Math.round(v).toFloat() }) pairs[0] to pairs[1] else pairs[1] to pairs[0]
        val found = ArrayList<Person>()
        for (i in scores.indices) {
            if (scores[i] < PERSON_SCORE || Math.round(classes[i]) != 0) continue // 0 = person
            val b = boxes[0][i] // ymin, xmin, ymax, xmax (0..1)
            val r = RectF(b[1].coerceIn(0f, 1f), b[0].coerceIn(0f, 1f), b[3].coerceIn(0f, 1f), b[2].coerceIn(0f, 1f))
            if (r.width() * r.height() >= MIN_PERSON_AREA) found += Person(r, scores[i])
        }
        return found.sortedByDescending { it.box.width() * it.box.height() }
    }

    /** A person's box with a little context, padded to a square like the training crops. */
    private fun crop(src: Bitmap, box: RectF): Bitmap {
        val mx = box.width() * 0.08f; val my = box.height() * 0.05f
        return squareCrop(src, (box.left - mx) * src.width, (box.top - my) * src.height, (box.right + mx) * src.width, (box.bottom + my) * src.height)
    }

    /** BlazeFace in a person crop: (centre x, centre y, size) as fractions of the crop, or null. Looks at the whole
     *  crop, then at its top middle (a standing person's head is too small in the whole crop). */
    private fun faceIn(m: Model, body: Bitmap): FloatArray? {
        findFace(m, body)?.let { return it.takeIf { f -> f[2] * body.width >= MIN_FACE_PX } }
        val s = body.width
        val top = Bitmap.createBitmap(body, s / 4, 0, s / 2, s / 2)
        val f = findFace(m, top) ?: return null
        return floatArrayOf(0.25f + f[0] * 0.5f, f[1] * 0.5f, f[2] * 0.5f).takeIf { it[2] * s >= MIN_FACE_PX }
    }

    private val anchors: FloatArray by lazy {
        // MediaPipe short-range SSD anchors: 16×16 cells × 2, then 8×8 cells × 6; centres only (fixed size).
        val a = ArrayList<Float>(896 * 2)
        for ((grid, n) in listOf(16 to 2, 8 to 6)) for (y in 0 until grid) for (x in 0 until grid) repeat(n) { a += (x + 0.5f) / grid; a += (y + 0.5f) / grid }
        a.toFloatArray()
    }

    /** The most likely face in [src] (any shape; squashed to 128×128 like MediaPipe does for square inputs). */
    private fun findFace(m: Model, src: Bitmap): FloatArray? {
        val bmp = Bitmap.createScaledBitmap(src, m.w, m.h, true)
        val px = IntArray(m.w * m.h)
        bmp.getPixels(px, 0, m.w, 0, 0, m.w, m.h)
        val input = ByteBuffer.allocateDirect(m.w * m.h * 3 * 4).order(ByteOrder.nativeOrder())
        for (c in px) { input.putFloat((c shr 16 and 0xff) / 127.5f - 1); input.putFloat((c shr 8 and 0xff) / 127.5f - 1); input.putFloat((c and 0xff) / 127.5f - 1) }
        input.rewind()
        val it = m.interpreter
        val n = it.getOutputTensor(0).shape()[1]
        val reg = Array(1) { Array(n) { FloatArray(16) } }
        val cls = Array(1) { Array(n) { FloatArray(1) } }
        val regIndex = if (it.getOutputTensor(0).shape().last() == 16) 0 else 1
        it.runForMultipleInputsOutputs(arrayOf(input), mapOf(regIndex to reg, 1 - regIndex to cls))
        var k = 0
        for (i in 1 until n) if (cls[0][i][0] > cls[0][k][0]) k = i
        val score = 1f / (1f + Math.exp(-cls[0][k][0].coerceIn(-100f, 100f).toDouble()).toFloat())
        if (score < FACE_SCORE) return null
        val r = reg[0][k]
        return floatArrayOf(r[0] / m.w + anchors[2 * k], r[1] / m.h + anchors[2 * k + 1], maxOf(r[2] / m.w, r[3] / m.h))
    }

    /** The part of [src] inside the given pixel rectangle (clipped), centred on a gray square like the training crops. */
    private fun squareCrop(src: Bitmap, left: Float, top: Float, right: Float, bottom: Float): Bitmap {
        val l = left.toInt().coerceIn(0, src.width - 1)
        val t = top.toInt().coerceIn(0, src.height - 1)
        val r = right.toInt().coerceIn(l + 1, src.width)
        val b = bottom.toInt().coerceIn(t + 1, src.height)
        val w = (r - l).coerceAtLeast(1); val h = (b - t).coerceAtLeast(1)
        val s = maxOf(w, h)
        val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val cv = Canvas(out)
        cv.drawColor(Color.rgb(124, 116, 104))
        cv.drawBitmap(src, Rect(l, t, r, b), Rect((s - w) / 2, (s - h) / 2, (s - w) / 2 + w, (s - h) / 2 + h), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun hasModel(path: String) = runCatching { context.assets.open(path).close(); true }.getOrDefault(false)

    /** Uncompressed assets (.tflite) are memory-mapped from the APK; compressed ones are read into memory. */
    private fun load(path: String): Model? = runCatching {
        val buf: ByteBuffer = runCatching {
            context.assets.openFd(path).use { fd ->
                FileInputStream(fd.fileDescriptor).channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength) as ByteBuffer
            }
        }.getOrElse {
            val bytes = context.assets.open(path).use { it.readBytes() }
            ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).also { it.rewind() }
        }
        Model(Interpreter(buf, Interpreter.Options().setNumThreads(2)))
    }.onFailure { if (it !is java.io.FileNotFoundException) Log.w(TAG, "load $path", it) }.getOrNull()

    companion object {
        private const val TAG = "AwwabFilter"
        // Explicit model (tuned on Awwab's test photos; revisit with real-world reports).
        const val BLOCK_EXPLICIT = 0.6f
        const val BLOCK_EXPLICIT_SMALL = 0.9f
        /** Video frames are screen captures (softer, often faces close up), which fool the model more: block only when
         *  very sure (and the page needs three such frames in a row); otherwise they are hidden like suggestive ones. */
        const val BLOCK_EXPLICIT_VIDEO = 0.9f
        /** A followed person's gender is judged again every this many frames (about 3 s). */
        const val RECHECK_FRAMES = 15
        /** A person missed by the detector keeps their cover this long (was 3 frames, up to ~1.8 s on slow phones). */
        const val LOST_MS = 400L
        const val MAX_LOOKS = 6
        /** A quick look from the frame itself this often, so a swap (a cut between close-ups) is caught within
         *  about a second; it was every 15 frames (up to ~4 s). */
        const val FRAME_LOOK_EVERY = 3
        /** A settled person (see [PersonVote.settled]) is looked at this often: about 2 s instead of 0.6 s. */
        const val SETTLED_LOOK_EVERY = 10
        const val MAX_SHARP = 2
        val SHARP_AGES = setOf(0, 2, 5)
        const val SMALL_SIDE = 128
        const val BLOCK_SEXY = 0.85f
        const val BLOCK_SEXY_PORN = 0.15f
        const val BLUR_SEXY = 0.7f   // was 0.5: too many ordinary photos hidden as "suggestive"
        const val BLUR_EXPLICIT = 0.5f   // was 0.3
        // People.
        const val PERSON_SCORE = 0.35f
        /** Below this detector score a person whose gender is also unsure is treated as not a person. */
        const val PERSON_SURE = 0.5f
        const val MIN_PERSON_AREA = 0.015f
        const val MAX_PEOPLE = 6
        const val MAX_REGIONS = 4
        const val MAX_REGION_COVER = 0.55
        // From the gender model's v3 test report (training/gender_age/report.json, 19,191 faces and bodies, the
        // MobileNetV3-Large student), leaning to blur when unsure: CHILD_SURE 0.9 → 0.4% of adults pass as children
        // (58% of children recognised; 1.2% and 78% at 0.8); GENDER_SURE 0.85 → 1.6% of women pass as clearly men
        // (2.1% at 0.8, about 1% at 0.9). The values were kept from v2 (0.8% and 67%, about 2%): v3 is at least as safe
        // on women and adults, and recognises fewer children.
        const val CHILD_SURE = 0.9f
        const val GENDER_SURE = 0.85f
        /** With a face as well (face and body averaged): at 0.8, fewer men blurred and fewer women passing than the
         *  body alone at 0.85 (Open Images test bodies: men blurred 45% → 38%, women passing 3.0% → 2.1%). */
        const val GENDER_SURE_FACE = 0.8f
        const val FACE_SCORE = 0.5f
        /** The "other" label (not a person), used only when no face is seen. v2 report at 0.8: 94% of animals,
         *  statues and dolls recognised; 1.0% of women called "other" (0.8% of all people). */
        const val OTHER_SURE = 0.8f
        const val MIN_FACE_PX = 12
        /** Face crop side as a multiple of the detected face size (best of 1.4 / 1.8 / 2.2 on the test bodies). */
        const val FACE_CROP = 2.2f

        @Volatile private var instance: ImageFilter? = null
        private var nextTrack = 1
        fun get(context: Context) = instance ?: synchronized(this) { instance ?: ImageFilter(context.applicationContext).also { instance = it } }
    }
}
