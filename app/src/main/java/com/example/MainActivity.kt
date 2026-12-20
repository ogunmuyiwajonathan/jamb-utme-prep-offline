package com.example

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.LocalLibrary
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.LocalLibrary
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.ai.UnifiedAiTutorRepository
import com.example.data.local.BundledAlocImporter
import com.example.data.local.NaijaPrepDatabase
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.ThemeMode
import com.example.data.remote.AlocApiClient
import com.example.data.remote.MultiProviderAiService
import com.example.data.repository.StudyRepository
import com.example.ui.screens.AiCoachScreen
import com.example.ui.screens.CbtExamScreen
import com.example.ui.screens.ExamSetupScreen
import com.example.ui.screens.MistakeBankScreen
import com.example.ui.screens.MoreScreen
import com.example.ui.screens.NovelReaderScreen
import com.example.ui.screens.PerformanceDashboardScreen
import com.example.ui.screens.PracticeHubScreen
import com.example.ui.screens.QuestionSearchScreen
import com.example.ui.screens.RapidFlashcardScreen
import com.example.ui.screens.ReaderScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TopicDrillScreen
import com.example.ui.theme.NaijaPrepTheme
import com.example.ui.viewmodel.AiCoachViewModel
import com.example.ui.viewmodel.ExamViewModel
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.MistakeBankViewModel
import com.example.ui.viewmodel.PerformanceDashboardViewModel
import com.example.ui.viewmodel.QuestionSearchViewModel
import com.example.ui.viewmodel.RapidFlashcardViewModel
import com.example.ui.viewmodel.TopicDrillViewModel

private const val ROUTE_HUB = "hub"
private const val ROUTE_STATS = "stats"
private const val ROUTE_MISTAKES = "mistakes"
private const val ROUTE_TOPIC_AI = "topic_ai"
private const val ROUTE_NOVEL = "novel"
private const val ROUTE_MORE = "more"
private const val ROUTE_READER = "reader"
private const val ROUTE_SEARCH = "search"
private const val ROUTE_COACH = "coach"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_EXAM = "exam"
private const val ROUTE_FLASHCARDS_PATTERN = "flashcards?subject={subject}"
private const val ROUTE_EXAM_SETUP = "exam_setup/{formatIndex}"
private const val ROUTE_TOPIC_STUDY = "topic_study"
private const val ROUTE_REVISION_CARDS = "revision_cards"

private fun examSetupRoute(formatIndex: Int) = "exam_setup/$formatIndex"

private fun flashcardRoute(subjectFilter: String? = null): String {
    return if (subjectFilter.isNullOrBlank()) "flashcards" else "flashcards?subject=$subjectFilter"
}

private data class TopDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = applicationContext
            val prefsRepo = remember(context) { UserPreferencesRepository(context) }
            val themeMode by prefsRepo.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val systemDark = isSystemInDarkTheme()
            val useDarkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            LaunchedEffect(useDarkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (useDarkTheme) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (useDarkTheme) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                )
            }

            NaijaPrepTheme(darkTheme = useDarkTheme) {
                NaijaPrepApp(isDarkTheme = useDarkTheme)
            }
        }
    }
}

/** Themed placeholder while the first DataStore read completes; never the onboarding form. */
@Composable
private fun BootSplash() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.naijaprep_icon_1794818594496),
                contentDescription = stringResource(id = R.string.app_name),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(104.dp)
                    .clip(RoundedCornerShape(28.dp))
            )
        }
    }
}

@Composable
fun NaijaPrepApp(isDarkTheme: Boolean = isSystemInDarkTheme()) {
    val context = LocalContext.current.applicationContext
    val repository = remember(context) {
        val db = NaijaPrepDatabase.getInstance(context)
        val prefsRepo = UserPreferencesRepository(context)
        StudyRepository(
            questionDao = db.questionDao(),
            mistakeDao = db.mistakeDao(),
            activeExamDao = db.activeExamDao(),
            examHistoryDao = db.examHistoryDao(),
            bookmarkDao = db.bookmarkDao(),
            aiCacheDao = db.aiCacheDao(),
            topicLessonDao = db.topicLessonDao(),
            prefsRepo = prefsRepo,
            alocApiClient = AlocApiClient(),
            aiTutorRepository = UnifiedAiTutorRepository(
                prefsRepo = prefsRepo,
                remoteService = MultiProviderAiService()
            ),
            bundledImporter = BundledAlocImporter(
                context = context,
                questionDao = db.questionDao(),
                prefsRepo = prefsRepo
            )
        )
    }

    val updateRepository = remember(context) {
        com.example.data.update.AppUpdateRepository(context)
    }
    val mainViewModel: MainViewModel = viewModel(
        factory = MainViewModel.Factory(repository, updateRepository)
    )
    val updateState by mainViewModel.updateState.collectAsStateWithLifecycle()
    var showUpdateOverlay by remember { mutableStateOf(false) }
    var updatePillHidden by remember { mutableStateOf(false) }
    val hubState by mainViewModel.hubState.collectAsStateWithLifecycle()

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* granted or not — reminders remain optional */ }

    // Wait for the first real DataStore value before deciding: the initial HubUiState defaults
    // hasCompletedOnboarding to false, which made the onboarding form flash on every cold start.
    if (!hubState.profileLoaded) {
        BootSplash()
        return
    }

    if (!hubState.studentProfile.hasCompletedOnboarding) {
        com.example.ui.screens.OnboardingScreen(
            initialName = hubState.studentProfile.studentName,
            initialTarget = hubState.studentProfile.targetJambScore,
            initialSubjects = hubState.selectedSubjects,
            onSave = { name, target, subjects ->
                mainViewModel.saveStudentProfile(name, target, subjects)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        )
        return
    }

    val launchError by mainViewModel.launchError.collectAsStateWithLifecycle()
    val isLaunching by mainViewModel.isLaunching.collectAsStateWithLifecycle()
    val alocDownloadState by mainViewModel.alocDownloadState.collectAsStateWithLifecycle()
    val aiTestState by mainViewModel.aiTestState.collectAsStateWithLifecycle()
    val builtInAiTestState by mainViewModel.builtInAiTestState.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val deepLinkTarget = (context as? android.app.Activity)?.intent
        ?.getStringExtra(com.example.data.reminder.StudyReminderWorker.EXTRA_NAVIGATE_TO)
    LaunchedEffect(deepLinkTarget) {
        if (deepLinkTarget == "daily_sprint") {
            mainViewModel.startDailySprint { navController.navigate(ROUTE_EXAM) }
        }
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_HUB

    val destinations = remember {
        listOf(
            TopDestination(
                ROUTE_HUB,
                R.string.nav_practice,
                Icons.AutoMirrored.Filled.MenuBook,
                Icons.AutoMirrored.Outlined.MenuBook
            ),
            TopDestination(
                ROUTE_STATS,
                R.string.nav_stats,
                Icons.Filled.BarChart,
                Icons.Outlined.BarChart
            ),
            TopDestination(
                ROUTE_MISTAKES,
                R.string.nav_mistakes,
                Icons.Filled.Bookmark,
                Icons.Outlined.BookmarkBorder
            ),
            TopDestination(
                ROUTE_TOPIC_AI,
                R.string.nav_topic_ai,
                Icons.Filled.Psychology,
                Icons.Outlined.Psychology
            ),
            TopDestination(
                ROUTE_MORE,
                R.string.nav_more,
                Icons.Filled.Apps,
                Icons.Outlined.Apps
            )
        )
    }

    fun navigateTopTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val showChrome = currentRoute != ROUTE_EXAM &&
        !currentRoute.startsWith("flashcards") &&
        !currentRoute.startsWith("exam_setup") &&
        currentRoute != ROUTE_SEARCH &&
        currentRoute != ROUTE_COACH

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = showChrome && maxWidth >= 680.dp

        Scaffold(
            bottomBar = {
                if (showChrome && !useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopTab(dest.route) },
                                icon = {
                                    NavTabIcon(
                                        dest = dest,
                                        selected = selected,
                                        mistakeCount = hubState.unmasteredMistakeCount
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes), maxLines = 1) }
                            )
                        }
                    }
                }
            },
            containerColor = MaterialTheme.colorScheme.background
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopTab(dest.route) },
                                icon = {
                                    NavTabIcon(
                                        dest = dest,
                                        selected = selected,
                                        mistakeCount = hubState.unmasteredMistakeCount
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) }
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_HUB,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(ROUTE_HUB) {
                        PracticeHubScreen(
                            hubState = hubState,
                            isDarkTheme = isDarkTheme,
                            launchError = launchError,
                            onSelectFormat = { formatIndex ->
                                navController.navigate(examSetupRoute(formatIndex))
                            },
                            onToggleTheme = {
                                val next = if (isDarkTheme) ThemeMode.LIGHT else ThemeMode.DARK
                                mainViewModel.updateThemeMode(next)
                            },
                            onResumeExam = {
                                navController.navigate(ROUTE_EXAM)
                            },
                            onDiscardActiveExam = mainViewModel::discardActiveExam,
                            onOpenSettings = { navigateTopTab(ROUTE_SETTINGS) },
                            onOpenMistakes = { navigateTopTab(ROUTE_MISTAKES) },
                            onLaunchFlashcards = {
                                navController.navigate(flashcardRoute())
                            },
                            onStartSprint = {
                                mainViewModel.startDailySprint {
                                    navController.navigate(ROUTE_EXAM)
                                }
                            },
                            onOpenBookmarks = {
                                mainViewModel.startBookmarkPractice(null) {
                                    navController.navigate(ROUTE_EXAM)
                                }
                            },
                            onEditCombo = { navigateTopTab(ROUTE_SETTINGS) },
                            onStartRepeats = {
                                mainViewModel.startRepeatsDrill {
                                    navController.navigate(ROUTE_EXAM)
                                }
                            },
                            onTogglePlanWeek = { mainViewModel.togglePlanWeek(it) },
                            onOpenRevisionCards = { navController.navigate(ROUTE_REVISION_CARDS) },
                            onShareProgress = {
                                val latestScore = hubState.recentHistory.firstOrNull()?.utmeScaledScore ?: 0
                                com.example.ui.components.ProgressShareCard.share(
                                    context,
                                    hubState.studentProfile.studentName,
                                    latestScore,
                                    hubState.studentProfile.targetJambScore,
                                    hubState.studyStreak.currentStreak
                                )
                            },
                            onDismissError = mainViewModel::clearLaunchError
                        )
                    }

                    composable(
                        route = ROUTE_EXAM_SETUP,
                        arguments = listOf(navArgument("formatIndex") { type = NavType.IntType; defaultValue = 0 })
                    ) { backStackEntry ->
                        val formatIndex = backStackEntry.arguments?.getInt("formatIndex") ?: 0
                        ExamSetupScreen(
                            formatIndex = formatIndex,
                            hubState = hubState,
                            launchError = launchError,
                            isLaunching = isLaunching,
                            onStartExam = { mode, isPractice, subjects, examYear ->
                                mainViewModel.startNewExamWithSubjects(mode, isPractice, subjects, examYear) {
                                    navController.navigate(ROUTE_EXAM)
                                }
                            },
                            onStartCustomExam = { qCount, timeMin, subjects, isPractice, examYear ->
                                mainViewModel.startCustomExamWithSubjects(qCount, timeMin, subjects, isPractice, examYear) {
                                    navController.navigate(ROUTE_EXAM)
                                }
                            },
                            onDismissError = mainViewModel::clearLaunchError,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(ROUTE_MORE) {
                        MoreScreen(
                            onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                            onOpenReader = { navController.navigate(ROUTE_READER) },
                            onOpenSearch = { navController.navigate(ROUTE_SEARCH) },
                            onOpenCoach = { navController.navigate(ROUTE_COACH) }
                        )
                    }

                    composable(ROUTE_SEARCH) {
                        val searchVm: QuestionSearchViewModel =
                            viewModel(factory = QuestionSearchViewModel.Factory(repository))
                        val searchState by searchVm.uiState.collectAsStateWithLifecycle()
                        QuestionSearchScreen(
                            uiState = searchState,
                            onQueryChange = searchVm::updateQuery,
                            onClearQuery = searchVm::clearQuery,
                            onSelectSubject = searchVm::selectSubject,
                            onToggleExpanded = searchVm::toggleExpanded,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(ROUTE_COACH) {
                        val coachVm: AiCoachViewModel =
                            viewModel(factory = AiCoachViewModel.Factory(repository))
                        val coachState by coachVm.uiState.collectAsStateWithLifecycle()
                        AiCoachScreen(
                            uiState = coachState,
                            onInputChange = coachVm::updateInput,
                            onSend = { coachVm.send() },
                            onSuggestion = { suggestion -> coachVm.send(suggestion) },
                            onRetry = coachVm::retryLast,
                            onDismissError = coachVm::dismissError,
                            onClearChat = coachVm::clearChat,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(ROUTE_READER) {
                        ReaderScreen(
                            onOpenNovelNotes = { navController.navigate(ROUTE_NOVEL) },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(ROUTE_NOVEL) {
                        NovelReaderScreen(
                            onStartNovelDrill = { navigateTopTab(ROUTE_TOPIC_AI) },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(ROUTE_STATS) {
                        val statsVm: PerformanceDashboardViewModel =
                            viewModel(factory = PerformanceDashboardViewModel.Factory(repository))
                        val statsState by statsVm.uiState.collectAsStateWithLifecycle()
                        PerformanceDashboardScreen(
                            uiState = statsState,
                            onStartPracticeClick = { navigateTopTab(ROUTE_HUB) }
                        )
                    }

                    composable(ROUTE_MISTAKES) {
                        val mistakeVm: MistakeBankViewModel =
                            viewModel(factory = MistakeBankViewModel.Factory(repository))
                        val mistakeState by mistakeVm.uiState.collectAsStateWithLifecycle()
                        val aiNotice by mistakeVm.aiTutorNotice.collectAsStateWithLifecycle()
                        MistakeBankScreen(
                            uiState = mistakeState,
                            aiTutorNotice = aiNotice,
                            onSelectFilter = mistakeVm::selectSubjectFilter,
                            onRetakeMistakes = { filter ->
                                mainViewModel.startMistakeRetake(filter) {
                                    navController.navigate(ROUTE_EXAM)
                                }
                            },
                            onLaunchFlashcards = { filter ->
                                navController.navigate(flashcardRoute(filter))
                            },
                            onExplainMistake = mistakeVm::explainMistakeWithAi,
                            onMarkMastered = mistakeVm::markMastered
                        )
                    }

                    composable(ROUTE_TOPIC_AI) {
                        val topicVm: TopicDrillViewModel =
                            viewModel(factory = TopicDrillViewModel.Factory(repository))
                        val subject by topicVm.selectedSubject.collectAsStateWithLifecycle()
                        val query by topicVm.topicQuery.collectAsStateWithLifecycle()
                        val genState by topicVm.generationState.collectAsStateWithLifecycle()
                        val savedPacks by topicVm.savedPacks.collectAsStateWithLifecycle()
                        val pastTopicCounts by topicVm.pastTopicCounts.collectAsStateWithLifecycle()
                        val masteredTopics by topicVm.masteredTopics.collectAsStateWithLifecycle()
                        val aiNotice by topicVm.aiTutorNotice.collectAsStateWithLifecycle()
                        TopicDrillScreen(
                            selectedSubject = subject,
                            topicQuery = query,
                            generationState = genState,
                            savedPacks = savedPacks,
                            pastTopicCounts = pastTopicCounts,
                            masteredTopics = masteredTopics,
                            aiTutorNotice = aiNotice,
                            onSelectSubject = topicVm::selectSubject,
                            onUpdateTopic = topicVm::updateTopicQuery,
                            onGenerateClick = {
                                topicVm.generateAndLaunch { slug, topic ->
                                    mainViewModel.startTopicDrill(slug, topic) {
                                        navController.navigate(ROUTE_EXAM)
                                    }
                                }
                            },
                            onLaunchSavedPack = { slug, topic ->
                                mainViewModel.startTopicDrill(slug, topic) {
                                    navController.navigate(ROUTE_EXAM)
                                }
                            },
                            onStartPastTopicPractice = { topic ->
                                topicVm.startPastTopicPractice(topic) {
                                    navController.navigate(ROUTE_EXAM)
                                }
                            },
                            onOpenStudyLibrary = { navController.navigate(ROUTE_TOPIC_STUDY) }
                        )
                    }

                    composable(ROUTE_REVISION_CARDS) {
                        val cardsVm: com.example.ui.viewmodel.RevisionFlashcardViewModel = viewModel(
                            factory = com.example.ui.viewmodel.RevisionFlashcardViewModel.Factory(repository)
                        )
                        com.example.ui.screens.RevisionFlashcardScreen(
                            viewModel = cardsVm,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(ROUTE_TOPIC_STUDY) {
                        val studyVm: com.example.ui.viewmodel.TopicStudyViewModel = viewModel(
                            factory = com.example.ui.viewmodel.TopicStudyViewModel.Factory(repository)
                        )
                        com.example.ui.screens.TopicStudyScreen(
                            viewModel = studyVm,
                            onStartPractice = { slug, topic ->
                                mainViewModel.startPastTopicPractice(slug, topic) {
                                    navController.navigate(ROUTE_EXAM)
                                }
                            },
                            onBack = { navController.popBackStack() },
                            onAskAi = { navController.navigate(ROUTE_TOPIC_AI) }
                        )
                    }

                    composable(ROUTE_SETTINGS) {
                        SettingsScreen(
                            hubState = hubState,
                            alocDownloadState = alocDownloadState,
                            aiTestState = aiTestState,
                            builtInAiTestState = builtInAiTestState,
                            onTestBuiltInAi = mainViewModel::testBuiltInAi,
                            onResetBuiltInAiTestState = mainViewModel::resetBuiltInAiTestState,
                            onSetUseCustomAiKeys = mainViewModel::setUseCustomAiKeys,
                            onSelectThemeMode = mainViewModel::updateThemeMode,
                            onUpdateSubjects = mainViewModel::updateSelectedSubjects,
                            onSaveAlocToken = mainViewModel::saveAlocToken,
                            onDownloadOfflinePack = mainViewModel::downloadOfflinePack,
                            onResetAlocCheckpoint = mainViewModel::resetAlocSyncCheckpoint,
                            onSaveAiConfig = mainViewModel::saveAiProviderConfig,
                            onTestAiConfig = mainViewModel::testAiProviderConfig,
                            onResetAiTestState = mainViewModel::resetAiTestState,
                            onDownloadAllSubjects = mainViewModel::downloadAllSubjects,
                            onSaveStudentProfile = mainViewModel::saveStudentProfile,
                            onSaveReminderSettings = { enabled, hour, minute ->
                                mainViewModel.saveReminderSettings(enabled, hour, minute)
                                if (enabled) {
                                    com.example.data.reminder.StudyReminderWorker.schedule(
                                        context, hour, minute
                                    )
                                } else {
                                    com.example.data.reminder.StudyReminderWorker.cancel(context)
                                }
                            },
                            onTestNotification = {
                                com.example.data.reminder.StudyReminderWorker.sendTest(context)
                            },
                            updateState = updateState,
                            onCheckUpdate = { mainViewModel.checkForUpdate() },
                            onOpenUpdate = { showUpdateOverlay = true }
                        )
                    }

                    composable(ROUTE_EXAM) {
                        val examVm: ExamViewModel =
                            viewModel(factory = ExamViewModel.Factory(repository))
                        CbtExamScreen(
                            viewModel = examVm,
                            onExitExam = {
                                navController.popBackStack()
                            }
                        )
                    }

                    composable(
                        route = ROUTE_FLASHCARDS_PATTERN,
                        arguments = listOf(
                            navArgument("subject") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            }
                        )
                    ) { entry ->
                        val subjectArg = entry.arguments?.getString("subject")
                        val flashcardVm: RapidFlashcardViewModel = viewModel(
                            factory = RapidFlashcardViewModel.Factory(
                                repository = repository,
                                subjectFilter = subjectArg
                            )
                        )
                        val flashcardState by flashcardVm.uiState.collectAsStateWithLifecycle()
                        val aiNotice by flashcardVm.aiTutorNotice.collectAsStateWithLifecycle()
                        RapidFlashcardScreen(
                            uiState = flashcardState,
                            aiTutorNotice = aiNotice,
                            onToggleFlip = flashcardVm::toggleFlip,
                            onSwipeRightGotIt = flashcardVm::swipeRightGotIt,
                            onSwipeLeftAgain = flashcardVm::swipeLeftAgain,
                            onUndo = flashcardVm::undoLastSwipe,
                            onExplainAi = flashcardVm::explainCurrentCardWithAi,
                            onReloadDeck = { flashcardVm.loadDeck(subjectArg) },
                            onExit = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
        // Update pill only on Home / Practice Hub, per request.
        if ((currentRoute == ROUTE_HUB || currentRoute == ROUTE_MORE) && !updatePillHidden) {
            com.example.ui.components.FloatingUpdateButton(
                state = updateState,
                onTap = { showUpdateOverlay = true },
                onHide = { updatePillHidden = true }
            )
        }
    }

    if (showUpdateOverlay) {
        com.example.ui.components.UpdateOverlayDialog(
            state = updateState,
            context = context,
            onStartDownload = { url -> mainViewModel.downloadUpdate(url) },
            onDismiss = {
                showUpdateOverlay = false
                mainViewModel.resetUpdateState()
            }
        )
    }
}

@Composable
private fun NavTabIcon(
    dest: TopDestination,
    selected: Boolean,
    mistakeCount: Int
) {
    val icon = if (selected) dest.selectedIcon else dest.unselectedIcon
    if (dest.route == ROUTE_MISTAKES && mistakeCount > 0) {
        BadgedBox(
            badge = {
                Badge { Text(if (mistakeCount > 99) "99+" else "$mistakeCount") }
            }
        ) {
            Icon(imageVector = icon, contentDescription = stringResource(dest.labelRes))
        }
    } else {
        Icon(imageVector = icon, contentDescription = stringResource(dest.labelRes))
    }
}
