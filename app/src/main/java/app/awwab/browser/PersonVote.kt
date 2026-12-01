package app.awwab.browser

/**
 * Who a person is, from one or more looks (a picture is one look; a person in a video gets several).
 * Pure logic (no Android types), so it can be tested on its own.
 */
object PersonVote {
    /**
     * One look: the gender model's five outputs (man, woman, boy, girl, other), whether a face was seen and judged
     * too, the crop's side in pixels, and the person detector's score.
     */
    class Look(val probs: FloatArray, val face: Boolean, val px: Int, val score: Float) {
        private val people = (probs[0] + probs[1] + probs[2] + probs[3]).coerceAtLeast(1e-6f)
        val man = probs[0] / people
        val woman = probs[1] / people
        val boy = probs[2] / people
        val girl = probs[3] / people
        val other = if (probs.size > 4) probs[4] else 0f
        /** Tiny crops count little (the model's errors grow fast below ~100 px); a face counts double. */
        val weight: Float = (px / FULL_PX).coerceIn(MIN_WEIGHT, 1f) * (if (face) 2f else 1f)
    }

    enum class Target { WOMEN, MEN, BOTH }

    data class Verdict(val cover: Boolean, val female: Float, val child: Float, val evidence: Float, val face: Boolean, val why: String)

    const val FULL_PX = 112f
    const val TINY_PX = 64
    const val MIN_WEIGHT = 0.25f
    /** Video: below this much evidence (about one clear look), a person stays covered whatever the looks say. */
    const val VIDEO_EVIDENCE = 0.8f

    fun decide(
        looks: List<Look>,
        target: Target,
        minEvidence: Float = 0f,
        childSure: Float = 0.9f,
        genderSure: Float = 0.85f,
        genderSureFace: Float = 0.8f,
        otherSure: Float = 0.8f,
        personSure: Float = 0.5f,
        /** Pictures only: an unsure, faceless, low-score detection is taken for a pattern or a statue. Never in
         *  video, where the person was followed across frames. */
        allowNotPerson: Boolean = true,
    ): Verdict {
        if (looks.isEmpty()) return Verdict(true, 0.5f, 0f, 0f, false, "no looks")
        val total = looks.sumOf { it.weight.toDouble() }.toFloat()
        fun avg(f: (Look) -> Float) = looks.sumOf { (f(it) * it.weight).toDouble() }.toFloat() / total
        // Shares are combined in log-odds: a confident look counts for more than a confused one, so one odd frame
        // doesn't swing the verdict. With a single look this is the same as using it directly.
        fun avgOdds(f: (Look) -> Float): Float {
            val mean = looks.sumOf { (logit(f(it)) * it.weight).toDouble() } / total
            return (1.0 / (1.0 + Math.exp(-mean))).toFloat()
        }
        // The model's mistakes on tiny crops repeat frame after frame for the same person, so together they count
        // for at most half of [VIDEO_EVIDENCE].
        val evidence = looks.filter { it.face || it.px >= TINY_PX }.sumOf { it.weight.toDouble() }.toFloat() +
            minOf(VIDEO_EVIDENCE / 2, looks.filter { !it.face && it.px < TINY_PX }.sumOf { it.weight.toDouble() }.toFloat())
        val face = looks.any { it.face }
        val female = avgOdds { it.woman + it.girl }
        val child = avgOdds { it.boy + it.girl }
        fun v(cover: Boolean, why: String) = Verdict(cover, female, child, evidence, face, why)
        // "Other" (animals, statues, dolls): only when no face was ever seen.
        if (!face && avg { it.other } >= otherSure) return v(false, "other")
        if (child >= childSure) return v(false, "child")
        if (evidence < minEvidence) return v(true, "little evidence")
        val sure = if (face) genderSureFace else genderSure
        val unsure = female > 1 - sure && female < sure
        // Unsure, no face, and the detector unsure too: usually not a person at all (a pattern, a statue).
        if (allowNotPerson && unsure && !face && looks.maxOf { it.score } < personSure) return v(false, "not a person")
        return when (target) {
            Target.WOMEN -> v(female >= 1 - sure, if (female >= 1 - sure) "maybe a woman" else "a man")
            Target.MEN -> v(female <= sure, if (female <= sure) "maybe a man" else "a woman")
            Target.BOTH -> v(true, "both")
        }
    }

    /**
     * Video: a new look that points much more towards the covered gender than everything seen so far means the
     * track now holds someone else (a TV cut between two close-ups in the same place): start their looks afresh.
     * Only in that direction, so a woman misread once as a man never loses her cover this way.
     */
    fun swapped(pooledFemale: Float, look: Look, target: Target): Boolean {
        if (!look.face && look.px < TINY_PX) return false
        val f = look.woman + look.girl
        return when (target) {
            Target.WOMEN -> f - pooledFemale >= SWAP_JUMP
            Target.MEN -> pooledFemale - f >= SWAP_JUMP
            Target.BOTH -> false
        }
    }

    const val SWAP_JUMP = 0.6f

    // ---- Spending fewer model calls without losing safety (video) ----

    /** At least this much good evidence (about two clear looks), and a verdict this far from unsure, and the person
     *  needs a fresh look only now and then. Anyone borderline keeps being looked at often. */
    const val SETTLED_EVIDENCE = 1.6f
    const val SETTLED_MARGIN = 0.4f

    fun settled(evidence: Float, female: Float, looks: Int): Boolean =
        looks >= SETTLED_LOOKS && evidence >= SETTLED_EVIDENCE && Math.abs(female - 0.5f) >= SETTLED_MARGIN

    /** One face look alone already weighs 2, so also ask for several looks that agree. */
    const val SETTLED_LOOKS = 3

    /** Mean difference (0–255) between two tiny thumbnails of a person's box in consecutive frames that counts as "this
     *  may be someone else now" (a cut between close-ups the whole-picture scene check missed). Too sensitive only
     *  costs one extra look; too lax could keep a stale verdict, so it leans sensitive. */
    const val APPEARANCE_JUMP = 22

    fun appearanceJumped(a: IntArray?, b: IntArray): Boolean {
        if (a == null || a.size != b.size) return true
        var d = 0L
        for (i in a.indices) d += Math.abs(a[i] - b[i])
        return d / a.size >= APPEARANCE_JUMP
    }

    /** A face alone is enough (the body is not run) only when it already says "covered" with great certainty: a body
     *  look could then at most uncover someone, and the face is the more accurate of the two. A face that says
     *  "not the target" always gets the body as well, because that is the side where a mistake lets a person through. */
    const val FACE_ALONE_SURE = 0.97f

    fun faceAloneSuffices(face: Look, target: Target): Boolean {
        val f = face.woman + face.girl
        val adult = 1f - (face.boy + face.girl)
        return when (target) {
            Target.WOMEN -> f >= FACE_ALONE_SURE && adult >= FACE_ALONE_SURE
            Target.MEN -> (1f - f) >= FACE_ALONE_SURE && adult >= FACE_ALONE_SURE
            Target.BOTH -> false
        }
    }

    private fun logit(p: Float): Double { val q = p.coerceIn(0.01f, 0.99f).toDouble(); return Math.log(q / (1 - q)) }
}
