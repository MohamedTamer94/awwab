package app.awwab.ui.recovery

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.MobileOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.awwab.R
import app.awwab.checkin.UrgeFollowUp
import app.awwab.data.ProgressRepository
import app.awwab.data.UserSettings
import app.awwab.journal.Feeling
import app.awwab.journal.Helper
import app.awwab.journal.JournalRepository
import app.awwab.journal.Place
import app.awwab.journal.Trigger
import app.awwab.journal.UrgeEntry
import app.awwab.journal.UrgeLogic
import app.awwab.journal.UrgeOutcome
import app.awwab.journal.UrgeStep
import app.awwab.ui.components.AyahBlock
import app.awwab.ui.components.PrimaryButton
import app.awwab.ui.components.ProgressDots
import app.awwab.ui.components.QuoteCard
import app.awwab.ui.text.genderedStringResource
import app.awwab.ui.text.toArabicDigits
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime

/** Feelings and places in display order, with their labels. Shared with the chain map. */
val FEELING_LABELS = listOf(
    Feeling.LONELY to R.string.feel_lonely, Feeling.BORED to R.string.feel_bored, Feeling.TIRED to R.string.feel_tired,
    Feeling.STRESSED to R.string.feel_stressed, Feeling.ANXIOUS to R.string.feel_anxious, Feeling.SAD to R.string.feel_sad,
    Feeling.ANGRY to R.string.feel_angry, Feeling.HUNGRY to R.string.feel_hungry,
)
val PLACE_LABELS = listOf(
    Place.BED to R.string.place_bed, Place.ALONE_ROOM to R.string.place_alone, Place.BATHROOM to R.string.place_bathroom,
    Place.DESK to R.string.place_desk, Place.OUT to R.string.place_out, Place.OTHER to R.string.place_other,
)

private const val SURF_SECONDS = 180

/** The steps that interrupt the urge: leaving here asks once before closing. */
private val GUARDED = setOf(UrgeStep.NAME, UrgeStep.MOVE, UrgeStep.SURF, UrgeStep.TAPE, UrgeStep.ANCHOR, UrgeStep.RERATE, UrgeStep.SECOND, UrgeStep.AWAY)

/**
 * «لحظة»: the urge routine. Each step pairs a psychological tool with a religious one:
 * rate it (observe, not obey) + seek refuge; name it; change state + wudu; ride the wave + dhikr;
 * play it forward + the hadith; one anchor text; rate again. A strong urge moves first and names
 * later. The order and the pass rule live in [UrgeLogic]. The urge is logged from the first screen,
 * so even an interrupted session counts toward insights.
 *
 * [initialTrigger] comes from the screen that opened «لحظة» (the guard, the bed nudge) when it
 * already knows what started the chain. [onGuardChange] tells the host whether closing should ask first.
 */
@Composable
fun UrgeRoutine(
    letter: String,
    resistedSoFar: Int,
    settings: UserSettings,
    progress: ProgressRepository,
    journal: JournalRepository,
    initialTrigger: Trigger?,
    onGuardChange: (Boolean) -> Unit,
    onSlipped: () -> Unit,
    onOpenSleep: () -> Unit,
    onClose: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val entries by journal.entries.collectAsStateWithLifecycle()

    var step by rememberSaveable { mutableStateOf(UrgeStep.STOP) }
    val startedAt by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    // Night is decided once: the advice should not change halfway through.
    val night by rememberSaveable {
        val now = LocalTime.now()
        mutableStateOf(UrgeLogic.isNight(now.hour * 60 + now.minute, settings.sleepStart, settings.sleepEnd))
    }
    var start by rememberSaveable { mutableFloatStateOf(5f) }
    var end by rememberSaveable { mutableFloatStateOf(5f) }
    var rated by rememberSaveable { mutableStateOf(false) }
    var secondRound by rememberSaveable { mutableStateOf(false) }
    var feelings by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var place by rememberSaveable { mutableStateOf<String?>(null) }
    var trigger by rememberSaveable { mutableStateOf(initialTrigger?.name) }
    var helper by rememberSaveable { mutableStateOf<String?>(null) }
    var awayStartedAt by rememberSaveable { mutableLongStateOf(0L) }
    // On by day; off at night so a notification does not wake someone who managed to sleep.
    var followUp by rememberSaveable { mutableStateOf(!night) }

    val startInt = start.toInt()
    val round = UrgeLogic.firstRound(startInt)

    fun entry(endIntensity: Int? = null, outcome: UrgeOutcome = UrgeOutcome.LEFT) = UrgeEntry(
        time = startedAt,
        startIntensity = startInt,
        endIntensity = endIntensity,
        feelings = feelings.map(Feeling::valueOf).toSet(),
        place = place?.let(Place::valueOf),
        trigger = trigger?.let(Trigger::valueOf),
        outcome = outcome,
        helper = helper?.let(Helper::valueOf),
    )
    fun save(e: UrgeEntry) = scope.launch { journal.upsertLast(e) { it is UrgeEntry && it.time == startedAt } }
    fun advance() { step = UrgeLogic.next(step, startInt) }

    // The screen stays on while the wave is ridden: a locked phone means picking it up again.
    // While away (prayer, a walk) it may sleep.
    val view = LocalView.current
    DisposableEffect(step) {
        view.keepScreenOn = step != UrgeStep.AWAY && step != UrgeStep.DONE
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(step) { onGuardChange(step in GUARDED) }
    // Covers closing with the X too, not only the finish button.
    LaunchedEffect(step, followUp) {
        if (step == UrgeStep.DONE) {
            if (followUp) UrgeFollowUp.schedule(ctx, startedAt) else UrgeFollowUp.cancel(ctx)
        }
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val dot = round.indexOf(step)
        // The dots show how short the road is. They hide once the first round is over.
        Box(Modifier.height(24.dp), contentAlignment = Alignment.Center) {
            if (dot >= 0 && !secondRound) ProgressDots(dot, round.size)
        }
        Spacer(Modifier.height(8.dp))

        AnimatedContent(step, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "urge") { s ->
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                when (s) {
                    UrgeStep.STOP -> {
                        Text(stringResource(R.string.u_refuge), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(20.dp))
                        AyahBlock(stringResource(R.string.u_araf201), stringResource(R.string.u_araf201_ref), audio = listOf("007201"))
                        Spacer(Modifier.height(28.dp))
                        Intensity(stringResource(R.string.u_rate_q), start) { start = it }
                        Spacer(Modifier.height(24.dp))
                        PrimaryButton(stringResource(R.string.action_next), { save(entry()); advance() })
                    }
                    UrgeStep.NAME -> {
                        Title(stringResource(R.string.u_name_title))
                        Body(genderedStringResource(R.string.u_name_body_m, R.string.u_name_body_f))
                        Label(stringResource(R.string.u_trigger_q))
                        Chips(TRIGGER_LABELS.map { it.first.name to it.second }, setOfNotNull(trigger)) { k -> trigger = if (trigger == k) null else k }
                        Spacer(Modifier.height(16.dp))
                        Label(genderedStringResource(R.string.u_feel_q_m, R.string.u_feel_q_f))
                        Chips(FEELING_LABELS.map { it.first.name to it.second }, feelings.toSet()) { k ->
                            feelings = if (k in feelings) feelings - k else feelings + k
                        }
                        Spacer(Modifier.height(16.dp))
                        Label(stringResource(R.string.u_place_q))
                        Chips(PLACE_LABELS.map { it.first.name to it.second }, setOfNotNull(place)) { k -> place = if (place == k) null else k }
                        Spacer(Modifier.height(24.dp))
                        PrimaryButton(stringResource(R.string.action_next), { save(entry()); advance() })
                    }
                    UrgeStep.MOVE -> {
                        Title(genderedStringResource(R.string.u_move_title_m, R.string.u_move_title_f))
                        val p = place?.let(Place::valueOf)
                        val (m, f) = when {
                            p == Place.BATHROOM -> R.string.u_move_bathroom_m to R.string.u_move_bathroom_f
                            // At night "go where people are" fails: everyone is asleep. Get up, get out of the room.
                            night && (p == null || p == Place.BED || p == Place.ALONE_ROOM) -> R.string.u_move_night_m to R.string.u_move_night_f
                            p == Place.BED -> R.string.u_move_bed_m to R.string.u_move_bed_f
                            p == Place.ALONE_ROOM -> R.string.u_move_alone_m to R.string.u_move_alone_f
                            else -> R.string.u_move_any_m to R.string.u_move_any_f
                        }
                        Body(genderedStringResource(m, f))
                        Body(genderedStringResource(R.string.u_move_wudu_m, R.string.u_move_wudu_f))
                        Spacer(Modifier.height(16.dp))
                        PrimaryButton(stringResource(R.string.u_did_it), { advance() })
                    }
                    // The second ride goes straight back to rating: the reading was done once already.
                    UrgeStep.SURF -> Surf(onDone = { if (secondRound) step = UrgeStep.RERATE else advance() })
                    UrgeStep.TAPE -> {
                        Title(stringResource(R.string.u_tape_title))
                        TapeCard(genderedStringResource(R.string.u_tape_give_m, R.string.u_tape_give_f), MaterialTheme.colorScheme.surfaceContainerHigh)
                        Spacer(Modifier.height(10.dp))
                        TapeCard(genderedStringResource(R.string.u_tape_hold_m, R.string.u_tape_hold_f), MaterialTheme.colorScheme.primaryContainer, highlight = true)
                        Spacer(Modifier.height(16.dp))
                        Body(stringResource(R.string.u_tape_hadith))
                        if (letter.isNotBlank()) {
                            Label(genderedStringResource(R.string.u_letter_label_m, R.string.u_letter_label_f))
                            TapeCard(letter, MaterialTheme.colorScheme.secondaryContainer)
                            Spacer(Modifier.height(16.dp))
                        }
                        app.awwab.voice.VoiceListenCard()
                        Spacer(Modifier.height(8.dp))
                        PrimaryButton(stringResource(R.string.action_next), { advance() })
                    }
                    UrgeStep.ANCHOR -> {
                        Anchor(startedAt)
                        Spacer(Modifier.height(20.dp))
                        Text(genderedStringResource(R.string.u_anchor_dua_title_m, R.string.u_anchor_dua_title_f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        QuoteCard(stringResource(R.string.u_anchor_dua), stringResource(R.string.u_anchor_dua_ref))
                        Spacer(Modifier.height(24.dp))
                        PrimaryButton(stringResource(R.string.action_next), {
                            // The slider starts where the person started, so any fall is their own move, not a default.
                            if (!rated) { end = start; rated = true }
                            step = UrgeStep.RERATE
                        })
                    }
                    UrgeStep.RERATE -> {
                        Intensity(stringResource(R.string.u_rate_again_q), end) { end = it }
                        Text(
                            stringResource(R.string.u_rate_was, startInt.toArabicDigits()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(24.dp))
                        PrimaryButton(stringResource(R.string.action_next), {
                            if (UrgeLogic.passed(startInt, end.toInt())) {
                                save(entry(end.toInt(), UrgeOutcome.PASSED))
                                scope.launch { progress.recordResisted() }
                                step = UrgeStep.DONE
                            } else {
                                save(entry(end.toInt()))
                                step = UrgeStep.SECOND
                            }
                        })
                    }
                    UrgeStep.SECOND -> {
                        val options = UrgeLogic.rank(UrgeLogic.options(night, settings.hasPartner), entries)
                        val proven = UrgeLogic.proven(options, entries)
                        fun choose(h: Helper) {
                            helper = h.name
                            save(entry(end.toInt()))
                            awayStartedAt = System.currentTimeMillis()
                            step = UrgeStep.AWAY
                        }
                        Title(stringResource(if (UrgeLogic.stillStrong(end.toInt())) R.string.u_second_title else R.string.u_second_title_mild))
                        Body(genderedStringResource(R.string.u_second_body_m, R.string.u_second_body_f))
                        if (proven != null) {
                            Text(
                                genderedStringResource(R.string.u_second_proven_m, R.string.u_second_proven_f).format(stringResource(helperName(proven))),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(12.dp))
                        }
                        // With a trusted person set, calling them comes first and is real, not a suggestion.
                        app.awwab.partner.PartnerCallCard(settings, onUsed = { choose(Helper.PARTNER) })
                        options.forEach { h -> OptionCard(h, highlight = h == proven) { choose(h) } }
                        Spacer(Modifier.height(12.dp))
                        PrimaryButton(stringResource(R.string.u_second_again), { helper = null; secondRound = true; step = UrgeStep.SURF })
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = {
                            save(entry(end.toInt(), UrgeOutcome.SLIPPED))
                            onSlipped()
                        }) { Text(stringResource(R.string.u_slipped_link), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    UrgeStep.AWAY -> {
                        val h = helper?.let(Helper::valueOf) ?: Helper.OUT
                        Away(h, awayStartedAt, onBack = { secondRound = true; step = UrgeStep.RERATE })
                    }
                    UrgeStep.DONE -> Done(
                        start = startInt,
                        end = end.toInt(),
                        resisted = resistedSoFar + 1,
                        helper = helper?.let(Helper::valueOf),
                        night = night,
                        sleepModeOn = settings.sleepModeOn,
                        followUp = followUp,
                        onFollowUp = { followUp = it },
                        onOpenSleep = onOpenSleep,
                        onClose = onClose,
                    )
                }
            }
        }
    }
}

@Composable
private fun Intensity(question: String, value: Float, onChange: (Float) -> Unit) {
    Text(question, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    Spacer(Modifier.height(8.dp))
    Text(value.toInt().toArabicDigits(), style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary)
    Slider(value = value, onValueChange = onChange, valueRange = 0f..10f, steps = 9)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(R.string.u_rate_low), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.u_rate_high), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Three minutes of urge surfing. The circle grows for 4 s (inhale) and shrinks for 6 s (exhale):
 * a longer out-breath calms. Each turn gives a light tick, so it can be followed with eyes closed.
 * The ring around it fills over the three minutes.
 */
@Composable
private fun Surf(onDone: () -> Unit) {
    var elapsed by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (elapsed < SURF_SECONDS) { delay(1000); elapsed++ }
    }
    val haptic = LocalHapticFeedback.current
    val scale = remember { Animatable(0.55f) }
    var inhale by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        while (true) {
            inhale = true
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            scale.animateTo(1f, tween(4000, easing = FastOutSlowInEasing))
            inhale = false
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            scale.animateTo(0.55f, tween(6000, easing = FastOutSlowInEasing))
        }
    }
    val lines = listOf(
        R.string.u_surf_1_m to R.string.u_surf_1_f,
        R.string.u_surf_2 to R.string.u_surf_2,
        R.string.u_surf_3 to R.string.u_surf_3,
        R.string.u_surf_4_m to R.string.u_surf_4_f,
        R.string.u_surf_5 to R.string.u_surf_5,
        R.string.u_surf_6_m to R.string.u_surf_6_f,
    )

    Title(stringResource(R.string.u_surf_title))
    val ringTrack = MaterialTheme.colorScheme.surfaceContainerHighest
    val ringFill = MaterialTheme.colorScheme.primary
    Box(Modifier.size(232.dp), contentAlignment = Alignment.Center) {
        val fraction = elapsed / SURF_SECONDS.toFloat()
        Canvas(Modifier.fillMaxSize()) {
            val w = 6.dp.toPx()
            val inset = w / 2
            val arcSize = Size(size.width - w, size.height - w)
            drawArc(ringTrack, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(w))
            drawArc(ringFill, -90f, 360f * fraction, false, Offset(inset, inset), arcSize, style = Stroke(w))
        }
        Box(Modifier.size(200.dp).scale(scale.value).background(MaterialTheme.colorScheme.primaryContainer, CircleShape))
        AnimatedContent(inhale, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "phase") { i ->
            Text(
                stringResource(if (i) R.string.u_breathe_in else R.string.u_breathe_out),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
    Spacer(Modifier.height(20.dp))
    val (m, f) = lines[(elapsed / 30).coerceAtMost(lines.lastIndex)]
    AnimatedContent(m to f, label = "line") { (lm, lf) ->
        Text(
            genderedStringResource(lm, lf),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
        )
    }
    Text(
        stringResource(R.string.u_surf_timer, clock(elapsed)),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(20.dp))
    if (elapsed >= SURF_SECONDS) {
        PrimaryButton(stringResource(R.string.action_next), onDone)
    } else {
        // Leaving early is allowed, but quietly: the big button waits for the wave.
        TextButton(onClick = onDone) { Text(stringResource(R.string.u_skip), color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/**
 * The pause after choosing an extra step. Time is measured from [startedAt] on the wall clock, so
 * it keeps counting while the screen is off or the app is in the background. Coming back early is
 * the person's call; the big button waits for the time.
 */
@Composable
private fun Away(h: Helper, startedAt: Long, onBack: () -> Unit) {
    val total = UrgeLogic.awayMinutes(h) * 60
    var left by remember { mutableIntStateOf(total) }
    LaunchedEffect(startedAt) {
        while (true) {
            left = (total - ((System.currentTimeMillis() - startedAt) / 1000).toInt()).coerceAtLeast(0)
            if (left == 0) break
            delay(1000)
        }
    }
    val (m, f) = helperAction(h)
    Box(Modifier.size(96.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
        Icon(helperIcon(h), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(44.dp))
    }
    Spacer(Modifier.height(20.dp))
    // The partner card's own title carries the partner's name; here a plain name of the step is enough.
    Title(if (h == Helper.PARTNER) stringResource(R.string.helper_partner) else genderedStringResource(m, f))
    Body(genderedStringResource(R.string.u_away_body_m, R.string.u_away_body_f))
    Text(
        if (left > 0) stringResource(R.string.u_away_left, clock(left)) else "",
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.primary,
    )
    Spacer(Modifier.height(24.dp))
    if (left == 0) {
        PrimaryButton(stringResource(R.string.u_away_back), onBack)
    } else {
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(stringResource(R.string.u_away_back_early))
        }
    }
}

@Composable
private fun Done(
    start: Int,
    end: Int,
    resisted: Int,
    helper: Helper?,
    night: Boolean,
    sleepModeOn: Boolean,
    followUp: Boolean,
    onFollowUp: (Boolean) -> Unit,
    onOpenSleep: () -> Unit,
    onClose: () -> Unit,
) {
    Title(stringResource(R.string.u_done_title))
    Text(
        stringResource(R.string.u_done_drop, start.toArabicDigits(), end.toArabicDigits()),
        style = MaterialTheme.typography.displaySmall,
        color = MaterialTheme.colorScheme.primary,
    )
    Spacer(Modifier.height(16.dp))
    Body(genderedStringResource(R.string.u_done_body_m, R.string.u_done_body_f).format(resisted.toArabicDigits()))
    if (helper != null) {
        Body(genderedStringResource(R.string.u_done_helper_m, R.string.u_done_helper_f).format(stringResource(helperName(helper))))
    } else {
        Body(genderedStringResource(R.string.u_done_lesson_m, R.string.u_done_lesson_f))
    }
    if (night) {
        TapeCard(genderedStringResource(R.string.u_done_night_m, R.string.u_done_night_f), MaterialTheme.colorScheme.secondaryContainer)
        Spacer(Modifier.height(12.dp))
    }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.u_follow_toggle), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.u_follow_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = followUp, onCheckedChange = onFollowUp)
        }
    }
    Spacer(Modifier.height(20.dp))
    if (night && !sleepModeOn) {
        PrimaryButton(genderedStringResource(R.string.u_done_sleep_m, R.string.u_done_sleep_f), onOpenSleep)
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onClose) { Text(stringResource(R.string.action_finish)) }
    } else {
        PrimaryButton(stringResource(R.string.action_finish), onClose)
    }
}

/** One extra step as a large tappable card, with how long it takes. */
@Composable
private fun OptionCard(h: Helper, highlight: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val (m, f) = helperAction(h)
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).heightIn(min = 64.dp),
        shape = MaterialTheme.shapes.medium,
        color = if (highlight) colors.primaryContainer else colors.surfaceContainerLow,
        border = BorderStroke(if (highlight) 2.dp else 1.dp, if (highlight) colors.primary else colors.outlineVariant),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(helperIcon(h), contentDescription = null, tint = colors.primary, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(genderedStringResource(m, f), style = MaterialTheme.typography.titleSmall)
                Text(minutes(UrgeLogic.awayMinutes(h)), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

private fun helperAction(h: Helper): Pair<Int, Int> = when (h) {
    Helper.OUT -> R.string.u_second_out_m to R.string.u_second_out_f
    Helper.PRAY -> R.string.u_second_pray_m to R.string.u_second_pray_f
    Helper.CALL -> R.string.u_second_call_m to R.string.u_second_call_f
    Helper.QURAN -> R.string.u_second_quran_m to R.string.u_second_quran_f
    Helper.ADHKAR -> R.string.u_second_adhkar_m to R.string.u_second_adhkar_f
    Helper.PHONE_AWAY -> R.string.u_second_phone_m to R.string.u_second_phone_f
    Helper.PARTNER -> R.string.partner_call_now_m to R.string.partner_call_now_f
}

@StringRes
private fun helperName(h: Helper): Int = when (h) {
    Helper.OUT -> R.string.helper_out
    Helper.PRAY -> R.string.helper_pray
    Helper.CALL -> R.string.helper_call
    Helper.QURAN -> R.string.helper_quran
    Helper.ADHKAR -> R.string.helper_adhkar
    Helper.PHONE_AWAY -> R.string.helper_phone
    Helper.PARTNER -> R.string.helper_partner
}

private fun helperIcon(h: Helper): ImageVector = when (h) {
    Helper.OUT -> Icons.AutoMirrored.Outlined.DirectionsWalk
    Helper.PRAY -> app.awwab.ui.components.AwwabIcons.PrayerRug
    Helper.CALL -> Icons.Outlined.Call
    Helper.QURAN -> Icons.AutoMirrored.Outlined.MenuBook
    Helper.ADHKAR -> Icons.Outlined.Bedtime
    Helper.PHONE_AWAY -> Icons.Outlined.MobileOff
    Helper.PARTNER -> Icons.Outlined.Handshake
}

/** Arabic counts 3–10 with the plural «دقائق», and 11 and up with the singular «دقيقة». */
@Composable
private fun minutes(n: Int): String =
    stringResource(if (n in 3..10) R.string.u_minutes_few else R.string.u_minutes_many, n.toArabicDigits())

private fun clock(seconds: Int): String = "%d:%02d".format(seconds / 60, seconds % 60).toArabicDigits()

/** One anchor text per session, rotating so it stays fresh. */
@Composable
private fun Anchor(seed: Long) {
    /** [audio]: recitation files for an ayah; empty for a hadith. */
    data class A(@StringRes val text: Int, @StringRes val ref: Int, @StringRes val noteM: Int, @StringRes val noteF: Int, val audio: List<String>)
    val anchors = listOf(
        A(R.string.u_anchor_yusuf, R.string.u_anchor_yusuf_ref, R.string.u_anchor_yusuf_note_m, R.string.u_anchor_yusuf_note_f, listOf("012023")),
        A(R.string.u_anchor_naziat, R.string.u_anchor_naziat_ref, R.string.u_anchor_naziat_note, R.string.u_anchor_naziat_note, listOf("079040", "079041")),
        A(R.string.u_anchor_alaq, R.string.u_anchor_alaq_ref, R.string.u_anchor_alaq_note_m, R.string.u_anchor_alaq_note_f, listOf("096014")),
        A(R.string.u_anchor_iffah, R.string.u_anchor_iffah_ref, R.string.u_anchor_iffah_note, R.string.u_anchor_iffah_note, emptyList()),
        A(R.string.u_anchor_isra, R.string.u_anchor_isra_ref, R.string.u_anchor_isra_note_m, R.string.u_anchor_isra_note_f, listOf("017032")),
    )
    val a = anchors[((seed / 1000) % anchors.size).toInt()]
    if (a.audio.isNotEmpty()) AyahBlock(stringResource(a.text), stringResource(a.ref), audio = a.audio) else QuoteCard(stringResource(a.text), stringResource(a.ref))
    Spacer(Modifier.height(16.dp))
    Body(genderedStringResource(a.noteM, a.noteF))
}

@Composable
private fun TapeCard(text: String, color: Color, highlight: Boolean = false) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = color,
        border = if (highlight) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(16.dp))
    }
}

@Composable
internal fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(8.dp))
}

@Composable
internal fun Chips(options: List<Pair<String, Int>>, selected: Set<String>, onToggle: (String) -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (key, label) ->
            FilterChip(selected = key in selected, onClick = { onToggle(key) }, label = { Text(stringResource(label)) })
        }
    }
}

@Composable
internal fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    Spacer(Modifier.height(16.dp))
}

@Composable
internal fun Body(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(16.dp))
}
