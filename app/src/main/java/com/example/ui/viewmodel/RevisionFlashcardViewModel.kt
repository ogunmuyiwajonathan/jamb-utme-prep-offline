package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.JambSubject
import com.example.data.model.RevisionFlashcard
import com.example.data.model.RevisionFlashcards
import com.example.data.repository.StudyRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class RevisionFlashcardViewModel(private val repository: StudyRepository) : ViewModel() {

    private val _category = MutableStateFlow("Mathematics")
    val category: StateFlow<String> = _category.asStateFlow()

    private val _index = MutableStateFlow(0)
    val index: StateFlow<Int> = _index.asStateFlow()

    private val _isFlipped = MutableStateFlow(false)
    val isFlipped: StateFlow<Boolean> = _isFlipped.asStateFlow()

    private val _reviewed = MutableStateFlow(0)
    val reviewed: StateFlow<Int> = _reviewed.asStateFlow()

    val intervals = repository.flashcardIntervals

    val cards: StateFlow<List<RevisionFlashcard>> = MutableStateFlow(
        RevisionFlashcards.forCategory("Mathematics")
    )

    fun selectCategory(category: String) {
        _category.value = category
        (cards as MutableStateFlow).value = RevisionFlashcards.forCategory(category)
        _index.value = 0
        _isFlipped.value = false
    }

    fun flip() {
        _isFlipped.value = !_isFlipped.value
    }

    fun next() {
        _index.value = (_index.value + 1).coerceAtMost(cards.value.size - 1)
        _isFlipped.value = false
    }

    fun previous() {
        _index.value = (_index.value - 1).coerceAtLeast(0)
        _isFlipped.value = false
    }

    fun review(gotIt: Boolean) {
        cards.value.getOrNull(_index.value)?.let { card ->
            viewModelScope.launch { repository.recordFlashcardReview(card.id, gotIt) }
        }
        _reviewed.value += 1
        next()
    }

    class Factory(private val repository: StudyRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            RevisionFlashcardViewModel(repository) as T
    }
}
