package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.ActiveExamEntity
import com.example.data.local.ExamHistoryEntity
import com.example.data.local.SubjectCountTuple
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.YearCountTuple
import com.example.data.model.AiProviderConfig
import com.example.data.model.AlocSyncCheckpoint
import com.example.data.model.ExamMode
import com.example.data.model.JambSubject
import com.example.data.model.StudyStreakInfo
import com.example.data.model.SubjectAlocSyncState
import com.example.data.model.ThemeMode
import com.example.data.model.UiState
import com.example.data.repository.AlocSyncFailureException
import com.example.data.repository.AlocSyncReport
import com.example.data.repository.StudyRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface AlocDownloadState {
    data object Idle : AlocDownloadState
    data class Downloading(
        val currentSubject: String,
        val currentYearLabel: String,
        val step: Int,
        val totalSteps: Int,
        val successfullyFetched: Int = 0,
        val totalExpected: Int = 1,
        val isKeySwapResumed: Boolean = false,
        val resumedFromLabel: String = "",
        val savedQuestionsInSession: Int = 0,
        val subjectStates: Map<String, SubjectAlocSyncState> = emptyMap()
    ) : AlocDownloadState
    data class Success(val report: AlocSyncReport) : AlocDownloadState
    data class Error(
        val message: String,
        val subjectStates: Map<String, SubjectAlocSyncState> = emptyMap()
    ) : AlocDownloadState
}

data class HubUiState(
    val selectedSubjects: List<String> = JambSubject.DEFAULT_FOUR,
    val preferredMode: ExamMode = ExamMode.FULL_UTME,
    val alocToken: String = "",
    val lastSyncAt: Long = 0L,
    val subjectCounts: Map<String, SubjectCountTuple> = emptyMap(),
    /** Years whose ALOC questions are fully cached for the selected subjects -> count. */
    val alocYearCounts: Map<String, Int> = emptyMap(),
    val activeExam: ActiveExamEntity? = null,
    val recentHistory: List<ExamHistoryEntity> = emptyList(),
    val unmasteredMistakeCount: Int = 0,
    val repeatMistakeCount: Int = 0,
    val remindersEnabled: Boolean = true,
    val reminderHour: Int = 18,
    val reminderMinute: Int = 30,
    val planProgress: Set<Int> = emptySet(),
    val bookmarkCount: Int = 0,
    val sprintInfo: UserPreferencesRepository.SprintInfo = UserPreferencesRepository.SprintInfo(),
    val studyStreak: StudyStreakInfo = StudyStreakInfo(),
    val studentProfile: UserPreferencesRepository.StudentProfile = UserPreferencesRepository.StudentProfile(),
    /** False until the first real DataStore emission (so onboarding never flashes on cold start). */
    val profileLoaded: Boolean = false,
    val aiConfig: AiProviderConfig = AiProviderConfig(),
    val useCustomAiKeys: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val alocSyncCheckpoint: AlocSyncCheckpoint = AlocSyncCheckpoint()
)

class MainViewModel(
    private val repository: StudyRepository,
    private val appUpdateRepository: com.example.data.update.AppUpdateRepository? = null
) : ViewModel() {

    val updateState: StateFlow<com.example.data.update.UpdateState> =
        appUpdateRepository?.state ?: kotlinx.coroutines.flow.MutableStateFlow(
            com.example.data.update.UpdateState.Idle
        ).asStateFlow()

    fun checkForUpdate() {
        viewModelScope.launch { appUpdateRepository?.checkForUpdate() }
    }

    fun downloadUpdate(url: String) {
        viewModelScope.launch { appUpdateRepository?.downloadApk(url) }
    }

    fun resetUpdateState() {
        appUpdateRepository?.reset()
    }

    private val _alocDownloadState = MutableStateFlow<AlocDownloadState>(AlocDownloadState.Idle)
    val alocDownloadState: StateFlow<AlocDownloadState> = _alocDownloadState.asStateFlow()

    private val _aiTestState = MutableStateFlow<UiState<String>>(UiState.Idle)
    val aiTestState: StateFlow<UiState<String>> = _aiTestState.asStateFlow()

    private val _builtInAiTestState = MutableStateFlow<UiState<String>>(UiState.Idle)
    val builtInAiTestState: StateFlow<UiState<String>> = _builtInAiTestState.asStateFlow()

    private val _launchError = MutableStateFlow<String?>(null)
    val launchError: StateFlow<String?> = _launchError.asStateFlow()

    /** True while a year is being fetched from ALOC before an exam starts. */
    private val _isLaunching = MutableStateFlow(false)
    val isLaunching: StateFlow<Boolean> = _isLaunching.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureStarterQuestionsSeeded()
        }
        // Silent cold-start check; failures stay in the Settings banner only.
        checkForUpdate()
    }

    val hubState: StateFlow<HubUiState> = combine(
        repository.selectedSubjects,
        repository.preferredExamMode,
        repository.alocToken,
        repository.lastAlocSyncAt,
        repository.subjectCounts
    ) { subjects, mode, token, lastSync, counts ->
        HubUiState(
            selectedSubjects = subjects,
            preferredMode = mode,
            alocToken = token,
            lastSyncAt = lastSync,
            subjectCounts = counts.associateBy { it.subject }
        )
    }.combine(repository.activeExam) { base, active ->
        base.copy(activeExam = active)
    }.combine(repository.recentHistory) { base, history ->
        base.copy(recentHistory = history)
    }.combine(repository.unmasteredMistakes) { base, mistakes ->
        base.copy(
            unmasteredMistakeCount = mistakes.size,
            repeatMistakeCount = mistakes.count { it.entry.wrongCount >= 2 }
        )
    }.combine(repository.studyStreakInfo) { base, streak ->
        base.copy(studyStreak = streak)
    }.combine(repository.aiProviderConfig) { base, aiConfig ->
        base.copy(aiConfig = aiConfig)
    }.combine(repository.useCustomAiKeys) { base, useCustom ->
        base.copy(useCustomAiKeys = useCustom)
    }.combine(repository.themeMode) { base, themeMode ->
        base.copy(themeMode = themeMode)
    }.combine(repository.alocSyncCheckpoint) { base, checkpoint ->
        base.copy(alocSyncCheckpoint = checkpoint)
    }.combine(repository.alocYearCounts) { base, yearCounts ->
        base.copy(alocYearCounts = yearCounts.associate { it.year to it.questionCount })
    }.combine(repository.bookmarkCount) { base, count ->
        base.copy(bookmarkCount = count)
    }.combine(repository.sprintInfo) { base, sprint ->
        base.copy(sprintInfo = sprint)
    }.combine(repository.studentProfile) { base, profile ->
        base.copy(studentProfile = profile, profileLoaded = true)
    }.combine(repository.reminderSettings) { base, settings ->
        base.copy(remindersEnabled = settings.first, reminderHour = settings.second, reminderMinute = settings.third)
    }.combine(repository.planProgress) { base, progress ->
        base.copy(planProgress = progress)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HubUiState()
    )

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
        if (subjects.size != 4) return
        viewModelScope.launch {
            repository.saveSelectedSubjects(subjects)
        }
    }

    fun updatePreferredMode(mode: ExamMode) {
        viewModelScope.launch {
            repository.savePreferredExamMode(mode)
        }
    }

    fun saveAlocToken(token: String) {
        viewModelScope.launch {
            repository.saveAlocToken(token)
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
                    err.localizedMessage ?: "API key test failed."
                )
            }
        }
    }

    fun resetAiTestState() {
        _aiTestState.value = UiState.Idle
    }

    fun downloadOfflinePack(tokenInput: String) {
        viewModelScope.launch {
            val subjects = hubState.value.selectedSubjects
            val checkpoint = hubState.value.alocSyncCheckpoint
            val yearsCount = com.example.data.remote.AlocSyllabusPolicy.rollingYearsDescending().size
            val expectedTotal = (subjects.size * yearsCount).coerceAtLeast(1)
            val initialSwapped = checkpoint.hasActiveCursor && (
                checkpoint.keySwapped ||
                    (checkpoint.pausedTokenFingerprint.isNotEmpty() &&
                        com.example.data.model.AlocSyncCheckpoint.tokenFingerprint(tokenInput) != checkpoint.pausedTokenFingerprint)
                )
            _alocDownloadState.value = AlocDownloadState.Downloading(
                currentSubject = JambSubject.fromSlug(subjects.first()).displayName,
                currentYearLabel = "",
                step = 1,
                totalSteps = subjects.size,
                successfullyFetched = checkpoint.successfullyFetchedCount,
                totalExpected = checkpoint.totalExpectedCount.takeIf { it > 0 } ?: expectedTotal,
                isKeySwapResumed = initialSwapped,
                resumedFromLabel = checkpoint.resumedFromLabel
            )
            val result = repository.downloadAlocOfflinePack(
                token = tokenInput,
                subjects = subjects
            ) { snapshot ->
                _alocDownloadState.value = AlocDownloadState.Downloading(
                    currentSubject = JambSubject.fromSlug(snapshot.subjectSlug).displayName,
                    currentYearLabel = snapshot.yearLabel,
                    step = snapshot.step,
                    totalSteps = snapshot.totalSteps,
                    successfullyFetched = snapshot.successfullyFetched,
                    totalExpected = snapshot.totalExpected,
                    isKeySwapResumed = snapshot.isKeySwapResumed,
                    resumedFromLabel = snapshot.resumedFromLabel,
                    savedQuestionsInSession = snapshot.savedQuestionsInSession,
                    subjectStates = snapshot.subjectStates
                )
            }
            result.onSuccess { report ->
                _alocDownloadState.value = AlocDownloadState.Success(report)
            }.onFailure { err ->
                val failedStates = (err as? AlocSyncFailureException)?.subjectStates ?: emptyMap()
                _alocDownloadState.value = AlocDownloadState.Error(
                    message = err.localizedMessage ?: "Failed to download offline pack.",
                    subjectStates = failedStates
                )
            }
        }
    }

    fun downloadAllSubjects(tokenInput: String) {
        viewModelScope.launch {
            val allSubjects = listOf("english", "mathematics", "chemistry", "physics", "biology")
            repository.saveSelectedSubjects(allSubjects)
            downloadOfflinePack(tokenInput)
        }
    }

    fun resetAlocSyncCheckpoint() {
        viewModelScope.launch {
            repository.clearAlocSyncCheckpoint()
            _alocDownloadState.value = AlocDownloadState.Idle
        }
    }

    fun resetAlocDownloadState() {
        _alocDownloadState.value = AlocDownloadState.Idle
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
                    .onFailure { _launchError.value = it.localizedMessage }
            } finally {
                _isLaunching.value = false
            }
        }
    }

    fun startCustomExamWithSubjects(questionCount: Int, timeMinutes: Int, subjects: List<String>, isPracticeMode: Boolean = false, examYear: String = "AUTO", onReady: () -> Unit) {
        viewModelScope.launch {
            _launchError.value = null
            _isLaunching.value = true
            try {
                repository.saveSelectedSubjects(subjects)
                val res = repository.startCustomExam(questionCount, timeMinutes, isPracticeMode = isPracticeMode, examYear = examYear)
                res.onSuccess { onReady() }
                    .onFailure { _launchError.value = it.localizedMessage }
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
                .onFailure { _launchError.value = it.localizedMessage }
        }
    }

    fun startDailySprint(onReady: () -> Unit) {
        viewModelScope.launch {
            _launchError.value = null
            _isLaunching.value = true
            try {
                repository.startDailySprint()
                    .onSuccess { onReady() }
                    .onFailure { _launchError.value = it.localizedMessage }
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
                .onFailure { _launchError.value = it.localizedMessage }
        }
    }

    fun startRepeatsDrill(onReady: () -> Unit) {
        viewModelScope.launch {
            _launchError.value = null
            repository.startMistakeRetake(
                minWrongCount = 2,
                drillTitle = "Repeat Questions Drill"
            ).onSuccess { onReady() }
                .onFailure { _launchError.value = it.localizedMessage }
        }
    }

    fun startBookmarkPractice(subjectFilter: String? = null, onReady: () -> Unit) {
        viewModelScope.launch {
            _launchError.value = null
            repository.startBookmarkPractice(subjectFilter)
                .onSuccess { onReady() }
                .onFailure { _launchError.value = it.localizedMessage }
        }
    }

    fun startTopicDrill(subjectSlug: String, topic: String, onReady: () -> Unit) {
        viewModelScope.launch {
            _launchError.value = null
            val res = repository.startSavedTopicDrill(subjectSlug, topic)
            res.onSuccess { onReady() }
                .onFailure { _launchError.value = it.localizedMessage }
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
