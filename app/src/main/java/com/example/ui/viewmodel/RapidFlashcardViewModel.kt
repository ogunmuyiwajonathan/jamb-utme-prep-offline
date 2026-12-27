package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiStreamChunk
import com.example.data.local.MistakeWithQuestion
import com.example.data.model.UiState
import com.example.data.remote.toStudentFacingAiMessage
import com.example.data.repository.StudyRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class FlashcardSwipeAction {
    MASTERED,
    REVIEW_AGAIN
}

data class FlashcardHistoryStep(
    val card: MistakeWithQuestion,
    val insertIndex: Int,
    val action: FlashcardSwipeAction,
    val recallDurationMs: Long
)

data class RapidFlashcardUiState(
    val isLoading: Boolean = true,
    val subjectFilter: String? = null,
    val deck: List<MistakeWithQuestion> = emptyList(),
    val isFlipped: Boolean = false,
    val initialDeckSize: Int = 0,
    val masteredCount: Int = 0,
    val requeuedCount: Int = 0,
    val reviewedCount: Int = 0,
    val totalRecallMs: Long = 0L,
    val canUndo: Boolean = false,
    val aiExplainState: UiState<String> = UiState.Idle
) {
    val currentCard: MistakeWithQuestion?
        get() = deck.firstOrNull()

    val nextCard: MistakeWithQuestion?
        get() = deck.getOrNull(1)

    val remainingCount: Int
        get() = deck.size

    val isSessionComplete: Boolean
        get() = !isLoading && initialDeckSize > 0 && deck.isEmpty()

    val isDeckEmptyInitially: Boolean
        get() = !isLoading && initialDeckSize == 0

    val averageRecallSeconds: Float
        get() = if (reviewedCount > 0) (totalRecallMs / 1000f) / reviewedCount else 0f
}

class RapidFlashcardViewModel(
    private val repository: StudyRepository,
    initialSubjectFilter: String? = null,
    private val timeProvider: () -> Long = { System.currentTimeMillis() }
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        RapidFlashcardUiState(isLoading = true, subjectFilter = initialSubjectFilter)
    )
    val uiState: StateFlow<RapidFlashcardUiState> = _uiState.asStateFlow()

    val aiTutorNotice: StateFlow<String> = repository.aiTutorRepository.activeNoticeFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ""
    )

    private val undoStack = ArrayDeque<FlashcardHistoryStep>()
    private var cardShownAtMs: Long = timeProvider()
    private var streakRecordedForCurrentSession = false

    init {
        loadDeck(initialSubjectFilter)
    }

    fun loadDeck(subjectFilter: String? = _uiState.value.subjectFilter) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    subjectFilter = subjectFilter,
                    isFlipped = false,
                    aiExplainState = UiState.Idle
                )
            }
            val cards = repository.getUnmasteredMistakesSnapshot(subjectFilter)
            undoStack.clear()
            streakRecordedForCurrentSession = false
            cardShownAtMs = timeProvider()
            _uiState.value = RapidFlashcardUiState(
                isLoading = false,
                subjectFilter = subjectFilter,
                deck = cards,
                isFlipped = false,
                initialDeckSize = cards.size,
                masteredCount = 0,
                requeuedCount = 0,
                reviewedCount = 0,
                totalRecallMs = 0L,
                canUndo = false,
                aiExplainState = UiState.Idle
            )
        }
    }

    fun toggleFlip() {
        _uiState.update { state ->
            if (state.currentCard == null) state else state.copy(isFlipped = !state.isFlipped)
        }
    }

    fun setFlipped(flipped: Boolean) {
        _uiState.update { state ->
            if (state.currentCard == null) state else state.copy(isFlipped = flipped)
        }
    }

    fun swipeRightGotIt() {
        val currentState = _uiState.value
        val card = currentState.currentCard ?: return
        val remaining = currentState.deck.drop(1)
        val recallMs = (timeProvider() - cardShownAtMs).coerceIn(200L, 60_000L)

        undoStack.addLast(
            FlashcardHistoryStep(
                card = card,
                insertIndex = 0,
                action = FlashcardSwipeAction.MASTERED,
                recallDurationMs = recallMs
            )
        )

        cardShownAtMs = timeProvider()
        val nowComplete = remaining.isEmpty()

        _uiState.update {
            it.copy(
                deck = remaining,
                isFlipped = false,
                masteredCount = it.masteredCount + 1,
                reviewedCount = it.reviewedCount + 1,
                totalRecallMs = it.totalRecallMs + recallMs,
                canUndo = undoStack.isNotEmpty(),
                aiExplainState = UiState.Idle
            )
        }

        viewModelScope.launch {
            repository.setMistakeMastered(card.entry.questionId, true)
            if (nowComplete && !streakRecordedForCurrentSession) {
                streakRecordedForCurrentSession = true
                repository.recordFlashcardPracticeCompleted()
            }
        }
    }

    fun swipeLeftAgain() {
        val currentState = _uiState.value
        val card = currentState.currentCard ?: return
        val tail = currentState.deck.drop(1)
        val updatedDeck = tail + card
        val recallMs = (timeProvider() - cardShownAtMs).coerceIn(200L, 60_000L)

        undoStack.addLast(
            FlashcardHistoryStep(
                card = card,
                insertIndex = tail.size,
                action = FlashcardSwipeAction.REVIEW_AGAIN,
                recallDurationMs = recallMs
            )
        )

        cardShownAtMs = timeProvider()

        _uiState.update {
            it.copy(
                deck = updatedDeck,
                isFlipped = false,
                requeuedCount = it.requeuedCount + 1,
                reviewedCount = it.reviewedCount + 1,
                totalRecallMs = it.totalRecallMs + recallMs,
                canUndo = undoStack.isNotEmpty(),
                aiExplainState = UiState.Idle
            )
        }
    }

    fun undoLastSwipe() {
        val last = undoStack.removeLastOrNull() ?: return
        val currentState = _uiState.value
        val restoredDeck = when (last.action) {
            FlashcardSwipeAction.MASTERED -> {
                listOf(last.card) + currentState.deck
            }
            FlashcardSwipeAction.REVIEW_AGAIN -> {
                val withoutTailCopy = currentState.deck.toMutableList()
                val idx = withoutTailCopy.indexOfLast { it.entry.questionId == last.card.entry.questionId }
                if (idx >= 0) withoutTailCopy.removeAt(idx)
                listOf(last.card) + withoutTailCopy
            }
        }

        cardShownAtMs = timeProvider()

        _uiState.update {
            it.copy(
                deck = restoredDeck,
                isFlipped = false,
                masteredCount = if (last.action == FlashcardSwipeAction.MASTERED) {
                    (it.masteredCount - 1).coerceAtLeast(0)
                } else {
                    it.masteredCount
                },
                requeuedCount = if (last.action == FlashcardSwipeAction.REVIEW_AGAIN) {
                    (it.requeuedCount - 1).coerceAtLeast(0)
                } else {
                    it.requeuedCount
                },
                reviewedCount = (it.reviewedCount - 1).coerceAtLeast(0),
                totalRecallMs = (it.totalRecallMs - last.recallDurationMs).coerceAtLeast(0L),
                canUndo = undoStack.isNotEmpty(),
                aiExplainState = UiState.Idle
            )
        }

        if (last.action == FlashcardSwipeAction.MASTERED) {
            viewModelScope.launch {
                repository.setMistakeMastered(last.card.entry.questionId, false)
            }
        }
    }

    fun explainCurrentCardWithAi() {
        val currentState = _uiState.value
        val item = currentState.currentCard ?: return
        val question = item.question ?: return

        val cached = question.aiExplanation?.takeIf { it.isNotBlank() }
        if (cached != null) {
            _uiState.update { it.copy(aiExplainState = UiState.Success(cached)) }
            return
        }

        if (currentState.aiExplainState is UiState.Loading || currentState.aiExplainState is UiState.Streaming) {
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(aiExplainState = UiState.Loading) }
            try {
                val picked = item.entry.lastPickedOption.ifBlank { null }
                repository.streamAiExplanation(question, picked).collect { chunk ->
                    if (_uiState.value.currentCard?.entry?.questionId != question.id) return@collect
                    when (chunk) {
                        is AiStreamChunk.Partial -> {
                            _uiState.update { it.copy(aiExplainState = UiState.Streaming(chunk.text)) }
                        }
                        is AiStreamChunk.Complete -> {
                            repository.cacheAiExplanation(question.id, chunk.fullText)
                            _uiState.update { state ->
                                val updatedDeck = state.deck.map { entry ->
                                    if (entry.entry.questionId == question.id && entry.question != null) {
                                        entry.copy(question = entry.question.copy(aiExplanation = chunk.fullText))
                                    } else {
                                        entry
                                    }
                                }
                                state.copy(
                                    deck = updatedDeck,
                                    aiExplainState = UiState.Success(chunk.fullText)
                                )
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        aiExplainState = UiState.Error(e.toStudentFacingAiMessage())
                    )
                }
            }
        }
    }

    class Factory(
        private val repository: StudyRepository,
        private val subjectFilter: String? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return RapidFlashcardViewModel(repository, subjectFilter) as T
        }
    }
}
