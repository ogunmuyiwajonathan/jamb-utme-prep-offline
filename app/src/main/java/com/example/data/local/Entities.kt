package com.example.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.example.data.remote.AlocSyllabusPolicy

@Entity(
    tableName = "questions",
    indices = [
        Index(value = ["subject"]),
        Index(value = ["source"]),
        Index(value = ["subject", "source"]),
        Index(value = ["topic"])
    ]
)
data class QuestionEntity(
    @PrimaryKey val id: String,
    val subject: String,
    val year: String,
    val source: String,
    val topic: String,
    val section: String,
    val questionHtml: String,
    val optionA: String,
    val optionB: String,
    val optionC: String,
    val optionD: String,
    val correctOption: String,
    val imageUrl: String? = null,
    val baseExplanation: String = "",
    val aiExplanation: String? = null,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun optionText(letter: String): String = when (letter.lowercase()) {
        "a" -> optionA
        "b" -> optionB
        "c" -> optionC
        "d" -> optionD
        else -> ""
    }

    /**
     * Mirrors the SQL usable-question predicate in [QuestionSqlPredicate]: every
     * option must contain visible text and the answer key must be A–D. The SQL
     * predicate strips ASCII space/tab/LF/CR; Kotlin's isNotBlank also rejects
     * other Unicode whitespace, so Kotlin is the stricter mirror.
     */
    fun isUsableForStudents(): Boolean {
        val answer = correctOption.trim().lowercase()
        return optionA.isNotBlank() && optionB.isNotBlank() &&
            optionC.isNotBlank() && optionD.isNotBlank() &&
            (answer == "a" || answer == "b" || answer == "c" || answer == "d")
    }

    /**
     * A student-facing question must also render a visible stem — rows whose
     * HTML collapses to nothing (e.g. `<p></p>` or `<p><br></p>`) are
     * incomplete and hidden from every list, search, count and drill.
     */
    fun isCompleteForStudents(): Boolean =
        isUsableForStudents() && AlocSyllabusPolicy.hasVisibleQuestionText(questionHtml)

    /**
     * Single eligibility rule for student-facing question paths: complete
     * (visible stem, four options, valid answer key) and not one of the
     * retired/pre-Lekki JAMB English novel questions.
     */
    fun isEligibleForStudents(): Boolean =
        isCompleteForStudents() && !AlocSyllabusPolicy.isOutdatedEnglishNovelQuestion(
            subjectSlug = subject,
            questionHtml = questionHtml,
            section = section,
            options = listOf(optionA, optionB, optionC, optionD),
            explanation = baseExplanation,
            examYear = AlocSyllabusPolicy.parseExamYear(year)
        )
}

@Entity(
    tableName = "mistake_entries",
    indices = [
        Index(value = ["mastered"]),
        Index(value = ["dueEpochDay"])
    ]
)
data class MistakeEntryEntity(
    @PrimaryKey val questionId: String,
    val subject: String,
    val lastPickedOption: String,
    val wrongCount: Int = 1,
    val lastMissedAt: Long = System.currentTimeMillis(),
    val mastered: Boolean = false,
    // Spaced repetition (SM-2) scheduling — added in DB v2.
    val easeFactor: Double = 2.5,
    val intervalDays: Int = 0,
    val repetitions: Int = 0,
    val dueEpochDay: Long = lastMissedAt / 86_400_000L,
    // Added in DB v5 — lets the Mistake Bank filter by JAMB syllabus topic.
    val topic: String = ""
)

@Entity(
    tableName = "bookmarked_questions",
    indices = [Index(value = ["subject"])]
)
data class BookmarkedQuestionEntity(
    @PrimaryKey val questionId: String,
    val subject: String,
    val topic: String,
    val savedAt: Long = System.currentTimeMillis()
)

/**
 * A question the student starred for later review. [questionId] matches
 * [QuestionEntity.id] (a string id), mirroring the other per-question tables.
 * Added in DB v7.
 */
@Entity(
    tableName = "flagged_questions",
    indices = [Index(value = ["subject"])]
)
data class FlaggedQuestionEntity(
    @PrimaryKey val questionId: String,
    val subject: String,
    val topic: String,
    val flaggedAt: Long = System.currentTimeMillis()
)

/** A student-submitted report about a question (typo, wrong answer, etc.). Added in DB v7. */
@Entity(
    tableName = "question_reports",
    indices = [
        Index(value = ["questionId"]),
        Index(value = ["createdAt"])
    ]
)
data class QuestionReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val questionId: String,
    val subject: String,
    val topic: String,
    val reason: String,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "cached_ai_explanations")
data class CachedAiExplanationEntity(
    @PrimaryKey val cacheKey: String,
    val questionId: String,
    val explanationText: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "cached_topic_lessons",
    indices = [Index(value = ["subjectSlug", "topic"])]
)
data class CachedTopicLessonEntity(
    @PrimaryKey val cacheKey: String,
    val subjectSlug: String,
    val topic: String,
    val lessonText: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class MistakeWithQuestion(
    @Embedded val entry: MistakeEntryEntity,
    @Relation(
        parentColumn = "questionId",
        entityColumn = "id"
    )
    val question: QuestionEntity?
)

@Entity(tableName = "active_exam_state")
data class ActiveExamEntity(
    @PrimaryKey val id: Int = 1,
    val mode: String,
    val title: String,
    val subjectsCsv: String,
    val questionIdsBySubjectJson: String,
    val answersJson: String,
    val flaggedIdsJson: String,
    val remainingSeconds: Int,
    val currentSubject: String,
    val currentIndexInSubject: Int,
    val isSubmitted: Boolean,
    // questionId -> milliseconds spent — added in DB v2.
    val timeSpentJson: String = "{}",
    val startedAt: Long = System.currentTimeMillis(),
    val isPracticeMode: Boolean = false,
    val elapsedSeconds: Int = 0
)

@Entity(
    tableName = "exam_history",
    indices = [
        Index(value = ["completedAt"])
    ]
)
data class ExamHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mode: String,
    val title: String,
    val totalCorrect: Int,
    val totalQuestions: Int,
    val utmeScaledScore: Int,
    val breakdownJson: String,
    // subjectSlug -> total milliseconds spent — added in DB v2.
    val timingJson: String = "{}",
    val completedAt: Long = System.currentTimeMillis(),
    val isPracticeMode: Boolean = false
)

data class SubjectCountTuple(
    val subject: String,
    val totalCount: Int,
    val alocCount: Int,
    val aiCount: Int
)

/** Year + ALOC question count for one year, used to badge offline-ready years. */
data class YearCountTuple(
    val year: String,
    val questionCount: Int
)

data class AiDrillPackSummary(
    val subject: String,
    val topic: String,
    val questionCount: Int,
    val latestCreatedAt: Long
)
