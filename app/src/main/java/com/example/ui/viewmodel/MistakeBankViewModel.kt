package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiStreamChunk
import com.example.data.local.MistakeWithQuestion
import com.example.data.local.QuestionEntity
import com.example.data.model.UiState
import com.example.data.remote.toStudentFacingAiMessage
import com.example.data.repository.StudyRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MistakeBankUiState(
    val selectedFilterSubject: String? = null,
    val allMistakes: List<MistakeWithQuestion> = emptyList(),
    val filteredMistakes: List<MistakeWithQuestion> = emptyList(),
    val availableSubjects: List<String> = emptyList(),
    val aiTutorStates: Map<String, UiState<String>> = emptyMap()
)

class MistakeBankViewModel(private val repository: StudyRepository) : ViewModel() {

    private val _selectedSubject = MutableStateFlow<String?>(null)
    private val _aiStates = MutableStateFlow<Map<String, UiState<String>>>(emptyMap())

    val aiTutorNotice: StateFlow<String> = repository.aiTutorRepository.activeNoticeFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ""
    )

    val uiState: StateFlow<MistakeBankUiState> = combine(
        repository.unmasteredMistakes,
        _selectedSubject,
        _aiStates
    ) { mistakes, filterSlug, aiMap ->
        val valid = mistakes.filter { it.question != null }
        val subjects = valid.map { it.entry.subject }.distinct()
        val effectiveFilter = if (filterSlug != null && subjects.contains(filterSlug)) filterSlug else null
        val filtered = if (effectiveFilter == null) valid else valid.filter { it.entry.subject == effectiveFilter }
        MistakeBankUiState(
            selectedFilterSubject = effectiveFilter,
            allMistakes = valid,
            filteredMistakes = filtered,
            availableSubjects = subjects,
            aiTutorStates = aiMap
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MistakeBankUiState()
    )

    fun selectSubjectFilter(slug: String?) {
        _selectedSubject.value = slug
    }

    fun explainMistakeWithAi(question: QuestionEntity, lastPicked: String) {
        if (!question.aiExplanation.isNullOrBlank()) {
            _aiStates.update { it + (question.id to UiState.Success(question.aiExplanation)) }
            return
        }
        val current = _aiStates.value[question.id]
        if (current is UiState.Loading || current is UiState.Streaming) return

        viewModelScope.launch {
            _aiStates.update { it + (question.id to UiState.Loading) }
            try {
                repository.streamAiExplanation(question, lastPicked.ifBlank { null }).collect { chunk ->
                    when (chunk) {
                        is AiStreamChunk.Partial -> {
                            _aiStates.update { it + (question.id to UiState.Streaming(chunk.text)) }
                        }
                        is AiStreamChunk.Complete -> {
                            repository.cacheAiExplanation(question.id, chunk.fullText)
                            _aiStates.update { it + (question.id to UiState.Success(chunk.fullText)) }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _aiStates.update {
                    it + (question.id to UiState.Error(e.toStudentFacingAiMessage()))
                }
            }
        }
    }

    fun markMastered(questionId: String) {
        viewModelScope.launch {
            repository.markMistakeMastered(questionId)
        }
    }

    fun clearAllMistakes() {
        viewModelScope.launch {
            repository.clearAllMistakes()
        }
    }

    class Factory(private val repository: StudyRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MistakeBankViewModel(repository) as T
        }
    }
}
