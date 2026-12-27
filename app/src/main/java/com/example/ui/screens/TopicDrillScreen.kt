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
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.data.ai.DrillNoticeStore
import com.example.data.ai.TopicDrillResult
import com.example.data.local.AiDrillPackSummary
import com.example.data.model.JambSubject
import com.example.data.model.JambTopicTaxonomy
import com.example.data.model.UiState
import com.example.ui.components.AiNoticeBanner
import com.example.ui.components.FloatingCoachButton

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TopicDrillScreen(
    selectedSubject: JambSubject,
    savedSubjects: List<JambSubject> = emptyList(),
    topicQuery: String,
    generationState: UiState<TopicDrillResult>,
    savedPacks: List<AiDrillPackSummary>,
    pastTopicCounts: Map<String, Int> = emptyMap(),
    masteredTopics: Set<String> = emptySet(),
    savedPackNotices: Map<String, String> = emptyMap(),
    aiTutorNotice: String,
    onSelectSubject: (JambSubject) -> Unit,
    onUpdateTopic: (String) -> Unit,
    onGenerateClick: () -> Unit,
    onLaunchSavedPack: (subjectSlug: String, topic: String) -> Unit,
    onStartPastTopicPractice: (String) -> Unit = {},
    onOpenStudyLibrary: () -> Unit = {},
    onOpenCoach: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showFormulaSheet by rememberSaveable { mutableStateOf(false) }
    val isGenerating = generationState is UiState.Loading
    val canGenerate = topicQuery.isNotBlank() && !isGenerating
    val focusManager = LocalFocusManager.current

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "header") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Psychology,
                                    contentDescription = "Weak Topic Drill Generator",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Practice Weak Topic",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Pick a subject and enter any JAMB syllabus topic to build a 10-question timed mini-quiz saved offline.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showFormulaSheet = true },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Functions,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Formulas", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        FilledTonalButton(
                            onClick = onOpenStudyLibrary,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Study Library", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            if (aiTutorNotice.isNotBlank()) {
                item(key = "ai_notice") {
                    AiNoticeBanner(notice = aiTutorNotice)
                }
            }

            item(key = "generator") {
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
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                savedSubjects.ifEmpty { listOf(selectedSubject) },
                                key = { it.slug }
                            ) { subject ->
                                FilterChip(
                                    selected = subject == selectedSubject,
                                    onClick = { onSelectSubject(subject) },
                                    label = {
                                        Text(
                                            if (subject == selectedSubject) {
                                                "✓ ${subject.displayName}"
                                            } else {
                                                subject.displayName
                                            }
                                        )
                                    }
                                )
                            }
                        }

                        Text(
                            text = "2. Enter Syllabus Topic",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        OutlinedTextField(
                            value = topicQuery,
                            onValueChange = onUpdateTopic,
                            label = { Text("e.g., Organic Chemistry, Concord in English") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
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
                            enabled = canGenerate,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("generate_drill_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            if (isGenerating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = LocalContentColor.current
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

                        val generatedNotice = (generationState as? UiState.Success)?.data?.fallbackNotice
                        if (!generatedNotice.isNullOrBlank()) {
                            DrillFallbackNotice(
                                notice = generatedNotice,
                                modifier = Modifier.testTag("drill_fallback_notice")
                            )
                        }

                        if (topicQuery.isBlank() && !isGenerating) {
                            Text(
                                text = "Enter a topic or tap a suggestion above to unlock the drill.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Practice by Topic — cached ALOC past questions, organised offline.
            item(key = "past_topics") {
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
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Practice by Topic",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = RoundedCornerShape(percent = 50),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = "Past Questions",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    maxLines = 1
                                )
                            }
                        }
                        Text(
                            text = "Real JAMB questions from the offline pack, tagged by syllabus topic. Each card shows its exam year.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val topics = JambTopicTaxonomy.topicsFor(selectedSubject.slug)
                            .filter { (pastTopicCounts[it] ?: 0) > 0 }
                        if (topics.isEmpty()) {
                            Text(
                                text = "No practice questions available for this subject yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            topics.forEach { topic ->
                                val count = pastTopicCounts[topic] ?: 0
                                val mastered = masteredTopics.contains("${selectedSubject.slug}|$topic")
                                val enabled = count > 0
                                val rowShape = RoundedCornerShape(12.dp)
                                Surface(
                                    shape = rowShape,
                                    color = if (enabled) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(rowShape)
                                        .then(
                                            if (enabled) {
                                                Modifier.clickable(
                                                    onClickLabel = "Practise $topic",
                                                    role = Role.Button
                                                ) { onStartPastTopicPractice(topic) }
                                            } else {
                                                Modifier
                                            }
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = topic,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (enabled) FontWeight.Medium else FontWeight.Normal,
                                                color = if (enabled) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                            Text(
                                                text = when {
                                                    mastered -> "Mastered · tap to practise"
                                                    enabled -> "Tap to practise"
                                                    else -> "Not downloaded yet"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (enabled) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        }
                                        if (mastered) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = "Mastered",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        if (enabled) {
                                            Surface(
                                                shape = RoundedCornerShape(percent = 50),
                                                color = MaterialTheme.colorScheme.primary,
                                                contentColor = MaterialTheme.colorScheme.onPrimary
                                            ) {
                                                Text(
                                                    text = "$count",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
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
            }

            if (savedPacks.isNotEmpty()) {
                item(key = "saved_header") {
                    Text(
                        text = "Saved Offline Topic Drills",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                items(savedPacks, key = { "${it.subject}_${it.topic}" }) { pack ->
                    val subject = JambSubject.fromSlug(pack.subject)
                    val packNotice = savedPackNotices[DrillNoticeStore.keyFor(pack.subject, pack.topic)]
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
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
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = pack.topic,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${subject.displayName} · ${pack.questionCount} questions offline",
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
                            if (!packNotice.isNullOrBlank()) {
                                DrillFallbackNotice(
                                    notice = packNotice,
                                    modifier = Modifier
                                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
                                        .testTag(
                                            "saved_pack_notice_${pack.subject}_${pack.topic}"
                                        )
                                )
                            }
                        }
                    }
                }
            }
        }

        // Draggable AI Coach launcher — rendered above the scrolling content.
        FloatingCoachButton(
            onClick = onOpenCoach,
            modifier = Modifier
                .fillMaxSize()
                .zIndex(1f)
        )
    }
    if (showFormulaSheet) {
        com.example.ui.components.FormulaSheetSheet(
            initialSubjectSlug = selectedSubject.slug,
            onDismiss = { showFormulaSheet = false }
        )
    }
}

/** Visible banner telling the student a drill is an offline sample rather than live AI output. */
@Composable
private fun DrillFallbackNotice(
    notice: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = notice,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
