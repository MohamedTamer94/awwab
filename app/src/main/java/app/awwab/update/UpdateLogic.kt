package app.awwab.update

/**
 * The decisions behind the in-app updater, free of Android types so they run as JVM tests.
 * Release assets are expected to be named `awwab-<version>-<flavor>.apk` next to a `SHA256SUMS`
 * file in `sha256sum` format (see docs/updates-plan.md).
 */
object UpdateLogic {
    const val SUMS_ASSET = "SHA256SUMS"

    /** About once a day; a little under 24 h so a job that runs late doesn't skip a whole day. */
    const val CHECK_INTERVAL_MS = 20L * 60 * 60 * 1000

    /**
     * "v1.2.3", "1.2.3" and "1.2.3-arm32" all give [1, 2, 3]. Anything that isn't dotted numbers gives null,
     * so a strange tag is never mistaken for a newer version.
     */
    fun parseVersion(text: String): List<Int>? {
        val core = text.trim().removePrefix("v").removePrefix("V").substringBefore('-')
        if (core.isEmpty()) return null
        val parts = core.split('.').map { it.toIntOrNull() ?: return null }
        return parts.takeIf { it.isNotEmpty() && it.all { p -> p >= 0 } }
    }

    /** Compares dotted versions; missing parts count as zero, so 1.2 == 1.2.0. */
    fun compare(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    fun isNewer(latestTag: String, currentVersion: String): Boolean {
        val latest = parseVersion(latestTag) ?: return false
        val current = parseVersion(currentVersion) ?: return false
        return compare(latest, current) > 0
    }

    /** The APK for this build's CPU flavor ("arm64" / "arm32"), or null if the release has none. */
    fun pickApk(assetNames: List<String>, flavor: String): String? =
        assetNames.firstOrNull { it.startsWith("awwab-") && it.endsWith("-$flavor.apk") }

    /**
     * Parses `sha256sum` output: "<64 hex>  <name>" or "<64 hex> *<name>" per line. Names map to lower-case hex.
     * Malformed lines are skipped.
     */
    fun parseSums(text: String): Map<String, String> = buildMap {
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            val m = SUM_LINE.matchEntire(line) ?: continue
            put(m.groupValues[2].trim(), m.groupValues[1].lowercase())
        }
    }

    private val SUM_LINE = Regex("([0-9a-fA-F]{64})\\s+\\*?(.+)")

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }

    /** True when a scheduled check should go ahead. A clock moved backwards also counts as due. */
    fun isDue(now: Long, lastCheck: Long): Boolean =
        lastCheck <= 0 || now < lastCheck || now - lastCheck >= CHECK_INTERVAL_MS

    /** An update file is only installed if it is this app, strictly newer, and signed with the same key. */
    fun acceptable(
        apkPackage: String?, ownPackage: String,
        apkVersionCode: Long, ownVersionCode: Long,
        apkSigners: Set<String>, ownSigners: Set<String>,
    ): Boolean = apkPackage == ownPackage && apkVersionCode > ownVersionCode &&
        ownSigners.isNotEmpty() && apkSigners == ownSigners
}
