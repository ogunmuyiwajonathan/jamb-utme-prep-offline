package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.ai.COACH_QUIZ_EXPLAIN_PREFIX
import com.example.data.ai.COACH_QUIZ_NEXT_PREFIX
import com.example.data.ai.COACH_QUIZ_SELECT_PREFIX
import com.example.data.ai.CoachConversationSummary
import com.example.data.ai.CoachQuizAnswer
import com.example.data.ai.QUIZ_GENERIC_STUDENT_TEXT
import com.example.data.ai.QUIZ_LOADING_TEXT
import com.example.data.ai.roundScoreLine
import com.example.ui.components.CoachQuizCard
import com.example.ui.components.formatAiText
import com.example.ui.viewmodel.AiCoachUiState
import com.example.ui.viewmodel.CoachMessage
import kotlinx.coroutines.delay

private data class CoachSuggestion(
    val text: String,
    val icon: ImageVector
)

private val COACH_SUGGESTIONS = listOf(
    CoachSuggestion(QUIZ_GENERIC_STUDENT_TEXT, Icons.Default.Psychology),
    CoachSuggestion("What should I study next?", Icons.AutoMirrored.Filled.TrendingUp),
    CoachSuggestion("Why am I losing marks?", Icons.AutoMirrored.Filled.HelpOutline),
    CoachSuggestion("Give me a 30-minute study plan", Icons.Default.Schedule)
)

@Composable
fun AiCoachScreen(
    uiState: AiCoachUiState,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onSuggestion: (String) -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onNewChat: () -> Unit,
    onOpenConversation: (String) -> Unit,
    onRenameConversation: (String, String) -> Unit,
    onDeleteConversation: (String) -> Unit,
    onQuizMe: () -> Unit,
    onCancelQuizMe: () -> Unit,
    onBack: () -> Unit,
    onAttachImage: (android.net.Uri) -> Unit = {},
    onClearPendingImage: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) onAttachImage(uri)
    }
    val listState = rememberLazyListState()
    var showHistory by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<CoachConversationSummary?>(null) }
    var deleteTarget by remember { mutableStateOf<CoachConversationSummary?>(null) }

    // Auto-scroll only while the student is near the bottom so manual reading is never fought.
    val isNearBottom by remember {
        derivedStateOf {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            layout.totalItemsCount == 0 || lastVisible >= layout.totalItemsCount - 2
        }
    }

    val lastMessage = uiState.messages.lastOrNull()
    LaunchedEffect(
        uiState.messages.size,
        lastMessage?.text?.length,
        lastMessage?.selectedOption,
        lastMessage?.isQuizLoading,
        uiState.activeConversationId
    ) {
        if (uiState.messages.isNotEmpty() && isNearBottom) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    val quizAnswers = uiState.messages.map { message ->
        CoachQuizAnswer(
            roundId = message.roundId,
            question = message.quiz,
            selectedOption = message.selectedOption
        )
    }

    // Root handles IME insets (MainActivity); this screen must not add its own imePadding.
    Column(
        modifier = modifier.fillMaxSize()
    ) {
        CoachHeader(
            snapshotSummary = uiState.snapshotSummary,
            actionsEnabled = !uiState.isReplying,
            onNewChat = onNewChat,
            onOpenHistory = { showHistory = true },
            onBack = onBack
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            if (uiState.messages.isEmpty()) {
                CoachEmptyState(
                    suggestions = COACH_SUGGESTIONS,
                    enabled = !uiState.isReplying,
                    onSuggestion = onSuggestion,
                    onQuizMe = onQuizMe
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(uiState.messages, key = { it.id }) { message ->
                        CoachMessageBubble(
                            message = message,
                            roundScore = if (message.quiz != null && message.selectedOption != null) {
                                roundScoreLine(message.roundId, quizAnswers)
                            } else {
                                null
                            },
                            isReplying = uiState.isReplying,
                            onSelectOption = { messageId, option ->
                                onSuggestion("$COACH_QUIZ_SELECT_PREFIX$messageId:$option")
                            },
                            onNextQuestion = { roundId ->
                                onSuggestion("$COACH_QUIZ_NEXT_PREFIX${roundId.orEmpty()}")
                            },
                            onExplainMore = { messageId ->
                                onSuggestion("$COACH_QUIZ_EXPLAIN_PREFIX$messageId")
                            }
                        )
                    }
                }
            }
        }

        uiState.error?.let { message ->
            CoachErrorBanner(message = message, onRetry = onRetry, onDismiss = onDismissError)
        }

        uiState.persistenceNotice?.let { message ->
            CoachPersistenceNotice(message = message)
        }

        CoachInputBar(
            input = uiState.input,
            isReplying = uiState.isReplying,
            quizMeMode = uiState.quizMeMode,
            hasPendingImage = uiState.pendingImageBase64 != null,
            pendingImagePreview = uiState.pendingImagePreview,
            onInputChange = onInputChange,
            onSend = onSend,
            onQuizMe = onQuizMe,
            onCancelQuizMe = onCancelQuizMe,
            onPickImage = { imagePicker.launch("image/*") },
            onClearPendingImage = onClearPendingImage
        )
    }

    if (showHistory) {
        CoachHistoryDialog(
            conversations = uiState.conversations,
            activeId = uiState.activeConversationId,
            actionsEnabled = !uiState.isReplying,
            onOpen = { id ->
                showHistory = false
                onOpenConversation(id)
            },
            onNewChat = {
                showHistory = false
                onNewChat()
            },
            onRename = { conversation ->
                showHistory = false
                renameTarget = conversation
            },
            onDelete = { conversation ->
                showHistory = false
                deleteTarget = conversation
            },
            onDismiss = { showHistory = false }
        )
    }

    renameTarget?.let { target ->
        CoachRenameDialog(
            initialTitle = target.title,
            onSave = { title ->
                renameTarget = null
                onRenameConversation(target.id, title)
            },
            onDismiss = { renameTarget = null }
        )
    }

    deleteTarget?.let { target ->
        CoachDeleteDialog(
            title = target.title,
            onConfirm = {
                deleteTarget = null
                onDeleteConversation(target.id)
            },
            onDismiss = { deleteTarget = null }
        )
    }
}

@Composable
private fun CoachHeader(
    snapshotSummary: String,
    actionsEnabled: Boolean,
    onNewChat: () -> Unit,
    onOpenHistory: () -> Unit,
    onBack: () -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("coach_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Go back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Psychology,
                            contentDescription = "AI Study Coach",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AI Study Coach",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = snapshotSummary.ifBlank { "Grounded in your on-device study data" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 15.sp
                    )
                }
                if (actionsEnabled) {
                    IconButton(
                        onClick = onNewChat,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("coach_new_chat")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "New chat",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onOpenHistory,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("coach_history")
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = "Chat history",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun CoachEmptyState(
    suggestions: List<CoachSuggestion>,
    enabled: Boolean,
    onSuggestion: (String) -> Unit,
    onQuizMe: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Ask about your own results",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "The coach reads your on-device mistakes, weak topics and recent exam scores to answer with real advice.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )
                Spacer(modifier = Modifier.height(18.dp))
                Text(
                    text = "Try one of these",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    suggestions.forEach { suggestion ->
                        OutlinedButton(
                            onClick = {
                                if (suggestion.text == QUIZ_GENERIC_STUDENT_TEXT) {
                                    onQuizMe()
                                } else {
                                    onSuggestion(suggestion.text)
                                }
                            },
                            enabled = enabled,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("coach_suggestion_${suggestion.text.hashCode()}"),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Icon(
                                imageVector = suggestion.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = suggestion.text,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CoachMessageBubble(
    message: CoachMessage,
    roundScore: String?,
    isReplying: Boolean,
    onSelectOption: (Long, String) -> Unit,
    onNextQuestion: (String?) -> Unit,
    onExplainMore: (Long) -> Unit
) {
    val isStudent = message.fromStudent
    val quiz = message.quiz
    if (!isStudent && quiz != null) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("coach_message_${message.id}"),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (message.text.isNotBlank()) {
                Text(
                    text = formatAiText(message.text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    lineHeight = 22.sp
                )
            }
            CoachQuizCard(
                quiz = quiz,
                selectedOption = message.selectedOption,
                roundScoreLine = roundScore,
                isReplying = isReplying,
                onSelectOption = { letter -> onSelectOption(message.id, letter) },
                onNextQuestion = { onNextQuestion(message.roundId) },
                onExplainMore = { onExplainMore(message.id) },
                modifier = Modifier.widthIn(max = 600.dp)
            )
        }
        return
    }
    val clipboard = LocalClipboardManager.current
    var copied by remember(message.id) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("coach_message_${message.id}"),
        horizontalArrangement = if (isStudent) Arrangement.End else Arrangement.Start
    ) {
        Card(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isStudent) 18.dp else 6.dp,
                bottomEnd = if (isStudent) 6.dp else 18.dp
            ),
            colors = CardDefaults.cardColors(
                containerColor = if (isStudent) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                }
            ),
            border = if (isStudent) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = if (isStudent) 0.dp else 1.dp),
            modifier = Modifier.widthIn(max = 520.dp)
        ) {
            Column(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)
            ) {
                if (!isStudent) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Psychology,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "AI Study Coach",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }

                if (message.isQuizLoading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = message.text.ifBlank { QUIZ_LOADING_TEXT },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else if (message.text.isBlank() && message.isStreaming) {
                    ThinkingIndicator()
                } else {
                    SelectionContainer {
                        Text(
                            text = if (isStudent) AnnotatedString(message.text) else formatAiText(message.text),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isStudent) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                // High-contrast reply text: near-white in dark theme, dark ink in light.
                                MaterialTheme.colorScheme.onSurface
                            },
                            lineHeight = 22.sp
                        )
                    }
                    if (!isStudent && message.isStreaming && message.text.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Still writing…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (!isStudent && !message.isStreaming && message.text.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(message.text))
                                    copied = true
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(
                                    imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (copied) "Copied" else "Copy",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThinkingIndicator() {
    var dots by remember { mutableStateOf(1) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(400)
            dots = if (dots >= 3) 1 else dots + 1
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "Thinking" + ".".repeat(dots),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CoachErrorBanner(
    message: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onRetry,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("coach_retry"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Try Again", maxLines = 1)
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) {
                    Text("Dismiss", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun CoachPersistenceNotice(message: String) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("coach_persistence_notice"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun CoachInputBar(
    input: String,
    isReplying: Boolean,
    quizMeMode: Boolean,
    hasPendingImage: Boolean,
    pendingImagePreview: Bitmap?,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onQuizMe: () -> Unit,
    onCancelQuizMe: () -> Unit,
    onPickImage: () -> Unit,
    onClearPendingImage: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var wasQuizMode by remember { mutableStateOf(false) }

    // Entering quiz mode focuses the chat box so the student can type a subject/topic;
    // leaving it (including via Cancel) lowers the keyboard and clears focus.
    LaunchedEffect(quizMeMode) {
        if (quizMeMode) {
            runCatching { focusRequester.requestFocus() }
            keyboard?.show()
        } else if (wasQuizMode) {
            focusManager.clearFocus()
            keyboard?.hide()
        }
        wasQuizMode = quizMeMode
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        shadowElevation = 6.dp
    ) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = onQuizMe,
                    enabled = !isReplying,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("coach_quiz_me"),
                    label = { Text("Quiz me", maxLines = 1) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Psychology,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
                if (quizMeMode) {
                    Text(
                        text = "Quiz mode",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("coach_quiz_mode_label")
                    )
                    IconButton(
                        onClick = onCancelQuizMe,
                        enabled = !isReplying,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("coach_quiz_cancel")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cancel quiz",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (hasPendingImage) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (pendingImagePreview != null) {
                        Image(
                            bitmap = pendingImagePreview.asImageBitmap(),
                            contentDescription = "Attached image preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .testTag("coach_image_preview")
                        )
                    }
                    Text(
                        text = "Image ready to send (uses vision AI)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onClearPendingImage,
                        enabled = !isReplying,
                        modifier = Modifier.testTag("coach_remove_image")
                    ) {
                        Text("Remove")
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onPickImage,
                    enabled = !isReplying,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("coach_attach_image")
                ) {
                    Icon(
                        imageVector = Icons.Default.AttachFile,
                        contentDescription = "Attach image",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = onInputChange,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .testTag("coach_input"),
                    placeholder = {
                        Text(
                            if (quizMeMode) {
                                "Quiz me on what? Type a subject or topic…"
                            } else {
                                "Ask the coach…"
                            }
                        )
                    },
                    maxLines = 4,
                    enabled = !isReplying,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (!isReplying && (input.isNotBlank() || hasPendingImage)) onSend()
                        }
                    )
                )
                FilledIconButton(
                    onClick = onSend,
                    enabled = !isReplying && (input.isNotBlank() || hasPendingImage),
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("coach_send")
                ) {
                    if (isReplying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send question"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CoachHistoryDialog(
    conversations: List<CoachConversationSummary>,
    activeId: String?,
    actionsEnabled: Boolean,
    onOpen: (String) -> Unit,
    onNewChat: () -> Unit,
    onRename: (CoachConversationSummary) -> Unit,
    onDelete: (CoachConversationSummary) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                Text(
                    text = "Chat history",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onNewChat,
                    enabled = actionsEnabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("coach_new_chat_item"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("New chat", maxLines = 1)
                }
                Spacer(modifier = Modifier.height(10.dp))
                if (conversations.isEmpty()) {
                    Text(
                        text = "No past chats yet. Your chats will appear here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 14.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(conversations, key = { it.id }) { conversation ->
                            CoachHistoryRow(
                                conversation = conversation,
                                isActive = conversation.id == activeId,
                                actionsEnabled = actionsEnabled,
                                onOpen = { onOpen(conversation.id) },
                                onRename = { onRename(conversation) },
                                onDelete = { onDelete(conversation) }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Close", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun CoachHistoryRow(
    conversation: CoachConversationSummary,
    isActive: Boolean,
    actionsEnabled: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val subtitle = buildString {
        append(conversation.turnCount)
        append(if (conversation.turnCount == 1) " message" else " messages")
        if (conversation.preview.isNotBlank()) {
            append(" · ")
            append(conversation.preview)
        }
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            1.dp,
            if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = actionsEnabled, onClick = onOpen)
            .testTag("coach_history_item_${conversation.id}")
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = conversation.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isActive) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isActive) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onRename,
                enabled = actionsEnabled,
                modifier = Modifier
                    .size(44.dp)
                    .testTag("coach_rename_${conversation.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "Rename ${conversation.title}",
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onDelete,
                enabled = actionsEnabled,
                modifier = Modifier
                    .size(44.dp)
                    .testTag("coach_delete_${conversation.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete ${conversation.title}",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun CoachRenameDialog(
    initialTitle: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(initialTitle) { mutableStateOf(initialTitle.take(60)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename chat") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(60) },
                singleLine = true,
                label = { Text("Chat title") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("coach_rename_input")
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (text.trim().isNotEmpty()) onSave(text)
                },
                enabled = text.trim().isNotEmpty(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("coach_rename_save")
            ) {
                Text("Save", maxLines = 1)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Cancel", maxLines = 1)
            }
        }
    )
}

@Composable
private fun CoachDeleteDialog(
    title: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete chat?") },
        text = {
            Text("This removes \"$title\" from this phone. It cannot be undone.")
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("coach_delete_confirm")
            ) {
                Text("Delete", maxLines = 1)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Cancel", maxLines = 1)
            }
        }
    )
}
