package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.CachedTopicLessonEntity
import com.example.data.local.QuestionEntity
import com.example.data.model.JambSubject
import com.example.data.model.UiState
import com.example.data.repository.StudyRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TopicStudyViewModel(private val repository: StudyRepository) : ViewModel() {

    private val _subject = MutableStateFlow(JambSubject.ENGLISH)
    val subject: StateFlow<JambSubject> = _subject.asStateFlow()

    /** Only the student's saved 4 subjects (English + 3 electives). */
    val savedSubjects: StateFlow<List<JambSubject>> = repository.selectedSubjects
        .map { slugs ->
            val normalized = JambSubject.ensureEnglishCompulsory(
                slugs.filter { it != JambSubject.ENGLISH.slug }.distinct().take(3)
            )
            normalized.mapNotNull { slug -> JambSubject.fromSlug(slug) }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private val _topic = MutableStateFlow("")
    val topic: StateFlow<String> = _topic.asStateFlow()

    private val _lesson = MutableStateFlow<UiState<String>>(UiState.Idle)
    val lesson: StateFlow<UiState<String>> = _lesson.asStateFlow()

    private val _cachedLesson = MutableStateFlow<CachedTopicLessonEntity?>(null)
    val cachedLesson: StateFlow<CachedTopicLessonEntity?> = _cachedLesson.asStateFlow()

    private val _questions = MutableStateFlow<List<QuestionEntity>>(emptyList())
    val questions: StateFlow<List<QuestionEntity>> = _questions.asStateFlow()

    private val _topicCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val topicCounts: StateFlow<Map<String, Int>> = _topicCounts.asStateFlow()

    init {
        viewModelScope.launch {
            savedSubjects.collect { subjects ->
                if (subjects.isNotEmpty() && subjects.none { it.slug == _subject.value.slug }) {
                    selectSubject(subjects.first())
                }
            }
        }
        viewModelScope.launch {
            savedSubjects.collect { subjects ->
                if (subjects.isNotEmpty()) refreshTopicCounts()
            }
        }
    }

    fun selectSubject(subject: JambSubject) {
        _subject.value = subject
        _topic.value = ""
        _lesson.value = UiState.Idle
        _cachedLesson.value = null
        _questions.value = emptyList()
        refreshTopicCounts()
    }

    fun refreshTopicCounts() {
        val slug = _subject.value.slug
        viewModelScope.launch {
            _topicCounts.value = repository.getPastTopicCounts(slug)
        }
    }

    fun selectTopic(topic: String) {
        _topic.value = topic
        _lesson.value = UiState.Idle
        viewModelScope.launch {
            _cachedLesson.value = repository.getCachedTopicLesson(_subject.value.slug, topic)
            _questions.value = repository.getTopicQuestions(_subject.value.slug, topic)
        }
    }

    fun loadLesson(force: Boolean = false) {
        val selected = _topic.value
        if (selected.isBlank()) return
        viewModelScope.launch {
            _lesson.value = UiState.Loading
            repository.generateAndCacheTopicLesson(_subject.value.slug, selected, force)
                .onSuccess { text ->
                    _lesson.value = UiState.Success(text)
                    _cachedLesson.value = repository.getCachedTopicLesson(_subject.value.slug, selected)
                }
                .onFailure { error ->
                    _lesson.value = UiState.Error(
                        error.localizedMessage ?: "Could not generate the lesson. Check your AI key in Settings."
                    )
                }
        }
    }

    class Factory(private val repository: StudyRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            TopicStudyViewModel(repository) as T
    }
}
