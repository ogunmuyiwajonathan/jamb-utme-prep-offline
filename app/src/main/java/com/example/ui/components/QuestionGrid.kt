package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.QuestionEntity
import com.example.ui.theme.AnsweredGreen
import com.example.ui.theme.FlaggedAmber
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NaijaPrepThemeTokens
import com.example.ui.theme.WrongCrimson

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuestionNavigationGrid(
    questions: List<QuestionEntity>,
    currentIndex: Int,
    answers: Map<String, String>,
    flaggedIds: Set<String>,
    isSubmitted: Boolean,
    isPracticeMode: Boolean = false,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Question Grid (${questions.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GridLegendItem(color = AnsweredGreen, label = "Answered")
                    GridLegendItem(color = FlaggedAmber, label = "Flagged")
                    GridLegendItem(color = MaterialTheme.colorScheme.surface, label = "Unanswered", hasBorder = true)
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                questions.forEachIndexed { index, q ->
                    val picked = answers[q.id]
                    val isAnswered = !picked.isNullOrBlank()
                    val isFlagged = flaggedIds.contains(q.id)
                    val isCurrent = index == currentIndex
                    val isRight = picked?.equals(q.correctOption, ignoreCase = true) == true

                    val bgColor: Color
                    val textColor: Color
                    val borderColor: Color

                    if (isSubmitted || (isPracticeMode && isAnswered)) {
                        when {
                            isRight -> {
                                bgColor = AnsweredGreen
                                textColor = Color.White
                                borderColor = if (isCurrent) MaterialTheme.colorScheme.onSurface else AnsweredGreen
                            }
                            isAnswered -> {
                                bgColor = WrongCrimson
                                textColor = Color.White
                                borderColor = if (isCurrent) MaterialTheme.colorScheme.onSurface else WrongCrimson
                            }
                            else -> {
                                bgColor = MaterialTheme.colorScheme.surface
                                textColor = MaterialTheme.colorScheme.onSurface
                                borderColor = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            }
                        }
                    } else {
                        val semantic = NaijaPrepThemeTokens.semantic
                        when {
                            isFlagged -> {
                                bgColor = semantic.flaggedContainer
                                textColor = semantic.flaggedContent
                                borderColor = if (isCurrent) MaterialTheme.colorScheme.onSurface else FlaggedAmber
                            }
                            isAnswered -> {
                                bgColor = AnsweredGreen
                                textColor = Color.White
                                borderColor = if (isCurrent) MaterialTheme.colorScheme.onSurface else AnsweredGreen
                            }
                            else -> {
                                bgColor = MaterialTheme.colorScheme.surface
                                textColor = MaterialTheme.colorScheme.onSurface
                                borderColor = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            }
                        }
                    }

                    Surface(
                        onClick = { onSelectIndex(index) },
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("grid_q_${index + 1}"),
                        shape = RoundedCornerShape(10.dp),
                        color = bgColor,
                        border = BorderStroke(if (isCurrent) 2.5.dp else 1.dp, borderColor)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "${index + 1}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                style = MaterialTheme.typography.labelMedium,
                                color = textColor
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}

@Composable
private fun GridLegendItem(
    color: Color,
    label: String,
    hasBorder: Boolean = false
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(color, RoundedCornerShape(3.dp))
                .let {
                    if (hasBorder) {
                        it.background(color, RoundedCornerShape(3.dp))
                    } else it
                }
        ) {
            if (hasBorder) {
                Surface(
                    modifier = Modifier.size(10.dp),
                    shape = RoundedCornerShape(3.dp),
                    color = color,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {}
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            softWrap = false,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
