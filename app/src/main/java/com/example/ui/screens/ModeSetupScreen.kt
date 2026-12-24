package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.ExamMode
import com.example.data.model.JambSubject
import com.example.ui.components.SubjectSelector

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModeSetupScreen(
    formatType: String, // "full_utme", "custom_exam", "practice_mode"
    initialSubjects: List<String>,
    onStartSession: (ExamMode, List<String>, Int, Int, Int, Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isPractice = formatType == "practice_mode"
    val isFullUtme = formatType == "full_utme"

    // Saveable so a rotation or recreation keeps the user's subject/parameter choices
    // instead of silently resetting them to the format defaults.
    var selectedSubjects by rememberSaveable(
        stateSaver = listSaver<List<String>, String>(save = { it }, restore = { it })
    ) {
        mutableStateOf(
            if (isFullUtme || formatType == "custom_exam") {
                JambSubject.ensureEnglishCompulsory(initialSubjects)
            } else {
                initialSubjects.takeIf { it.isNotEmpty() } ?: listOf("english", "mathematics", "chemistry", "physics")
            }
        )
    }

    // English is counted separately from the other subjects in Custom & Practice.
    var englishCount by rememberSaveable { mutableIntStateOf(10) }
    var otherCount by rememberSaveable { mutableIntStateOf(10) }
    var timeMinutes by rememberSaveable { mutableIntStateOf(if (isFullUtme) 120 else 60) }

    val title = when (formatType) {
        "full_utme" -> "Full UTME Simulation"
        "custom_exam" -> "Custom Exam Setup"
        else -> "Practice Mode Setup"
    }

    val subtitle = when (formatType) {
        "full_utme" -> "180 Questions • 120 Mins • Answers hidden until submit"
        "custom_exam" -> "Configurable test • Timed • Answers at end"
        else -> "Instant feedback • Correct answers revealed per question"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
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
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Subject Selector Section
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        SubjectSelector(
                            selectedSubjects = selectedSubjects,
                            isExamMode = !isPractice,
                            onSubjectsChanged = { selectedSubjects = it }
                        )
                    }
                }
            }

            // Question Count & Time Parameters (for Custom & Practice)
            if (!isFullUtme) {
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
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Test Parameters",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Column {
                                Text("Use of English Questions: $englishCount", style = MaterialTheme.typography.bodySmall)
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    listOf(10, 20, 40, 60).forEach { cnt ->
                                        if (englishCount == cnt) {
                                            Button(
                                                onClick = { englishCount = cnt },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("english_count_preset_$cnt"),
                                                contentPadding = PaddingValues(0.dp)
                                            ) {
                                                Text("$cnt", style = MaterialTheme.typography.labelSmall)
                                            }
                                        } else {
                                            OutlinedButton(
                                                onClick = { englishCount = cnt },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("english_count_preset_$cnt"),
                                                contentPadding = PaddingValues(0.dp)
                                            ) {
                                                Text("$cnt", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                            }

                            Column {
                                Text("Questions per Other Subject: $otherCount", style = MaterialTheme.typography.bodySmall)
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    listOf(5, 10, 20, 40).forEach { cnt ->
                                        if (otherCount == cnt) {
                                            Button(
                                                onClick = { otherCount = cnt },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("other_count_preset_$cnt"),
                                                contentPadding = PaddingValues(0.dp)
                                            ) {
                                                Text("$cnt", style = MaterialTheme.typography.labelSmall)
                                            }
                                        } else {
                                            OutlinedButton(
                                                onClick = { otherCount = cnt },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("other_count_preset_$cnt"),
                                                contentPadding = PaddingValues(0.dp)
                                            ) {
                                                Text("$cnt", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                            }

                            val englishSelected = selectedSubjects.contains(JambSubject.ENGLISH.slug)
                            val otherSubjectCount = selectedSubjects.count { it != JambSubject.ENGLISH.slug }
                            val totalQuestions =
                                (if (englishSelected) englishCount else 0) + otherCount * otherSubjectCount
                            Column {
                                Text(
                                    text = "Total questions: $totalQuestions",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                if (!englishSelected) {
                                    Text(
                                        text = "English is not selected, so the English count is not used.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Column {
                                Text("Time Limit (Minutes): $timeMinutes", style = MaterialTheme.typography.bodySmall)
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    listOf(20, 45, 60, 120).forEach { mins ->
                                        if (timeMinutes == mins) {
                                            Button(
                                                onClick = { timeMinutes = mins },
                                                modifier = Modifier.weight(1f),
                                                contentPadding = PaddingValues(0.dp)
                                            ) {
                                                Text("$mins m", style = MaterialTheme.typography.labelSmall)
                                            }
                                        } else {
                                            OutlinedButton(
                                                onClick = { timeMinutes = mins },
                                                modifier = Modifier.weight(1f),
                                                contentPadding = PaddingValues(0.dp)
                                            ) {
                                                Text("$mins m", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Start Session Action CTA
            item {
                Button(
                    onClick = {
                        val mode = if (isFullUtme) ExamMode.FULL_UTME else ExamMode.STANDARD_40
                        onStartSession(mode, selectedSubjects, englishCount, otherCount, timeMinutes, isPractice)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("start_setup_session_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(imageVector = Icons.Default.PlayArrow, contentDescription = "Start Session")
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isFullUtme) "Start Full UTME Simulation" else if (isPractice) "Start Practice Session" else "Start Custom Exam",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }
}
