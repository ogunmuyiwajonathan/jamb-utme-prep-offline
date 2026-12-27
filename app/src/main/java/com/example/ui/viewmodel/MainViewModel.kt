package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.ActiveExamEntity
import com.example.data.local.ExamHistoryEntity
import com.example.data.local.SubjectCountTuple
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.AiProviderConfig
import com.example.data.model.ExamMode
import com.example.data.model.JambSubject
import com.example.data.model.StudyStreakInfo
import com.example.data.model.ThemeMode
import com.example.data.model.UiState
import com.example.data.remote.toStudentFacingAiMessage
import com.example.data.repository.StudyRepository
import com.example.data.update.shouldReopenUpdateOverlayOnForcedCheck
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HubUiState(
    val selectedSubjects: List<String> = JambSubject.DEFAULT_FOUR,
    val preferredMode: ExamMode = ExamMode.FULL_UTME,
    val subjectCounts: Map<String, SubjectCountTuple> = emptyMap(),
    /** Years whose offline questions are cached for the selected subjects -> count. */
    val offlineYearCounts: Map<String, Int> = emptyMap(),
    val activeExam: ActiveExamEntity? = null,
    val recentHistory: List<ExamHistoryEntity> = emptyList(),
    val unmasteredMistakeCount: Int = 0,
    val repeatMistakeCount: Int = 0,
    val reminderSettings: UserPreferencesRepository.ReminderSettings =
        UserPreferencesRepository.ReminderSettings(),
    val planProgress: Set<Int> = emptySet(),
    val bookmarkCount: Int = 0,
    val sprintInfo: UserPreferencesRepository.SprintInfo = UserPreferencesRepository.SprintInfo(),
    val studyStreak: StudyStreakInfo = StudyStreakInfo(),
    val studentProfile: UserPreferencesRepository.StudentProfile = UserPreferencesRepository.StudentProfile(),
    /** False until the first real DataStore emission (so onboarding never flashes on cold start). */
    val profileLoaded: Boolean = false,
    val aiConfig: AiProviderConfig = AiProviderConfig(),
    val useCustomAiKeys: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM
)

class MainViewModel(
    private val repository: StudyRepository,
    private val appUpdateRepository: com.example.data.update.AppUpdateRepository? = null
) : ViewModel() {

    val updateState: StateFlow<com.example.data.update.UpdateState> =
        appUpdateRepository?.state ?: kotlinx.coroutines.flow.MutableStateFlow(
            com.example.data.update.UpdateState.Idle
        ).asStateFlow()

    private val _updateOverlayRequests = MutableStateFlow(0)
    /**
     * Incremented when a forced check cannot replace an active download or a
     * downloaded APK; the UI reopens the overlay/install screen on each increase.
     */
    val updateOverlayRequests: StateFlow<Int> = _updateOverlayRequests.asStateFlow()

    fun checkForUpdate(force: Boolean = false) {
        val updateRepo = appUpdateRepository ?: return
        val current = updateRepo.state.value
        if (force && current.shouldReopenUpdateOverlayOnForcedCheck()) {
            _updateOverlayRequests.value += 1
            return
        }
        viewModelScope.launch { updateRepo.checkForUpdate(force) }
    }

    fun downloadUpdate(url: String) {
        viewModelScope.launch { appUpdateRepository?.downloadApk(url) }
    }

    fun resetUpdateState() {
        appUpdateRepository?.reset()
    }

    private val _aiTestState = MutableStateFlow<UiState<String>>(UiState.Idle)
    val aiTestState: StateFlow<UiState<String>> = _aiTestState.asStateFlow()

    private val _builtInAiTestState = MutableStateFlow<UiState<String>>(UiState.Idle)
    val builtInAiTestState: StateFlow<UiState<String>> = _builtInAiTestState.asStateFlow()

    private val _launchError = MutableStateFlow<String?>(null)
    val launchError: StateFlow<String?> = _launchError.asStateFlow()

    /** True while an exam is being prepared before it starts. */
    private val _isLaunching = MutableStateFlow(false)
    val isLaunching: StateFlow<Boolean> = _isLaunching.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureStarterQuestionsSeeded()
        }
        // Silent cold-start check; failures stay in the Settings banner only.
        checkForUpdate()
    }

    /** DataStore-backed flows only, so onboarding/splash unlocks before Room dashboard queries run. */
    private val fastHubState: Flow<HubUiState> = combine(
        combine(
            repository.selectedSubjects,
            repository.preferredExamMode,
            repository.studyStreakInfo,
            repository.aiProviderConfig,
            repository.useCustomAiKeys
        ) { subjects, mode, streak, aiConfig, useCustom ->
            HubUiState(
                selectedSubjects = subjects,
                preferredMode = mode,
                studyStreak = streak,
                aiConfig = aiConfig,
                useCustomAiKeys = useCustom
            )
        },
        combine(
            repository.themeMode,
            repository.sprintInfo,
            repository.studentProfile,
            repository.reminderSettings,
            repository.planProgress
        ) { themeMode, sprint, profile, settings, progress ->
            HubUiState(
                themeMode = themeMode,
                sprintInfo = sprint,
                studentProfile = profile,
                profileLoaded = true,
                reminderSettings = settings,
                planProgress = progress
            )
        }
    ) { dataStoreBase, profileBase ->
        dataStoreBase.copy(
            themeMode = profileBase.themeMode,
            sprintInfo = profileBase.sprintInfo,
            studentProfile = profileBase.studentProfile,
            profileLoaded = profileBase.profileLoaded,
            reminderSettings = profileBase.reminderSettings,
            planProgress = profileBase.planProgress
        )
    }

    /** Room-backed dashboard flows; arrive after the fast DataStore state is already on screen. */
    private val slowHubState: Flow<HubUiState> = combine(
        combine(
            repository.subjectCounts,
            repository.offlineYearCounts,
            repository.bookmarkCount,
            repository.activeExam
        ) { counts, yearCounts, bookmarks, active ->
            HubUiState(
                subjectCounts = counts.associateBy { it.subject },
                offlineYearCounts = yearCounts.associate { it.year to it.questionCount },
                bookmarkCount = bookmarks,
                activeExam = active
            )
        },
        combine(
            repository.recentHistory,
            repository.unmasteredMistakes
        ) { history, mistakes ->
            HubUiState(
                recentHistory = history,
                unmasteredMistakeCount = mistakes.size,
                repeatMistakeCount = mistakes.count { it.entry.wrongCount >= 2 }
            )
        }
    ) { roomBase, activityBase ->
        roomBase.copy(
            recentHistory = activityBase.recentHistory,
            unmasteredMistakeCount = activityBase.unmasteredMistakeCount,
            repeatMistakeCount = activityBase.repeatMistakeCount
        )
    }

    val hubState: StateFlow<HubUiState> = combine(
        fastHubState,
        slowHubState.onStart { emit(HubUiState()) }
    ) { fast, slow ->
        fast.copy(
            subjectCounts = slow.subjectCounts,
            activeExam = slow.activeExam,
            recentHistory = slow.recentHistory,
            unmasteredMistakeCount = slow.unmasteredMistakeCount,
            repeatMistakeCount = slow.repeatMistakeCount,
            offlineYearCounts = slow.offlineYearCounts,
            bookmarkCount = slow.bookmarkCount
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HubUiState()
    )

    fun saveReminderSettings(settings: UserPreferencesRepository.ReminderSettings) {
        viewModelScope.launch { repository.saveReminderSettings(settings) }
    }

    fun saveReminderSettings(enabled: Boolean, hour: Int, minute: Int) {
        viewModelScope.launch { repository.saveReminderSettings(enabled, hour, minute) }
    }

    fun togglePlanWeek(week: Int) {
        viewModelScope.launch { repository.togglePlanWeek(week) }
    }

    fun saveStudentProfile(name: String, targetScore: Int, subjects: List<String>? = null) {
        viewModelScope.launch {
            repository.saveStudentProfile(name, targetScore, subjects)
        }
    }

    fun updateSelectedSubjects(subjects: List<String>) {
        // Student can select/deselect any electives freely (English stays compulsory).
        val normalized = JambSubject.normalizeChosenSubjects(subjects)
        viewModelScope.launch {
            repository.saveSelectedSubjects(normalized)
        }
    }

    fun clearExamHistory() {
        viewModelScope.launch {
            repository.clearExamHistory()
        }
    }

    fun updatePreferredMode(mode: ExamMode) {
        viewModelScope.launch {
            repository.savePreferredExamMode(mode)
        }
    }

    fun saveAiProviderConfig(config: AiProviderConfig) {
        viewModelScope.launch {
            repository.saveAiProviderConfig(config)
        }
    }

    fun setUseCustomAiKeys(enabled: Boolean) {
        viewModelScope.launch {
            repository.saveUseCustomAiKeys(enabled)
        }
    }

    fun testBuiltInAi() {
        viewModelScope.launch {
            _builtInAiTestState.value = UiState.Loading
            val result = repository.testBuiltInAiKeys()
            result.onSuccess { msg -> _builtInAiTestState.value = UiState.Success(msg) }
                .onFailure { err ->
                    _builtInAiTestState.value = UiState.Error(
                        err.message ?: "Built-in AI check failed."
                    )
                }
        }
    }

    fun resetBuiltInAiTestState() {
        _builtInAiTestState.value = UiState.Idle
    }

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            repository.saveThemeMode(mode)
        }
    }

    fun testAiProviderConfig(config: AiProviderConfig) {
        viewModelScope.launch {
            _aiTestState.value = UiState.Loading
            val res = repository.testAiProviderConnection(config)
            res.onSuccess { msg ->
                _aiTestState.value = UiState.Success(msg)
            }.onFailure { err ->
                _aiTestState.value = UiState.Error(
                    err.toStudentFacingAiMessage()
                )
            }
        }
    }

    fun resetAiTestState() {
        _aiTestState.value = UiState.Idle
    }

    fun startNewExamWithSubjects(mode: ExamMode, isPracticeMode: Boolean = false, subjects: List<String>, examYear: String = "AUTO", onReady: () -> Unit) {
        viewModelScope.launch {
            _launchError.value = null
            _isLaunching.value = true
            try {
                repository.saveSelectedSubjects(subjects)
                repository.savePreferredExamMode(mode)
                val res = repository.startStandardExam(mode, isPracticeMode = isPracticeMode, examYear = examYear)
                res.onSuccess { onReady() }
                    .onFailure { _launchError.value = it.toStudentFacingAiMessage() }
            } finally {
                _isLaunching.value = false
            }
        }
    }

    fun startCustomExamWithSubjects(
        englishQuestionCount: Int,
        otherQuestionCount: Int,
        timeMinutes: Int,
        subjects: List<String>,
        isPracticeMode: Boolean = false,
        examYear: String = "AUTO",
        onReady: () -> Unit
    ) {
        viewModelScope.launch {
            _launchError.value = null
            _isLaunching.value = true
            try {
                // Practice must never overwrite the saved 4-subject UTME combination
                // and may include more than 4 subjects.
                if (!isPracticeMode) {
                    repository.saveSelectedSubjects(subjects)
                }
                val res = repository.startCustomExam(
                    englishQuestionCount,
                    otherQuestionCount,
                    timeMinutes,
                    isPracticeMode = isPracticeMode,
                    examYear = examYear,
                    subjects = subjects
                )
                res.onSuccess { onReady() }
                    .onFailure { _launchError.value = it.toStudentFacingAiMessage() }
            } finally {
                _isLaunching.value = false
            }
        }
    }

    fun startMistakeRetake(subjectFilter: String? = null, onReady: () -> Unit) {
        viewModelScope.launch {
            _launchError.value = null
            val res = repository.startMistakeRetake(subjectFilter)
            res.onSuccess { onReady() }
                .onFailure { _launchError.value = it.toStudentFacingAiMessage() }
        }
    }

    fun startDailySprint(onReady: () -> Unit) {
        viewModelScope.launch {
            _launchError.value = null
            _isLaunching.value = true
            try {
                repository.startDailySprint()
                    .onSuccess { onReady() }
                    .onFailure { _launchError.value = it.toStudentFacingAiMessage() }
            } finally {
                _isLaunching.value = false
            }
        }
    }

    fun startPastTopicPractice(subjectSlug: String, topic: String, onReady: () -> Unit) {
        viewModelScope.launch {
            _launchError.value = null
            repository.startPastQuestionTopicDrill(subjectSlug, topic)
                .onSuccess { onReady() }
                .onFailure { _launchError.value = it.toStudentFacingAiMessage() }
        }
    }

    fun startRepeatsDrill(onReady: () -> Unit) {
        viewModelScope.launch {
            _launchError.value = null
            repository.startMistakeRetake(
                minWrongCount = 2,
                drillTitle = "Repeat Questions Drill"
            ).onSuccess { onReady() }
                .onFailure { _launchError.value = it.toStudentFacingAiMessage() }
        }
    }

    fun startBookmarkPractice(subjectFilter: String? = null, onReady: () -> Unit) {
        viewModelScope.launch {
            _launchError.value = null
            repository.startBookmarkPractice(subjectFilter)
                .onSuccess { onReady() }
                .onFailure { _launchError.value = it.toStudentFacingAiMessage() }
        }
    }

    fun startTopicDrill(subjectSlug: String, topic: String, onReady: () -> Unit) {
        viewModelScope.launch {
            _launchError.value = null
            val res = repository.startSavedTopicDrill(subjectSlug, topic)
            res.onSuccess { onReady() }
                .onFailure { _launchError.value = it.toStudentFacingAiMessage() }
        }
    }

    fun discardActiveExam() {
        viewModelScope.launch {
            repository.clearActiveExamSession()
        }
    }

    fun clearLaunchError() {
        _launchError.value = null
    }

    class Factory(
        private val repository: StudyRepository,
        private val appUpdateRepository: com.example.data.update.AppUpdateRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repository, appUpdateRepository) as T
        }
    }
}
