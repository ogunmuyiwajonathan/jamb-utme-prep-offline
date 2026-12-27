package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.JambSubject
import com.example.data.model.JambTopicTaxonomy
import com.example.data.model.TopicStudyGuides
import com.example.data.model.UiState
import com.example.ui.components.MissingDiagramFallbackCard
import com.example.ui.components.formatAiText
import com.example.ui.components.formatQuestionHtml
import com.example.ui.components.isVisualQuestion
import com.example.ui.components.resolveImageUrl
import com.example.ui.viewmodel.TopicStudyViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopicStudyScreen(
    viewModel: TopicStudyViewModel,
    onStartPractice: (String, String) -> Unit,
    onBack: () -> Unit,
    onAskAi: () -> Unit = {}
) {
    val subject by viewModel.subject.collectAsStateWithLifecycle()
    val savedSubjects by viewModel.savedSubjects.collectAsStateWithLifecycle()
    val topicCounts by viewModel.topicCounts.collectAsStateWithLifecycle()
    val topic by viewModel.topic.collectAsStateWithLifecycle()
    val lesson by viewModel.lesson.collectAsStateWithLifecycle()
    val cachedLesson by viewModel.cachedLesson.collectAsStateWithLifecycle()
    val questions by viewModel.questions.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Topic Study Guide") },
                navigationIcon = { OutlinedButton(onClick = onBack) { Text("Back") } }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                val subjectOptions = savedSubjects.ifEmpty { listOf(subject) }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    subjectOptions.forEach { sub ->
                        val isSelected = sub.slug == subject.slug
                        if (isSelected) {
                            Button(
                                onClick = { viewModel.selectSubject(sub) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("study_subject_${sub.slug}"),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(2.dp)
                            ) {
                                Text(
                                    "✓ ${sub.shortCode}",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = { viewModel.selectSubject(sub) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("study_subject_${sub.slug}"),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(2.dp)
                            ) {
                                Text(
                                    sub.shortCode,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            item {
                Text("JAMB syllabus topics", style = MaterialTheme.typography.titleMedium)
                val topics = JambTopicTaxonomy.topicsFor(subject.slug)
                    .filter { (topicCounts[it] ?: 0) > 0 }
                if (topics.isEmpty()) {
                    Text(
                        text = "No practice questions available for this subject yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                topics.forEach { name ->
                    val count = topicCounts[name] ?: 0
                    OutlinedButton(
                        onClick = { viewModel.selectTopic(name) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (name == topic) "✓ $name ($count)" else "$name ($count)",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            if (topic.isNotBlank()) {
                item {
                    TabRow(selectedTabIndex = selectedTab) {
                        listOf("Learn Topic", "Deep-Dive AI", "Practice").forEachIndexed { index, label ->
                            Tab(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                text = { Text(label) }
                            )
                        }
                    }
                }

                when (selectedTab) {
                    0 -> item {
                        val guide = TopicStudyGuides.guideFor(subject.slug, topic)
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(Modifier.fillMaxWidth().padding(18.dp), Arrangement.spacedBy(10.dp)) {
                                Text(topic, style = MaterialTheme.typography.titleMedium)
                                Text(guide.summary, style = MaterialTheme.typography.bodyMedium)
                                if (guide.formulas.isNotEmpty()) {
                                    Text("Key formulas", style = MaterialTheme.typography.titleSmall)
                                    guide.formulas.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                                }
                                Text("Common traps", style = MaterialTheme.typography.titleSmall)
                                guide.traps.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                            }
                        }
                    }
                    1 -> item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(Modifier.fillMaxWidth().padding(18.dp), Arrangement.spacedBy(10.dp)) {
                                if (cachedLesson != null) {
                                    Surface(color = MaterialTheme.colorScheme.primaryContainer) {
                                        Text(
                                            "Saved Offline",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                when (val state = lesson) {
                                    UiState.Idle -> {
                                        val saved = cachedLesson?.lessonText
                                        if (saved != null) Text(formatAiText(saved), style = MaterialTheme.typography.bodyMedium)
                                        else Text("No lesson yet. Generate a beginner-friendly explanation with worked JAMB examples.", style = MaterialTheme.typography.bodyMedium)
                                    }
                                    UiState.Loading -> CircularProgressIndicator()
                                    is UiState.Streaming -> Text(formatAiText(state.partialText), style = MaterialTheme.typography.bodyMedium)
                                    is UiState.Success -> Text(formatAiText(state.data), style = MaterialTheme.typography.bodyMedium)
                                    is UiState.Error -> Text(state.message, color = MaterialTheme.colorScheme.error)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { viewModel.loadLesson(false) }) { Text("Teach Me This Topic") }
                                    if (cachedLesson != null) {
                                        OutlinedButton(onClick = { viewModel.loadLesson(true) }) { Text("Regenerate") }
                                    }
                                }
                            }
                        }
                    }
                    2 -> {
                        item {
                            Button(
                                onClick = { onStartPractice(subject.slug, topic) },
                                enabled = questions.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Start ${questions.size}-Question Topic Practice") }
                            if (questions.isEmpty()) {
                                Text(
                                    "No cached past questions for this topic yet. Pick another topic.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        items(questions, key = { it.id }) { q ->
                            Card(
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(Modifier.fillMaxWidth().padding(14.dp), Arrangement.spacedBy(6.dp)) {
                                    Surface(color = MaterialTheme.colorScheme.primaryContainer) {
                                        Text("JAMB ${q.year}", style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                                    }
                                    Text(formatQuestionHtml(q.questionHtml).text, style = MaterialTheme.typography.bodyMedium)

                                    var imageError by remember(q.id) { mutableStateOf(false) }
                                    val resolvedUrl = resolveImageUrl(q.imageUrl)
                                    val hasVisual = isVisualQuestion(q.questionHtml, q.section)
                                    if (!resolvedUrl.isNullOrBlank() && !imageError) {
                                        AsyncImage(
                                            model = resolvedUrl,
                                            contentDescription = "Question diagram",
                                            modifier = Modifier.fillMaxWidth().height(160.dp),
                                            contentScale = ContentScale.Fit,
                                            onState = { state ->
                                                if (state is AsyncImagePainter.State.Error) imageError = true
                                            }
                                        )
                                    } else if ((q.imageUrl.isNullOrBlank() || imageError) && hasVisual) {
                                        MissingDiagramFallbackCard(onAskAi = onAskAi)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
