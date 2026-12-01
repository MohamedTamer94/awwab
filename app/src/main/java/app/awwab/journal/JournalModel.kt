package app.awwab.journal

/**
 * What the person felt when the urge came: HALT (hungry, angry, lonely, tired) plus the other
 * common ones. New values go at the end; the journal stores names, so order is free to change.
 */
enum class Feeling { LONELY, BORED, TIRED, STRESSED, SAD, ANGRY, HUNGRY, ANXIOUS }

enum class Place { BED, BATHROOM, ALONE_ROOM, OUT, OTHER, DESK }

/** The first step of the chain («خطوات الشيطان»): what started it. */
enum class Trigger { FEED, IMAGE, THOUGHT, PHONE_IN_BED, UNKNOWN }

enum class UrgeOutcome { PASSED, SLIPPED, LEFT }

/** The extra step chosen in «لحظة» when the first round was not enough. Remembered to suggest it first next time. */
enum class Helper { OUT, PRAY, CALL, QURAN, ADHKAR, PHONE_AWAY, PARTNER }

enum class CheckInKind { MORNING, NIGHT }

/** Did the person keep the morning intention? Asked at night. */
enum class Kept { YES, PARTLY, NO }

sealed interface Entry { val time: Long }

data class UrgeEntry(
    override val time: Long,
    val startIntensity: Int,
    val endIntensity: Int? = null,
    val feelings: Set<Feeling> = emptySet(),
    val place: Place? = null,
    val trigger: Trigger? = null,
    val outcome: UrgeOutcome = UrgeOutcome.LEFT,
    /** The last extra step taken before the outcome; null when the first round was enough. */
    val helper: Helper? = null,
) : Entry

data class SlipEntry(
    override val time: Long,
    val place: Place? = null,
    val trigger: Trigger? = null,
    val feelings: Set<Feeling> = emptySet(),
    /** Minutes between the first step and the slip, as the person estimated. */
    val leadMinutes: Int? = null,
) : Entry

data class CheckInEntry(
    override val time: Long,
    val day: Long,
    val kind: CheckInKind,
    /** Morning: the chosen intention's key or own words. */
    val intention: String? = null,
    /** Night: 1 (very hard) .. 5 (very good). */
    val mood: Int? = null,
    val kept: Kept? = null,
) : Entry

/** One risky app's use on one day, counted by the guard on the phone only. */
data class UsageEntry(
    override val time: Long,
    val day: Long,
    val pkg: String,
    val opens: Int,
    val ms: Long,
    /** Part of [ms] inside the sleep window. */
    val nightMs: Long,
) : Entry
