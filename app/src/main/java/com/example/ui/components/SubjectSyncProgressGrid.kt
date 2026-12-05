package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.SubjectCountTuple
import com.example.data.model.AlocSyncCheckpoint
import com.example.data.model.JambSubject
import com.example.data.model.SubjectAlocSyncState
import com.example.data.model.SubjectSyncStatus
import com.example.data.remote.AlocSyllabusPolicy
import com.example.ui.theme.NaijaPrepThemeTokens
import com.example.ui.viewmodel.AlocDownloadState
import kotlin.math.roundToInt

/**
 * Derives baseline 4-subject ALOC sync states from persisted checkpoint and Room counts,
 * overlaid with any live/completed states emitted by the ALOC download service.
 */
fun resolveSubjectSyncStates(
    selectedSubjects: List<String>,
    checkpoint: AlocSyncCheckpoint,
    subjectCounts: Map<String, SubjectCountTuple>,
    downloadState: AlocDownloadState,
    referenceYear: Int = AlocSyllabusPolicy.currentYear()
): List<SubjectAlocSyncState> {
    val activeOverrides: Map<String, SubjectAlocSyncState> = when (downloadState) {
        is AlocDownloadState.Downloading -> downloadState.subjectStates
        is AlocDownloadState.Success -> downloadState.report.subjectStates
        is AlocDownloadState.Error -> downloadState.subjectStates
        AlocDownloadState.Idle -> emptyMap()
    }

    val years = AlocSyllabusPolicy.rollingYearsDescending(referenceYear)
    val totalYears = years.size.coerceAtLeast(1)
    val minYear = AlocSyllabusPolicy.minAllowedYear(referenceYear)
    val sameWindow = checkpoint.windowMinYear == minYear
    val fullWindowSynced = sameWindow &&
        checkpoint.totalExpectedCount > 0 &&
        checkpoint.successfullyFetchedCount >= checkpoint.totalExpectedCount &&
        !checkpoint.isPausedMidCycle

    return selectedSubjects.take(4).mapIndexed { index, slug ->
        val override = activeOverrides[slug]
        if (override != null) {
            override
        } else {
            val cachedAloc = subjectCounts[slug]?.alocCount ?: 0
            when {
                fullWindowSynced -> SubjectAlocSyncState(
                    subjectSlug = slug,
                    status = SubjectSyncStatus.SYNCED,
                    completedBatches = totalYears,
                    totalBatches = totalYears
                )
                sameWindow && checkpoint.isPausedMidCycle -> when {
                    index < checkpoint.subjectIndex -> SubjectAlocSyncState(
                        subjectSlug = slug,
                        status = SubjectSyncStatus.SYNCED,
                        completedBatches = (checkpoint.roundStartYearIndex + AlocSyllabusPolicy.DEFAULT_CALLS_PER_SUBJECT)
                            .coerceIn(0, totalYears),
                        totalBatches = totalYears
                    )
                    index == checkpoint.subjectIndex -> SubjectAlocSyncState(
                        subjectSlug = slug,
                        status = SubjectSyncStatus.PAUSED,
                        completedBatches = checkpoint.yearIndex.coerceIn(0, totalYears),
                        totalBatches = totalYears,
                        currentYearLabel = years.getOrNull(checkpoint.yearIndex)?.toString().orEmpty(),
                        errorMessage = checkpoint.pausedReason
                    )
                    else -> SubjectAlocSyncState(
                        subjectSlug = slug,
                        status = SubjectSyncStatus.QUEUED,
                        completedBatches = checkpoint.roundStartYearIndex.coerceIn(0, totalYears),
                        totalBatches = totalYears
                    )
                }
                sameWindow && checkpoint.roundStartYearIndex > 0 -> SubjectAlocSyncState(
                    subjectSlug = slug,
                    status = SubjectSyncStatus.SYNCED,
                    completedBatches = checkpoint.roundStartYearIndex.coerceIn(0, totalYears),
                    totalBatches = totalYears
                )
                cachedAloc > 0 -> SubjectAlocSyncState(
                    subjectSlug = slug,
                    status = SubjectSyncStatus.SYNCED,
                    completedBatches = 1,
                    totalBatches = totalYears
                )
                else -> SubjectAlocSyncState(
                    subjectSlug = slug,
                    status = SubjectSyncStatus.IDLE,
                    completedBatches = 0,
                    totalBatches = totalYears
                )
            }
        }
    }
}

@Composable
fun SubjectSyncProgressGrid(
    subjectStates: List<SubjectAlocSyncState>,
    subjectCounts: Map<String, SubjectCountTuple>,
    modifier: Modifier = Modifier
) {
    val semantic = NaijaPrepThemeTokens.semantic
    val syncedCount = subjectStates.count { it.status == SubjectSyncStatus.SYNCED }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("subject_sync_progress_grid"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "4-Subject Test Sync Status",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (syncedCount == subjectStates.size && subjectStates.isNotEmpty()) {
                    semantic.answeredContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
            ) {
                Text(
                    text = "$syncedCount/${subjectStates.size} Synced",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (syncedCount == subjectStates.size && subjectStates.isNotEmpty()) {
                        semantic.answeredContent
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        subjectStates.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowItems.forEach { state ->
                    SubjectSyncProgressCard(
                        state = state,
                        cachedAlocCount = subjectCounts[state.subjectSlug]?.alocCount ?: 0,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (rowItems.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SubjectSyncProgressCard(
    state: SubjectAlocSyncState,
    cachedAlocCount: Int,
    modifier: Modifier = Modifier
) {
    val semantic = NaijaPrepThemeTokens.semantic
    val subject = JambSubject.fromSlug(state.subjectSlug)
    val percent = state.progressPercent
    val animatedFraction by animateFloatAsState(
        targetValue = (percent / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "subjectSyncProgress_${state.subjectSlug}"
    )

    val (targetAccent, targetBadgeBg, statusIcon) = when (state.status) {
        SubjectSyncStatus.SYNCED -> Triple(
            semantic.answeredContent,
            semantic.answeredContainer,
            Icons.Default.CheckCircle
        )
        SubjectSyncStatus.DOWNLOADING -> Triple(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.primaryContainer,
            Icons.Default.CloudDownload
        )
        SubjectSyncStatus.PAUSED -> Triple(
            semantic.flaggedContent,
            semantic.flaggedContainer,
            Icons.Default.PauseCircle
        )
        SubjectSyncStatus.ERROR -> Triple(
            MaterialTheme.colorScheme.error,
            MaterialTheme.colorScheme.errorContainer,
            Icons.Default.ErrorOutline
        )
        SubjectSyncStatus.QUEUED -> Triple(
            MaterialTheme.colorScheme.secondary,
            MaterialTheme.colorScheme.secondaryContainer,
            Icons.Default.Schedule
        )
        SubjectSyncStatus.IDLE -> Triple(
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.surfaceVariant,
            Icons.Default.CloudQueue
        )
    }

    val accentColor by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(durationMillis = 300),
        label = "subjectAccent_${state.subjectSlug}"
    )
    val badgeBgColor by animateColorAsState(
        targetValue = targetBadgeBg,
        animationSpec = tween(durationMillis = 300),
        label = "subjectBadge_${state.subjectSlug}"
    )

    val statusText = when {
        state.status == SubjectSyncStatus.DOWNLOADING && state.currentYearLabel.isNotBlank() ->
            state.currentYearLabel
        state.status == SubjectSyncStatus.PAUSED && state.currentYearLabel.isNotBlank() ->
            "Paused ${state.currentYearLabel}"
        else -> state.status.label
    }

    Surface(
        modifier = modifier
            .testTag("subject_sync_card_${state.subjectSlug}")
            .semantics {
                contentDescription = "${subject.displayName} ALOC sync status $statusText, ${percent.roundToInt()} percent, $cachedAlocCount questions in Room"
            },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (state.status == SubjectSyncStatus.DOWNLOADING) 1.5.dp else 1.dp,
            color = if (state.status == SubjectSyncStatus.IDLE || state.status == SubjectSyncStatus.QUEUED) {
                MaterialTheme.colorScheme.outlineVariant
            } else {
                accentColor.copy(alpha = 0.55f)
            }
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
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = subject.shortCode,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = badgeBgColor,
                    modifier = Modifier.testTag("subject_sync_status_${state.subjectSlug}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = statusText,
                            tint = accentColor,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Text(
                text = subject.displayName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            LinearProgressIndicator(
                progress = { animatedFraction },
                color = accentColor,
                trackColor = badgeBgColor,
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .testTag("subject_sync_progress_${state.subjectSlug}")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${state.completedBatches}/${state.totalBatches} yrs",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val rightNote = if (state.savedQuestionsThisRun > 0) {
                    "+${state.savedQuestionsThisRun} • $cachedAlocCount"
                } else {
                    "$cachedAlocCount ALOC"
                }
                Text(
                    text = rightNote,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = if (state.savedQuestionsThisRun > 0) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
