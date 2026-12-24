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
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.CircularProgressIndicator
import com.example.data.model.ExamMode
import com.example.data.model.JambSubject
import com.example.ui.components.SubjectSelector
import com.example.ui.viewmodel.HubUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamSetupScreen(
    formatIndex: Int, // 0: Full UTME, 1: Custom Exam, 2: Practice Mode
    hubState: HubUiState,
    launchError: String?,
    isLaunching: Boolean = false,
    onStartExam: (ExamMode, Boolean, List<String>, String) -> Unit,
    onStartCustomExam: (
        englishCount: Int,
        otherCount: Int,
        timeMinutes: Int,
        subjects: List<String>,
        isPractice: Boolean,
        examYear: String
    ) -> Unit,
    onDismissError: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isFullUtme = formatIndex == 0
    val isPractice = formatIndex == 2

    val title = when (formatIndex) {
        0 -> "Full UTME Simulation"
        1 -> "Custom Exam Setup"
        else -> "Practice Mode Setup"
    }

    val subtitle = when (formatIndex) {
        0 -> "180 Questions • 120 Mins • English + 3 Electives • Answers hidden until submit"
        1 -> "Flexible test • Timed • English + 3 Electives • Answers at end"
        else -> "Instant feedback • Choose any subjects • Correct answers revealed per question"
    }

    var selectedSubjects by remember(hubState.selectedSubjects) {
        mutableStateOf(
            if (isFullUtme || formatIndex == 1) {
                JambSubject.ensureEnglishCompulsory(hubState.selectedSubjects)
            } else {
                hubState.selectedSubjects.takeIf { it.isNotEmpty() } ?: listOf("english", "mathematics", "chemistry", "physics")
            }
        )
    }

    // Saveable so a rotation or recreation keeps the chosen parameters instead of
    // silently resetting them to the format defaults.
    // English is counted separately from the other subjects in Custom & Practice.
    var englishCount by rememberSaveable { mutableIntStateOf(10) }
    var otherCount by rememberSaveable { mutableIntStateOf(10) }
    var timeMinutes by rememberSaveable { mutableIntStateOf(if (isFullUtme) 120 else 60) }
    var selectedExamYear by rememberSaveable { mutableStateOf("AUTO") }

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
            // Header Card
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

            // Launch error notice if any
            if (!launchError.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = launchError,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(onClick = onDismissError) {
                                Text("OK")
                            }
                        }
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

            // Exam Year Selection Card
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
                            text = "Exam Year",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Choose a specific past question year or Auto-Mix across all years",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        val isAuto = selectedExamYear == "AUTO"
                        OutlinedButton(
                            onClick = { selectedExamYear = "AUTO" },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                width = if (isAuto) 2.dp else 1.dp,
                                color = if (isAuto) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isAuto) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                            )
                        ) {
                            Text(
                                text = "Auto (Random Mix 2016–2026)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isAuto) FontWeight.Bold else FontWeight.Medium,
                                color = if (isAuto) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                            )
                        }

                        val years = (2026 downTo 2016).map { it.toString() }
                        years.chunked(4).forEach { rowYears ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowYears.forEach { yr ->
                                    val isSelected = selectedExamYear == yr
                                    val offlineCount = hubState.offlineYearCounts[yr] ?: 0
                                    val isOfflineReady = offlineCount > 0
                                    OutlinedButton(
                                        onClick = { selectedExamYear = yr },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(
                                            width = if (isSelected) 2.dp else 1.dp,
                                            color = when {
                                                isSelected -> MaterialTheme.colorScheme.primary
                                                isOfflineReady -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                                else -> MaterialTheme.colorScheme.outline
                                            }
                                        ),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                                        )
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = yr,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                            )
                                            if (isOfflineReady) {
                                                Text(
                                                    text = "Offline Ready",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontSize = 7.sp,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    color = if (isSelected) {
                                                        MaterialTheme.colorScheme.onPrimaryContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.primary
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                                repeat(4 - rowYears.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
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
                val btnText = when (formatIndex) {
                    0 -> "Start Full UTME Simulation"
                    1 -> "Start Custom Exam"
                    else -> "Start Practice Session"
                }

                Button(
                    onClick = {
                        if (isFullUtme) {
                            onStartExam(ExamMode.FULL_UTME, false, selectedSubjects, selectedExamYear)
                        } else {
                            onStartCustomExam(englishCount, otherCount, timeMinutes, selectedSubjects, isPractice, selectedExamYear)
                        }
                    },
                    enabled = !isLaunching,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("start_setup_session_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    if (isLaunching) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = if (selectedExamYear == "AUTO") {
                                "Preparing your exam..."
                            } else {
                                "Preparing $selectedExamYear questions..."
                            },
                            style = MaterialTheme.typography.titleMedium
                        )
                    } else {
                        Icon(imageVector = Icons.Default.PlayArrow, contentDescription = btnText)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = btnText,
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }

                if (selectedExamYear != "AUTO") {
                    val cached = hubState.offlineYearCounts[selectedExamYear] ?: 0
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (cached > 0) {
                            "Offline Ready • $cached questions cached on this device"
                        } else {
                            "Not cached yet — Auto-Mix will use all cached years"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (cached > 0) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
