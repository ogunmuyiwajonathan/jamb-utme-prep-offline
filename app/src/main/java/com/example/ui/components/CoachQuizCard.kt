package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ai.CoachQuizQuestion
import com.example.data.ai.QUIZ_OPTION_LETTERS
import java.util.Locale

/**
 * Interactive multiple-choice quiz card rendered as an assistant message in the AI Coach.
 *
 * Styled only with MaterialTheme tokens; option state is communicated with icons, text
 * labels and semantics (never colour alone). Quiz answers are chat-only and are never
 * written to mistakes, streaks or performance stats.
 */
@Composable
fun CoachQuizCard(
    quiz: CoachQuizQuestion,
    selectedOption: String?,
    roundScoreLine: String?,
    isReplying: Boolean,
    onSelectOption: (String) -> Unit,
    onNextQuestion: () -> Unit,
    onExplainMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val picked = selectedOption?.trim()?.lowercase(Locale.US)
        ?.takeIf { it in QUIZ_OPTION_LETTERS }
    val answered = picked != null
    val correctLetter = quiz.correctOption.trim().lowercase(Locale.US)

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("coach_quiz_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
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
                    text = quiz.sourceLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "Topic: ${quiz.topic}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            SelectionContainer {
                Text(
                    text = quiz.questionText,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    lineHeight = 24.sp
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                QUIZ_OPTION_LETTERS.forEach { letter ->
                    QuizOptionRow(
                        letter = letter,
                        text = quiz.optionText(letter),
                        picked = picked,
                        correctLetter = correctLetter,
                        answered = answered,
                        onSelect = { onSelectOption(letter) }
                    )
                }
            }

            AnimatedVisibility(
                visible = answered,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Explanation",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            SelectionContainer {
                                Text(
                                    text = formatAiText(quiz.explanation),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    lineHeight = 21.sp
                                )
                            }
                        }
                    }

                    if (!roundScoreLine.isNullOrBlank()) {
                        Text(
                            text = roundScoreLine,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Button(
                        onClick = onNextQuestion,
                        enabled = !isReplying,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("coach_quiz_next")
                    ) {
                        Text("Next question", maxLines = 1)
                    }
                    TextButton(
                        onClick = onExplainMore,
                        enabled = !isReplying,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("coach_quiz_explain")
                    ) {
                        Text("Explain more", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuizOptionRow(
    letter: String,
    text: String,
    picked: String?,
    correctLetter: String,
    answered: Boolean,
    onSelect: () -> Unit
) {
    val upper = letter.uppercase(Locale.US)
    val isChosen = picked == letter
    val isCorrectOption = correctLetter == letter
    val showWrongChosen = answered && isChosen && !isCorrectOption
    val showCorrect = answered && isCorrectOption

    val containerColor = when {
        showWrongChosen -> MaterialTheme.colorScheme.errorContainer
        showCorrect -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val contentColor = when {
        showWrongChosen -> MaterialTheme.colorScheme.onErrorContainer
        showCorrect -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val borderColor = when {
        showWrongChosen -> MaterialTheme.colorScheme.error
        showCorrect -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val badgeContainer = when {
        showWrongChosen -> MaterialTheme.colorScheme.error
        showCorrect -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val badgeContent = when {
        showWrongChosen -> MaterialTheme.colorScheme.onError
        showCorrect -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    val stateLabel = when {
        showWrongChosen -> "Your answer — incorrect"
        showCorrect && isChosen -> "Your answer — correct"
        showCorrect -> "Correct answer"
        else -> null
    }
    val description = buildString {
        append("Option $upper: $text")
        if (stateLabel != null) append(". $stateLabel")
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("coach_quiz_option_$letter")
            .semantics(mergeDescendants = true) {
                role = Role.Button
                selected = isChosen
                contentDescription = description
                if (stateLabel != null) stateDescription = stateLabel
            }
            .clickable(enabled = !answered, role = Role.Button, onClick = onSelect)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = badgeContainer,
                contentColor = badgeContent,
                modifier = Modifier.size(28.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = upper,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor,
                    lineHeight = 20.sp
                )
                if (stateLabel != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor
                    )
                }
            }
            when {
                showCorrect -> Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp)
                )
                showWrongChosen -> Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
