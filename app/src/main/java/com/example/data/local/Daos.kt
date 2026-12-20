package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface QuestionDao {
    @Query(
        """
        SELECT subject,
               COUNT(*) AS totalCount,
               SUM(CASE WHEN source = 'ALOC' THEN 1 ELSE 0 END) AS alocCount,
               SUM(CASE WHEN source = 'AI_DRILL' THEN 1 ELSE 0 END) AS aiCount
        FROM questions
        GROUP BY subject
        """
    )
    fun observeSubjectCounts(): Flow<List<SubjectCountTuple>>

    @Query("SELECT * FROM questions WHERE subject = :subject ORDER BY createdAt DESC")
    suspend fun getQuestionsForSubject(subject: String): List<QuestionEntity>

    @Query("SELECT * FROM questions WHERE subject = :subject AND year = :year ORDER BY createdAt DESC")
    suspend fun getQuestionsForSubjectYear(subject: String, year: String): List<QuestionEntity>

    /** Cached ALOC questions tagged into a JAMB syllabus topic. */
    @Query(
        "SELECT * FROM questions WHERE subject = :subject AND source = 'ALOC' AND topic = :topic ORDER BY createdAt DESC"
    )
    suspend fun getPastQuestionsForTopic(subject: String, topic: String): List<QuestionEntity>

    /** ALOC questions already stored on-device, grouped by year (newest first). */
    @Query(
        """
        SELECT year, COUNT(*) AS questionCount
        FROM questions
        WHERE source = 'ALOC' AND year != ''
        GROUP BY year
        ORDER BY year DESC
        """
    )
    fun observeAlocYearCounts(): Flow<List<YearCountTuple>>

    /** ALOC questions for a single year across the given subjects (used for Offline Ready badges). */
    @Query(
        """
        SELECT year, COUNT(*) AS questionCount
        FROM questions
        WHERE source = 'ALOC' AND subject IN (:subjects) AND year != ''
        GROUP BY year
        ORDER BY year DESC
        """
    )
    fun observeAlocYearCountsForSubjects(subjects: List<String>): Flow<List<YearCountTuple>>

    @Query("SELECT * FROM questions WHERE id IN (:ids)")
    suspend fun getQuestionsByIds(ids: List<String>): List<QuestionEntity>

    @Query("SELECT * FROM questions WHERE id = :id LIMIT 1")
    suspend fun getQuestionById(id: String): QuestionEntity?

    @Query(
        """
        SELECT subject, topic, COUNT(*) AS questionCount, MAX(createdAt) AS latestCreatedAt
        FROM questions
        WHERE source = 'AI_DRILL' AND topic != ''
        GROUP BY subject, topic
        ORDER BY latestCreatedAt DESC
        """
    )
    fun observeAiDrillPacks(): Flow<List<AiDrillPackSummary>>

    @Query("SELECT * FROM questions WHERE source = 'AI_DRILL' AND subject = :subject AND topic = :topic ORDER BY createdAt ASC")
    suspend fun getAiDrillQuestions(subject: String, topic: String): List<QuestionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<QuestionEntity>)

    @Query("UPDATE questions SET aiExplanation = :explanation WHERE id = :id")
    suspend fun updateAiExplanation(id: String, explanation: String)

    @Query("SELECT * FROM questions WHERE source = 'ALOC'")
    suspend fun getAllAlocQuestions(): List<QuestionEntity>

    @Query("DELETE FROM questions WHERE id IN (:ids)")
    suspend fun deleteQuestionsByIds(ids: List<String>)

    @Query("SELECT COUNT(*) FROM questions")
    suspend fun countTotal(): Int

    /**
     * Offline full-text style search across the question stem, the four options and the
     * syllabus topic. [pattern] is a pre-escaped LIKE pattern (see
     * StudyRepository.searchQuestions) so a literal `%` or `_` typed by the student
     * matches itself instead of acting as a wildcard.
     */
    @Query(
        """
        SELECT * FROM questions
        WHERE (:subject = '' OR subject = :subject)
          AND (
            questionHtml LIKE :pattern ESCAPE '\'
            OR optionA LIKE :pattern ESCAPE '\'
            OR optionB LIKE :pattern ESCAPE '\'
            OR optionC LIKE :pattern ESCAPE '\'
            OR optionD LIKE :pattern ESCAPE '\'
            OR topic LIKE :pattern ESCAPE '\'
          )
        ORDER BY subject ASC, year DESC
        LIMIT :limit
        """
    )
    suspend fun searchQuestions(
        pattern: String,
        subject: String,
        limit: Int = 60
    ): List<QuestionEntity>
}

@Dao
interface MistakeDao {
    @Transaction
    @Query("SELECT * FROM mistake_entries WHERE mastered = 0 ORDER BY lastMissedAt DESC")
    fun observeUnmasteredMistakes(): Flow<List<MistakeWithQuestion>>

    @Transaction
    @Query("SELECT * FROM mistake_entries WHERE mastered = 0 ORDER BY lastMissedAt DESC")
    suspend fun getUnmasteredMistakesOnce(): List<MistakeWithQuestion>

    @Query("SELECT * FROM mistake_entries WHERE questionId = :questionId LIMIT 1")
    suspend fun getMistakeById(questionId: String): MistakeEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMistake(entry: MistakeEntryEntity)

    @Query("UPDATE mistake_entries SET mastered = 1 WHERE questionId = :questionId")
    suspend fun markMastered(questionId: String)

    @Query("UPDATE mistake_entries SET mastered = :mastered WHERE questionId = :questionId")
    suspend fun setMastered(questionId: String, mastered: Boolean)

    @Query("DELETE FROM mistake_entries WHERE questionId = :questionId")
    suspend fun deleteMistake(questionId: String)

    @Query("DELETE FROM mistake_entries WHERE questionId IN (:questionIds)")
    suspend fun deleteMistakesByQuestionIds(questionIds: List<String>)

    @Query("DELETE FROM mistake_entries")
    suspend fun clearAll()

    /** Weak topics for the AI coach: unmastered mistakes grouped by subject + topic. */
    @Query(
        """
        SELECT subject, topic, COUNT(*) AS questionCount
        FROM mistake_entries
        WHERE mastered = 0 AND topic != ''
        GROUP BY subject, topic
        ORDER BY questionCount DESC
        LIMIT :limit
        """
    )
    suspend fun getUnmasteredTopicCounts(limit: Int = 8): List<MistakeTopicTuple>

    /** Unmastered mistake totals per subject for the AI coach context. */
    @Query(
        """
        SELECT subject, COUNT(*) AS questionCount
        FROM mistake_entries
        WHERE mastered = 0
        GROUP BY subject
        ORDER BY questionCount DESC
        """
    )
    suspend fun getUnmasteredSubjectCounts(): List<MistakeSubjectTuple>
}

data class MistakeTopicTuple(
    val subject: String,
    val topic: String,
    val questionCount: Int
)

data class MistakeSubjectTuple(
    val subject: String,
    val questionCount: Int
)

@Dao
interface ActiveExamDao {
    @Query("SELECT * FROM active_exam_state WHERE id = 1 LIMIT 1")
    fun observeActiveExam(): Flow<ActiveExamEntity?>

    @Query("SELECT * FROM active_exam_state WHERE id = 1 LIMIT 1")
    suspend fun getActiveExamOnce(): ActiveExamEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveActiveExam(state: ActiveExamEntity)

    @Query("DELETE FROM active_exam_state")
    suspend fun clearActiveExam()
}

@Dao
interface ExamHistoryDao {
    @Query("SELECT * FROM exam_history ORDER BY completedAt DESC LIMIT 20")
    fun observeRecentHistory(): Flow<List<ExamHistoryEntity>>

    @Query("SELECT * FROM exam_history ORDER BY completedAt ASC")
    fun observeAllHistory(): Flow<List<ExamHistoryEntity>>

    /** Newest completed exams, one-shot read for the AI coach's student context. */
    @Query("SELECT * FROM exam_history ORDER BY completedAt DESC LIMIT :limit")
    suspend fun getRecentHistoryOnce(limit: Int = 8): List<ExamHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(record: ExamHistoryEntity)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarked_questions ORDER BY savedAt DESC")
    fun observeBookmarks(): Flow<List<BookmarkedQuestionEntity>>

    @Query("SELECT * FROM bookmarked_questions WHERE subject = :subject ORDER BY savedAt DESC")
    suspend fun getBookmarksForSubject(subject: String): List<BookmarkedQuestionEntity>

    @Query("SELECT questionId FROM bookmarked_questions")
    suspend fun getBookmarkedIds(): List<String>

    @Query("SELECT COUNT(*) FROM bookmarked_questions")
    fun observeBookmarkCount(): Flow<Int>

    @Query("SELECT 1 FROM bookmarked_questions WHERE questionId = :questionId LIMIT 1")
    suspend fun isBookmarked(questionId: String): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(bookmark: BookmarkedQuestionEntity)

    @Query("DELETE FROM bookmarked_questions WHERE questionId = :questionId")
    suspend fun remove(questionId: String)
}

@Dao
interface TopicLessonDao {
    @Query("SELECT * FROM cached_topic_lessons WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun get(cacheKey: String): CachedTopicLessonEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(lesson: CachedTopicLessonEntity)

    @Query("DELETE FROM cached_topic_lessons WHERE cacheKey = :cacheKey")
    suspend fun delete(cacheKey: String)
}

@Dao
interface AiCacheDao {
    @Query("SELECT * FROM cached_ai_explanations WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun get(cacheKey: String): CachedAiExplanationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: CachedAiExplanationEntity)

    @Query("DELETE FROM cached_ai_explanations WHERE cacheKey = :cacheKey")
    suspend fun delete(cacheKey: String)

    @Query("DELETE FROM cached_ai_explanations WHERE questionId = :questionId")
    suspend fun deleteForQuestion(questionId: String)
}
