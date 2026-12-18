package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ai.TopicDrillResult
import com.example.data.local.AiDrillPackSummary
import com.example.data.model.JambSubject
import com.example.data.model.UiState
import com.example.ui.components.AiNoticeBanner

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TopicDrillScreen(
    selectedSubject: JambSubject,
    topicQuery: String,
    generationState: UiState<TopicDrillResult>,
    savedPacks: List<AiDrillPackSummary>,
    pastTopicCounts: Map<String, Int> = emptyMap(),
    masteredTopics: Set<String> = emptySet(),
    aiTutorNotice: String,
    onSelectSubject: (JambSubject) -> Unit,
    onUpdateTopic: (String) -> Unit,
    onGenerateClick: () -> Unit,
    onLaunchSavedPack: (subjectSlug: String, topic: String) -> Unit,
    onStartPastTopicPractice: (String) -> Unit = {},
    onOpenStudyLibrary: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showFormulaSheet by remember { mutableStateOf(false) }
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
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
                                    imageVector = Icons.Default.Psychology,
                                    contentDescription = "Weak Topic Drill Generator",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Text(
                            text = "Practice Weak Topic",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Text(
                        text = "Pick a subject and enter any JAMB syllabus topic to build a 10-question timed mini-quiz saved offline.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = { showFormulaSheet = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Formulas")
                    }
                    Button(
                        onClick = onOpenStudyLibrary,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open Syllabus Study Library")
                    }
                }
            }

            item {
                AiNoticeBanner(notice = aiTutorNotice)
            }

            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "1. Select Subject",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(JambSubject.entries, key = { it.slug }) { subject ->
                                FilterChip(
                                    selected = subject == selectedSubject,
                                    onClick = { onSelectSubject(subject) },
                                    label = { Text(subject.displayName) }
                                )
                            }
                        }

                        Text(
                            text = "2. Enter Syllabus Topic",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        OutlinedTextField(
                            value = topicQuery,
                            onValueChange = onUpdateTopic,
                            label = { Text("e.g., Organic Chemistry, Concord in English") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("topic_drill_input"),
                            shape = RoundedCornerShape(12.dp)
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            selectedSubject.suggestedTopics.forEach { suggestion ->
                                val isNovelChip = suggestion.contains("Lekki Headmaster", ignoreCase = true)
                                AssistChip(
                                    onClick = { onUpdateTopic(suggestion) },
                                    leadingIcon = if (isNovelChip) {
                                        {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                                contentDescription = "JAMB English Novel preset",
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    } else null,
                                    modifier = if (isNovelChip) {
                                        Modifier.testTag("lekki_headmaster_chip")
                                    } else Modifier,
                                    label = { Text(suggestion) }
                                )
                            }
                        }

                        if (generationState is UiState.Error) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                Text(
                                    text = generationState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        Button(
                            onClick = onGenerateClick,
                            enabled = generationState !is UiState.Loading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("generate_drill_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            if (generationState is UiState.Loading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Generating 10 Questions...")
                            } else {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = "Generate topic quiz"
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Generate 10-Question Drill")
                            }
                        }
                    }
                }
            }

            // Practice by Topic — cached ALOC past questions, organised offline.
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Practice by Topic (Past Questions)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Real JAMB questions from the offline pack, tagged by syllabus topic. Each card shows its exam year.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val topics = com.example.data.model.JambTopicTaxonomy.topicsFor(selectedSubject.slug)
                        if (topics.isEmpty()) {
                            Text(
                                text = "No topic list configured for this subject.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        } else {
                            topics.forEach { topic ->
                                val count = pastTopicCounts[topic] ?: 0
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (count > 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp)
                                        .then(
                                            if (count > 0) Modifier.clickable { onStartPastTopicPractice(topic) }
                                            else Modifier
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = topic,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (count > 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f).padding(end = 12.dp)
                                        )
                                        Text(
                                            text = when {
                                                masteredTopics.contains("${selectedSubject.slug}|$topic") -> "✓ Mastered • Practice"
                                                count > 0 -> "$count ${if (count == 1) "question" else "questions"} • Practice"
                                                else -> "Not downloaded"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (count > 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (savedPacks.isNotEmpty()) {
                item {
                    Text(
                        text = "Saved Offline Topic Drills",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                items(savedPacks, key = { "${it.subject}_${it.topic}" }) { pack ->
                    val subject = JambSubject.fromSlug(pack.subject)
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = subject.shortCode,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pack.topic,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${subject.displayName} • ${pack.questionCount} questions offline",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = { onLaunchSavedPack(pack.subject, pack.topic) },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Take topic quiz",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Quiz")
                            }
                        }
                    }
                }
            }
        }
    }
    if (showFormulaSheet) {
        com.example.ui.components.FormulaSheetSheet(
            initialSubjectSlug = selectedSubject.slug,
            onDismiss = { showFormulaSheet = false }
        )
    }
}
