package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiStreamChunk
import com.example.data.ai.CoachTurn
import com.example.data.repository.StudyRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CoachMessage(
    val id: Long,
    val fromStudent: Boolean,
    val text: String,
    val isStreaming: Boolean = false
)

data class AiCoachUiState(
    val messages: List<CoachMessage> = emptyList(),
    val input: String = "",
    val isReplying: Boolean = false,
    val error: String? = null,
    val snapshotSummary: String = "",
    val subjectCount: Int = 0
)

class AiCoachViewModel(private val repository: StudyRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(AiCoachUiState())
    val uiState: StateFlow<AiCoachUiState> = _uiState.asStateFlow()

    private var nextId = 1L
    private var lastFailedQuestion: String? = null

    init {
        refreshSnapshot()
    }

    /** Reads the on-device snapshot once so the header can show what the coach knows. */
    fun refreshSnapshot() {
        viewModelScope.launch {
            runCatching { repository.buildStudentContext() }.onSuccess { ctx ->
                val summary = buildList {
                    if (ctx.weakestTopics.isNotEmpty()) {
                        add("Weak topic: ${ctx.weakestTopics.first().first}")
                    }
                    if (ctx.subjectAccuracy.isNotEmpty()) {
                        val avg = ctx.subjectAccuracy.map { it.second }.average().toInt()
                        add("Avg accuracy $avg%")
                    }
                    if (ctx.recentExams.isNotEmpty()) add("${ctx.recentExams.size} recent exams")
                    if (isEmpty()) add("No practice history yet")
                }.joinToString(" · ")
                _uiState.update {
                    it.copy(snapshotSummary = summary, subjectCount = ctx.subjects.size)
                }
            }
        }
    }

    fun updateInput(value: String) {
        _uiState.update { it.copy(input = value.take(400), error = null) }
    }

    fun dismissError() {
        _uiState.update { it.copy(error = null) }
    }

    fun retryLast() {
        val state = _uiState.value
        if (state.isReplying) return
        val question = lastFailedQuestion ?: return
        // The failed question is already the last student bubble; keep it out of the
        // prompt history so the model doesn't see the same turn twice.
        val priorMessages = if (state.messages.lastOrNull()?.let { it.fromStudent && it.text == question } == true) {
            state.messages.dropLast(1)
        } else {
            state.messages
        }
        val history = priorMessages
            .filter { it.text.isNotBlank() && !it.isStreaming }
            .takeLast(6)
            .map { CoachTurn(fromStudent = it.fromStudent, text = it.text) }
        _uiState.update { it.copy(isReplying = true, error = null) }
        streamReply(question, history)
    }

    fun send(presetQuestion: String? = null) {
        val state = _uiState.value
        if (state.isReplying) return
        val question = (presetQuestion ?: state.input).trim()
        if (question.isEmpty()) {
            _uiState.update { it.copy(error = "Type a question first.") }
            return
        }

        val history = state.messages
            .filter { it.text.isNotBlank() && !it.isStreaming }
            .takeLast(6)
            .map { CoachTurn(fromStudent = it.fromStudent, text = it.text) }

        val studentMsg = CoachMessage(nextId++, fromStudent = true, text = question)
        _uiState.update {
            it.copy(
                messages = it.messages + studentMsg,
                input = if (presetQuestion == null) "" else it.input,
                isReplying = true,
                error = null
            )
        }
        streamReply(question, history)
    }

    private fun streamReply(question: String, history: List<CoachTurn>) {
        val coachMsgId = nextId++
        val placeholder = CoachMessage(coachMsgId, fromStudent = false, text = "", isStreaming = true)
        _uiState.update { it.copy(messages = it.messages + placeholder) }
        lastFailedQuestion = question

        viewModelScope.launch {
            try {
                repository.askCoach(question, history).collect { chunk ->
                    when (chunk) {
                        is AiStreamChunk.Partial -> updateCoachMessage(coachMsgId, chunk.text, streaming = true)
                        is AiStreamChunk.Complete -> updateCoachMessage(coachMsgId, chunk.fullText, streaming = false)
                    }
                }
                lastFailedQuestion = null
                _uiState.update { it.copy(isReplying = false) }
                refreshSnapshot()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Drop the empty placeholder, keep the student's message, show a plain-language error.
                _uiState.update { s ->
                    s.copy(
                        messages = s.messages.filterNot { it.id == coachMsgId && it.text.isBlank() },
                        isReplying = false,
                        error = friendlyCoachError(e)
                    )
                }
            }
        }
    }

    fun clearChat() {
        if (_uiState.value.isReplying) return
        _uiState.update {
            it.copy(messages = emptyList(), error = null, input = "")
        }
        lastFailedQuestion = null
    }

    private fun updateCoachMessage(id: Long, text: String, streaming: Boolean) {
        _uiState.update { s ->
            s.copy(
                messages = s.messages.map { msg ->
                    if (msg.id == id) msg.copy(text = text, isStreaming = streaming) else msg
                }
            )
        }
    }

    private fun friendlyCoachError(e: Exception): String {
        val raw = (e.localizedMessage ?: e.message).orEmpty().lowercase()
        return when {
            raw.contains("internet") || raw.contains("unknownhost") || raw.contains("failed to connect") ||
                raw.contains("timeout") || raw.contains("unable to reach") ->
                "No internet connection. Check Wi-Fi or mobile data, then tap Retry."

            raw.contains("quota") || raw.contains("resource_exhausted") || raw.contains("429") ||
                raw.contains("503") || raw.contains("overloaded") ->
                "The AI is busy right now. Wait a minute, then tap Retry."

            raw.contains("api key") || raw.contains("unauthorized") || raw.contains("403") ||
                raw.contains("401") || raw.contains("invalid") ->
                "The AI key could not be used. Open Settings and run Test Built-in AI."

            else -> "The coach could not reply right now. Tap Retry."
        }
    }

    class Factory(private val repository: StudyRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            AiCoachViewModel(repository) as T
    }
}
