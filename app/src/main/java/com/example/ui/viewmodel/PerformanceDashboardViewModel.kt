package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.ExamHistoryEntity
import com.example.data.model.JambSubject
import com.example.data.model.PacePoint
import com.example.data.model.SessionScorePoint
import com.example.data.model.StudyStreakInfo
import com.example.data.model.SubjectProficiencyPoint
import com.example.data.repository.StudyRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import org.json.JSONArray
import org.json.JSONObject

data class PerformanceDashboardState(
    val last10Sessions: List<SessionScorePoint> = emptyList(),
    val subjectProficiency: List<SubjectProficiencyPoint> = emptyList(),
    val pacePoints: List<PacePoint> = emptyList(),
    val averageSecondsPerQuestion: Int = 0,
    val totalSessions: Int = 0,
    val averageScore: Int = 0,
    val bestScore: Int = 0,
    val studyStreak: StudyStreakInfo = StudyStreakInfo()
)

class PerformanceDashboardViewModel(repository: StudyRepository) : ViewModel() {

    val uiState: StateFlow<PerformanceDashboardState> = combine(
        repository.allHistory,
        repository.studyStreakInfo,
        repository.selectedSubjects
    ) { history, streak, selectedSubjects ->
        buildDashboardState(history, streak, selectedSubjects)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PerformanceDashboardState()
    )

    private fun buildDashboardState(
        allHistory: List<ExamHistoryEntity>,
        streak: StudyStreakInfo,
        selectedSubjects: List<String>
    ): PerformanceDashboardState {
        val examHistory = allHistory.filter { !it.isPracticeMode }
        if (examHistory.isEmpty()) {
            return PerformanceDashboardState(studyStreak = streak)
        }

        val last10 = examHistory.takeLast(10).mapIndexed { index, record ->
            SessionScorePoint(
                sessionIndex = index + 1,
                title = record.title,
                scoreOutOf400 = record.utmeScaledScore.coerceIn(0, 400),
                correct = record.totalCorrect,
                total = record.totalQuestions,
                completedAt = record.completedAt
            )
        }

        val pace = examHistory.mapNotNull { record ->
            runCatching {
                val timing = JSONObject(record.timingJson)
                val seconds = timing.optInt("elapsedSeconds", 0)
                val questions = timing.optInt("questions", record.totalQuestions)
                if (seconds <= 0 || questions <= 0) return@runCatching null
                PacePoint(
                    title = record.title,
                    secondsPerQuestion = (seconds / questions).coerceAtLeast(1),
                    completedAt = record.completedAt,
                    totalQuestions = questions
                )
            }.getOrNull()
        }
        val averagePace = if (pace.isEmpty()) 0 else pace.sumOf { it.secondsPerQuestion } / pace.size

        val totalsBySlug = linkedMapOf<String, Pair<Int, Int>>()
        examHistory.forEach { record ->
            runCatching {
                val arr = JSONArray(record.breakdownJson)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val slug = obj.optString("slug").trim()
                    if (slug.isEmpty()) continue
                    val correct = obj.optInt("correct", 0)
                    val total = obj.optInt("total", 0)
                    val prev = totalsBySlug[slug] ?: (0 to 0)
                    totalsBySlug[slug] = (prev.first + correct) to (prev.second + total)
                }
            }
        }

        val orderedSlugs = (selectedSubjects + totalsBySlug.keys).distinct()
        val proficiencyList = orderedSlugs.mapNotNull { slug ->
            val counts = totalsBySlug[slug] ?: return@mapNotNull null
            if (counts.second <= 0) return@mapNotNull null
            val sub = JambSubject.fromSlug(slug)
            val pct = ((counts.first.toFloat() / counts.second) * 100f).toInt().coerceIn(0, 100)
            SubjectProficiencyPoint(
                subjectSlug = slug,
                shortCode = sub.shortCode,
                subjectName = sub.displayName,
                totalCorrect = counts.first,
                totalAttempted = counts.second,
                accuracyPercent = pct
            )
        }

        val avg = examHistory.map { it.utmeScaledScore }.average().toInt()
        val best = examHistory.maxOf { it.utmeScaledScore }

        return PerformanceDashboardState(
            last10Sessions = last10,
            subjectProficiency = proficiencyList,
            pacePoints = pace,
            averageSecondsPerQuestion = averagePace,
            totalSessions = examHistory.size,
            averageScore = avg,
            bestScore = best,
            studyStreak = streak
        )
    }

    class Factory(private val repository: StudyRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PerformanceDashboardViewModel(repository) as T
        }
    }
}
