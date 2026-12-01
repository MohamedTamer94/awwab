package app.awwab.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.awwab.AwwabApp
import app.awwab.R
import app.awwab.data.CoolingOff
import app.awwab.data.Gender
import app.awwab.data.ProgressRepository
import app.awwab.data.SettingsRepository
import app.awwab.protection.ProtectionLevels
import app.awwab.protection.ProtectionRepository
import app.awwab.ui.components.AyahBlock
import app.awwab.ui.components.ChoiceCard
import app.awwab.ui.components.PrimaryButton
import app.awwab.ui.components.ProgressDots
import app.awwab.ui.components.QuoteCard
import app.awwab.ui.text.LocalGender
import app.awwab.ui.text.genderedStringResource
import app.awwab.ui.text.toArabicDigits
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** How the person describes where they are; becomes the journey's start day. */
enum class WhereChoice { NEW, DAYS, SKIP }

data class OnboardingState(
    /** null until what was saved earlier has been read, so a resumed flow never flashes the welcome screen. */
    val step: OnboardingStep? = null,
    val gender: Gender? = null,
    val letter: String = "",
    val coolingOffHours: Int = CoolingOff.DEFAULT_HOURS,
    val level: String = ProtectionLevels.RECOMMENDED,
    val where: WhereChoice = WhereChoice.NEW,
    val daysText: String = "30",
    val saving: Boolean = false,
)

/**
 * Every choice is saved as soon as it is made, and so is the current step. Protection is switched on in the middle
 * of the flow and the person leaves for system settings, so process death must not lose anything or restart at the welcome.
 * Only `onboardingDone` waits for the last screen.
 */
class OnboardingViewModel(
    private val repository: SettingsRepository,
    private val progress: ProgressRepository,
    private val inApp: app.awwab.protection.InAppRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(OnboardingState())
    val state: StateFlow<OnboardingState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val saved = repository.settings.first()
            val step = OnboardingStep.fromKey(saved.onboardingStep)
            val resumed = step.ordinal > OnboardingStep.GENDER.ordinal // gender is saved when leaving its screen
            val current = ProtectionLevels.current(inApp.state.first())
            _state.update {
                it.copy(
                    step = step,
                    gender = if (resumed) saved.gender else null,
                    letter = saved.letterToSelf,
                    coolingOffHours = saved.coolingOffHours,
                    level = if (current in ProtectionLevels.ALL) current else ProtectionLevels.RECOMMENDED,
                )
            }
        }
    }

    private fun go(target: OnboardingStep) {
        val s = _state.value
        val from = s.step ?: return
        _state.update { it.copy(step = target) }
        viewModelScope.launch {
            when (from) {
                OnboardingStep.GENDER -> s.gender?.let { repository.setGender(it) }
                OnboardingStep.LETTER -> repository.setLetter(s.letter)
                else -> {}
            }
            repository.setOnboardingStep(target.key)
        }
    }

    fun next() = _state.value.step?.let { go(OnboardingStep.next(it)) }
    fun back() = _state.value.step?.let { go(OnboardingStep.previous(it)) }

    fun chooseGender(g: Gender) = _state.update { it.copy(gender = g) }
    fun editLetter(text: String) = _state.update { it.copy(letter = text) }
    fun chooseLevel(level: String) = _state.update { it.copy(level = level) }
    fun chooseWhere(w: WhereChoice) = _state.update { it.copy(where = w) }
    fun editDays(text: String) = _state.update { it.copy(daysText = text.filter(Char::isDigit).take(4)) }

    fun chooseCoolingOff(hours: Int) {
        _state.update { it.copy(coolingOffHours = hours) }
        viewModelScope.launch { repository.setInitialCoolingOff(hours) }
    }

    /** Saves the journey's start, then moves on. [today] is an epoch day. */
    fun nextFromWhere(today: Long) {
        val s = _state.value
        val start = when (s.where) {
            WhereChoice.DAYS -> OnboardingStart.parseDays(s.daysText)?.let { OnboardingStart.startDay(it, today) } ?: today
            else -> today
        }
        viewModelScope.launch { progress.setStartDay(start) }
        next()
    }

    /** Marks onboarding done; the root screen then switches to the main app by itself. */
    fun finish() {
        val s = _state.value
        if (s.saving) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            repository.completeOnboarding(s.gender ?: Gender.MALE, s.letter, s.coolingOffHours)
        }
    }
}

@Composable
fun OnboardingFlow(repository: SettingsRepository, protection: ProtectionRepository, progress: ProgressRepository) {
    val app = LocalContext.current.applicationContext as AwwabApp
    val vm: OnboardingViewModel = viewModel { OnboardingViewModel(repository, progress, app.inAppRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val step = state.step

    BackHandler(enabled = step != null && step != OnboardingStep.WELCOME) { vm.back() }

    if (step == null) {
        Box(Modifier.fillMaxSize())
        return
    }

    // Once chosen, every later screen speaks to the user in the right form.
    CompositionLocalProvider(LocalGender provides (state.gender ?: Gender.MALE)) {
        AnimatedContent(
            targetState = step,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "onboarding",
        ) { current ->
            when (current) {
                OnboardingStep.WELCOME -> WelcomeStep(onStart = vm::next)
                OnboardingStep.GENDER -> GenderStep(state, vm)
                OnboardingStep.SITR -> SitrStep(state, vm)
                OnboardingStep.HOW -> HowStep(state, vm)
                OnboardingStep.LEVEL -> LevelStep(state, vm, app.inAppRepository)
                OnboardingStep.COOLING -> CoolingStep(state, vm)
                OnboardingStep.PERMISSIONS -> PermissionsStep(state, vm, protection)
                OnboardingStep.WHERE -> WhereStep(state, vm)
                OnboardingStep.LETTER -> LetterStep(state, vm)
                OnboardingStep.SUPPORTS -> SupportsStep(state, vm, repository)
                OnboardingStep.DONE -> DoneStep(state, vm)
            }
        }
    }
}

/** Shared frame: back button + progress on top, scrollable content, one main button at the bottom. */
@Composable
internal fun StepFrame(
    step: OnboardingStep,
    onBack: () -> Unit,
    buttonText: String,
    onButton: () -> Unit,
    buttonEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 8.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
            }
            Spacer(Modifier.weight(1f))
            ProgressDots(current = OnboardingStep.dotIndex(step), total = OnboardingStep.DOTS)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(48.dp))
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 16.dp),
        ) { content() }
        PrimaryButton(text = buttonText, onClick = onButton, enabled = buttonEnabled)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun StepTitle(title: String, body: String) {
    Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
    Spacer(Modifier.height(12.dp))
    Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(28.dp))
}

/** A plain titled paragraph on a soft card; used where a screen explains rather than asks. */
@Composable
internal fun InfoCard(title: String, body: String) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(4.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun WelcomeStep(onStart: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(24.dp))
        AyahBlock(stringResource(R.string.welcome_ayah), stringResource(R.string.welcome_ayah_ref))
        Spacer(Modifier.height(32.dp))
        Text(
            stringResource(R.string.welcome_slogan),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.secondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.welcome_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.weight(1f))
        PrimaryButton(stringResource(R.string.welcome_cta), onClick = onStart)
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.welcome_free),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun GenderStep(state: OnboardingState, vm: OnboardingViewModel) {
    StepFrame(
        step = OnboardingStep.GENDER,
        onBack = vm::back,
        buttonText = stringResource(R.string.action_next),
        onButton = vm::next,
        buttonEnabled = state.gender != null,
    ) {
        StepTitle(stringResource(R.string.gender_title), stringResource(R.string.gender_body))
        ChoiceCard(
            title = stringResource(R.string.gender_male),
            selected = state.gender == Gender.MALE,
            onClick = { vm.chooseGender(Gender.MALE) },
        )
        Spacer(Modifier.height(12.dp))
        ChoiceCard(
            title = stringResource(R.string.gender_female),
            selected = state.gender == Gender.FEMALE,
            onClick = { vm.chooseGender(Gender.FEMALE) },
        )
    }
}

@Composable
private fun SitrStep(state: OnboardingState, vm: OnboardingViewModel) {
    StepFrame(OnboardingStep.SITR, vm::back, stringResource(R.string.action_next), vm::next) {
        StepTitle(
            stringResource(R.string.sitr_title),
            genderedStringResource(R.string.sitr_body_m, R.string.sitr_body_f),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                R.string.sitr_point_accounts,
                R.string.sitr_point_servers,
                R.string.sitr_point_tracking,
                R.string.sitr_point_open,
            ).forEach { res ->
                // A plain label, not a chip: it must not look tappable.
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(res),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        InfoCard(stringResource(R.string.ob_sitr_access_title), stringResource(R.string.ob_sitr_access_body))
        Spacer(Modifier.height(20.dp))
        QuoteCard(stringResource(R.string.sitr_hadith), stringResource(R.string.sitr_hadith_ref))
    }
}

@Composable
private fun HowStep(state: OnboardingState, vm: OnboardingViewModel) {
    StepFrame(OnboardingStep.HOW, vm::back, stringResource(R.string.action_next), vm::next) {
        StepTitle(stringResource(R.string.ob_how_title), stringResource(R.string.ob_how_body))
        InfoCard(stringResource(R.string.ob_how_protect_title), stringResource(R.string.ob_how_protect_body))
        Spacer(Modifier.height(12.dp))
        InfoCard(stringResource(R.string.ob_how_recovery_title), stringResource(R.string.ob_how_recovery_body))
        Spacer(Modifier.height(12.dp))
        InfoCard(stringResource(R.string.ob_how_mercy_title), stringResource(R.string.ob_how_mercy_body))
        Spacer(Modifier.height(12.dp))
        InfoCard(stringResource(R.string.ob_how_leave_title), stringResource(R.string.ob_how_leave_body))
    }
}

@Composable
private fun CoolingStep(state: OnboardingState, vm: OnboardingViewModel) {
    StepFrame(OnboardingStep.COOLING, vm::back, stringResource(R.string.action_next), vm::next) {
        StepTitle(
            stringResource(R.string.cooling_title),
            genderedStringResource(R.string.cooling_body_m, R.string.cooling_body_f),
        )
        CoolingOff.OPTIONS_HOURS.forEach { hours ->
            ChoiceCard(
                title = stringResource(R.string.hours_format, hours.toArabicDigits()),
                selected = state.coolingOffHours == hours,
                onClick = { vm.chooseCoolingOff(hours) },
                badge = if (hours == CoolingOff.DEFAULT_HOURS) stringResource(R.string.cooling_recommended) else null,
            )
            Spacer(Modifier.height(12.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.ob_cooling_inapp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.cooling_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LetterStep(state: OnboardingState, vm: OnboardingViewModel) {
    val hasText = state.letter.isNotBlank()
    StepFrame(
        step = OnboardingStep.LETTER,
        onBack = vm::back,
        buttonText = stringResource(if (hasText) R.string.action_next else R.string.action_later),
        onButton = vm::next,
    ) {
        StepTitle(
            stringResource(R.string.letter_title),
            genderedStringResource(R.string.letter_body_m, R.string.letter_body_f),
        )
        OutlinedTextField(
            value = state.letter,
            onValueChange = vm::editLetter,
            placeholder = { Text(stringResource(R.string.letter_hint)) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp),
            textStyle = MaterialTheme.typography.bodyLarge,
            shape = MaterialTheme.shapes.medium,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.letter_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            genderedStringResource(R.string.ob_letter_voice_m, R.string.ob_letter_voice_f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
