package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.QuestionEntity
import com.example.data.repository.StudyRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class QuestionSearchUiState(
    val query: String = "",
    val subjectFilter: String? = null,
    val results: List<QuestionEntity> = emptyList(),
    val isSearching: Boolean = false,
    val hasSearched: Boolean = false,
    val error: String? = null,
    val expandedId: String? = null
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class QuestionSearchViewModel(private val repository: StudyRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(QuestionSearchUiState())
    val uiState: StateFlow<QuestionSearchUiState> = _uiState.asStateFlow()

    private val queryFlow = MutableStateFlow("")
    private val subjectFlow = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            combine(
                queryFlow.debounce(280),
                subjectFlow
            ) { q, s -> q.trim() to s }
                .distinctUntilChanged()
                .collectLatest { (cleanQuery, subject) ->
                    runSearch(cleanQuery, subject)
                }
        }
    }

    fun updateQuery(value: String) {
        val limited = value.take(80)
        _uiState.update { it.copy(query = limited) }
        queryFlow.value = limited
    }

    fun clearQuery() {
        _uiState.update { it.copy(query = "", results = emptyList(), hasSearched = false, error = null) }
        queryFlow.value = ""
    }

    fun selectSubject(slug: String?) {
        _uiState.update { it.copy(subjectFilter = slug) }
        subjectFlow.value = slug
    }

    fun toggleExpanded(questionId: String) {
        _uiState.update {
            it.copy(expandedId = if (it.expandedId == questionId) null else questionId)
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(error = null) }
    }

    private suspend fun runSearch(cleanQuery: String, subject: String?) {
        if (cleanQuery.isEmpty()) {
            _uiState.update {
                it.copy(results = emptyList(), isSearching = false, hasSearched = false, error = null)
            }
            return
        }
        _uiState.update { it.copy(isSearching = true, error = null) }
        try {
            val found = repository.searchQuestions(cleanQuery, subject, limit = 60)
            _uiState.update {
                it.copy(
                    results = found,
                    isSearching = false,
                    hasSearched = true,
                    error = null
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    results = emptyList(),
                    isSearching = false,
                    hasSearched = true,
                    error = "Search could not run on this device. Close and reopen the app, then try again."
                )
            }
        }
    }

    class Factory(private val repository: StudyRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            QuestionSearchViewModel(repository) as T
    }
}
