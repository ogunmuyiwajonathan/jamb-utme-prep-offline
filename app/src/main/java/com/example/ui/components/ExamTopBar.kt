package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ExamGreenOnPrimary
import com.example.ui.theme.FlaggedAmber
import com.example.ui.theme.NaijaPrepThemeTokens
import com.example.ui.theme.SlateInk
import com.example.ui.theme.TimerMonospaceStyle
import com.example.ui.theme.WrongCrimson

@Composable
fun ExamTopBar(
    title: String,
    remainingSeconds: Int,
    isSubmitted: Boolean,
    isPracticeMode: Boolean = false,
    elapsedSeconds: Int = 0,
    onBack: () -> Unit,
    onOpenCalculator: () -> Unit,
    onSubmitClick: () -> Unit
) {
    val isUrgent = !isPracticeMode && !isSubmitted && remainingSeconds <= 300
    val isWarning = !isPracticeMode && !isSubmitted && remainingSeconds in 301..600

    val semantic = NaijaPrepThemeTokens.semantic
    val timerBadgeColor by animateColorAsState(
        targetValue = when {
            // Neutral slate for the submitted state; dark brand green for the running timer
            // (heroEnd is dark in both themes, so white timer text keeps >= 5:1 contrast).
            isSubmitted -> SlateInk
            isUrgent -> WrongCrimson
            isWarning -> FlaggedAmber
            else -> semantic.heroEnd
        },
        label = "timerBadgeColor"
    )

    Surface(
        color = semantic.headerContainer,
        // The header container is dark green in both themes, so its content is always
        // the palette's white "on primary" token rather than the scheme-dependent onPrimary.
        contentColor = ExamGreenOnPrimary,
        shadowElevation = 4.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("exam_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Exit exam screen",
                        tint = ExamGreenOnPrimary
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = ExamGreenOnPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Timer Pill (Elapsed time for Practice Mode, Countdown for Exam Mode)
                Row(
                    modifier = Modifier
                        .background(timerBadgeColor, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("exam_timer_badge"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Timer,
                        contentDescription = "Exam timer",
                        tint = ExamGreenOnPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (isSubmitted) "DONE" else if (isPracticeMode) formatCountdown(elapsedSeconds) else formatCountdown(remainingSeconds),
                        style = TimerMonospaceStyle,
                        color = ExamGreenOnPrimary
                    )
                }

                // Popup Calculator Button
                IconButton(
                    onClick = onOpenCalculator,
                    modifier = Modifier.testTag("exam_calculator_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Calculate,
                        contentDescription = "Open UTME calculator",
                        tint = ExamGreenOnPrimary
                    )
                }

                if (!isSubmitted) {
                    Button(
                        onClick = onSubmitClick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = WrongCrimson,
                            contentColor = ExamGreenOnPrimary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("exam_submit_button")
                    ) {
                        Text(
                            text = if (isPracticeMode) "End Session" else "Submit",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

fun formatCountdown(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val h = safe / 3600
    val m = (safe % 3600) / 60
    val s = safe % 60
    return "%d:%02d:%02d".format(h, m, s)
}
