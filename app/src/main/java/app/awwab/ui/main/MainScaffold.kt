package app.awwab.ui.main

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.awwab.AwwabApp
import app.awwab.MainActivity
import app.awwab.checkin.MorningCheckIn
import app.awwab.checkin.NightCheckIn
import app.awwab.checkin.Reminders
import app.awwab.checkin.todaysCheckIn
import app.awwab.journal.CheckInKind
import java.time.LocalTime
import androidx.compose.ui.platform.LocalContext
import app.awwab.R
import app.awwab.protection.ProtectionRepository
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import app.awwab.data.Gender
import app.awwab.data.Progress
import app.awwab.data.ProgressRepository
import app.awwab.data.SettingsRepository
import app.awwab.data.StreakMath
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import app.awwab.data.UserSettings

private object Routes {
    const val HOME = "home"
    const val JOURNEY = "journey"
    const val SETTINGS = "settings"
    const val URGE = "urge"
    /** The registered pattern: «لحظة» may arrive with what started it (see [MainActivity.urgeRoute]). */
    const val URGE_PATTERN = "urge?trigger={trigger}"
    const val SLIPPED = "slipped"
    const val PROTECTION = MainActivity.ROUTE_PROTECTION
    const val DISABLE = MainActivity.ROUTE_DISABLE
    const val TASBEEH = "tasbeeh"
    const val SLEEP = "sleep"
    const val INAPP = "inapp"
    const val JOURNEY_DAY = "lesson"
    const val PRACTICE = "practice"
    const val BADGES = "badges"
    const val LESSONS = "lessons"
    const val GARDEN = "garden"
    const val FRIDAY = app.awwab.practice.PracticeReminders.ROUTE_FRIDAY
}

private data class Tab(val route: String, val label: Int, val icon: ImageVector, val selectedIcon: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, R.string.tab_home, Icons.Outlined.Home, Icons.Filled.Home),
    Tab(Routes.JOURNEY, R.string.tab_journey, Icons.Outlined.Route, Icons.Filled.Route),
    Tab(Routes.SETTINGS, R.string.tab_settings, Icons.Outlined.Settings, Icons.Filled.Settings),
)

@Composable
fun MainScaffold(
    settings: UserSettings,
    repository: SettingsRepository,
    protection: ProtectionRepository,
    progressRepo: ProgressRepository,
    pendingRoute: String?,
    onRouteHandled: () -> Unit,
) {
    val nav = rememberNavController()
    val journal = (LocalContext.current.applicationContext as AwwabApp).journalRepository
    LaunchedEffect(journal) { journal.load() }
    val entries by journal.entries.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(settings.remindersOn, settings.morningMinute, settings.nightMinute) { Reminders.schedule(context, settings) }
    val nowMinute = LocalTime.now().let { it.hour * 60 + it.minute }
    val morning = todaysCheckIn(entries, CheckInKind.MORNING)
    val night = todaysCheckIn(entries, CheckInKind.NIGHT)
    val homeCheckIn = when {
        night == null && nowMinute >= settings.nightMinute - 60 -> HomeCheckIn.NightDue
        morning == null && nowMinute < settings.nightMinute - 60 -> HomeCheckIn.MorningDue
        morning?.intention != null && night == null -> HomeCheckIn.Intention(morning.intention)
        else -> HomeCheckIn.None
    }
    val progress by progressRepo.progress.collectAsStateWithLifecycle(initialValue = Progress())
    val journeyRepo = (LocalContext.current.applicationContext as AwwabApp).journeyRepository
    val journeyState by journeyRepo.state.collectAsStateWithLifecycle(initialValue = app.awwab.journey.JourneyState())
    val practiceRepo = (LocalContext.current.applicationContext as AwwabApp).practiceRepository
    val practiceState by practiceRepo.state.collectAsStateWithLifecycle(initialValue = app.awwab.practice.PracticeState())
    // Reschedule when the plan changes (and after a check-off, so a done Duha isn't reminded again today).
    LaunchedEffect(practiceState) { app.awwab.practice.PracticeReminders.schedule(context, practiceState) }
    val today = LocalDate.now().toEpochDay()
    val stats = StreakMath.stats(progress, today)
    val badgeRepo = (LocalContext.current.applicationContext as AwwabApp).badgeRepository
    val badgeState by badgeRepo.state.collectAsStateWithLifecycle(initialValue = app.awwab.badges.BadgeRepository.State())
    val protectedNow = app.awwab.ui.protection.rememberProtectionChecks().isProtected
    val badgeInputs = remember(stats, progress, journeyState, practiceState, entries, settings, protectedNow) {
        app.awwab.badges.BadgeInputs(
            stats = stats,
            hasSlipped = progress.slipDays.isNotEmpty(),
            resisted = progress.resisted,
            routinesPassed = entries.count { it is app.awwab.journal.UrgeEntry && it.outcome == app.awwab.journal.UrgeOutcome.PASSED },
            palms = progress.palms,
            journeyDone = journeyState.done.size,
            checkInDays = entries.filterIsInstance<app.awwab.journal.CheckInEntry>().map { it.day }.toSet().size,
            fastsDone = practiceState.fasts.count { it.value },
            duhaDays = practiceState.duhaDays.size,
            fridays = practiceState.fridays.size,
            protectionOn = protectedNow,
            sleepModeOn = settings.sleepModeOn,
            hasPartner = settings.hasPartner,
            hasLetter = settings.letterToSelf.isNotBlank(),
        )
    }
    val scene = remember(stats, progress, practiceState, journeyState, today) {
        app.awwab.ui.garden.GardenScene(
            cleanDays = stats.totalCleanDays, flowers = progress.resisted,
            fasts = practiceState.fasts.count { it.value }, duhaDays = practiceState.duhaDays.size,
            lessons = journeyState.done.size, rain = today in progress.slipDays,
        )
    }
    // One gentle suggestion at a time for things the person may not know about; "later" rests it for a week.
    val suggestionStore = (LocalContext.current.applicationContext as AwwabApp).suggestionStore
    var snoozed by remember { androidx.compose.runtime.mutableStateOf(suggestionStore.snoozed()) }
    val suggestion = app.awwab.suggest.Suggestions.pick(
        app.awwab.suggest.SuggestionInputs(
            cleanDays = stats.totalCleanDays, protectionOn = protectedNow, sleepModeOn = settings.sleepModeOn, hasPartner = settings.hasPartner,
            fastingPlanned = practiceState.fastMonThu || practiceState.fastWhiteDays, duhaOn = practiceState.duhaOn, fridayOn = practiceState.fridayOn,
        ),
        snoozed, today,
    )
    // Earned badges are stored; a slip never removes one.
    LaunchedEffect(badgeInputs, badgeState.earned.isEmpty()) { badgeRepo.record(app.awwab.badges.Badges.earned(badgeInputs), today) }
    LaunchedEffect(Unit) { progressRepo.ensureStarted(today) }
    LaunchedEffect(pendingRoute) {
        if (pendingRoute != null) {
            nav.navigate(pendingRoute) { launchSingleTop = true }
            onRouteHandled()
        }
    }
    val backStack by nav.currentBackStackEntryAsState()
    val destination = backStack?.destination
    val onTab = tabs.any { tab -> destination?.hierarchy?.any { it.route == tab.route } == true }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            // The urge and slipped screens are full-screen and calm: no tab bar.
            if (onTab) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    tabs.forEach { tab ->
                        val selected = destination?.hierarchy?.any { it.route == tab.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                nav.navigate(tab.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.label), style = MaterialTheme.typography.labelMedium) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = Routes.HOME, modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
            composable(Routes.HOME) {
                HomeScreen(
                    stats = stats,
                    scene = scene,
                    onGarden = { nav.navigate(Routes.GARDEN) },
                    resisted = progress.resisted,
                    palms = progress.palms,
                    badgeCount = badgeState.earned.keys.count { app.awwab.badges.Badges.byId(it) != null },
                    onBadges = { nav.navigate(Routes.BADGES) },
                    onUrge = { nav.navigate(Routes.URGE) },
                    onSlipped = { nav.navigate(Routes.SLIPPED) },
                    onProtection = { nav.navigate(Routes.PROTECTION) },
                    onTasbeeh = { nav.navigate(Routes.TASBEEH) },
                    checkIn = homeCheckIn,
                    onCheckIn = { nav.navigate("checkin/${it.name}") },
                    items = buildList {
                        add(TodayItem(TodayKind.JOURNEY) {
                            app.awwab.ui.journey.HomeJourneyCard(journeyState, today, today in progress.slipDays) {
                                nav.navigate("${Routes.JOURNEY_DAY}/$it")
                            }
                        })
                        val now = java.time.LocalDateTime.now()
                        if (app.awwab.ui.practice.PracticeCard.pick(practiceState, now.toLocalDate(), now.toLocalTime()) != null) {
                            add(TodayItem(TodayKind.PRACTICE) {
                                app.awwab.ui.practice.HomePracticeCard(practiceState, practiceRepo) { nav.navigate(Routes.FRIDAY) }
                            })
                        }
                        suggestion?.let { sg ->
                            add(TodayItem(TodayKind.SUGGESTION) {
                                SuggestionCard(
                                    sg,
                                    onOpen = {
                                        nav.navigate(
                                            when (sg.target) {
                                                app.awwab.suggest.SuggestionTarget.PROTECTION -> Routes.PROTECTION
                                                app.awwab.suggest.SuggestionTarget.SLEEP -> Routes.SLEEP
                                                app.awwab.suggest.SuggestionTarget.PARTNER -> "${Routes.INAPP}/partner"
                                                app.awwab.suggest.SuggestionTarget.PRACTICE -> Routes.PRACTICE
                                            },
                                        )
                                    },
                                    onLater = { suggestionStore.snooze(sg.id, today); snoozed = suggestionStore.snoozed() },
                                )
                            })
                        }
                    },
                )
            }
            composable(Routes.JOURNEY) {
                app.awwab.ui.journey.JourneyScreen(
                    stats = stats, progress = progress, practice = practiceState, journey = journeyState, entries = entries,
                    riskyApps = settings.riskyApps, badgeState = badgeState, badgeInputs = badgeInputs, today = today,
                    onBadges = { nav.navigate(Routes.BADGES) }, onLessons = { nav.navigate(Routes.LESSONS) },
                )
            }
            composable(Routes.GARDEN) { app.awwab.ui.garden.GardenPage(scene, onClose = { nav.popBackStack() }) }
            composable(Routes.BADGES) {
                JourneyDayScreen(onClose = { nav.popBackStack() }, content = {
                    app.awwab.ui.badges.BadgesContent(badgeState, badgeInputs)
                })
            }
            composable(Routes.LESSONS) {
                JourneyDayScreen(onClose = { nav.popBackStack() }, content = {
                    app.awwab.ui.journey.LessonsContent(journeyState, today) { nav.navigate("${Routes.JOURNEY_DAY}/$it") }
                })
            }
            composable(Routes.PRACTICE) {
                JourneyDayScreen(onClose = { nav.popBackStack() }, content = {
                    app.awwab.ui.practice.PracticeContent(practiceState, practiceRepo, onFridayReview = { nav.navigate(Routes.FRIDAY) })
                })
            }
            composable(Routes.FRIDAY) {
                JourneyDayScreen(onClose = { nav.popBackStack() }, content = {
                    app.awwab.ui.practice.FridayReviewContent(practiceState, practiceRepo, entries, journeyState, onDone = { nav.popBackStack() })
                })
            }
            composable("${Routes.JOURNEY_DAY}/{n}") { e ->
                val day = e.arguments?.getString("n")?.toIntOrNull()?.let(app.awwab.journey.JourneyContent::day)
                JourneyDayScreen(onClose = { nav.popBackStack() }, content = {
                    if (day != null) app.awwab.ui.journey.JourneyDayContent(
                        day, journeyState, today, journeyRepo,
                        onLink = { link ->
                            nav.navigate(
                                when (link) {
                                    app.awwab.journey.JourneyLink.SLEEP -> Routes.SLEEP
                                    app.awwab.journey.JourneyLink.PROTECTION -> Routes.PROTECTION
                                    app.awwab.journey.JourneyLink.INSIDE_APPS -> "${Routes.INAPP}/inside"
                                    app.awwab.journey.JourneyLink.PARTNER -> "${Routes.INAPP}/partner"
                                    app.awwab.journey.JourneyLink.VOICE -> "${Routes.INAPP}/voice"
                                    app.awwab.journey.JourneyLink.TASBEEH -> Routes.TASBEEH
                                },
                            )
                        },
                        onFinished = { nav.popBackStack() },
                    )
                })
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    settings = settings,
                    repository = repository,
                    onProtection = { nav.navigate(Routes.PROTECTION) },
                    onDisable = { nav.navigate(Routes.DISABLE) },
                    onRhythm = { nav.navigate(Routes.SLEEP) },
                    onPractice = { nav.navigate(Routes.PRACTICE) },
                    onPage = { nav.navigate("${Routes.INAPP}/$it") },
                )
            }
            composable(Routes.PROTECTION) { ProtectionScreen(protection, onClose = { nav.popBackStack() }) }
            composable(Routes.DISABLE) {
                DisableScreen(
                    settings = settings,
                    protection = protection,
                    onClose = { nav.popBackStack() },
                    onReenable = { nav.navigate(Routes.PROTECTION) { popUpTo(Routes.DISABLE) { inclusive = true } } },
                )
            }
            composable(
                Routes.URGE_PATTERN,
                arguments = listOf(androidx.navigation.navArgument("trigger") {
                    type = androidx.navigation.NavType.StringType
                    nullable = true
                    defaultValue = null
                }),
            ) { entry ->
                UrgeScreen(
                    letter = settings.letterToSelf,
                    resisted = progress.resisted,
                    settings = settings,
                    progress = progressRepo,
                    journal = journal,
                    initialTrigger = entry.arguments?.getString("trigger")
                        ?.let { t -> runCatching { app.awwab.journal.Trigger.valueOf(t) }.getOrNull() },
                    onSlipped = { nav.navigate(Routes.SLIPPED) { popUpTo(Routes.URGE_PATTERN) { inclusive = true } } },
                    onOpenSleep = { nav.navigate(Routes.SLEEP) { popUpTo(Routes.URGE_PATTERN) { inclusive = true } } },
                    onClose = { nav.popBackStack() },
                )
            }
            composable(Routes.SLIPPED) {
                SlippedScreen(
                    totalCleanDays = stats.totalCleanDays,
                    female = settings.gender == Gender.FEMALE,
                    progress = progressRepo,
                    journal = journal,
                    onOpenSleepMode = { nav.navigate(Routes.SLEEP) { popUpTo(Routes.SLIPPED) { inclusive = true } } },
                    onClose = { nav.popBackStack() },
                )
            }
            composable(Reminders.ROUTE_MORNING) {
                CheckInScreen(onClose = { nav.popBackStack() }) { MorningCheckIn(journal, onDone = { nav.popBackStack() }) }
            }
            composable(Reminders.ROUTE_NIGHT) {
                CheckInScreen(onClose = { nav.popBackStack() }) {
                    NightCheckIn(
                        journal = journal,
                        intention = morning?.intention,
                        onSlipped = { nav.navigate(Routes.SLIPPED) { popUpTo(Reminders.ROUTE_NIGHT) { inclusive = true } } },
                        onDone = { nav.popBackStack() },
                    )
                }
            }
            composable("${Routes.INAPP}/{page}") { e -> ProtectionPageScreen(e.arguments?.getString("page").orEmpty(), onClose = { nav.popBackStack() }) }
            composable(Routes.SLEEP) { RhythmScreen(settings, repository, onClose = { nav.popBackStack() }) }
            composable(Routes.TASBEEH) { TasbeehScreen(progress.palms, progressRepo, onClose = { nav.popBackStack() }) }
        }
    }

    // The small celebration for new badges. Only on the main tabs, never over the urge or slipped screens,
    // and at most three at a time (the most important first) so a first launch is not a long queue.
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var batch by remember { androidx.compose.runtime.mutableStateOf(emptyList<String>()) }
    val unseen = badgeState.unseen
    LaunchedEffect(unseen, onTab) {
        if (batch.isEmpty() && onTab && unseen.isNotEmpty()) batch = app.awwab.badges.Badges.byImportance(unseen).take(3).map { it.id }
    }
    if (batch.isNotEmpty()) {
        app.awwab.ui.badges.BadgeCelebration(
            ids = batch,
            onSeen = { id -> scope.launch { badgeRepo.markSeen(listOf(id)) } },
            onDone = { scope.launch { badgeRepo.markSeen(unseen) }; batch = emptyList() },
        )
    }
}
