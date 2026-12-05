package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.HighlightOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AnsweredGreen
import com.example.ui.theme.FlaggedAmber
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NaijaPrepThemeTokens
import com.example.ui.theme.WrongCrimson

@Composable
fun PracticeSummaryDialog(
    totalQuestions: Int,
    totalAnswered: Int,
    totalCorrect: Int,
    totalWrong: Int,
    totalSkipped: Int,
    elapsedSeconds: Int,
    onDismiss: () -> Unit,
    onFinishAndExit: () -> Unit
) {
    val semantic = NaijaPrepThemeTokens.semantic
    val formattedTime = formatCountdown(elapsedSeconds)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Practice Session Summary",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Great effort! Here is your performance summary for this practice session:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Time Elapsed Card
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.HourglassEmpty,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Elapsed Time",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = formattedTime,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // Correct
                SummaryMetricRow(
                    label = "Correct Answers",
                    countText = "$totalCorrect / $totalQuestions",
                    color = AnsweredGreen,
                    bgColor = semantic.answeredContainer,
                    icon = Icons.Default.CheckCircle
                )

                // Wrong
                SummaryMetricRow(
                    label = "Wrong Answers",
                    countText = "$totalWrong / $totalQuestions",
                    color = WrongCrimson,
                    bgColor = semantic.wrongContainer,
                    icon = Icons.Default.HighlightOff
                )

                // Skipped
                SummaryMetricRow(
                    label = "Skipped / Unanswered",
                    countText = "$totalSkipped / $totalQuestions",
                    color = FlaggedAmber,
                    bgColor = semantic.flaggedContainer,
                    icon = Icons.Default.Help
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onFinishAndExit()
                },
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Complete & Exit")
            }
        }
    )
}

@Composable
private fun SummaryMetricRow(
    label: String,
    countText: String,
    color: Color,
    bgColor: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium
                )
            }
            Text(
                text = countText,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = color
            )
        }
    }
}
