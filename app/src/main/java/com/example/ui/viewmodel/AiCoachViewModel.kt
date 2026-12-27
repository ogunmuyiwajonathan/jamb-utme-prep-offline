package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiStreamChunk
import com.example.data.ai.CoachChatStore
import com.example.data.ai.CoachConversationSummary
import com.example.data.ai.CoachQuizControlCommand
import com.example.data.ai.CoachQuizQuestion
import com.example.data.ai.CoachQuizRequest
import com.example.data.ai.CoachQuizRequestKind
import com.example.data.ai.CoachQuizTarget
import com.example.data.ai.CoachTurn
import com.example.data.ai.QUIZ_AI_NOT_CONFIGURED_MESSAGE
import com.example.data.ai.QUIZ_EXPLAIN_STUDENT_TEXT
import com.example.data.ai.QUIZ_GENERIC_STUDENT_TEXT
import com.example.data.ai.QUIZ_LOADING_TEXT
import com.example.data.ai.QUIZ_NEXT_STUDENT_TEXT
import com.example.data.ai.QUIZ_NO_MATCH_AND_AI_FAILED_MESSAGE
import com.example.data.ai.QUIZ_OPTION_LETTERS
import com.example.data.ai.QUIZ_TOPIC_MAX
import com.example.data.ai.StoredCoachTurn
import com.example.data.ai.buildBoundedCoachHistory
import com.example.data.ai.buildQuizExplainPrompt
import com.example.data.ai.parseCoachQuizRequest
import com.example.data.ai.parseQuizControlCommand
import com.example.data.ai.pickBankQuizQuestion
import com.example.data.ai.quizTargetFromQuestion
import com.example.data.ai.resolveQuizTarget
import com.example.data.repository.StudyRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Locale

internal const val COACH_PERSISTENCE_FAILED_NOTICE =
    "Chat history could not be saved on this device. Your messages still work for this session."
internal const val COACH_CHAT_OPEN_FAILED_NOTICE =
    "That chat could not be opened. It may have been removed. Try again."
internal const val COACH_RENAME_FAILED_NOTICE =
    "That chat could not be renamed. Try again."
internal const val COACH_DELETE_FAILED_NOTICE =
    "That chat could not be deleted. Try again."

data class CoachMessage(
    val id: Long,
    val fromStudent: Boolean,
    val text: String,
    val isStreaming: Boolean = false,
    /** Non-null when this assistant message renders an interactive quiz card. */
    val quiz: CoachQuizQuestion? = null,
    /** Option letter a-d chosen by the student on [quiz]; null until answered. */
    val selectedOption: String? = null,
    /** Groups quiz cards and round turns so the round score can be recomputed after restore. */
    val roundId: String? = null,
    /** Transient "Finding a question…" placeholder while the next quiz card loads. */
    val isQuizLoading: Boolean = false
)

data class AiCoachUiState(
    val messages: List<CoachMessage> = emptyList(),
    val input: String = "",
    val isReplying: Boolean = false,
    val error: String? = null,
    val snapshotSummary: String = "",
    val subjectCount: Int = 0,
    /** Non-null when saving the thread to disk failed; non-blocking, plain language. */
    val persistenceNotice: String? = null,
    /** Id of the conversation new messages are saved into. */
    val activeConversationId: String? = null,
    /** Title of the active conversation (auto title or the student's rename). */
    val activeConversationTitle: String = "",
    /** Past conversations, newest first, for the local chat history list. */
    val conversations: List<CoachConversationSummary> = emptyList(),
    /** True while the chat box is in "Quiz me on what?" compose mode. */
    val quizMeMode: Boolean = false,
    /** Compressed JPEG base64 of a pending attached image, sent only after Send is tapped. */
    val pendingImageBase64: String? = null,
    /** Small preview bitmap for the pending attached image. */
    val pendingImagePreview: android.graphics.Bitmap? = null
)

/** Context kept so the error banner's Retry can repeat the exact quiz generation request. */
private data class PendingQuizRequest(
    val roundId: String,
    val target: CoachQuizTarget,
    val excludeBankIds: Set<String>
)

class AiCoachViewModel(
    private val repository: StudyRepository,
    private val chatStore: CoachChatStore,
    private val appContext: Context? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(AiCoachUiState())
    val uiState: StateFlow<AiCoachUiState> = _uiState.asStateFlow()

    private var nextId = 1L
    private var lastFailedQuestion: String? = null
    private var lastFailedImageBase64: String? = null
    private var lastFailedImageMime: String = "image/jpeg"
    private var lastFailedQuiz: PendingQuizRequest? = null
    private var historyEpoch = 0
    private var restoreJob: Job? = null
    private val persistMutex = Mutex()

    init {
        refreshSnapshot()
        restoreJob = loadPersistedHistory()
    }

    /** Restores the active saved conversation so leaving the Coach screen no longer wipes the chat. */
    private fun loadPersistedHistory(): Job {
        val epoch = historyEpoch
        return viewModelScope.launch {
            val activeId = chatStore.ensureActiveConversationId()
            val stored = chatStore.load()
            val conversations = chatStore.listConversations()
            val activeTitle = chatStore.activeConversationTitle().orEmpty()
            if (epoch != historyEpoch) return@launch
            val restored = stored
                .filter { it.text.isNotBlank() || it.quiz != null }
                .map { turn ->
                    CoachMessage(
                        id = nextId++,
                        fromStudent = turn.fromStudent,
                        text = turn.text,
                        quiz = turn.quiz,
                        selectedOption = turn.selectedOption,
                        roundId = turn.roundId
                    )
                }
            _uiState.update { state ->
                // If the student already sent something before the disk read finished,
                // their new turns stay after the restored history.
                state.copy(
                    messages = if (restored.isEmpty()) state.messages else restored + state.messages,
                    activeConversationId = state.activeConversationId ?: activeId,
                    activeConversationTitle = state.activeConversationTitle.ifBlank { activeTitle },
                    conversations = conversations
                )
            }
        }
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

    /** Convenience entry point for the quick "Quiz me" chip / suggestion. */
    fun startQuiz() {
        beginQuizMe()
    }

    /** Opens the chat box in "Quiz me on what?" compose mode so the student can type anything. */
    fun beginQuizMe() {
        if (_uiState.value.isReplying) return
        _uiState.update { it.copy(quizMeMode = true, error = null) }
    }

    /** Leaves quiz compose mode without sending, clearing whatever was typed for the quiz. */
    fun cancelQuizMe() {
        if (_uiState.value.isReplying) return
        _uiState.update { it.copy(quizMeMode = false, input = "") }
    }

    fun retryLast() {
        val state = _uiState.value
        if (state.isReplying) return
        val pendingQuiz = lastFailedQuiz
        if (pendingQuiz != null) {
            val placeholderId = addQuizLoadingPlaceholder(pendingQuiz.roundId)
            _uiState.update { it.copy(isReplying = true, error = null) }
            val epoch = historyEpoch
            viewModelScope.launch {
                executeQuizGeneration(
                    roundId = pendingQuiz.roundId,
                    target = pendingQuiz.target,
                    excludeBankIds = pendingQuiz.excludeBankIds,
                    placeholderId = placeholderId,
                    epoch = epoch
                )
            }
            return
        }
        val trailingStudent = state.messages.lastOrNull()
            ?.takeIf { it.fromStudent && !it.isStreaming }
            ?.text
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val question = lastFailedQuestion ?: trailingStudent ?: return
        // The failed question is already the last student bubble; keep it out of the
        // prompt history so the model doesn't see the same turn twice.
        val priorMessages = if (state.messages.lastOrNull()?.let { it.fromStudent && it.text == question } == true) {
            state.messages.dropLast(1)
        } else {
            state.messages
        }
        val history = boundedHistory(priorMessages)
        _uiState.update { it.copy(isReplying = true, error = null) }
        streamReply(question, history, lastFailedImageBase64, lastFailedImageMime)
    }

    /** Reads, downscales and compresses a picked image so vision tokens stay small. */
    fun attachImage(uri: Uri) {
        val ctx = appContext ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { readCompressedImageBase64(ctx, uri) }
            }
            result.fold(
                onSuccess = { (base64, preview) ->
                    _uiState.update {
                        it.copy(pendingImageBase64 = base64, pendingImagePreview = preview, error = null)
                    }
                },
                onFailure = {
                    _uiState.update { it.copy(error = "Could not read that image. Try another photo.") }
                }
            )
        }
    }

    fun clearPendingImage() {
        _uiState.update { it.copy(pendingImageBase64 = null, pendingImagePreview = null) }
    }

    private fun readCompressedImageBase64(ctx: Context, uri: Uri): Pair<String, Bitmap> {
        val resolver = ctx.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Unreadable image" }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 512 || bounds.outHeight / (sample * 2) >= 512) {
            sample *= 2
        }
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Decode failed")
        val maxDim = 1024
        val scaled = if (decoded.width > maxDim || decoded.height > maxDim) {
            val ratio = maxDim.toFloat() / maxOf(decoded.width, decoded.height)
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * ratio).toInt().coerceAtLeast(1),
                (decoded.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else {
            decoded
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 72, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP) to scaled
    }

    fun send(presetQuestion: String? = null) {
        val state = _uiState.value
        val question = (presetQuestion ?: state.input).trim()

        // Card actions travel through the same suggestion channel as reserved tokens.
        // Option taps are allowed even while another reply streams; Next/Explain respect the guard.
        when (val control = parseQuizControlCommand(question)) {
            is CoachQuizControlCommand.Select -> {
                selectQuizOption(control.messageId, control.option)
                return
            }
            else -> Unit
        }
        if (state.isReplying) return
        val clearInput = presetQuestion == null

        when (val control = parseQuizControlCommand(question)) {
            is CoachQuizControlCommand.Explain -> {
                if (clearInput) _uiState.update { it.copy(input = "") }
                explainQuizMore(control.messageId)
                return
            }
            is CoachQuizControlCommand.Next -> {
                if (clearInput) _uiState.update { it.copy(input = "") }
                requestNextQuestion(roundId = control.roundId.takeIf { it.isNotBlank() })
                return
            }
            else -> Unit
        }

        val pendingImageBase64 = state.pendingImageBase64
        val hasPendingImage = pendingImageBase64 != null
        if (state.quizMeMode && !hasPendingImage) {
            // Blank input keeps quiz mode open so the student can finish typing.
            if (question.isEmpty()) return
            val parsed = parseCoachQuizRequest(question)
            val explicitQuiz = parsed?.takeIf { it.kind == CoachQuizRequestKind.NEW_QUIZ }
            val request = if (explicitQuiz != null && !explicitQuiz.topic.isNullOrBlank()) {
                explicitQuiz
            } else {
                CoachQuizRequest(CoachQuizRequestKind.NEW_QUIZ, topic = question.take(QUIZ_TOPIC_MAX))
            }
            val typedText = if (explicitQuiz != null) question else "Quiz me on $question"
            _uiState.update { it.copy(quizMeMode = false) }
            startNewQuiz(request = request, typedText = typedText, clearInput = true)
            return
        }

        if (question.isEmpty() && !hasPendingImage) {
            _uiState.update { it.copy(error = "Type a question or attach an image first.") }
            return
        }

        val quizRequest = if (hasPendingImage) null else parseCoachQuizRequest(question)
        if (quizRequest != null) {
            when (quizRequest.kind) {
                CoachQuizRequestKind.NEW_QUIZ -> {
                    if (quizRequest.topic == null && quizRequest.subjectSlug == null) {
                        // Generic "quiz me" opens quiz compose mode instead of sending a bubble.
                        _uiState.update {
                            it.copy(
                                input = if (clearInput) "" else it.input,
                                quizMeMode = true,
                                error = null
                            )
                        }
                        return
                    }
                    startNewQuiz(quizRequest, typedText = question, clearInput = clearInput)
                    return
                }
                CoachQuizRequestKind.NEXT_QUESTION -> {
                    // Continue-round commands always show the canonical "Next question" bubble,
                    // matching a tapped next action regardless of the typed phrasing.
                    requestNextQuestion(roundId = null, typedText = QUIZ_NEXT_STUDENT_TEXT, clearInput = clearInput)
                    return
                }
            }
        }

        val history = boundedHistory(state.messages)

        val promptQuestion = if (question.isNotEmpty()) question else "Explain this image for me."
        val bubbleText = if (hasPendingImage) {
            "📎 Image attached" + if (question.isNotEmpty()) " · $question" else ""
        } else {
            question
        }
        val studentMsg = CoachMessage(nextId++, fromStudent = true, text = bubbleText)
        _uiState.update {
            it.copy(
                messages = it.messages + studentMsg,
                input = if (presetQuestion == null) "" else it.input,
                isReplying = true,
                error = null,
                pendingImageBase64 = null,
                pendingImagePreview = null
            )
        }
        lastFailedQuiz = null
        lastFailedImageBase64 = pendingImageBase64
        lastFailedImageMime = "image/jpeg"
        // Save immediately so the student's turn survives leaving the screen or a restart.
        persistMessages()
        streamReply(promptQuestion, history, pendingImageBase64, "image/jpeg")
    }

    /** Locks a quiz card to the chosen option (chat-only; never writes practice stats). */
    fun selectQuizOption(messageId: Long, option: String) {
        val letter = option.trim().lowercase(Locale.US).takeIf { it in QUIZ_OPTION_LETTERS } ?: return
        val target = _uiState.value.messages.firstOrNull { it.id == messageId && it.quiz != null } ?: return
        if (target.selectedOption != null) return
        _uiState.update { s ->
            s.copy(
                messages = s.messages.map { msg ->
                    if (msg.id == messageId && msg.quiz != null && msg.selectedOption == null) {
                        msg.copy(selectedOption = letter)
                    } else {
                        msg
                    }
                }
            )
        }
        persistMessages()
    }

    /** Streams a deeper explanation for one answered/unanswered quiz card via the coach path. */
    fun explainQuizMore(messageId: Long) {
        val state = _uiState.value
        if (state.isReplying) return
        val quizMsg = state.messages.firstOrNull { it.id == messageId && it.quiz != null } ?: return
        val quiz = quizMsg.quiz ?: return
        val prompt = buildQuizExplainPrompt(quiz, quizMsg.selectedOption)
        val history = boundedHistory(state.messages)
        val studentMsg = CoachMessage(
            id = nextId++,
            fromStudent = true,
            text = QUIZ_EXPLAIN_STUDENT_TEXT,
            roundId = quizMsg.roundId
        )
        _uiState.update {
            it.copy(messages = it.messages + studentMsg, isReplying = true, error = null)
        }
        lastFailedQuiz = null
        persistMessages()
        streamReply(prompt, history)
    }

    private fun newRoundId(): String = "round_${System.currentTimeMillis()}_$nextId"

    private fun startNewQuiz(request: CoachQuizRequest, typedText: String, clearInput: Boolean) {
        if (_uiState.value.isReplying) return
        val roundId = newRoundId()
        val studentMsg = CoachMessage(nextId++, fromStudent = true, text = typedText, roundId = roundId)
        _uiState.update {
            it.copy(
                messages = it.messages + studentMsg,
                input = if (clearInput) "" else it.input,
                isReplying = true,
                error = null
            )
        }
        lastFailedQuestion = null
        lastFailedQuiz = null
        persistMessages()
        val placeholderId = addQuizLoadingPlaceholder(roundId)
        val epoch = historyEpoch
        viewModelScope.launch {
            val context = runCatching { repository.buildStudentContext() }.getOrNull()
            if (epoch != historyEpoch) return@launch
            val target = resolveQuizTarget(request, context)
            executeQuizGeneration(
                roundId = roundId,
                target = target,
                excludeBankIds = emptySet(),
                placeholderId = placeholderId,
                epoch = epoch
            )
        }
    }

    private fun requestNextQuestion(roundId: String?, typedText: String? = null, clearInput: Boolean = false) {
        if (_uiState.value.isReplying) return
        val state = _uiState.value
        val quizRounds = state.messages.filter { it.quiz != null && !it.roundId.isNullOrBlank() }
        val anchor = if (roundId != null) {
            quizRounds.lastOrNull { it.roundId == roundId }
        } else {
            quizRounds.lastOrNull()
        }
        val quiz = anchor?.quiz
        val id = anchor?.roundId
        if (anchor == null || quiz == null || id == null) {
            // No active round yet: "next question"/"another question" starts a fresh quiz.
            startNewQuiz(
                request = CoachQuizRequest(CoachQuizRequestKind.NEW_QUIZ),
                typedText = typedText ?: QUIZ_NEXT_STUDENT_TEXT,
                clearInput = clearInput
            )
            return
        }
        val askedBankIds = state.messages
            .filter { it.roundId == id }
            .mapNotNull { it.quiz?.bankQuestionId }
            .toSet()
        val target = quizTargetFromQuestion(quiz)
        val studentMsg = CoachMessage(
            id = nextId++,
            fromStudent = true,
            text = typedText ?: QUIZ_NEXT_STUDENT_TEXT,
            roundId = id
        )
        _uiState.update {
            it.copy(
                messages = it.messages + studentMsg,
                input = if (clearInput) "" else it.input,
                isReplying = true,
                error = null
            )
        }
        lastFailedQuestion = null
        lastFailedQuiz = null
        persistMessages()
        val placeholderId = addQuizLoadingPlaceholder(id)
        val epoch = historyEpoch
        viewModelScope.launch {
            executeQuizGeneration(
                roundId = id,
                target = target,
                excludeBankIds = askedBankIds,
                placeholderId = placeholderId,
                epoch = epoch
            )
        }
    }

    private fun addQuizLoadingPlaceholder(roundId: String): Long {
        val id = nextId++
        _uiState.update { s ->
            s.copy(
                messages = s.messages + CoachMessage(
                    id = id,
                    fromStudent = false,
                    text = QUIZ_LOADING_TEXT,
                    roundId = roundId,
                    isQuizLoading = true
                )
            )
        }
        return id
    }

    private suspend fun executeQuizGeneration(
        roundId: String,
        target: CoachQuizTarget,
        excludeBankIds: Set<String>,
        placeholderId: Long,
        epoch: Int
    ) {
        val bankQuestion = try {
            val results = repository.searchQuestions(
                query = target.topic,
                subjectSlug = target.subjectSlug,
                limit = 40
            )
            pickBankQuizQuestion(results, excludeBankIds)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (epoch != historyEpoch) return

        var quiz: CoachQuizQuestion? = bankQuestion
        if (quiz == null) {
            val aiResult = try {
                repository.aiTutorRepository.generateCoachQuizQuestion(
                    subjectHint = target.subjectSlug,
                    topic = target.topic
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            if (epoch != historyEpoch) return
            quiz = aiResult.getOrNull()
            if (quiz == null) {
                val failureText = aiResult.exceptionOrNull()?.message.orEmpty()
                val message = if (failureText == QUIZ_AI_NOT_CONFIGURED_MESSAGE) {
                    failureText
                } else {
                    QUIZ_NO_MATCH_AND_AI_FAILED_MESSAGE
                }
                failQuizGeneration(roundId, target, excludeBankIds, placeholderId, epoch, message)
                return
            }
        }
        if (epoch != historyEpoch) return

        val loadedQuiz = quiz
        _uiState.update { s ->
            s.copy(
                messages = s.messages.map { msg ->
                    if (msg.id == placeholderId) {
                        CoachMessage(
                            id = msg.id,
                            fromStudent = false,
                            text = "",
                            quiz = loadedQuiz,
                            roundId = roundId,
                            isQuizLoading = false
                        )
                    } else {
                        msg
                    }
                },
                isReplying = false,
                error = null
            )
        }
        lastFailedQuiz = null
        persistMessages()
    }

    private fun failQuizGeneration(
        roundId: String,
        target: CoachQuizTarget,
        excludeBankIds: Set<String>,
        placeholderId: Long,
        epoch: Int,
        errorMessage: String
    ) {
        if (epoch != historyEpoch) return
        _uiState.update { s ->
            s.copy(
                messages = s.messages.filterNot { it.id == placeholderId },
                isReplying = false,
                error = errorMessage
            )
        }
        lastFailedQuestion = null
        lastFailedQuiz = PendingQuizRequest(roundId, target, excludeBankIds)
        persistMessages()
    }

    private fun streamReply(
        question: String,
        history: List<CoachTurn>,
        imageBase64: String? = null,
        imageMime: String = "image/jpeg"
    ) {
        val coachMsgId = nextId++
        val placeholder = CoachMessage(coachMsgId, fromStudent = false, text = "", isStreaming = true)
        _uiState.update { it.copy(messages = it.messages + placeholder) }
        lastFailedQuestion = question
        if (imageBase64 != null) {
            lastFailedImageBase64 = imageBase64
            lastFailedImageMime = imageMime
        }

        viewModelScope.launch {
            try {
                repository.askCoachWithImage(question, history, imageBase64, imageMime).collect { chunk ->
                    when (chunk) {
                        is AiStreamChunk.Partial -> updateCoachMessage(coachMsgId, chunk.text, streaming = true)
                        is AiStreamChunk.Complete -> updateCoachMessage(coachMsgId, chunk.fullText, streaming = false)
                    }
                }
                markCoachMessageSettled(coachMsgId)
                lastFailedQuestion = null
                lastFailedImageBase64 = null
                _uiState.update { it.copy(isReplying = false) }
                persistMessages()
                refreshSnapshot()
            } catch (e: CancellationException) {
                // Never leave the coach bubble spinning or isReplying stuck after cancellation.
                finishWithoutReply(coachMsgId, errorMessage = null)
                throw e
            } catch (e: Exception) {
                // Drop an empty placeholder, keep the student's message, show a plain-language error.
                finishWithoutReply(coachMsgId, errorMessage = friendlyCoachError(e))
                persistMessages()
            }
        }
    }

    /**
     * Kept for tests and legacy callers: deletes the active conversation's saved data
     * (or wipes the store when there is no active id) and resets the chat state.
     */
    fun clearChat() {
        if (_uiState.value.isReplying) return
        historyEpoch++
        val epoch = historyEpoch
        _uiState.update {
            it.copy(
                messages = emptyList(),
                error = null,
                input = "",
                persistenceNotice = null,
                quizMeMode = false
            )
        }
        lastFailedQuestion = null
        lastFailedImageBase64 = null
        lastFailedQuiz = null
        nextId = 1L
        viewModelScope.launch {
            restoreJob?.join()
            persistMutex.withLock {
                if (epoch != historyEpoch) return@withLock
                val activeId = _uiState.value.activeConversationId
                val cleared = if (activeId != null) {
                    chatStore.deleteConversation(activeId)
                } else {
                    chatStore.clear()
                }
                val conversations = chatStore.listConversations()
                if (epoch != historyEpoch) return@withLock
                _uiState.update { state ->
                    state.copy(
                        conversations = conversations,
                        persistenceNotice = if (cleared) state.persistenceNotice else COACH_PERSISTENCE_FAILED_NOTICE,
                        activeConversationId = if (cleared && activeId != null) null else state.activeConversationId,
                        activeConversationTitle = if (cleared && activeId != null) "" else state.activeConversationTitle
                    )
                }
            }
        }
    }

    /** Starts a fresh blank chat, saving the current one first when it has messages. */
    fun newChat() {
        val state = _uiState.value
        if (state.isReplying) return
        val snapshot = turnsFromMessages(state.messages)
        historyEpoch++
        val epoch = historyEpoch
        lastFailedQuestion = null
        lastFailedQuiz = null
        nextId = 1L
        _uiState.update {
            it.copy(
                messages = emptyList(),
                input = "",
                error = null,
                isReplying = false,
                persistenceNotice = null,
                quizMeMode = false
            )
        }
        viewModelScope.launch {
            restoreJob?.join()
            persistMutex.withLock {
                if (epoch != historyEpoch) return@withLock
                val saved = if (snapshot.isNotEmpty()) chatStore.save(snapshot) else true
                if (epoch != historyEpoch) return@withLock
                val newId = chatStore.startNewConversation()
                val conversations = chatStore.listConversations()
                val title = chatStore.activeConversationTitle().orEmpty()
                if (epoch != historyEpoch) return@withLock
                _uiState.update { s ->
                    s.copy(
                        activeConversationId = newId,
                        activeConversationTitle = title,
                        conversations = conversations,
                        persistenceNotice = if (!saved) COACH_PERSISTENCE_FAILED_NOTICE else s.persistenceNotice
                    )
                }
            }
        }
    }

    /** Saves the current chat and switches to a past conversation from local history. */
    fun openConversation(id: String) {
        val state = _uiState.value
        if (state.isReplying) return
        if (id.isBlank() || id == state.activeConversationId) return
        val snapshot = turnsFromMessages(state.messages)
        historyEpoch++
        val epoch = historyEpoch
        lastFailedQuestion = null
        lastFailedQuiz = null
        viewModelScope.launch {
            restoreJob?.join()
            persistMutex.withLock {
                if (epoch != historyEpoch) return@withLock
                if (snapshot.isNotEmpty()) chatStore.save(snapshot)
                if (epoch != historyEpoch) return@withLock
                val turns = chatStore.switchConversation(id)
                if (epoch != historyEpoch) return@withLock
                if (turns == null) {
                    val conversations = chatStore.listConversations()
                    if (epoch != historyEpoch) return@withLock
                    _uiState.update {
                        it.copy(
                            conversations = conversations,
                            persistenceNotice = COACH_CHAT_OPEN_FAILED_NOTICE
                        )
                    }
                    return@withLock
                }
                val conversations = chatStore.listConversations()
                val title = chatStore.activeConversationTitle().orEmpty()
                if (epoch != historyEpoch) return@withLock
                val messages = messagesFromTurns(turns)
                nextId = (messages.maxOfOrNull { it.id } ?: 0L) + 1L
                _uiState.update { s ->
                    s.copy(
                        messages = messages,
                        input = "",
                        error = null,
                        isReplying = false,
                        persistenceNotice = null,
                        quizMeMode = false,
                        activeConversationId = id,
                        activeConversationTitle = title,
                        conversations = conversations
                    )
                }
            }
        }
    }

    /** Renames a saved conversation; blank text resets it to the automatic title. */
    fun renameConversation(id: String, title: String) {
        if (_uiState.value.isReplying) return
        val epoch = historyEpoch
        viewModelScope.launch {
            restoreJob?.join()
            persistMutex.withLock {
                if (epoch != historyEpoch) return@withLock
                val renamed = chatStore.renameConversation(id, title)
                val conversations = chatStore.listConversations()
                val activeTitle = if (_uiState.value.activeConversationId == id) {
                    chatStore.activeConversationTitle().orEmpty()
                } else {
                    null
                }
                if (epoch != historyEpoch) return@withLock
                _uiState.update { s ->
                    s.copy(
                        conversations = conversations,
                        activeConversationTitle = activeTitle ?: s.activeConversationTitle,
                        persistenceNotice = if (renamed) s.persistenceNotice else COACH_RENAME_FAILED_NOTICE
                    )
                }
            }
        }
    }

    /** Deletes a saved conversation; deleting the active chat falls back to the newest one. */
    fun deleteConversation(id: String) {
        val state = _uiState.value
        if (state.isReplying) return
        val wasActive = id == state.activeConversationId
        val epoch = if (wasActive) {
            historyEpoch++
            historyEpoch
        } else {
            historyEpoch
        }
        viewModelScope.launch {
            restoreJob?.join()
            persistMutex.withLock {
                if (epoch != historyEpoch) return@withLock
                val deleted = chatStore.deleteConversation(id)
                if (!deleted) {
                    val conversations = chatStore.listConversations()
                    if (epoch != historyEpoch) return@withLock
                    _uiState.update {
                        it.copy(
                            conversations = conversations,
                            persistenceNotice = COACH_DELETE_FAILED_NOTICE
                        )
                    }
                    return@withLock
                }
                if (!wasActive) {
                    val conversations = chatStore.listConversations()
                    if (epoch != historyEpoch) return@withLock
                    _uiState.update { it.copy(conversations = conversations, persistenceNotice = null) }
                    return@withLock
                }
                // Active chat was deleted: open the newest remaining chat, else a fresh blank one.
                val remaining = chatStore.listConversations()
                val next = remaining.firstOrNull()
                val nextTurns = next?.let { chatStore.switchConversation(it.id) }
                if (next != null && nextTurns != null) {
                    val messages = messagesFromTurns(nextTurns)
                    val conversations = chatStore.listConversations()
                    val title = chatStore.activeConversationTitle().orEmpty()
                    if (epoch != historyEpoch) return@withLock
                    nextId = (messages.maxOfOrNull { it.id } ?: 0L) + 1L
                    lastFailedQuestion = null
                    lastFailedQuiz = null
                    _uiState.update { s ->
                        s.copy(
                            messages = messages,
                            input = "",
                            error = null,
                            isReplying = false,
                            persistenceNotice = null,
                            quizMeMode = false,
                            activeConversationId = next.id,
                            activeConversationTitle = title,
                            conversations = conversations
                        )
                    }
                    return@withLock
                }
                val newId = chatStore.startNewConversation()
                val conversations = chatStore.listConversations()
                val title = chatStore.activeConversationTitle().orEmpty()
                if (epoch != historyEpoch) return@withLock
                nextId = 1L
                lastFailedQuestion = null
                lastFailedQuiz = null
                _uiState.update { s ->
                    s.copy(
                        messages = emptyList(),
                        input = "",
                        error = null,
                        isReplying = false,
                        persistenceNotice = null,
                        quizMeMode = false,
                        activeConversationId = newId,
                        activeConversationTitle = title,
                        conversations = conversations
                    )
                }
            }
        }
    }

    private fun turnsFromMessages(messages: List<CoachMessage>): List<StoredCoachTurn> =
        messages
            .filter { !it.isStreaming && !it.isQuizLoading && (it.text.isNotBlank() || it.quiz != null) }
            .map {
                StoredCoachTurn(
                    fromStudent = it.fromStudent,
                    text = it.text,
                    id = it.id,
                    quiz = it.quiz,
                    selectedOption = it.selectedOption,
                    roundId = it.roundId
                )
            }

    private fun messagesFromTurns(turns: List<StoredCoachTurn>): List<CoachMessage> =
        turns
            .filter { it.text.isNotBlank() || it.quiz != null }
            .mapIndexed { index, turn ->
                CoachMessage(
                    id = (index + 1).toLong(),
                    fromStudent = turn.fromStudent,
                    text = turn.text,
                    quiz = turn.quiz,
                    selectedOption = turn.selectedOption,
                    roundId = turn.roundId
                )
            }

    private fun boundedHistory(messages: List<CoachMessage>): List<CoachTurn> =
        buildBoundedCoachHistory(
            messages
                .filter { !it.isStreaming && !it.isQuizLoading && it.text.isNotBlank() }
                .map { CoachTurn(fromStudent = it.fromStudent, text = it.text) }
        )

    private fun persistMessages() {
        val epoch = historyEpoch
        viewModelScope.launch {
            // Wait for the first-open restore so an early send never overwrites stored turns.
            restoreJob?.join()
            if (epoch != historyEpoch) return@launch
            persistMutex.withLock {
                if (epoch != historyEpoch) return@withLock
                // Snapshot at save time, after restore merged the stored turns in.
                val snapshot = turnsFromMessages(_uiState.value.messages)
                val saved = chatStore.save(snapshot)
                val conversations = chatStore.listConversations()
                val activeTitle = chatStore.activeConversationTitle().orEmpty()
                val activeId = chatStore.activeConversationId()
                if (epoch != historyEpoch) return@withLock
                _uiState.update { state ->
                    state.copy(
                        persistenceNotice = if (saved) null else COACH_PERSISTENCE_FAILED_NOTICE,
                        conversations = conversations,
                        activeConversationId = activeId ?: state.activeConversationId,
                        activeConversationTitle = activeTitle
                    )
                }
            }
        }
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

    private fun markCoachMessageSettled(coachMsgId: Long) {
        _uiState.update { s ->
            s.copy(
                messages = s.messages.map { msg ->
                    if (msg.id == coachMsgId && msg.isStreaming) msg.copy(isStreaming = false) else msg
                }
            )
        }
    }

    private fun finishWithoutReply(coachMsgId: Long, errorMessage: String?) {
        _uiState.update { s ->
            val placeholder = s.messages.firstOrNull { it.id == coachMsgId }
            val cleaned = if (placeholder != null && placeholder.text.isBlank()) {
                s.messages.filterNot { it.id == coachMsgId }
            } else {
                s.messages.map { if (it.id == coachMsgId) it.copy(isStreaming = false) else it }
            }
            s.copy(
                messages = cleaned,
                isReplying = false,
                error = if (errorMessage != null) errorMessage else s.error
            )
        }
    }

    private fun friendlyCoachError(e: Exception): String {
        val raw = (e.localizedMessage ?: e.message).orEmpty().lowercase()
        return when {
            raw.contains("reached its limit") || raw.contains("limit") || raw.contains("quota") ||
                raw.contains("resource_exhausted") || raw.contains("429") ->
                "This AI has reached its limit and cannot help you again right now. Wait a minute, then tap Try Again."

            raw.contains("i am offline") || raw.contains("offline") || raw.contains("internet") ||
                raw.contains("unknownhost") || raw.contains("failed to connect") ||
                raw.contains("timeout") || raw.contains("unable to reach") ->
                "I am offline. Check your internet connection and tap Try Again."

            raw.contains("unavailable") || raw.contains("busy") || raw.contains("503") ||
                raw.contains("overloaded") || raw.contains("server") ->
                "The AI service is busy right now. Tap Try Again in a moment."

            raw.contains("api key") || raw.contains("key") || raw.contains("unauthorized") ||
                raw.contains("403") || raw.contains("401") || raw.contains("vision") ->
                "This AI key cannot be used. Check your AI key in Settings, then tap Try Again."

            else -> "The coach could not reply right now. Tap Try Again."
        }
    }

    class Factory(
        private val repository: StudyRepository,
        private val appContext: Context
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            AiCoachViewModel(repository, CoachChatStore(appContext), appContext) as T
    }
}
