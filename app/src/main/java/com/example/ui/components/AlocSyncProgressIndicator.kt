package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.NaijaPrepThemeTokens
import kotlin.math.roundToInt

/**
 * Calculates total ALOC sync percentage strictly as (successfullyFetched / totalExpected) * 100.
 */
fun calculateAlocSyncProgressPercent(
    successfullyFetched: Int,
    totalExpected: Int
): Float {
    if (totalExpected <= 0) return 0f
    return ((successfullyFetched.toFloat() / totalExpected.toFloat()) * 100f).coerceIn(0f, 100f)
}

@Composable
fun AlocSyncProgressIndicator(
    successfullyFetched: Int,
    totalExpected: Int,
    isKeySwapResumed: Boolean = false,
    resumingFromStatus: String = "",
    activeStatusText: String = "",
    isPaused: Boolean = false,
    savedQuestionsInRoom: Int = 0,
    recentlySavedQuestions: Int = 0,
    modifier: Modifier = Modifier
) {
    val semantic = NaijaPrepThemeTokens.semantic
    val safeExpected = totalExpected.coerceAtLeast(1)
    val safeFetched = successfullyFetched.coerceIn(0, safeExpected)
    val rawPercent = calculateAlocSyncProgressPercent(safeFetched, safeExpected)
    val targetFraction = (rawPercent / 100f).coerceIn(0f, 1f)

    // Smooth tweened filling transition whenever progress advances
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(
            durationMillis = 600,
            easing = FastOutSlowInEasing
        ),
        label = "alocSyncSmoothFillFraction"
    )
    val displayPercent by animateIntAsState(
        targetValue = rawPercent.roundToInt(),
        animationSpec = tween(
            durationMillis = 450,
            easing = FastOutSlowInEasing
        ),
        label = "alocSyncAnimatedPercent"
    )

    // Trigger a smooth highlight sweep across the filled bar whenever Room saves new ALOC questions
    var lastObservedRoomCount by remember { mutableIntStateOf(savedQuestionsInRoom) }
    val fillSweepProgress = remember { Animatable(0f) }
    LaunchedEffect(savedQuestionsInRoom, recentlySavedQuestions) {
        if (savedQuestionsInRoom > lastObservedRoomCount || recentlySavedQuestions > 0) {
            fillSweepProgress.snapTo(0f)
            fillSweepProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing)
            )
        }
        lastObservedRoomCount = savedQuestionsInRoom
    }

    val targetIndicatorColor = when {
        rawPercent >= 100f -> semantic.answeredContent
        isPaused -> semantic.flaggedContent
        else -> MaterialTheme.colorScheme.primary
    }
    val targetTrackColor = when {
        rawPercent >= 100f -> semantic.answeredContainer
        isPaused -> semantic.flaggedContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val indicatorColor by animateColorAsState(
        targetValue = targetIndicatorColor,
        animationSpec = tween(durationMillis = 350),
        label = "alocSyncIndicatorColor"
    )
    val trackColor by animateColorAsState(
        targetValue = targetTrackColor,
        animationSpec = tween(durationMillis = 350),
        label = "alocSyncTrackColor"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("aloc_sync_progress_card"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(
            width = 1.dp,
            color = if (isKeySwapResumed) semantic.flaggedContent.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Total ALOC Sync Progress",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedVisibility(
                        visible = recentlySavedQuestions > 0,
                        enter = fadeIn(tween(220)),
                        exit = fadeOut(tween(220))
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = semantic.answeredContainer
                        ) {
                            Text(
                                text = "+$recentlySavedQuestions in Room",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = semantic.answeredContent,
                                modifier = Modifier
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                                    .testTag("aloc_room_saved_badge")
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = trackColor
                    ) {
                        Text(
                            text = "$displayPercent% ($safeFetched/$safeExpected)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = indicatorColor,
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                .testTag("aloc_sync_progress_percent")
                        )
                    }
                }
            }

            AnimatedVisibility(visible = isKeySwapResumed && resumingFromStatus.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = semantic.flaggedContainer,
                    border = BorderStroke(1.dp, semantic.flaggedContent.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("aloc_resuming_from_label")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = "Key swap resume indicator",
                            tint = semantic.flaggedContent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Key swapped — Resuming from $resumingFromStatus",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = semantic.flaggedContent
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
            ) {
                LinearProgressIndicator(
                    progress = { animatedFraction },
                    color = indicatorColor,
                    trackColor = trackColor,
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .testTag("aloc_sync_linear_progress")
                        .semantics {
                            contentDescription = "Total ALOC sync progress $displayPercent percent, $safeFetched of $safeExpected batches, $savedQuestionsInRoom ALOC questions in Room"
                        }
                )

                val sweep = fillSweepProgress.value
                if (animatedFraction > 0f && sweep > 0f && sweep < 1f) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                    ) {
                        val filledWidth = (size.width * animatedFraction).coerceAtLeast(1f)
                        val bandWidth = (filledWidth * 0.35f).coerceAtLeast(18f)
                        val startX = (filledWidth + bandWidth) * sweep - bandWidth
                        val alpha = (1f - sweep) * 0.45f
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = alpha),
                                    Color.Transparent
                                ),
                                startX = startX,
                                endX = startX + bandWidth
                            ),
                            topLeft = Offset.Zero,
                            size = Size(width = filledWidth, height = size.height),
                            cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                        )
                    }
                }
            }

            if (activeStatusText.isNotBlank() || savedQuestionsInRoom > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (activeStatusText.isNotBlank()) {
                        Text(
                            text = activeStatusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (savedQuestionsInRoom > 0) {
                        Text(
                            text = "$savedQuestionsInRoom ALOC in Room",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
