package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import com.example.R
import com.example.data.local.QuestionEntity
import com.example.data.model.JambSubject
import com.example.data.model.JambTopicTaxonomy
import com.example.data.model.UiState
import com.example.ui.components.AiNoticeBanner
import com.example.ui.components.ExamTopBar
import com.example.ui.components.MissingDiagramFallbackCard
import com.example.ui.components.PopupCalculatorSheet
import com.example.ui.components.PracticeSummaryDialog
import com.example.ui.components.QuestionNavigationGrid
import com.example.ui.components.formatAiText
import com.example.ui.components.formatQuestionHtml
import com.example.ui.components.isVisualQuestion
import com.example.ui.components.resolveImageUrl
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NaijaPrepThemeTokens
import com.example.ui.viewmodel.ExamScreenState
import com.example.ui.viewmodel.ExamViewModel

@Composable
fun CbtExamScreen(
    viewModel: ExamViewModel,
    onExitExam: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val aiNotice by viewModel.aiTutorNotice.collectAsStateWithLifecycle()
    val focusRequester = remember { FocusRequester() }
    var zoomImage by remember { mutableStateOf<String?>(null) }
    var showPassage by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    BackHandler {
        viewModel.finishAndExit(discardSession = false)
        onExitExam()
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.A -> { viewModel.pickOption("a"); true }
                    Key.B -> { viewModel.pickOption("b"); true }
                    Key.C -> { viewModel.pickOption("c"); true }
                    Key.D -> { viewModel.pickOption("d"); true }
                    Key.N, Key.DirectionRight -> { viewModel.nextQuestion(); true }
                    Key.P, Key.DirectionLeft -> { viewModel.previousQuestion(); true }
                    Key.F, Key.R -> { viewModel.toggleFlagCurrent(); true }
                    else -> false
                }
            },
        topBar = {
            ExamTopBar(
                title = state.title,
                remainingSeconds = state.remainingSeconds,
                isSubmitted = state.isSubmitted,
                isPracticeMode = state.isPracticeMode,
                elapsedSeconds = state.elapsedSeconds,
                onBack = {
                    viewModel.finishAndExit(discardSession = false)
                    onExitExam()
                },
                onOpenCalculator = { viewModel.setCalculatorVisible(true) },
                onSubmitClick = { viewModel.setSubmitDialogVisible(true) }
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        if (!state.loadError.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = state.loadError.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Button(onClick = onExitExam) {
                        Text("Return to Practice Hub")
                    }
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
        ) {
            state.drillNotice?.takeIf { it.isNotBlank() }?.let { notice ->
                DrillFallbackNoticeBanner(notice = notice)
            }

            if (!state.isSubmitted) {
                PomodoroFocusStrip(
                    enabled = state.pomodoroEnabled,
                    continuousSeconds = state.pomodoroContinuousSeconds,
                    onToggle = viewModel::togglePomodoroMode
                )
            }

            // 4-Subject Tab Switcher
            if (state.subjects.isNotEmpty()) {
                val activeTabIndex = state.subjects.indexOf(state.activeSubject).coerceAtLeast(0)
                ScrollableTabRow(
                    selectedTabIndex = activeTabIndex,
                    edgePadding = 12.dp,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary
                ) {
                    state.subjects.forEachIndexed { idx, slug ->
                        val sub = JambSubject.fromSlug(slug)
                        val list = state.questionsBySubject[slug].orEmpty()
                        val answeredInSub = list.count { !state.answers[it.id].isNullOrBlank() }
                        Tab(
                            selected = idx == activeTabIndex,
                            onClick = { viewModel.selectSubject(slug) },
                            modifier = Modifier.testTag("exam_subject_tab_$slug"),
                            text = {
                                Text(
                                    text = "${sub.shortCode} ($answeredInSub/${list.size})",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (idx == activeTabIndex) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        )
                    }
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isWide = maxWidth >= 780.dp
                if (isWide) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(2.2f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            ExamMainContent(
                                state = state,
                                aiNotice = aiNotice,
                                onPickOption = viewModel::pickOption,
                                onToggleFlag = viewModel::toggleFlagCurrent,
                                onToggleBookmark = viewModel::toggleBookmark,
                                onZoomImage = { zoomImage = it },
                                onOpenPassage = { showPassage = true },
                                onPrevious = viewModel::previousQuestion,
                                onNext = viewModel::nextQuestion,
                                onExplainAi = viewModel::explainWithAi,
                                onSubmitClick = { viewModel.setSubmitDialogVisible(true) },
                                onDoneReview = {
                                    viewModel.finishAndExit(discardSession = true)
                                    onExitExam()
                                }
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                        ) {
                            QuestionNavigationGrid(
                                questions = state.activeQuestions,
                                currentIndex = state.currentIndex,
                                answers = state.answers,
                                flaggedIds = state.flaggedIds,
                                isSubmitted = state.isSubmitted,
                                isPracticeMode = state.isPracticeMode,
                                onSelectIndex = viewModel::jumpToQuestion
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 760.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            ExamMainContent(
                                state = state,
                                aiNotice = aiNotice,
                                onPickOption = viewModel::pickOption,
                                onToggleFlag = viewModel::toggleFlagCurrent,
                                onToggleBookmark = viewModel::toggleBookmark,
                                onZoomImage = { zoomImage = it },
                                onOpenPassage = { showPassage = true },
                                onPrevious = viewModel::previousQuestion,
                                onNext = viewModel::nextQuestion,
                                onExplainAi = viewModel::explainWithAi,
                                onSubmitClick = { viewModel.setSubmitDialogVisible(true) },
                                onDoneReview = {
                                    viewModel.finishAndExit(discardSession = true)
                                    onExitExam()
                                }
                            )
                            QuestionNavigationGrid(
                                questions = state.activeQuestions,
                                currentIndex = state.currentIndex,
                                answers = state.answers,
                                flaggedIds = state.flaggedIds,
                                isSubmitted = state.isSubmitted,
                                isPracticeMode = state.isPracticeMode,
                                onSelectIndex = viewModel::jumpToQuestion
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.showCalculator) {
        PopupCalculatorSheet(onDismiss = { viewModel.setCalculatorVisible(false) })
    }

    if (state.showPracticeSummaryDialog) {
        val unanswered = (state.totalQuestionsCount - state.totalAnsweredCount).coerceAtLeast(0)
        val wrong = (state.totalAnsweredCount - state.totalCorrectCount).coerceAtLeast(0)
        PracticeSummaryDialog(
            totalQuestions = state.totalQuestionsCount,
            totalAnswered = state.totalAnsweredCount,
            totalCorrect = state.totalCorrectCount,
            totalWrong = wrong,
            totalSkipped = unanswered,
            elapsedSeconds = state.elapsedSeconds,
            onDismiss = { viewModel.setPracticeSummaryVisible(false) },
            onFinishAndExit = {
                viewModel.finishAndExit(discardSession = false)
                onExitExam()
            }
        )
    }

    val semantic = NaijaPrepThemeTokens.semantic

    if (state.showSubmitDialog) {
        val unanswered = (state.totalQuestionsCount - state.totalAnsweredCount).coerceAtLeast(0)
        val flagged = state.flaggedIds.size
        val submitError = state.submitError
        AlertDialog(
            onDismissRequest = {
                if (!state.isSubmitting) viewModel.setSubmitDialogVisible(false)
            },
            title = { Text(stringResource(R.string.exam_submit_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Answered: ${state.totalAnsweredCount} / ${state.totalQuestionsCount}")
                    Text("Unanswered: $unanswered")
                    Text("Flagged for review: $flagged")
                    Spacer(modifier = Modifier.height(4.dp))
                    if (state.isSubmitting) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("Submitting your answers and calculating your score…")
                        }
                    } else if (submitError != null) {
                        Text(
                            text = submitError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = "Tap Submit Now to try again.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = "Wrong or skipped questions will automatically be saved to your offline Mistake Bank.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.submitExamNow() },
                    enabled = !state.isSubmitting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_submit_exam_button")
                ) {
                    if (state.isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onError
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Submitting…")
                    } else {
                        Text("Submit Now")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.setSubmitDialogVisible(false) },
                    enabled = !state.isSubmitting
                ) {
                    Text("Keep Practicing")
                }
            }
        )
    }

    if (state.showPomodoroBreakPrompt) {
        AlertDialog(
            onDismissRequest = { viewModel.skipPomodoroBreak() },
            modifier = Modifier.testTag("pomodoro_break_prompt_dialog"),
            icon = {
                Icon(
                    imageVector = Icons.Default.LocalCafe,
                    contentDescription = "Pomodoro break reminder",
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text("Time for a 5-Minute Break!") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "You have completed 30 minutes of continuous UTME practice.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Taking a 5-minute rest improves recall and prevents exam fatigue. Your exam countdown will pause during the break.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.startPomodoroBreak() },
                    modifier = Modifier.testTag("pomodoro_start_break_button")
                ) {
                    Text("Take 5-Min Break")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.skipPomodoroBreak() },
                    modifier = Modifier.testTag("pomodoro_skip_break_button")
                ) {
                    Text("Skip Break")
                }
            }
        )
    }

    if (state.isOnPomodoroBreak) {
        val breakFinished = state.pomodoroBreakRemainingSeconds <= 0
        AlertDialog(
            onDismissRequest = {},
            modifier = Modifier.testTag("pomodoro_break_dialog"),
            icon = {
                Icon(
                    imageVector = Icons.Default.LocalCafe,
                    contentDescription = "Pomodoro break timer",
                    tint = semantic.answeredContent
                )
            },
            title = {
                Text(if (breakFinished) "Break Complete!" else "5-Minute Pomodoro Break")
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = semantic.answeredContainer,
                        border = BorderStroke(1.dp, semantic.answeredContent.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = formatMinSec(state.pomodoroBreakRemainingSeconds),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.headlineMedium,
                            color = semantic.answeredContent,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
                        )
                    }
                    Text(
                        text = if (breakFinished) {
                            "Your 5-minute recharge is up. Tap Resume Practice when you're ready."
                        } else {
                            "Exam countdown is paused. Rest your eyes, stretch, and hydrate."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.resumeFromPomodoroBreak() },
                    modifier = Modifier.testTag("pomodoro_resume_early_button")
                ) {
                    Text(if (breakFinished) "Resume Practice" else "Resume Early")
                }
            }
        )
    }
    zoomImage?.let { url ->
        com.example.ui.components.ZoomableDiagramDialog(
            imageUrl = url,
            onDismiss = { zoomImage = null }
        )
    }
    if (showPassage) {
        val passageText = state.currentQuestion?.section.orEmpty()
        com.example.ui.components.PassageSheet(
            passageHtml = passageText,
            onDismiss = { showPassage = false }
        )
    }
}

@Composable
private fun PomodoroFocusStrip(
    enabled: Boolean,
    continuousSeconds: Int,
    onToggle: (Boolean) -> Unit
) {
    val progress = (continuousSeconds.toFloat() / ExamViewModel.POMODORO_WORK_SECONDS.toFloat())
        .coerceIn(0f, 1f)

    Surface(
        color = if (enabled) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.SelfImprovement,
                        contentDescription = "Pomodoro Focus Mode",
                        tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Pomodoro Focus Mode",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (enabled) {
                                "${formatMinSec(continuousSeconds)} / 30:00 continuous focus"
                            } else {
                                "Off • Reminds you for a 5m break every 30m"
                            },
                            fontFamily = if (enabled) JetBrainsMonoFontFamily else MaterialTheme.typography.bodySmall.fontFamily,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Switch(
                    checked = enabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier.testTag("pomodoro_focus_toggle")
                )
            }

            if (enabled) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }
    }
}

private fun formatMinSec(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return "%02d:%02d".format(mins, secs)
}

/** Banner for drills whose questions are offline samples or a live-AI fallback. */
@Composable
private fun DrillFallbackNoticeBanner(notice: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("exam_drill_notice")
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

@Composable
private fun ExamMainContent(
    state: ExamScreenState,
    aiNotice: String,
    onPickOption: (String) -> Unit,
    onToggleFlag: () -> Unit,
    onToggleBookmark: (QuestionEntity) -> Unit = {},
    onZoomImage: (String) -> Unit = {},
    onOpenPassage: () -> Unit = {},
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onExplainAi: (QuestionEntity, String) -> Unit,
    onSubmitClick: () -> Unit,
    onDoneReview: () -> Unit
) {
    if (state.isSubmitted) {
        PostExamScoreBanner(state = state, onDoneReview = onDoneReview)
    }

    val q = state.currentQuestion
    if (q == null) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Text(
                text = "No questions available in this subject yet. Check your subjects in Settings.",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(20.dp)
            )
        }
        return
    }

    val semantic = NaijaPrepThemeTokens.semantic
    val picked = state.answers[q.id]
    val isFlagged = state.flaggedIds.contains(q.id)

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Question Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Question ${state.currentIndex + 1} of ${state.activeQuestions.size}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${JambSubject.fromSlug(q.subject).displayName} • ${q.year}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (!state.isSubmitted) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val isBookmarked = state.bookmarkedIds.contains(q.id)
                        Surface(
                            onClick = { onToggleBookmark(q) },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.testTag("bookmark_question_button")
                        ) {
                            Text(
                                text = if (isBookmarked) "★ Saved" else "☆ Save",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                        Surface(
                            onClick = onToggleFlag,
                            shape = RoundedCornerShape(10.dp),
                            color = if (isFlagged) semantic.flaggedContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                1.dp,
                                if (isFlagged) semantic.flaggedContent.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier.testTag("flag_question_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (isFlagged) Icons.Filled.Flag else Icons.Outlined.Flag,
                                    contentDescription = "Flag question for review",
                                    tint = if (isFlagged) semantic.flaggedContent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (isFlagged) "Flagged" else "Flag",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isFlagged) semantic.flaggedContent else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            val sectionText = q.section.trim()
            val isPassage = sectionText.isNotBlank() && (sectionText.length > 220 || sectionText.contains("\n\n"))

            if (isPassage) {
                Surface(
                    onClick = onOpenPassage,
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.testTag("read_passage_button")
                ) {
                    Text(
                        text = "Read passage  ›",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            // Exact JAMB year from ALOC metadata, shown on every source-backed card.
            if (q.year.isNotBlank() && q.source.equals("ALOC", ignoreCase = true)) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "JAMB ${q.year}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            val displayTopic = if (q.topic.isBlank() || q.topic == JambTopicTaxonomy.GENERAL_TOPIC || q.topic.startsWith("Past Question")) {
                JambTopicTaxonomy.classify(q.subject, q.questionHtml, q.section)
            } else {
                q.topic
            }

            if (displayTopic.isNotBlank() && displayTopic != JambTopicTaxonomy.GENERAL_TOPIC) {
                Text(
                    text = "Topic: $displayTopic",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Short exam instruction (e.g. "choose the word(s) that best fill the gap"), displayed inline right above question prompt.
            if (sectionText.isNotBlank() && !isPassage) {
                Text(
                    text = formatQuestionHtml(sectionText),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontStyle = FontStyle.Italic
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Question Body — generous type scale for long study sessions.
            Text(
                text = formatQuestionHtml(q.questionHtml),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 18.sp,
                    lineHeight = 29.sp
                ),
                color = MaterialTheme.colorScheme.onSurface
            )

            // Optional ALOC Diagram Image & Fallback
            var imageError by remember(q.id) { mutableStateOf(false) }
            val resolvedUrl = resolveImageUrl(q.imageUrl)
            val hasVisualKeywords = isVisualQuestion(q.questionHtml, q.section)

            if (!resolvedUrl.isNullOrBlank() && !imageError) {
                AsyncImage(
                    model = resolvedUrl,
                    contentDescription = "Question diagram (tap to zoom)",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clickable { onZoomImage(resolvedUrl) },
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
                        onExplainAi(
                            q,
                            "This JAMB question refers to a missing diagram. Please explain the underlying concept and step-by-step solution based on the options provided."
                        )
                    }
                )
            }

            // Options A-D
            val options = listOf("a" to q.optionA, "b" to q.optionB, "c" to q.optionC, "d" to q.optionD)
            // Options A-D
            options.forEach { (letter, text) ->
                val isPicked = picked?.equals(letter, ignoreCase = true) == true
                val isCorrectOption = q.correctOption.equals(letter, ignoreCase = true)
                val showFeedback = state.isSubmitted || (state.isPracticeMode && picked != null)

                val containerColor: Color
                val borderColor: Color
                val badgeColor: Color
                val badgeTextColor: Color

                if (showFeedback) {
                    when {
                        isCorrectOption -> {
                            containerColor = semantic.answeredContainer
                            borderColor = semantic.answeredContent
                            badgeColor = semantic.answeredContent
                            badgeTextColor = if (semantic.isDark) Color(0xFF052E16) else Color.White
                        }
                        isPicked && !isCorrectOption -> {
                            containerColor = semantic.wrongContainer
                            borderColor = semantic.wrongContent
                            badgeColor = semantic.wrongContent
                            badgeTextColor = if (semantic.isDark) Color(0xFF450A0A) else Color.White
                        }
                        else -> {
                            containerColor = MaterialTheme.colorScheme.surface
                            borderColor = MaterialTheme.colorScheme.outline
                            badgeColor = MaterialTheme.colorScheme.surfaceVariant
                            badgeTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    }
                } else {
                    if (isPicked) {
                        containerColor = semantic.selectedOptionContainer
                        borderColor = semantic.selectedOptionBorder
                        badgeColor = semantic.selectedOptionBorder
                        badgeTextColor = if (semantic.isDark) Color(0xFF0B1F40) else Color.White
                    } else {
                        containerColor = MaterialTheme.colorScheme.surface
                        borderColor = MaterialTheme.colorScheme.outline
                        badgeColor = MaterialTheme.colorScheme.surfaceVariant
                        badgeTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    }
                }

                Surface(
                    onClick = {
                        val isLockedInPractice = state.isPracticeMode && picked != null
                        if (!state.isSubmitted && !isLockedInPractice) {
                            onPickOption(letter)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("option_$letter"),
                    shape = RoundedCornerShape(14.dp),
                    color = containerColor,
                    border = BorderStroke(if (isPicked || (showFeedback && isCorrectOption)) 2.dp else 1.dp, borderColor)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Surface(
                            modifier = Modifier.size(32.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = badgeColor
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = letter.uppercase(),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = badgeTextColor
                                )
                            }
                        }
                        Text(
                            text = formatQuestionHtml(text),
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 17.sp,
                                lineHeight = 27.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 1. Separate full-width AI button row (if submitted OR in Practice Mode after answering)
            val showAiButton = state.isSubmitted || (state.isPracticeMode && picked != null)
            if (showAiButton) {
                FilledTonalButton(
                    onClick = { onExplainAi(q, "FULL") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("explain_ai_button"),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = "Explain with AI",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Step-by-Step AI Solution", style = MaterialTheme.typography.labelLarge)
                }

                if (!picked.equals(q.correctOption, ignoreCase = true)) {
                    OutlinedButton(
                        onClick = { onExplainAi(q, "WRONG_OPTION") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .testTag("explain_wrong_option_button")
                    ) {
                        Text(
                            text = "Explain Why Option ${picked?.uppercase().orEmpty()} Is Wrong",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                OutlinedButton(
                    onClick = { onExplainAi(q, "SIMILAR") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("similar_question_button")
                ) {
                    Text("Give Me a Similar Question", style = MaterialTheme.typography.labelMedium)
                }
            }

            // 2. Previous & Next row ALWAYS side-by-side with equal weight(1f)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onPrevious,
                    enabled = state.currentIndex > 0,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("prev_question_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Previous question",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Previous", style = MaterialTheme.typography.labelLarge)
                }

                val isLastQuestion = state.currentIndex == state.activeQuestions.lastIndex
                Button(
                    onClick = if (isLastQuestion) onSubmitClick else onNext,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("next_question_button")
                ) {
                    Text(
                        text = if (isLastQuestion) "Finish" else "Next",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = if (isLastQuestion) Icons.Default.CheckCircle else Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = if (isLastQuestion) "Finish session" else "Next question",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (!state.isSubmitted) {
                Text(
                    text = "Keyboard shortcuts: A / B / C / D pick option • N next • P previous • F flag",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Offline Explanation & AI Tutor Panel.
            // Offline explanation is always shown first (no internet, no AI tokens).
            // AI breakdown only appears after the student taps an AI button.
            val aiState = state.aiTutorStates[q.id]
            val showOfflineAnswerHelp =
                state.isSubmitted || (state.isPracticeMode && picked != null) || aiState != null
            if (showOfflineAnswerHelp) {
                val pickedIsCorrect = picked?.equals(q.correctOption, ignoreCase = true) == true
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
                            text = if (picked == null) {
                                "Why ${q.correctOption.uppercase()} is the correct answer"
                            } else if (pickedIsCorrect) {
                                "Correct! Why your answer is right"
                            } else {
                                "Why your answer (${picked.uppercase()}) is wrong"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = buildString {
                                append("Correct answer: ${q.correctOption.uppercase()}")
                                if (picked != null && !pickedIsCorrect) {
                                    append(" · Your answer: ${picked.uppercase()}")
                                } else if (picked == null) {
                                    append(" · You skipped this question")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (q.baseExplanation.isNotBlank()) {
                            Text(
                                text = formatQuestionHtml(q.baseExplanation),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        } else {
                            Text(
                                text = "No built-in explanation for this question. Tap an AI button below if you want a live explanation (needs internet).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (aiState != null) {
                    AiNoticeBanner(notice = aiNotice)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "AI Tutor Breakdown",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            when (aiState) {
                                UiState.Idle -> Unit
                                UiState.Loading -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Text("Preparing explanation...", style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                                is UiState.Streaming -> {
                                    Text(
                                        text = formatAiText(aiState.partialText),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                is UiState.Success -> {
                                    Text(
                                        text = formatAiText(aiState.data),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                is UiState.Error -> {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = aiState.message,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                        OutlinedButton(
                                            onClick = { onExplainAi(q, "FULL") },
                                            modifier = Modifier.testTag("explain_ai_retry_button")
                                        ) {
                                            Text("Try Again")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PostExamScoreBanner(
    state: ExamScreenState,
    onDoneReview: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Exam submitted",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "UTME Score: ${state.utmeScaledScore} / 400",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "${state.totalCorrectCount} of ${state.totalQuestionsCount} correct",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                Button(
                    onClick = onDoneReview,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("finish_review_button")
                ) {
                    Text("Done")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.scoreSummaries.forEach { summary ->
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier.padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = JambSubject.fromSlug(summary.subjectSlug).shortCode,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "${summary.correct}/${summary.total}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }

            // Personal target comparison.
            val gapToTarget = state.targetJambScore - state.utmeScaledScore
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (gapToTarget <= 0) {
                            "🎉 Goal reached! ${state.utmeScaledScore} / ${state.targetJambScore} target"
                        } else {
                            "$gapToTarget points away from your ${state.targetJambScore} goal"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (gapToTarget > 0) {
                        val weakest = state.scoreSummaries.minByOrNull { it.scaledOver100 }
                        Text(
                            text = if (weakest != null) {
                                "Focus next: ${JambSubject.fromSlug(weakest.subjectSlug).displayName} (${weakest.scaledOver100}/100)"
                            } else {
                                "Review your weakest topics in the Mistake Bank."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Admission cut-off readiness benchmark.
            val cutoffBand = when {
                state.utmeScaledScore >= 280 ->
                    "280+ • Medicine, Pharmacy & top Federal merit cut-offs"
                state.utmeScaledScore >= 250 ->
                    "250–279 • Competitive Science & Engineering courses"
                state.utmeScaledScore >= 200 ->
                    "200–249 • State & Federal general courses"
                state.utmeScaledScore >= 160 ->
                    "160–199 • Polytechnics & Colleges"
                else ->
                    "Below 160 • Retake and rebuild your weak topics first"
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Admission Cut-Off Readiness",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = cutoffBand,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "Based on your ${state.utmeScaledScore}/400 score. Benchmarks are indicative; check each school's current cut-off.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}
