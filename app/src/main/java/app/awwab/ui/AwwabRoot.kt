package app.awwab.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.awwab.data.ProgressRepository
import app.awwab.data.SettingsRepository
import app.awwab.data.UserSettings
import app.awwab.protection.ProtectionRepository
import androidx.compose.runtime.LaunchedEffect
import app.awwab.ui.main.MainScaffold
import app.awwab.ui.onboarding.OnboardingFlow
import app.awwab.ui.text.LocalGender
import app.awwab.ui.theme.AwwabTheme
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class RootViewModel(repository: SettingsRepository) : ViewModel() {
    /** null until the first read from disk, so onboarding never flashes for returning users. */
    val settings: StateFlow<UserSettings?> =
        repository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
}

@Composable
fun AwwabRoot(
    repository: SettingsRepository,
    protection: ProtectionRepository,
    progress: ProgressRepository,
    pendingRoute: String?,
    onRouteHandled: () -> Unit,
) {
    val vm: RootViewModel = viewModel { RootViewModel(repository) }
    val settings by vm.settings.collectAsStateWithLifecycle()

    AwwabTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            val s = settings
            when {
                s == null -> Box(Modifier.fillMaxSize())
                !s.onboardingDone -> {
                    // Onboarding already contains the protection steps; drop routes meant for the main app.
                    LaunchedEffect(pendingRoute) { if (pendingRoute != null) onRouteHandled() }
                    OnboardingFlow(repository, protection, progress)
                }
                else -> CompositionLocalProvider(LocalGender provides s.gender) {
                    MainScaffold(s, repository, protection, progress, pendingRoute, onRouteHandled)
                }
            }
        }
    }
}
