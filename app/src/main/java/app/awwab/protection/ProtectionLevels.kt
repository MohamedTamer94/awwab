package app.awwab.protection

/**
 * Protection levels: one simple choice that sets the protections inside apps and in the browser. The detailed
 * pages stay for anyone who wants to adjust; then the level shows as "custom". Raising a level applies at once;
 * lowering one waits like any switch-off (each protection it turns off gets its own 24-hour wait).
 *
 * People-blurring in video is beta (less steady than in photos, and heavier on the battery), so the levels turn it on
 * for images only. Videos are opt-in in the picker; whoever has them on keeps them whatever level they pick, and the
 * level still shows as it was (images or both count as the same level).
 */
object ProtectionLevels {
    const val BASIC = "basic"
    const val RECOMMENDED = "recommended"
    const val STRICT = "strict"
    const val CUSTOM = "custom"
    val ALL = listOf(BASIC, RECOMMENDED, STRICT)

    private data class Level(
        val keywords: Boolean, val images: Boolean, val shorts: Boolean, val reels: Boolean,
        val browsers: Boolean, val people: Boolean, val reveal: String,
    )

    private val LEVELS = mapOf(
        BASIC to Level(keywords = true, images = true, shorts = false, reels = false, browsers = false, people = false, reveal = "easy"),
        RECOMMENDED to Level(keywords = true, images = true, shorts = true, reels = true, browsers = true, people = true, reveal = "balanced"),
        STRICT to Level(keywords = true, images = true, shorts = true, reels = true, browsers = true, people = true, reveal = "strict"),
    )

    /** The level the current settings match (pending switch-offs count as still on), or [CUSTOM]. */
    fun current(s: InAppState): String = LEVELS.entries.firstOrNull { (_, l) ->
        s.keywords == l.keywords && s.images == l.images && s.shorts == l.shorts && s.reels == l.reels &&
            s.otherBrowsers == l.browsers && s.people == l.people && s.reveal == l.reveal &&
            (!l.people || s.peopleMedia == "images" || s.peopleMedia == "both")
    }?.key ?: CUSTOM

    suspend fun apply(repo: InAppRepository, level: String, bootCount: Int, elapsedMs: Long, current: InAppState? = null) {
        val l = LEVELS[level] ?: return
        suspend fun set(key: String, on: Boolean) = if (on) repo.enable(key) else repo.requestDisable(key, bootCount, elapsedMs)
        set(InAppRepository.KEYWORDS, l.keywords)
        set(InAppRepository.IMAGES, l.images)
        set(InAppRepository.SHORTS, l.shorts)
        set(InAppRepository.REELS, l.reels)
        set(InAppRepository.BROWSERS, l.browsers)
        // Already blurring images (with or without videos): leave that choice alone; narrowing it would start a wait.
        val keep = l.people && current != null && current.people && (current.peopleMedia == "images" || current.peopleMedia == "both")
        if (!keep) repo.setPeopleMedia(if (l.people) "images" else "none", bootCount, elapsedMs)
        repo.setReveal(l.reveal, bootCount, elapsedMs)
    }
}
