package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ai.TopicDrillResult
import com.example.data.local.AiDrillPackSummary
import com.example.data.model.JambSubject
import com.example.data.model.UiState
import com.example.data.repository.StudyRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TopicDrillViewModel(private val repository: StudyRepository) : ViewModel() {

    private val _selectedSubject = MutableStateFlow(JambSubject.CHEMISTRY)
    val selectedSubject: StateFlow<JambSubject> = _selectedSubject.asStateFlow()

    private val _topicQuery = MutableStateFlow("")
    val topicQuery: StateFlow<String> = _topicQuery.asStateFlow()

    private val _generationState = MutableStateFlow<UiState<TopicDrillResult>>(UiState.Idle)
    val generationState: StateFlow<UiState<TopicDrillResult>> = _generationState.asStateFlow()

    private val _pastTopicCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val pastTopicCounts: StateFlow<Map<String, Int>> = _pastTopicCounts.asStateFlow()

    init {
        refreshPastTopicCounts()
    }

    val aiTutorNotice: StateFlow<String> = repository.aiTutorRepository.activeNoticeFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ""
    )

    val masteredTopics: StateFlow<Set<String>> = repository.masteredTopics.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptySet()
    )

    val savedPacks: StateFlow<List<AiDrillPackSummary>> = repository.aiDrillPacks.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    fun selectSubject(subject: JambSubject) {
        _selectedSubject.value = subject
        refreshPastTopicCounts()
    }

    fun refreshPastTopicCounts() {
        viewModelScope.launch {
            _pastTopicCounts.value = repository.getPastTopicCounts(_selectedSubject.value.slug)
        }
    }

    fun startPastTopicPractice(topic: String, onReady: () -> Unit) {
        viewModelScope.launch {
            repository.startPastQuestionTopicDrill(
                subjectSlug = _selectedSubject.value.slug,
                topic = topic
            ).onSuccess { onReady() }
        }
    }

    fun updateTopicQuery(query: String) {
        _topicQuery.value = query
    }

    fun generateAndLaunch(onReadyToQuiz: (subjectSlug: String, topic: String) -> Unit) {
        val topic = _topicQuery.value.trim()
        if (topic.isEmpty()) {
            _generationState.value = UiState.Error("Type a JAMB syllabus topic or tap a quick suggestion first.")
            return
        }
        val subject = _selectedSubject.value
        viewModelScope.launch {
            _generationState.value = UiState.Loading
            val res = repository.generateAndSaveTopicDrill(subject.slug, topic)
            res.onSuccess { drill ->
                _generationState.value = UiState.Success(drill)
                onReadyToQuiz(drill.subject, drill.topic)
            }.onFailure { err ->
                _generationState.value = UiState.Error(err.localizedMessage ?: "Failed to generate topic drill.")
            }
        }
    }

    fun resetState() {
        _generationState.value = UiState.Idle
    }

    class Factory(private val repository: StudyRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TopicDrillViewModel(repository) as T
        }
    }
}
