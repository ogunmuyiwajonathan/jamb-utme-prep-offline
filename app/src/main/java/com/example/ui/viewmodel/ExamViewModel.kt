package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiStreamChunk
import com.example.data.ai.drillNoticeForQuestions
import com.example.data.local.QuestionEntity
import com.example.data.model.SubjectScoreSummary
import com.example.data.model.UiState
import com.example.data.repository.LoadedExamSession
import com.example.data.repository.StudyRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ExamScreenState(
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val title: String = "UTME Exam",
    val subjects: List<String> = emptyList(),
    val questionsBySubject: Map<String, List<QuestionEntity>> = emptyMap(),
    val activeSubject: String = "",
    val currentIndex: Int = 0,
    val answers: Map<String, String> = emptyMap(),
    val flaggedIds: Set<String> = emptySet(),
    val bookmarkedIds: Set<String> = emptySet(),
    val targetJambScore: Int = 280,
    val remainingSeconds: Int = 7200,
    val isSubmitted: Boolean = false,
    val isSubmitting: Boolean = false,
    val submitError: String? = null,
    val isPracticeMode: Boolean = false,
    val elapsedSeconds: Int = 0,
    val showPracticeSummaryDialog: Boolean = false,
    val scoreSummaries: List<SubjectScoreSummary> = emptyList(),
    val showSubmitDialog: Boolean = false,
    val showCalculator: Boolean = false,
    val aiTutorStates: Map<String, UiState<String>> = emptyMap(),
    val pomodoroEnabled: Boolean = false,
    val pomodoroContinuousSeconds: Int = 0,
    val showPomodoroBreakPrompt: Boolean = false,
    val isOnPomodoroBreak: Boolean = false,
    val pomodoroBreakRemainingSeconds: Int = ExamViewModel.POMODORO_BREAK_SECONDS,
    /** Non-null when this session's questions are an offline sample / live-AI fallback drill. */
    val drillNotice: String? = null
) {
    val activeQuestions: List<QuestionEntity>
        get() = questionsBySubject[activeSubject].orEmpty()

    val currentQuestion: QuestionEntity?
        get() = activeQuestions.getOrNull(currentIndex)

    val totalQuestionsCount: Int
        get() = questionsBySubject.values.sumOf { it.size }

    val totalAnsweredCount: Int
        get() = answers.values.count { it.isNotBlank() }

    val totalCorrectCount: Int
        get() = questionsBySubject.values.flatten().count { q ->
            answers[q.id]?.equals(q.correctOption, ignoreCase = true) == true
        }

    val utmeScaledScore: Int
        get() = if (scoreSummaries.isNotEmpty()) {
            scoreSummaries.sumOf { it.scaledOver100 }
        } else if (totalQuestionsCount > 0) {
            ((totalCorrectCount.toFloat() / totalQuestionsCount) * 400f).toInt()
        } else 0
}

class ExamViewModel(private val repository: StudyRepository) : ViewModel() {

    private val _state = MutableStateFlow(ExamScreenState())
    val state: StateFlow<ExamScreenState> = _state.asStateFlow()

    val aiTutorNotice: StateFlow<String> = repository.aiTutorRepository.activeNoticeFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ""
    )

    private var loadedSession: LoadedExamSession? = null
    private var timerJob: Job? = null
    private var aiJob: Job? = null

    init {
        loadSession()
    }

    fun loadSession() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, loadError = null) }
            val result = repository.loadActiveExamSession()
            result.onSuccess { session ->
                loadedSession = session
                val startSubject = session.entity.currentSubject
                    .takeIf { session.subjects.contains(it) }
                    ?: session.subjects.firstOrNull().orEmpty()
                val maxIdx = (session.questionsBySubject[startSubject]?.size ?: 1) - 1
                val startIdx = session.entity.currentIndexInSubject.coerceIn(0, maxIdx.coerceAtLeast(0))

                val savedPomodoro = repository.pomodoroFocusEnabled.first()
                val savedBookmarks = repository.getBookmarkedQuestions().map { it.id }.toSet()
                val targetScore = repository.getTargetScore()
                _state.update {
                    ExamScreenState(
                        isLoading = false,
                        title = session.entity.title,
                        subjects = session.subjects,
                        questionsBySubject = session.questionsBySubject,
                        activeSubject = startSubject,
                        currentIndex = startIdx,
                        answers = session.answers,
                        flaggedIds = session.flaggedIds,
                        bookmarkedIds = savedBookmarks,
                        targetJambScore = targetScore,
                        remainingSeconds = session.entity.remainingSeconds,
                        isSubmitted = session.entity.isSubmitted,
                        isPracticeMode = session.entity.isPracticeMode,
                        elapsedSeconds = session.entity.elapsedSeconds,
                        scoreSummaries = computeSummaries(session.subjects, session.questionsBySubject, session.answers),
                        pomodoroEnabled = savedPomodoro && !session.entity.isSubmitted,
                        pomodoroContinuousSeconds = 0,
                        showPomodoroBreakPrompt = false,
                        isOnPomodoroBreak = false,
                        pomodoroBreakRemainingSeconds = POMODORO_BREAK_SECONDS,
                        drillNotice = drillNoticeForQuestions(session.questionsBySubject.values.flatten())
                    )
                }

                if (!session.entity.isSubmitted) {
                    startCountdownTimer()
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isLoading = false,
                        loadError = err.localizedMessage ?: "Failed to load exam session."
                    )
                }
            }
        }
    }

    private fun startCountdownTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1_000L)
                val current = _state.value
                if (current.isSubmitted || current.isSubmitting) break
                val nextState = advanceExamTimerTick(current)
                _state.value = nextState
                if (!nextState.isOnPomodoroBreak && !nextState.showPomodoroBreakPrompt && (nextState.remainingSeconds % 5 == 0 || nextState.elapsedSeconds % 5 == 0)) {
                    saveProgressSnapshot()
                }
                if (!nextState.isPracticeMode && nextState.remainingSeconds <= 0) {
                    submitExamNow()
                    break
                }
            }
        }
    }

    fun selectSubject(subjectSlug: String) {
        if (!_state.value.subjects.contains(subjectSlug)) return
        _state.update {
            it.copy(activeSubject = subjectSlug, currentIndex = 0)
        }
        saveProgressSnapshotAsync()
    }

    fun jumpToQuestion(index: Int) {
        val max = (_state.value.activeQuestions.size - 1).coerceAtLeast(0)
        _state.update {
            it.copy(currentIndex = index.coerceIn(0, max))
        }
        saveProgressSnapshotAsync()
    }

    fun nextQuestion() {
        val current = _state.value
        if (current.currentIndex < current.activeQuestions.lastIndex) {
            jumpToQuestion(current.currentIndex + 1)
        }
    }

    fun previousQuestion() {
        val current = _state.value
        if (current.currentIndex > 0) {
            jumpToQuestion(current.currentIndex - 1)
        }
    }

    fun pickOption(optionLetter: String) {
        val current = _state.value
        if (current.isSubmitted || current.isSubmitting) return
        val q = current.currentQuestion ?: return

        // In Practice Mode, options lock immediately once selected
        if (current.isPracticeMode && current.answers.containsKey(q.id)) {
            return
        }

        val updated = current.answers.toMutableMap().apply {
            put(q.id, optionLetter.lowercase())
        }
        _state.update {
            it.copy(
                answers = updated,
                scoreSummaries = computeSummaries(it.subjects, it.questionsBySubject, updated)
            )
        }
        saveProgressSnapshotAsync()
    }

    fun toggleBookmark(question: QuestionEntity) {
        viewModelScope.launch {
            repository.toggleBookmark(question)
            val saved = repository.getBookmarkedQuestions().map { it.id }.toSet()
            _state.update { it.copy(bookmarkedIds = saved) }
        }
    }

    fun toggleFlagCurrent() {
        val current = _state.value
        if (current.isSubmitted || current.isSubmitting) return
        val q = current.currentQuestion ?: return
        val updated = current.flaggedIds.toMutableSet()
        if (!updated.add(q.id)) {
            updated.remove(q.id)
        }
        _state.update { it.copy(flaggedIds = updated) }
        saveProgressSnapshotAsync()
    }

    fun setSubmitDialogVisible(visible: Boolean) {
        if (!visible && _state.value.isSubmitting) return
        _state.update { it.copy(showSubmitDialog = visible, submitError = if (visible) it.submitError else null) }
    }

    fun setCalculatorVisible(visible: Boolean) {
        _state.update { it.copy(showCalculator = visible) }
    }

    fun togglePomodoroMode(enabled: Boolean) {
        _state.update {
            it.copy(
                pomodoroEnabled = enabled,
                pomodoroContinuousSeconds = 0,
                showPomodoroBreakPrompt = false,
                isOnPomodoroBreak = false,
                pomodoroBreakRemainingSeconds = POMODORO_BREAK_SECONDS
            )
        }
        viewModelScope.launch {
            repository.savePomodoroFocusEnabled(enabled)
        }
    }

    fun startPomodoroBreak() {
        _state.update {
            it.copy(
                showPomodoroBreakPrompt = false,
                isOnPomodoroBreak = true,
                pomodoroBreakRemainingSeconds = POMODORO_BREAK_SECONDS
            )
        }
    }

    fun skipPomodoroBreak() {
        _state.update {
            it.copy(
                showPomodoroBreakPrompt = false,
                isOnPomodoroBreak = false,
                pomodoroContinuousSeconds = 0,
                pomodoroBreakRemainingSeconds = POMODORO_BREAK_SECONDS
            )
        }
    }

    fun resumeFromPomodoroBreak() {
        _state.update {
            it.copy(
                isOnPomodoroBreak = false,
                showPomodoroBreakPrompt = false,
                pomodoroContinuousSeconds = 0,
                pomodoroBreakRemainingSeconds = POMODORO_BREAK_SECONDS
            )
        }
    }

    fun setPracticeSummaryVisible(visible: Boolean) {
        _state.update { it.copy(showPracticeSummaryDialog = visible) }
    }

    fun submitExamNow() {
        val session = loadedSession ?: return
        val current = _state.value
        if (current.isSubmitted || current.isSubmitting) return
        _state.update { it.copy(isSubmitting = true, submitError = null, showSubmitDialog = true) }
        timerJob?.cancel()
        timerJob = null
        aiJob?.cancel()
        aiJob = null
        viewModelScope.launch {
            try {
                val summaries = repository.submitAndGradeExam(
                    session = session,
                    answers = current.answers,
                    flaggedIds = current.flaggedIds,
                    remainingSeconds = current.remainingSeconds,
                    currentSubject = current.activeSubject,
                    currentIndexInSubject = current.currentIndex,
                    elapsedSeconds = current.elapsedSeconds
                )
                _state.update {
                    it.copy(
                        isSubmitted = true,
                        isSubmitting = false,
                        submitError = null,
                        showSubmitDialog = false,
                        showPracticeSummaryDialog = current.isPracticeMode,
                        showPomodoroBreakPrompt = false,
                        isOnPomodoroBreak = false,
                        scoreSummaries = summaries
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isSubmitting = false,
                        submitError = e.localizedMessage?.takeIf { msg -> msg.isNotBlank() }
                            ?: "Could not submit your exam. Check your connection and try again."
                    )
                }
            }
        }
    }

    fun explainWithAi(question: QuestionEntity, focus: String = "FULL") {
        val currentState = _state.value
        val existing = currentState.aiTutorStates[question.id]
        if (existing is UiState.Loading || existing is UiState.Streaming) return
        if (focus == "FULL" && !question.aiExplanation.isNullOrBlank()) {
            _state.update { state ->
                state.copy(aiTutorStates = state.aiTutorStates + (question.id to UiState.Success(question.aiExplanation)))
            }
            return
        }

        val picked = currentState.answers[question.id]
        val variant = if (focus == "FULL") {
            if (picked.equals(question.correctOption, ignoreCase = true)) {
                "FULL"
            } else {
                "WRONG_${picked?.uppercase().orEmpty()}"
            }
        } else {
            focus
        }
        aiJob?.cancel()
        aiJob = viewModelScope.launch {
            _state.update { it.copy(aiTutorStates = it.aiTutorStates + (question.id to UiState.Loading)) }
            try {
                repository.streamAiExplanationCached(question, picked, variant).collect { chunk ->
                    when (chunk) {
                        is AiStreamChunk.Partial -> {
                            _state.update {
                                it.copy(aiTutorStates = it.aiTutorStates + (question.id to UiState.Streaming(chunk.text)))
                            }
                        }
                        is AiStreamChunk.Complete -> {
                            repository.cacheAiExplanation(question.id, chunk.fullText)
                            _state.update {
                                it.copy(aiTutorStates = it.aiTutorStates + (question.id to UiState.Success(chunk.fullText)))
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        aiTutorStates = it.aiTutorStates + (question.id to UiState.Error(
                            e.localizedMessage ?: "Failed to generate AI explanation."
                        ))
                    )
                }
            }
        }
    }

    fun finishAndExit(discardSession: Boolean = false) {
        saveProgressSnapshotAsync()
        if (discardSession) {
            viewModelScope.launch { repository.clearActiveExamSession() }
        }
    }

    private fun saveProgressSnapshotAsync() {
        viewModelScope.launch { saveProgressSnapshot() }
    }

    private suspend fun saveProgressSnapshot() {
        val s = _state.value
        if (s.isLoading || s.subjects.isEmpty()) return
        repository.persistExamProgress(
            answers = s.answers,
            flaggedIds = s.flaggedIds,
            remainingSeconds = s.remainingSeconds,
            currentSubject = s.activeSubject,
            currentIndexInSubject = s.currentIndex,
            isSubmitted = s.isSubmitted,
            isPracticeMode = s.isPracticeMode,
            elapsedSeconds = s.elapsedSeconds
        )
    }

    private fun computeSummaries(
        subjects: List<String>,
        questionsBySubject: Map<String, List<QuestionEntity>>,
        answers: Map<String, String>
    ): List<SubjectScoreSummary> {
        return subjects.map { slug ->
            val list = questionsBySubject[slug].orEmpty()
            val correct = list.count { q -> answers[q.id]?.equals(q.correctOption, ignoreCase = true) == true }
            val scaled = if (list.isNotEmpty()) ((correct.toFloat() / list.size) * 100f).toInt() else 0
            SubjectScoreSummary(
                subjectSlug = slug,
                subjectName = com.example.data.model.JambSubject.fromSlug(slug).displayName,
                correct = correct,
                total = list.size,
                scaledOver100 = scaled
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
    }

    companion object {
        const val POMODORO_WORK_SECONDS = 30 * 60
        const val POMODORO_BREAK_SECONDS = 5 * 60

        fun advanceExamTimerTick(current: ExamScreenState): ExamScreenState {
            if (current.isSubmitted) return current

            if (current.isPracticeMode) {
                val nextElapsed = current.elapsedSeconds + 1
                return current.copy(elapsedSeconds = nextElapsed)
            }

            if (current.pomodoroEnabled && current.showPomodoroBreakPrompt) {
                // Hold both timers while the break prompt is awaiting user choice.
                return current
            }

            if (current.pomodoroEnabled && current.isOnPomodoroBreak) {
                val nextBreak = (current.pomodoroBreakRemainingSeconds - 1).coerceAtLeast(0)
                return current.copy(pomodoroBreakRemainingSeconds = nextBreak)
            }

            val nextRemaining = (current.remainingSeconds - 1).coerceAtLeast(0)
            if (!current.pomodoroEnabled) {
                return current.copy(remainingSeconds = nextRemaining)
            }

            val nextContinuous = current.pomodoroContinuousSeconds + 1
            return if (nextContinuous >= POMODORO_WORK_SECONDS && nextRemaining > 0) {
                current.copy(
                    remainingSeconds = nextRemaining,
                    pomodoroContinuousSeconds = POMODORO_WORK_SECONDS,
                    showPomodoroBreakPrompt = true
                )
            } else {
                current.copy(
                    remainingSeconds = nextRemaining,
                    pomodoroContinuousSeconds = nextContinuous
                )
            }
        }
    }

    class Factory(private val repository: StudyRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ExamViewModel(repository) as T
        }
    }
}
