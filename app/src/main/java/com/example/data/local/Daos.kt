package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * Reusable SQL predicate for questions that are safe to show, count or grade.
 * Legacy ALOC rows with a blank option (or an invalid answer key) stay in the
 * table untouched for cleanup/auditing, but are hidden from every student-facing
 * query, total and search path.
 */
object QuestionSqlPredicate {
    private const val WS = "' ' || CHAR(9) || CHAR(10) || CHAR(13)"

    // SQLite TRIM only removes spaces by default, so strip ASCII tab/LF/CR too.
    const val USABLE =
        "TRIM(optionA, $WS) != '' AND TRIM(optionB, $WS) != '' AND " +
            "TRIM(optionC, $WS) != '' AND TRIM(optionD, $WS) != '' " +
            "AND LOWER(TRIM(correctOption, $WS)) IN ('a','b','c','d')"
}

@Dao
interface QuestionDao {
    @Query(
        "SELECT subject, " +
            "COUNT(*) AS totalCount, " +
            "SUM(CASE WHEN source = 'ALOC' THEN 1 ELSE 0 END) AS alocCount, " +
            "SUM(CASE WHEN source = 'AI_DRILL' THEN 1 ELSE 0 END) AS aiCount " +
            "FROM questions " +
            "WHERE " + QuestionSqlPredicate.USABLE + " " +
            "GROUP BY subject"
    )
    fun observeSubjectCounts(): Flow<List<SubjectCountTuple>>

    @Query(
        "SELECT * FROM questions WHERE subject = :subject AND " +
            QuestionSqlPredicate.USABLE +
            " ORDER BY createdAt DESC"
    )
    suspend fun getQuestionsForSubject(subject: String): List<QuestionEntity>

    @Query(
        "SELECT * FROM questions WHERE subject = :subject AND year = :year AND " +
            QuestionSqlPredicate.USABLE +
            " ORDER BY createdAt DESC"
    )
    suspend fun getQuestionsForSubjectYear(subject: String, year: String): List<QuestionEntity>

    /** Cached ALOC questions tagged into a JAMB syllabus topic. */
    @Query(
        "SELECT * FROM questions WHERE subject = :subject AND source = 'ALOC' AND topic = :topic AND " +
            QuestionSqlPredicate.USABLE +
            " ORDER BY createdAt DESC"
    )
    suspend fun getPastQuestionsForTopic(subject: String, topic: String): List<QuestionEntity>

    /** ALOC questions already stored on-device, grouped by year (newest first). */
    @Query(
        """
        SELECT year, COUNT(*) AS questionCount
        FROM questions
        WHERE source = 'ALOC' AND year != ''
          AND """ + QuestionSqlPredicate.USABLE + """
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
          AND """ + QuestionSqlPredicate.USABLE + """
        GROUP BY year
        ORDER BY year DESC
        """
    )
    fun observeAlocYearCountsForSubjects(subjects: List<String>): Flow<List<YearCountTuple>>

    @Query("SELECT * FROM questions WHERE id IN (:ids) AND " + QuestionSqlPredicate.USABLE)
    suspend fun getQuestionsByIds(ids: List<String>): List<QuestionEntity>

    @Query("SELECT * FROM questions WHERE id = :id AND " + QuestionSqlPredicate.USABLE + " LIMIT 1")
    suspend fun getQuestionById(id: String): QuestionEntity?

    @Query(
        """
        SELECT subject, topic, COUNT(*) AS questionCount, MAX(createdAt) AS latestCreatedAt
        FROM questions
        WHERE source = 'AI_DRILL' AND topic != ''
          AND """ + QuestionSqlPredicate.USABLE + """
        GROUP BY subject, topic
        ORDER BY latestCreatedAt DESC
        """
    )
    fun observeAiDrillPacks(): Flow<List<AiDrillPackSummary>>

    @Query(
        "SELECT * FROM questions WHERE source = 'AI_DRILL' AND subject = :subject AND topic = :topic AND " +
            QuestionSqlPredicate.USABLE +
            " ORDER BY createdAt ASC"
    )
    suspend fun getAiDrillQuestions(subject: String, topic: String): List<QuestionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<QuestionEntity>)

    @Query("UPDATE questions SET aiExplanation = :explanation WHERE id = :id")
    suspend fun updateAiExplanation(id: String, explanation: String)

    /** Raw ALOC rows for cleanup/auditing — intentionally unfiltered. */
    @Query("SELECT * FROM questions WHERE source = 'ALOC'")
    suspend fun getAllAlocQuestions(): List<QuestionEntity>

    @Query("DELETE FROM questions WHERE id IN (:ids)")
    suspend fun deleteQuestionsByIds(ids: List<String>)

    @Query("SELECT COUNT(*) FROM questions WHERE " + QuestionSqlPredicate.USABLE)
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
          AND """ + QuestionSqlPredicate.USABLE + """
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

    /**
     * Paginated filtered search. [pattern] is a pre-escaped LIKE pattern from
     * [com.example.data.repository.StudyRepository]; an empty pattern disables the
     * text condition (filter-only browsing). Blank subject/year/topic strings disable
     * those filters. `diagramOnly` keeps rows with a nonblank imageUrl.
     * Ordering is deterministic: newest year first, then id descending.
     */
    @Query(
        "SELECT * FROM questions WHERE " + QuestionSearchSql.FILTERS + " AND " +
            QuestionSqlPredicate.USABLE +
            " ORDER BY year DESC, id DESC LIMIT :limit OFFSET :offset"
    )
    suspend fun searchQuestionsPage(
        pattern: String,
        subject: String,
        year: String,
        topic: String,
        diagramOnly: Boolean,
        limit: Int,
        offset: Int
    ): List<QuestionEntity>

    /** Total row count matching the same filters as [searchQuestionsPage]. */
    @Query(
        "SELECT COUNT(*) FROM questions WHERE " + QuestionSearchSql.FILTERS + " AND " +
            QuestionSqlPredicate.USABLE
    )
    suspend fun countSearchQuestions(
        pattern: String,
        subject: String,
        year: String,
        topic: String,
        diagramOnly: Boolean
    ): Int

    /**
     * Distinct nonblank topics matching the search's query/subject/year/diagram filters.
     * The exact topic filter is intentionally not applied so a topic dropdown can still
     * list other topics; sorted case-insensitively.
     */
    @Query(
        "SELECT DISTINCT topic FROM questions WHERE topic != '' AND " +
            QuestionSearchSql.BASE_FILTERS + " AND " +
            QuestionSqlPredicate.USABLE +
            " ORDER BY topic COLLATE NOCASE ASC"
    )
    suspend fun getSearchTopics(
        pattern: String,
        subject: String,
        year: String,
        diagramOnly: Boolean
    ): List<String>

    /**
     * Unpaginated equivalent of [searchQuestions] for repository use so Kotlin-only
     * eligibility rules (visible stem, retired English novels) are applied before the
     * caller's limit. Same filters and ordering as [searchQuestions].
     */
    @Query(
        """
        SELECT * FROM questions
        WHERE (:subject = '' OR subject = :subject)
          AND """ + QuestionSqlPredicate.USABLE + """
          AND (
            questionHtml LIKE :pattern ESCAPE '\'
            OR optionA LIKE :pattern ESCAPE '\'
            OR optionB LIKE :pattern ESCAPE '\'
            OR optionC LIKE :pattern ESCAPE '\'
            OR optionD LIKE :pattern ESCAPE '\'
            OR topic LIKE :pattern ESCAPE '\'
          )
        ORDER BY subject ASC, year DESC
        """
    )
    suspend fun searchQuestionsMatching(pattern: String, subject: String): List<QuestionEntity>

    /**
     * Unpaginated filtered search matching [QuestionSearchSql.FILTERS] so repository
     * eligibility rules can be applied before pagination and totals/counts agree.
     */
    @Query(
        "SELECT * FROM questions WHERE " + QuestionSearchSql.FILTERS + " AND " +
            QuestionSqlPredicate.USABLE +
            " ORDER BY year DESC, id DESC"
    )
    suspend fun searchQuestionsMatchingFilters(
        pattern: String,
        subject: String,
        year: String,
        topic: String,
        diagramOnly: Boolean
    ): List<QuestionEntity>

    /** Unpaginated diagram rows for the given subjects (repository filters eligibility). */
    @Query(
        "SELECT * FROM questions WHERE subject IN (:subjects) " +
            "AND imageUrl IS NOT NULL AND TRIM(imageUrl) != '' " +
            "AND " + QuestionSqlPredicate.USABLE +
            " ORDER BY subject ASC, id ASC"
    )
    suspend fun getDiagramQuestionsAll(subjects: List<String>): List<QuestionEntity>

    /** Count usable questions that actually carry a diagram image. */
    @Query(
        "SELECT COUNT(*) FROM questions WHERE subject IN (:subjects) " +
            "AND imageUrl IS NOT NULL AND TRIM(imageUrl) != '' " +
            "AND " + QuestionSqlPredicate.USABLE
    )
    suspend fun countDiagramQuestions(subjects: List<String>): Int

    /** Usable diagram questions for the given subjects, capped by [limit]. */
    @Query(
        "SELECT * FROM questions WHERE subject IN (:subjects) " +
            "AND imageUrl IS NOT NULL AND TRIM(imageUrl) != '' " +
            "AND " + QuestionSqlPredicate.USABLE +
            " ORDER BY subject ASC, id ASC LIMIT :limit"
    )
    suspend fun getDiagramQuestions(subjects: List<String>, limit: Int): List<QuestionEntity>
}

/**
 * Shared WHERE fragments for filtered search so the page, count and topic
 * queries stay in lockstep. Empty-string parameters disable their filter.
 */
object QuestionSearchSql {
    const val BASE_FILTERS =
        "(:subject = '' OR subject = :subject) AND " +
            "(:year = '' OR year = :year) AND " +
            "(:diagramOnly = 0 OR (imageUrl IS NOT NULL AND TRIM(imageUrl) != '')) AND " +
            "(:pattern = '' OR (" +
            "questionHtml LIKE :pattern ESCAPE '\\' " +
            "OR optionA LIKE :pattern ESCAPE '\\' " +
            "OR optionB LIKE :pattern ESCAPE '\\' " +
            "OR optionC LIKE :pattern ESCAPE '\\' " +
            "OR optionD LIKE :pattern ESCAPE '\\' " +
            "OR topic LIKE :pattern ESCAPE '\\'" +
            "))"

    const val FILTERS = BASE_FILTERS + " AND (:topic = '' OR topic = :topic)"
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

    /** Batch read used by exam grading so one submit is one query, not one per question. */
    @Query("SELECT * FROM mistake_entries WHERE questionId IN (:questionIds)")
    suspend fun getMistakesByIds(questionIds: List<String>): List<MistakeEntryEntity>

    /** Batch write used by exam grading (one statement for all missed questions). */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMistakes(entries: List<MistakeEntryEntity>)

    @Query("UPDATE mistake_entries SET mastered = 1 WHERE questionId IN (:questionIds)")
    suspend fun markMasteredBatch(questionIds: List<String>)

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
        SELECT m.subject AS subject, m.topic AS topic, COUNT(*) AS questionCount
        FROM mistake_entries m
        INNER JOIN questions q ON q.id = m.questionId
        WHERE m.mastered = 0 AND m.topic != ''
          AND """ + QuestionSqlPredicate.USABLE + """
        GROUP BY m.subject, m.topic
        ORDER BY questionCount DESC
        LIMIT :limit
        """
    )
    suspend fun getUnmasteredTopicCounts(limit: Int = 8): List<MistakeTopicTuple>

    /** Unmastered mistake totals per subject for the AI coach context. */
    @Query(
        """
        SELECT m.subject AS subject, COUNT(*) AS questionCount
        FROM mistake_entries m
        INNER JOIN questions q ON q.id = m.questionId
        WHERE m.mastered = 0
          AND """ + QuestionSqlPredicate.USABLE + """
        GROUP BY m.subject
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
    @Query("SELECT * FROM exam_history ORDER BY completedAt DESC LIMIT 10")
    fun observeRecentHistory(): Flow<List<ExamHistoryEntity>>

    @Query("DELETE FROM exam_history")
    suspend fun deleteAllHistory()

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
    @Query(
        "SELECT b.* FROM bookmarked_questions b " +
            "INNER JOIN questions q ON q.id = b.questionId " +
            "WHERE " + QuestionSqlPredicate.USABLE + " " +
            "ORDER BY b.savedAt DESC"
    )
    fun observeBookmarks(): Flow<List<BookmarkedQuestionEntity>>

    @Query(
        "SELECT b.* FROM bookmarked_questions b " +
            "INNER JOIN questions q ON q.id = b.questionId " +
            "WHERE b.subject = :subject AND " + QuestionSqlPredicate.USABLE + " " +
            "ORDER BY b.savedAt DESC"
    )
    suspend fun getBookmarksForSubject(subject: String): List<BookmarkedQuestionEntity>

    @Query(
        "SELECT b.questionId FROM bookmarked_questions b " +
            "INNER JOIN questions q ON q.id = b.questionId " +
            "WHERE " + QuestionSqlPredicate.USABLE
    )
    suspend fun getBookmarkedIds(): List<String>

    @Query(
        "SELECT COUNT(*) FROM bookmarked_questions b " +
            "INNER JOIN questions q ON q.id = b.questionId " +
            "WHERE " + QuestionSqlPredicate.USABLE
    )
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

@Dao
interface FlaggedQuestionDao {
    @Query(
        "SELECT f.* FROM flagged_questions f " +
            "INNER JOIN questions q ON q.id = f.questionId " +
            "WHERE " + QuestionSqlPredicate.USABLE + " " +
            "ORDER BY f.flaggedAt DESC"
    )
    fun observeFlagged(): Flow<List<FlaggedQuestionEntity>>

    @Query(
        "SELECT COUNT(*) FROM flagged_questions f " +
            "INNER JOIN questions q ON q.id = f.questionId " +
            "WHERE " + QuestionSqlPredicate.USABLE
    )
    fun observeFlaggedCount(): Flow<Int>

    @Query(
        "SELECT f.questionId FROM flagged_questions f " +
            "INNER JOIN questions q ON q.id = f.questionId " +
            "WHERE " + QuestionSqlPredicate.USABLE
    )
    suspend fun getFlaggedIds(): List<String>

    /** One-shot list of usable flagged rows, optionally scoped to one subject, newest first. */
    @Query(
        "SELECT f.* FROM flagged_questions f " +
            "INNER JOIN questions q ON q.id = f.questionId " +
            "WHERE (:subject = '' OR f.subject = :subject) AND " +
            QuestionSqlPredicate.USABLE + " " +
            "ORDER BY f.flaggedAt DESC"
    )
    suspend fun getFlaggedOnce(subject: String): List<FlaggedQuestionEntity>

    /** All raw flag rows (including flags whose question was deleted) for export. */
    @Query("SELECT * FROM flagged_questions ORDER BY flaggedAt DESC")
    suspend fun getAllFlaggedOnce(): List<FlaggedQuestionEntity>

    @Query("SELECT * FROM flagged_questions WHERE questionId = :questionId LIMIT 1")
    suspend fun getFlaggedById(questionId: String): FlaggedQuestionEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM flagged_questions WHERE questionId = :questionId)")
    suspend fun isFlagged(questionId: String): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM flagged_questions WHERE questionId = :questionId)")
    fun observeIsFlagged(questionId: String): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FlaggedQuestionEntity)

    @Query("DELETE FROM flagged_questions WHERE questionId = :questionId")
    suspend fun remove(questionId: String)

    @Query("DELETE FROM flagged_questions WHERE questionId IN (:ids)")
    suspend fun removeByIds(ids: List<String>)
}

@Dao
interface QuestionReportDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(report: QuestionReportEntity): Long

    @Query("SELECT * FROM question_reports ORDER BY createdAt DESC")
    fun observeReports(): Flow<List<QuestionReportEntity>>

    @Query("SELECT * FROM question_reports ORDER BY createdAt DESC")
    suspend fun getAllReportsOnce(): List<QuestionReportEntity>
}
