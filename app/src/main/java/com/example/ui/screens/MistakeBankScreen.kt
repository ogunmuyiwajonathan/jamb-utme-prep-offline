package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import com.example.ui.components.MissingDiagramFallbackCard
import com.example.ui.components.isVisualQuestion
import com.example.ui.components.resolveImageUrl
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.MistakeWithQuestion
import com.example.data.local.QuestionEntity
import com.example.data.model.JambSubject
import com.example.data.model.UiState
import com.example.ui.components.ActionButtonSpec
import com.example.ui.components.AiNoticeBanner
import com.example.ui.components.AppActionButtonRow
import com.example.ui.components.formatAiText
import com.example.ui.components.formatQuestionHtml
import com.example.ui.theme.NaijaPrepThemeTokens
import com.example.ui.viewmodel.MistakeBankUiState

@Composable
fun MistakeBankScreen(
    uiState: MistakeBankUiState,
    aiTutorNotice: String,
    onSelectFilter: (String?) -> Unit,
    onRetakeMistakes: (String?) -> Unit,
    onLaunchFlashcards: (String?) -> Unit,
    onExplainMistake: (QuestionEntity, String) -> Unit,
    onMarkMastered: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Bookmarks,
                                    contentDescription = "Mistake Bank",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Text(
                            text = "Mistake Bank",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Text(
                        text = "Every missed or skipped UTME question is saved offline so you can review and retake weak areas.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (uiState.allMistakes.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Verified,
                                contentDescription = "Empty Mistake Bank",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = "Your Mistake Bank is Clear!",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Take a UTME practice test or Topic Drill. Any questions you miss will appear here automatically for offline review.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                item {
                    AiNoticeBanner(notice = aiTutorNotice)
                }

                // Filter chips & Retake CTA
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item {
                                FilterChip(
                                    selected = uiState.selectedFilterSubject == null,
                                    onClick = { onSelectFilter(null) },
                                    label = { Text("All (${uiState.allMistakes.size})") }
                                )
                            }
                            items(uiState.availableSubjects, key = { it }) { slug ->
                                val count = uiState.allMistakes.count { it.entry.subject == slug }
                                FilterChip(
                                    selected = uiState.selectedFilterSubject == slug,
                                    onClick = { onSelectFilter(slug) },
                                    label = { Text("${JambSubject.fromSlug(slug).shortCode} ($count)") }
                                )
                            }
                        }

                        AppActionButtonRow(
                            primary = ActionButtonSpec(
                                text = "Flashcards",
                                icon = Icons.Default.Style,
                                isTonal = true,
                                testTag = "launch_flashcards_button",
                                onClick = { onLaunchFlashcards(uiState.selectedFilterSubject) }
                            ),
                            secondary = ActionButtonSpec(
                                text = "Retake (${uiState.filteredMistakes.size})",
                                icon = Icons.Default.Replay,
                                isTonal = true,
                                testTag = "retake_mistakes_button",
                                onClick = { onRetakeMistakes(uiState.selectedFilterSubject) }
                            )
                        )
                    }
                }

                items(uiState.filteredMistakes, key = { it.entry.questionId }) { item ->
                    MistakeCard(
                        item = item,
                        aiState = uiState.aiTutorStates[item.entry.questionId],
                        onExplain = { q -> onExplainMistake(q, item.entry.lastPickedOption) },
                        onMarkMastered = { onMarkMastered(item.entry.questionId) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MistakeCard(
    item: MistakeWithQuestion,
    aiState: UiState<String>?,
    onExplain: (QuestionEntity) -> Unit,
    onMarkMastered: () -> Unit
) {
    val semantic = NaijaPrepThemeTokens.semantic
    val q = item.question ?: return
    val sub = JambSubject.fromSlug(q.subject)
    val picked = item.entry.lastPickedOption

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "${sub.shortCode} • ${q.year}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = semantic.wrongContainer
                ) {
                    Text(
                        text = "Missed ${item.entry.wrongCount}×",
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.wrongContent,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = formatQuestionHtml(q.questionHtml),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            var imageError by remember(q.id) { mutableStateOf(false) }
            val resolvedUrl = resolveImageUrl(q.imageUrl)
            val hasVisualKeywords = isVisualQuestion(q.questionHtml, q.section)

            if (!resolvedUrl.isNullOrBlank() && !imageError) {
                AsyncImage(
                    model = resolvedUrl,
                    contentDescription = "Question diagram",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentScale = ContentScale.Fit,
                    onState = { state ->
                        if (state is AsyncImagePainter.State.Error) {
                            imageError = true
                        }
                    }
                )
            } else if ((q.imageUrl.isNullOrBlank() || imageError) && hasVisualKeywords) {
                MissingDiagramFallbackCard(
                    onAskAi = {
                        onExplain(q)
                    }
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = semantic.wrongContainer
                ) {
                    Text(
                        text = if (picked.isBlank()) {
                            "Your answer: Skipped"
                        } else {
                            "Your answer: ${picked.uppercase()}. ${q.optionText(picked)}"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = semantic.wrongContent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = semantic.answeredContainer
                ) {
                    Text(
                        text = "Correct answer: ${q.correctOption.uppercase()}. ${q.optionText(q.correctOption)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = semantic.answeredContent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }

            // Offline explanation first — no internet or AI tokens needed.
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Why ${q.correctOption.uppercase()} is the correct answer",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (q.baseExplanation.isNotBlank()) {
                        Text(
                            text = formatQuestionHtml(q.baseExplanation),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    } else {
                        Text(
                            text = "No built-in explanation for this question. Tap Explain with AI if you need a live explanation (needs internet).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // AI output only appears after the student taps "Explain with AI".
            if (aiState != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        when (aiState) {
                            UiState.Idle -> Unit
                            UiState.Loading -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Text("Generating explanation...", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            is UiState.Streaming -> Text(
                                text = formatAiText(aiState.partialText),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            is UiState.Success -> Text(
                                text = formatAiText(aiState.data),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            is UiState.Error -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = aiState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.wrongContent
                                )
                                OutlinedButton(
                                    onClick = { onExplain(q) },
                                    modifier = Modifier.testTag("mistake_ai_retry_button")
                                ) {
                                    Text("Try Again")
                                }
                            }
                        }
                    }
                }
            }

            AppActionButtonRow(
                primary = ActionButtonSpec(
                    text = "Explain with AI",
                    icon = Icons.Default.AutoAwesome,
                    isTonal = false,
                    onClick = { onExplain(q) }
                ),
                secondary = ActionButtonSpec(
                    text = "Mastered",
                    icon = Icons.Default.CheckCircleOutline,
                    isTonal = false,
                    onClick = onMarkMastered
                )
            )
        }
    }
}
