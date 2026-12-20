package com.example.data.ai

import com.example.data.local.ExamHistoryEntity
import com.example.data.local.MistakeSubjectTuple
import com.example.data.local.MistakeTopicTuple
import com.example.data.model.JambSubject
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Compact, token-cheap snapshot of one student's own study history.
 *
 * The AI coach (see [com.example.data.remote.MultiProviderAiService.coachAnswer]) gets this
 * block in its prompt so answers like "what should I study next?" are grounded in the
 * student's real mistakes, scores and topic accuracy instead of generic advice. It is built
 * from on-device Room data only — nothing here leaves the phone except inside the prompt the
 * student explicitly triggers.
 */
data class StudentContext(
    val studentName: String,
    val targetScore: Int,
    val subjects: List<String>,
    val unmasteredBySubject: List<Pair<String, Int>>,
    val weakestTopics: List<Pair<String, Int>>,
    val recentExams: List<String>,
    val subjectAccuracy: List<Triple<String, Int, Int>> // display name, percent, attempts
) {
    /** True when there is enough data for the coach to say something specific. */
    val hasEvidence: Boolean
        get() = unmasteredBySubject.isNotEmpty() ||
            weakestTopics.isNotEmpty() ||
            recentExams.isNotEmpty() ||
            subjectAccuracy.isNotEmpty()

    fun toPromptBlock(): String = buildString {
        appendLine("STUDENT SNAPSHOT (use silently to personalise; never recite it back verbatim):")
        appendLine("- Name: ${studentName.ifBlank { "Student" }} | Target UTME score: $targetScore")
        appendLine("- Subjects: ${subjects.ifEmpty { JambSubject.DEFAULT_FOUR }.joinToString(", ") { JambSubject.fromSlug(it).displayName }}")
        if (unmasteredBySubject.isNotEmpty()) {
            appendLine("- Unmastered mistakes: ${unmasteredBySubject.joinToString(", ") { "${it.first} ${it.second}" }}")
        }
        if (weakestTopics.isNotEmpty()) {
            appendLine("- Top weak topics: ${weakestTopics.joinToString(", ") { "${it.first} (${it.second})" }}")
        }
        if (subjectAccuracy.isNotEmpty()) {
            appendLine("- Average accuracy: ${subjectAccuracy.joinToString(", ") { "${it.first} ${it.second}% over ${it.third} Qs" }}")
        }
        if (recentExams.isNotEmpty()) {
            appendLine("- Recent exams: ${recentExams.joinToString(" | ")}")
        }
        if (!hasEvidence) {
            appendLine("- No practice history yet: still explain what to start with and how to build a routine.")
        }
    }.trimEnd()

    companion object {
        /**
         * Pure assembly step so unit tests can feed fixed inputs; Room reads happen in
         * `StudyRepository.buildStudentContext`.
         */
        fun from(
            studentName: String,
            targetScore: Int,
            subjects: List<String>,
            mistakeTopics: List<MistakeTopicTuple>,
            mistakeSubjects: List<MistakeSubjectTuple>,
            history: List<ExamHistoryEntity>,
            nowMillis: Long = System.currentTimeMillis()
        ): StudentContext {
            val weakest = mistakeTopics
                .filter { it.topic.isNotBlank() }
                .take(6)
                .map { "${subjectName(it.subject)} · ${it.topic.take(48)}" to it.questionCount }

            val bySubject = mistakeSubjects
                .filter { it.questionCount > 0 }
                .map { subjectName(it.subject) to it.questionCount }

            val exams = history.take(8).map(::describeExam)

            val accuracy = averageAccuracyBySubject(history)

            return StudentContext(
                studentName = studentName.trim(),
                targetScore = targetScore,
                subjects = subjects,
                unmasteredBySubject = bySubject,
                weakestTopics = weakest,
                recentExams = exams,
                subjectAccuracy = accuracy
            )
        }

        private fun subjectName(slug: String): String =
            JambSubject.fromSlug(slug).displayName

        private fun describeExam(entry: ExamHistoryEntity): String {
            val modeLabel = entry.mode
                .lowercase()
                .split("_")
                .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
            val scorePart = if (!entry.isPracticeMode && entry.utmeScaledScore > 0) {
                " — ${entry.utmeScaledScore}/400"
            } else {
                ""
            }
            val date = SimpleDateFormat("MMM d", Locale.US).format(Date(entry.completedAt))
            return "$modeLabel$scorePart (${entry.totalCorrect}/${entry.totalQuestions}, $date)"
        }

        /**
         * Averages each subject's scaled score (0–100) across every recorded exam so
         * repeated weak subjects stand out. Subjects with no breakdown rows are skipped.
         */
        private fun averageAccuracyBySubject(history: List<ExamHistoryEntity>): List<Triple<String, Int, Int>> {
            if (history.isEmpty()) return emptyList()
            val correctBySlug = linkedMapOf<String, Int>()
            val totalBySlug = linkedMapOf<String, Int>()
            val nameBySlug = linkedMapOf<String, String>()

            for (entry in history) {
                val breakdown = runCatching { JSONArray(entry.breakdownJson) }.getOrNull() ?: continue
                for (i in 0 until breakdown.length()) {
                    val row = breakdown.optJSONObject(i) ?: continue
                    val slug = row.optString("slug").trim().ifEmpty { continue }
                    val total = row.optInt("total", 0)
                    if (total <= 0) continue
                    val correct = row.optInt("correct", 0)
                    correctBySlug[slug] = (correctBySlug[slug] ?: 0) + correct
                    totalBySlug[slug] = (totalBySlug[slug] ?: 0) + total
                    nameBySlug[slug] = row.optString("name").trim().ifEmpty { subjectName(slug) }
                }
            }

            return totalBySlug.entries
                .map { (slug, total) ->
                    val percent = ((correctBySlug[slug] ?: 0) * 100 / total).coerceIn(0, 100)
                    Triple(nameBySlug[slug] ?: subjectName(slug), percent, total)
                }
                .sortedWith(compareByDescending<Triple<String, Int, Int>> { it.third }.thenBy { it.second })
                .take(5)
        }
    }
}
