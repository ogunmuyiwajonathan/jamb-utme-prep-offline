package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.UnifiedAiTutorRepository
import com.example.data.local.BookmarkedQuestionEntity
import com.example.data.local.FlaggedQuestionEntity
import com.example.data.local.NaijaPrepDatabase
import com.example.data.local.QuestionEntity
import com.example.data.local.QuestionReportEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.ExamMode
import com.example.data.model.QuestionSearchFilters
import com.example.data.model.QuestionSource
import com.example.data.model.StudyPlanMath
import com.example.data.remote.MultiProviderAiService
import com.example.data.reminder.ReminderMath
import com.example.data.repository.StudyRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Data-foundation coverage for the v1.1.2 batch: Room v7 flags/reports,
 * 6->7 migration, plan start/restart + week math, sprint streak repair,
 * filtered search/pagination, and the new practice builders.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DataLayerBatchTest {

    /** Millis at local noon for a target local-calendar epoch day. */
    private fun millisForLocalEpochDay(epochDay: Long): Long {
        var candidate = epochDay * ReminderMath.DAY_MILLIS + 12 * 3_600_000L
        val delta = epochDay - ReminderMath.localEpochDay(candidate)
        candidate += delta * ReminderMath.DAY_MILLIS
        return candidate
    }

    private fun buildRepo(
        db: NaijaPrepDatabase,
        prefs: UserPreferencesRepository,
        includeFlagAndReport: Boolean = true
    ): StudyRepository = StudyRepository(
        questionDao = db.questionDao(),
        mistakeDao = db.mistakeDao(),
        activeExamDao = db.activeExamDao(),
        examHistoryDao = db.examHistoryDao(),
        bookmarkDao = db.bookmarkDao(),
        aiCacheDao = db.aiCacheDao(),
        topicLessonDao = db.topicLessonDao(),
        prefsRepo = prefs,
        aiTutorRepository = UnifiedAiTutorRepository(prefs, MultiProviderAiService()),
        flagDao = if (includeFlagAndReport) db.flagDao() else null,
        reportDao = if (includeFlagAndReport) db.questionReportDao() else null
    )

    private fun question(
        id: String,
        subject: String = "english",
        year: String = "2024",
        topic: String = "Topic",
        stem: String = "Question stem $id",
        imageUrl: String? = null,
        optionA: String = "Option A",
        optionB: String = "Option B",
        optionC: String = "Option C",
        optionD: String = "Option D",
        correctOption: String = "a",
        source: String = QuestionSource.STARTER.name,
        createdAt: Long = 1000L
    ): QuestionEntity = QuestionEntity(
        id = id,
        subject = subject,
        year = year,
        source = source,
        topic = topic,
        section = "",
        questionHtml = stem,
        optionA = optionA,
        optionB = optionB,
        optionC = optionC,
        optionD = optionD,
        correctOption = correctOption,
        imageUrl = imageUrl,
        baseExplanation = "",
        createdAt = createdAt
    )

    // ---- Room v7: migration ----

    @Test
    fun `migration 6 to 7 preserves existing rows and creates flag and report tables`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "test_migration_6_7.db"
        context.deleteDatabase(dbName)

        val helperV6 = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(6) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS exam_history (" +
                                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                                "mode TEXT NOT NULL, title TEXT NOT NULL, totalCorrect INTEGER NOT NULL, " +
                                "totalQuestions INTEGER NOT NULL, utmeScaledScore INTEGER NOT NULL, " +
                                "breakdownJson TEXT NOT NULL, timingJson TEXT NOT NULL, " +
                                "completedAt INTEGER NOT NULL, isPracticeMode INTEGER NOT NULL)"
                        )
                        db.execSQL(
                            "INSERT INTO exam_history (id, mode, title, totalCorrect, totalQuestions, " +
                                "utmeScaledScore, breakdownJson, timingJson, completedAt, isPracticeMode) " +
                                "VALUES (1, 'FULL_UTME', 'UTME 2025', 120, 180, 260, '[]', '{}', 1700000000000, 0)"
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )
        helperV6.writableDatabase
        helperV6.close()

        val helperV7 = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(7) {
                    override fun onCreate(db: SupportSQLiteDatabase) {}
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                        if (oldVersion == 6 && newVersion == 7) {
                            NaijaPrepDatabase.MIGRATION_6_7.migrate(db)
                        }
                    }
                })
                .build()
        )
        val db = helperV7.writableDatabase
        try {
            // Existing v6 data survived untouched.
            db.query("SELECT title, totalCorrect FROM exam_history WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("UTME 2025", c.getString(0))
                assertEquals(120, c.getInt(1))
            }

            val tables = mutableSetOf<String>()
            val indices = mutableSetOf<String>()
            db.query("SELECT name, type FROM sqlite_master WHERE type IN ('table','index')").use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0)
                    if (c.getString(1) == "table") tables += name else indices += name
                }
            }
            assertTrue(tables.contains("flagged_questions"))
            assertTrue(tables.contains("question_reports"))
            assertTrue(
                indices.containsAll(
                    listOf(
                        "index_flagged_questions_subject",
                        "index_question_reports_questionId",
                        "index_question_reports_createdAt"
                    )
                )
            )

            // New tables accept rows with the entity column set.
            db.execSQL(
                "INSERT INTO flagged_questions (questionId, subject, topic, flaggedAt) " +
                    "VALUES ('q1', 'english', 'Concord', 123)"
            )
            db.execSQL(
                "INSERT INTO question_reports (questionId, subject, topic, reason, note, createdAt) " +
                    "VALUES ('q1', 'english', 'Concord', 'typo', '', 456)"
            )
            db.query("SELECT subject, topic, flaggedAt FROM flagged_questions WHERE questionId = 'q1'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("english", c.getString(0))
                assertEquals("Concord", c.getString(1))
                assertEquals(123L, c.getLong(2))
            }
            db.query("SELECT id, questionId, reason, note, createdAt FROM question_reports ORDER BY id ASC").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1L, c.getLong(0))
                assertEquals("q1", c.getString(1))
                assertEquals("typo", c.getString(2))
                assertEquals("", c.getString(3))
                assertEquals(456L, c.getLong(4))
            }

            // NOT NULL constraints match the entity definition.
            var rejected = false
            try {
                db.execSQL(
                    "INSERT INTO question_reports (questionId, subject, topic, reason, note, createdAt) " +
                        "VALUES ('q2', 'english', 'x', NULL, '', 1)"
                )
            } catch (_: Exception) {
                rejected = true
            }
            assertTrue("question_reports.reason must be NOT NULL", rejected)
        } finally {
            helperV7.close()
            context.deleteDatabase(dbName)
        }
    }

    // ---- Room v7: flag/report DAOs ----

    @Test
    fun `flagged dao observes only usable questions and removes correctly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val usable = question(id = "q_usable")
            val unusable = question(id = "q_unusable", optionA = "   ")
            db.questionDao().upsertAll(listOf(usable, unusable))
            val flagDao = db.flagDao()
            flagDao.upsert(
                FlaggedQuestionEntity(
                    questionId = usable.id,
                    subject = usable.subject,
                    topic = usable.topic,
                    flaggedAt = 100L
                )
            )
            flagDao.upsert(
                FlaggedQuestionEntity(
                    questionId = unusable.id,
                    subject = unusable.subject,
                    topic = unusable.topic,
                    flaggedAt = 200L
                )
            )

            assertEquals(listOf(usable.id), flagDao.observeFlagged().first().map { it.questionId })
            assertEquals(1, flagDao.observeFlaggedCount().first())
            assertEquals(listOf(usable.id), flagDao.getFlaggedIds())
            assertTrue(flagDao.isFlagged(usable.id))
            assertTrue(flagDao.isFlagged(unusable.id)) // raw row state is still true
            assertNotNull(flagDao.getFlaggedById(usable.id))
            assertEquals(2, flagDao.getAllFlaggedOnce().size) // raw list includes unusable rows

            flagDao.remove(usable.id)
            assertFalse(flagDao.isFlagged(usable.id))
            assertEquals(0, flagDao.observeFlaggedCount().first())

            flagDao.upsert(
                FlaggedQuestionEntity(
                    questionId = usable.id,
                    subject = usable.subject,
                    topic = usable.topic,
                    flaggedAt = 300L
                )
            )
            assertEquals(1, flagDao.observeFlaggedCount().first())
            flagDao.removeByIds(listOf(usable.id))
            assertFalse(flagDao.isFlagged(usable.id))
        } finally {
            db.close()
        }
    }

    @Test
    fun `question report dao inserts and returns newest first`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val reportDao = db.questionReportDao()
            val firstId = reportDao.insert(
                QuestionReportEntity(
                    questionId = "q1",
                    subject = "english",
                    topic = "Concord",
                    reason = "typo",
                    note = "note one",
                    createdAt = 100L
                )
            )
            val secondId = reportDao.insert(
                QuestionReportEntity(
                    questionId = "q2",
                    subject = "physics",
                    topic = "Waves",
                    reason = "wrong answer key",
                    createdAt = 200L
                )
            )
            assertTrue(firstId > 0L)
            assertTrue(secondId > firstId)

            assertEquals(listOf("q2", "q1"), reportDao.observeReports().first().map { it.questionId })
            val snapshot = reportDao.getAllReportsOnce()
            assertEquals(listOf("q2", "q1"), snapshot.map { it.questionId })
            assertEquals("", snapshot.first().note)
            assertEquals("note one", snapshot.last().note)
        } finally {
            db.close()
        }
    }

    // ---- Plan math + preferences ----

    @Test
    fun `study plan math clamps weeks and reports finish`() {
        assertNull(StudyPlanMath.currentPlanWeekIndex(-1L, 100L))
        assertNull(StudyPlanMath.currentPlanWeekIndex(100L, 99L))

        assertEquals(1, StudyPlanMath.currentPlanWeekIndex(100L, 100L))
        assertEquals(1, StudyPlanMath.currentPlanWeekIndex(100L, 106L))
        assertEquals(2, StudyPlanMath.currentPlanWeekIndex(100L, 107L))
        assertEquals(16, StudyPlanMath.currentPlanWeekIndex(100L, 100L + 15 * 7L))
        // Clamped at week 16 after the full plan duration.
        assertEquals(16, StudyPlanMath.currentPlanWeekIndex(100L, 100L + 200L))

        assertFalse(StudyPlanMath.isPlanFinished(100L, 100L + 16 * 7L - 1))
        assertTrue(StudyPlanMath.isPlanFinished(100L, 100L + 16 * 7L))
        assertFalse(StudyPlanMath.isPlanFinished(-1L, 1000L))
        assertEquals(2, StudyPlanMath.planWeekForDate(100L, 107L))
    }

    @Test
    fun `plan start only sets once and restart clears progress`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesRepository(context)
        val day = 30_000L

        assertEquals(-1L, prefs.planStartEpochDay.first())
        prefs.toggleWeekDone(3)
        prefs.toggleWeekDone(5)
        assertEquals(setOf(3, 5), prefs.planProgress.first())

        prefs.startStudyPlan(millisForLocalEpochDay(day))
        assertEquals(day, prefs.planStartEpochDay.first())
        assertEquals(setOf(3, 5), prefs.planProgress.first()) // progress preserved

        prefs.startStudyPlan(millisForLocalEpochDay(day + 4))
        assertEquals(day, prefs.planStartEpochDay.first()) // does not move once set

        prefs.restartStudyPlan(millisForLocalEpochDay(day + 10))
        assertEquals(day + 10, prefs.planStartEpochDay.first())
        assertTrue(prefs.planProgress.first().isEmpty())
    }

    @Test
    fun `sprint streak repairs one missed day at most once every seven days`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesRepository(context)
        val d = 20_000L
        fun at(day: Long): Long = millisForLocalEpochDay(day)

        assertEquals(1, prefs.recordSprintCompleted(at(d)))
        // Same day again: no double increment.
        assertEquals(1, prefs.recordSprintCompleted(at(d) + 3_600_000L))
        // Yesterday: normal increment.
        assertEquals(2, prefs.recordSprintCompleted(at(d + 1)))

        // One missed day, never repaired before -> repaired to prev + 1.
        assertEquals(3, prefs.recordSprintCompleted(at(d + 3)))
        assertEquals(d + 3, prefs.sprintInfo.first().lastSprintEpochDay)

        // Same day again -> still no double increment.
        assertEquals(3, prefs.recordSprintCompleted(at(d + 3)))

        // Another one-day gap only 2 days after the last repair -> no repair, resets to 1.
        assertEquals(1, prefs.recordSprintCompleted(at(d + 5)))

        // Gap > 2 days resets to 1 even with a recorded streak.
        assertEquals(1, prefs.recordSprintCompleted(at(d + 8)))

        // Build back to 2, then a one-day gap at >= 7 days since the first repair -> repaired again.
        assertEquals(2, prefs.recordSprintCompleted(at(d + 9)))
        assertEquals(3, prefs.recordSprintCompleted(at(d + 11)))

        val info = prefs.studyStreakInfo.first()
        assertEquals(3, info.longestStreak)
    }

    // ---- Repository: flags, reports, export ----

    @Test
    fun `repository flags reports and json export`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = UserPreferencesRepository(context)
            val repo = buildRepo(db, prefs)
            val q1 = question(
                id = "flag_q1",
                subject = "english",
                year = "2023",
                topic = "Concord",
                stem = "Concord stem?",
                createdAt = 1L
            )
            val q2 = question(
                id = "flag_q2",
                subject = "physics",
                year = "2024",
                topic = "Waves",
                stem = "Wave stem?",
                createdAt = 2L
            )
            db.questionDao().upsertAll(listOf(q1, q2))

            assertFalse(repo.isQuestionFlagged(q1.id))
            assertTrue(repo.toggleFlag(q1))
            assertTrue(repo.isQuestionFlagged(q1.id))
            assertFalse(repo.toggleFlag(q1)) // second toggle removes
            assertFalse(repo.isQuestionFlagged(q1.id))

            repo.setQuestionFlagged(q1, true)
            repo.setQuestionFlagged(q2, true)
            assertEquals(setOf(q1.id, q2.id), repo.flaggedIds.first())
            assertEquals(2, repo.flaggedCount.first())

            // Controlled timestamps prove newest-flagged-first ordering + subject filter.
            db.flagDao().upsert(
                FlaggedQuestionEntity(questionId = q1.id, subject = q1.subject, topic = q1.topic, flaggedAt = 100L)
            )
            db.flagDao().upsert(
                FlaggedQuestionEntity(questionId = q2.id, subject = q2.subject, topic = q2.topic, flaggedAt = 200L)
            )
            assertEquals(listOf(q2.id, q1.id), repo.getFlaggedQuestions().map { it.id })
            assertEquals(listOf(q2.id), repo.getFlaggedQuestions("physics").map { it.id })

            // Reports.
            val reportId = repo.addQuestionReport(q1, "wrong_answer_key", "  key says b  ")
            assertNotNull(reportId)
            val ghostReportId = db.questionReportDao().insert(
                QuestionReportEntity(
                    questionId = "ghost_q",
                    subject = "chemistry",
                    topic = "Gas Laws",
                    reason = "broken formatting",
                    note = "",
                    createdAt = 500L
                )
            )
            assertTrue(ghostReportId > 0L)
            assertEquals(2, repo.reports.first().size)
            assertEquals(2, repo.getQuestionReportsSnapshot().size)

            // A flag for a deleted question and a flag for a question deleted after flagging.
            val deleted = question(
                id = "deleted_q",
                subject = "biology",
                topic = "Genetics",
                stem = "Deleted stem",
                createdAt = 3L
            )
            db.questionDao().upsertAll(listOf(deleted))
            repo.setQuestionFlagged(deleted, true)
            db.questionDao().deleteQuestionsByIds(listOf(deleted.id))
            db.flagDao().upsert(
                FlaggedQuestionEntity(
                    questionId = "ghost_q",
                    subject = "chemistry",
                    topic = "Gas Laws",
                    flaggedAt = 999L
                )
            )

            val export = repo.exportFlaggedAndReportsJson(nowMillis = 123_456_789L)
            val root = JSONObject(export)
            assertEquals(
                setOf("app", "exportType", "exportedAt", "flags", "reports"),
                root.keys().asSequence().toSet()
            )
            assertEquals("NaijaPrep", root.getString("app"))
            assertEquals("flagged_and_reports", root.getString("exportType"))
            assertEquals(123_456_789L, root.getLong("exportedAt"))

            val flagsArray = root.getJSONArray("flags")
            assertEquals(4, flagsArray.length())
            val flagsById = (0 until flagsArray.length())
                .map { flagsArray.getJSONObject(it) }
                .associateBy { it.getString("questionId") }
            val q1Flag = flagsById.getValue(q1.id)
            assertEquals(
                setOf("questionId", "subject", "topic", "year", "questionHtml", "flaggedAt"),
                q1Flag.keys().asSequence().toSet()
            )
            assertEquals("english", q1Flag.getString("subject"))
            assertEquals("Concord", q1Flag.getString("topic"))
            assertEquals("2023", q1Flag.getString("year"))
            assertEquals(q1.questionHtml, q1Flag.getString("questionHtml"))
            assertEquals(100L, q1Flag.getLong("flaggedAt"))

            val deletedFlag = flagsById.getValue(deleted.id)
            assertEquals("biology", deletedFlag.getString("subject"))
            assertEquals("Genetics", deletedFlag.getString("topic"))
            assertEquals("", deletedFlag.getString("year"))
            assertEquals("", deletedFlag.getString("questionHtml"))
            assertTrue(deletedFlag.getLong("flaggedAt") > 0L)

            val ghostFlag = flagsById.getValue("ghost_q")
            assertEquals("chemistry", ghostFlag.getString("subject"))
            assertEquals("Gas Laws", ghostFlag.getString("topic"))
            assertEquals("", ghostFlag.getString("year"))
            assertEquals("", ghostFlag.getString("questionHtml"))
            assertEquals(999L, ghostFlag.getLong("flaggedAt"))

            val reportsArray = root.getJSONArray("reports")
            assertEquals(2, reportsArray.length())
            val reportsById = (0 until reportsArray.length())
                .map { reportsArray.getJSONObject(it) }
                .associateBy { it.getString("questionId") }
            val reportObj = reportsById.getValue(q1.id)
            assertEquals(
                setOf(
                    "id", "questionId", "subject", "topic", "year", "questionHtml",
                    "reason", "note", "createdAt"
                ),
                reportObj.keys().asSequence().toSet()
            )
            assertEquals("english", reportObj.getString("subject"))
            assertEquals("Concord", reportObj.getString("topic"))
            assertEquals("2023", reportObj.getString("year"))
            assertEquals(q1.questionHtml, reportObj.getString("questionHtml"))
            assertEquals("wrong_answer_key", reportObj.getString("reason"))
            assertEquals("key says b", reportObj.getString("note"))
            assertEquals(reportId, reportObj.getLong("id"))

            val ghostReport = reportsById.getValue("ghost_q")
            assertEquals("chemistry", ghostReport.getString("subject"))
            assertEquals("Gas Laws", ghostReport.getString("topic"))
            assertEquals("", ghostReport.getString("year"))
            assertEquals("", ghostReport.getString("questionHtml"))
            assertEquals("broken formatting", ghostReport.getString("reason"))
            assertEquals("", ghostReport.getString("note"))
            assertEquals(500L, ghostReport.getLong("createdAt"))

            // Never includes secrets or user identifiers.
            assertFalse(export.contains("api_key", ignoreCase = true))
            assertFalse(export.contains("sk_", ignoreCase = true))
            assertFalse(export.contains("student_name", ignoreCase = true))
        } finally {
            db.close()
        }
    }

    // ---- Filtered search ----

    @Test
    fun `filtered search page applies filters ordering pagination and escaping`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = UserPreferencesRepository(context)
            val repo = buildRepo(db, prefs)
            val q1 = question(
                id = "s_eng_2024_algebra",
                subject = "english",
                year = "2024",
                topic = "Algebra",
                stem = "Solve for x in 100% of cases",
                createdAt = 1L
            )
            val q2 = question(
                id = "s_math_2024_algebra",
                subject = "mathematics",
                year = "2024",
                topic = "Algebra",
                stem = "Find 100% of 50",
                imageUrl = "diagram://algebra.png",
                createdAt = 2L
            )
            val q3 = question(
                id = "s_math_2023_geometry",
                subject = "mathematics",
                year = "2023",
                topic = "Geometry",
                stem = "A 100% circle",
                imageUrl = "   ",
                createdAt = 3L
            )
            val q4 = question(
                id = "s_phys_2024_waves",
                subject = "physics",
                year = "2024",
                topic = "Waves",
                stem = "Wave speed is",
                createdAt = 4L
            )
            val q5 = question(
                id = "s_math_2024_topic_underscore",
                subject = "mathematics",
                year = "2024",
                topic = "Ratio_Test",
                stem = "Ratio a_b problem",
                createdAt = 5L
            )
            val unusable = question(
                id = "s_eng_unusable",
                subject = "english",
                year = "2024",
                topic = "Algebra",
                stem = "Hidden 100% question",
                optionB = " ",
                createdAt = 6L
            )
            db.questionDao().upsertAll(listOf(q1, q2, q3, q4, q5, unusable))

            // Blank query + blank filters -> empty page.
            val blank = repo.searchQuestionPage(QuestionSearchFilters())
            assertTrue(blank.items.isEmpty())
            assertEquals(0, blank.total)
            assertFalse(blank.hasMore)
            assertEquals(0, blank.nextOffset)

            // Blank query allowed with a subject filter; normalized slug is case-insensitive.
            // Deterministic order: year DESC, id DESC.
            val math = repo.searchQuestionPage(QuestionSearchFilters(subjectSlug = "Mathematics"))
            assertEquals(listOf(q5.id, q2.id, q3.id), math.items.map { it.id })
            assertEquals(3, math.total)
            assertTrue(math.items.none { it.id == unusable.id })

            val algebra = repo.searchQuestionPage(
                QuestionSearchFilters(subjectSlug = "mathematics", topic = "Algebra")
            )
            assertEquals(listOf(q2.id), algebra.items.map { it.id })
            assertEquals(1, algebra.total)

            val math2023 = repo.searchQuestionPage(
                QuestionSearchFilters(subjectSlug = "mathematics", year = "2023")
            )
            assertEquals(listOf(q3.id), math2023.items.map { it.id })
            assertEquals(1, math2023.total)

            val algebraText = repo.searchQuestionPage(QuestionSearchFilters(query = "Algebra"))
            assertEquals(setOf(q1.id, q2.id), algebraText.items.map { it.id }.toSet())
            assertEquals(2, algebraText.total)

            // LIKE escaping: "%" matches only rows that literally contain a percent sign.
            val percent = repo.searchQuestionPage(QuestionSearchFilters(query = "%"))
            assertEquals(setOf(q1.id, q2.id, q3.id), percent.items.map { it.id }.toSet())
            assertEquals(3, percent.total)

            // LIKE escaping: "_" matches only the row that literally contains an underscore.
            val underscore = repo.searchQuestionPage(QuestionSearchFilters(query = "_"))
            assertEquals(listOf(q5.id), underscore.items.map { it.id })
            assertEquals(1, underscore.total)

            // hasDiagramOnly ignores null and whitespace-only image urls.
            val diagrams = repo.searchQuestionPage(
                QuestionSearchFilters(subjectSlug = "mathematics", hasDiagramOnly = true)
            )
            assertEquals(listOf(q2.id), diagrams.items.map { it.id })
            assertEquals(1, diagrams.total)

            val whitespaceDiagram = repo.searchQuestionPage(
                QuestionSearchFilters(query = "circle", hasDiagramOnly = true)
            )
            assertTrue(whitespaceDiagram.items.isEmpty())
            assertEquals(0, whitespaceDiagram.total)

            // Pagination: total/offset/limit/hasMore/nextOffset.
            val page1 = repo.searchQuestionPage(
                QuestionSearchFilters(subjectSlug = "mathematics"), limit = 2, offset = 0
            )
            assertEquals(listOf(q5.id, q2.id), page1.items.map { it.id })
            assertEquals(3, page1.total)
            assertTrue(page1.hasMore)
            assertEquals(2, page1.nextOffset)

            val page2 = repo.searchQuestionPage(
                QuestionSearchFilters(subjectSlug = "mathematics"), limit = 2, offset = 2
            )
            assertEquals(listOf(q3.id), page2.items.map { it.id })
            assertEquals(3, page2.total)
            assertFalse(page2.hasMore)
            assertEquals(3, page2.nextOffset)

            val clamped = repo.searchQuestionPage(
                QuestionSearchFilters(subjectSlug = "mathematics"), limit = 0, offset = -5
            )
            assertEquals(1, clamped.limit)
            assertEquals(0, clamped.offset)
            assertEquals(1, clamped.items.size)
            assertTrue(clamped.hasMore)
            assertEquals(1, clamped.nextOffset)

            val beyond = repo.searchQuestionPage(
                QuestionSearchFilters(subjectSlug = "mathematics"), limit = 2, offset = 10
            )
            assertTrue(beyond.items.isEmpty())
            assertEquals(3, beyond.total)
            assertFalse(beyond.hasMore)
            assertEquals(10, beyond.nextOffset)

            // Topics for the dropdown: ignore the exact topic filter, NOCASE sorted.
            assertEquals(
                listOf("Algebra", "Geometry", "Ratio_Test"),
                repo.getSearchTopics(QuestionSearchFilters(subjectSlug = "mathematics"))
            )
            assertEquals(
                listOf("Algebra", "Geometry", "Ratio_Test"),
                repo.getSearchTopics(
                    QuestionSearchFilters(subjectSlug = "mathematics", topic = "Algebra")
                )
            )
            assertEquals(
                listOf("Algebra", "Geometry"),
                repo.getSearchTopics(QuestionSearchFilters(query = "100%"))
            )
            assertTrue(repo.getSearchTopics(QuestionSearchFilters()).isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun `search practice caps results and fails cleanly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = UserPreferencesRepository(context)
            val repo = buildRepo(db, prefs)
            val physicsDrill = (0 until 45).map { i ->
                question(
                    id = "sp_${i.toString().padStart(2, '0')}",
                    subject = "physics",
                    year = "2024",
                    topic = "DrillTopic",
                    stem = "Physics drill stem $i",
                    createdAt = 1000L + i
                )
            }
            val english = (0 until 3).map { i ->
                question(
                    id = "se_$i",
                    subject = "english",
                    year = "2024",
                    topic = "DrillTopic",
                    stem = "English drill stem $i",
                    createdAt = 2000L + i
                )
            }
            val unusable = question(
                id = "sp_unusable",
                subject = "physics",
                year = "2024",
                topic = "DrillTopic",
                stem = "Unusable drill",
                optionA = " ",
                createdAt = 3000L
            )
            db.questionDao().upsertAll(physicsDrill + english + listOf(unusable))

            val filters = QuestionSearchFilters(subjectSlug = "physics", topic = "DrillTopic")
            val session = repo.startSearchPractice(filters, limit = 50).getOrThrow()
            assertEquals("Search Practice (40 Qs)", session.entity.title)
            assertEquals(ExamMode.QUICK_20.name, session.entity.mode)
            assertTrue(session.entity.isPracticeMode)
            assertEquals(listOf("physics"), session.subjects)
            assertEquals(40, session.questionsBySubject["physics"]?.size)
            assertEquals(40, session.questionsBySubject.values.sumOf { it.size })
            assertTrue(session.questionsBySubject["physics"]!!.all { it.subject == "physics" })
            assertEquals(2400, session.entity.remainingSeconds)
            assertEquals("Search Practice (40 Qs)", repo.activeExam.first()?.title)

            val small = repo.startSearchPractice(
                QuestionSearchFilters(query = "Physics drill stem 1"),
                limit = 5
            ).getOrThrow()
            val smallCount = small.questionsBySubject.values.sumOf { it.size }
            assertEquals(5, smallCount)
            assertEquals("Search Practice (5 Qs)", small.entity.title)
            assertEquals(300, small.entity.remainingSeconds)

            val blankFailure = repo.startSearchPractice(QuestionSearchFilters())
            assertTrue(blankFailure.isFailure)
            assertTrue(blankFailure.exceptionOrNull()?.message?.isNotBlank() == true)

            val noMatchFailure = repo.startSearchPractice(
                QuestionSearchFilters(query = "zzz_no_such_term")
            )
            assertTrue(noMatchFailure.isFailure)
            assertTrue(noMatchFailure.exceptionOrNull()?.message?.isNotBlank() == true)
        } finally {
            db.close()
        }
    }

    // ---- Diagram practice ----

    @Test
    fun `diagram count scopes to subjects and diagram practice picks only real diagrams`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = UserPreferencesRepository(context)
            val repo = buildRepo(db, prefs)
            val englishDiagrams = (0 until 15).map { i ->
                question(
                    id = "dg_eng_$i",
                    subject = "english",
                    year = "2024",
                    topic = "Diagrams",
                    stem = "English diagram $i",
                    imageUrl = "diagram://eng_$i.png",
                    createdAt = 100L + i
                )
            }
            val mathDiagrams = (0 until 10).map { i ->
                question(
                    id = "dg_math_$i",
                    subject = "mathematics",
                    year = "2024",
                    topic = "Diagrams",
                    stem = "Math diagram $i",
                    imageUrl = "diagram://math_$i.png",
                    createdAt = 200L + i
                )
            }
            val noImage = (0 until 5).map { i ->
                question(
                    id = "dg_plain_$i",
                    subject = "english",
                    year = "2024",
                    topic = "Plain",
                    stem = "Plain $i",
                    createdAt = 300L + i
                )
            }
            val whitespaceImage = (0 until 2).map { i ->
                question(
                    id = "dg_blank_$i",
                    subject = "english",
                    year = "2024",
                    topic = "Diagrams",
                    stem = "Blank image $i",
                    imageUrl = "   ",
                    createdAt = 400L + i
                )
            }
            val unusableDiagram = question(
                id = "dg_unusable",
                subject = "english",
                year = "2024",
                topic = "Diagrams",
                stem = "Unusable diagram",
                imageUrl = "diagram://bad.png",
                optionC = " ",
                createdAt = 500L
            )
            db.questionDao().upsertAll(
                englishDiagrams + mathDiagrams + noImage + whitespaceImage + listOf(unusableDiagram)
            )

            assertEquals(15, repo.countDiagramQuestions(listOf("english")))
            assertEquals(25, repo.countDiagramQuestions(listOf("english", "mathematics")))
            assertEquals(0, repo.countDiagramQuestions(listOf("biology")))

            // Empty subjects resolves the student's saved subjects.
            prefs.saveSelectedSubjects(listOf("english", "biology", "chemistry", "physics"))
            assertEquals(15, repo.countDiagramQuestions())
            prefs.saveSelectedSubjects(listOf("english", "mathematics", "biology", "chemistry"))
            assertEquals(25, repo.countDiagramQuestions())

            val session = repo.startDiagramPractice(listOf("english", "mathematics"), limit = 20)
                .getOrThrow()
            assertEquals("Diagram Practice (20 Qs)", session.entity.title)
            assertEquals(ExamMode.TOPIC_DRILL.name, session.entity.mode)
            assertTrue(session.entity.isPracticeMode)
            assertEquals(20, session.questionsBySubject.values.sumOf { it.size })
            assertEquals(setOf("english", "mathematics"), session.subjects.toSet())
            val all = session.questionsBySubject.values.flatten()
            assertTrue(all.all { !it.imageUrl.isNullOrBlank() })
            assertTrue(
                all.none {
                    it.id == unusableDiagram.id ||
                        it.id.startsWith("dg_blank_") ||
                        it.id.startsWith("dg_plain_")
                }
            )
            assertEquals(20, all.map { it.id }.distinct().size)
            assertEquals(1200, session.entity.remainingSeconds)

            val viaPrefs = repo.startDiagramPractice(limit = 20).getOrThrow()
            assertEquals(20, viaPrefs.questionsBySubject.values.sumOf { it.size })

            val none = repo.startDiagramPractice(listOf("biology"))
            assertTrue(none.isFailure)
            assertTrue(none.exceptionOrNull()?.message?.isNotBlank() == true)
        } finally {
            db.close()
        }
    }

    // ---- Bookmark + flagged practice ----

    @Test
    fun `bookmark plus flagged practice unions distinct usable questions and tolerates missing daos`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = UserPreferencesRepository(context)
            val repo = buildRepo(db, prefs)
            val q1 = question(id = "bf_1", subject = "english", topic = "Concord", stem = "BF 1")
            val q2 = question(id = "bf_2", subject = "physics", topic = "Waves", stem = "BF 2")
            val q3 = question(id = "bf_3", subject = "chemistry", topic = "Gas Laws", stem = "BF 3")
            val unusable = question(
                id = "bf_bad",
                subject = "english",
                topic = "Concord",
                stem = "BF bad",
                optionD = " "
            )
            db.questionDao().upsertAll(listOf(q1, q2, q3, unusable))
            repo.toggleBookmark(q1)
            repo.toggleBookmark(q3)
            repo.toggleBookmark(unusable) // unusable bookmarks are ignored by the query
            repo.setQuestionFlagged(q2, true)
            repo.setQuestionFlagged(q1, true) // overlaps bookmark q1 -> must be deduped
            repo.setQuestionFlagged(unusable, true)

            val session = repo.startBookmarkFlagPractice(limit = 20).getOrThrow()
            assertEquals("Bookmarks + Flagged Practice", session.entity.title)
            assertEquals(ExamMode.TOPIC_DRILL.name, session.entity.mode)
            assertTrue(session.entity.isPracticeMode)
            val ids = session.questionsBySubject.values.flatten().map { it.id }
            assertEquals(setOf(q1.id, q2.id, q3.id), ids.toSet())
            assertEquals(3, ids.size)
            assertEquals(setOf("english", "physics", "chemistry"), session.subjects.toSet())
            assertEquals(300, session.entity.remainingSeconds) // 3*60 clamped to 300 minimum

            val limited = repo.startBookmarkFlagPractice(limit = 2).getOrThrow()
            assertEquals(2, limited.questionsBySubject.values.sumOf { it.size })

            // Remove all flags + bookmarks -> plain-language failure.
            db.bookmarkDao().remove(q1.id)
            db.bookmarkDao().remove(q3.id)
            db.bookmarkDao().remove(unusable.id)
            db.flagDao().remove(q1.id)
            db.flagDao().remove(q2.id)
            db.flagDao().remove(unusable.id)
            val none = repo.startBookmarkFlagPractice()
            assertTrue(none.isFailure)
            assertTrue(none.exceptionOrNull()?.message?.isNotBlank() == true)

            // Repository without flag/report DAOs still works from bookmarks alone.
            db.bookmarkDao().upsert(
                BookmarkedQuestionEntity(
                    questionId = q1.id,
                    subject = q1.subject,
                    topic = q1.topic
                )
            )
            val bookmarkOnlyRepo = buildRepo(db, prefs, includeFlagAndReport = false)
            val bookmarkOnly = bookmarkOnlyRepo.startBookmarkFlagPractice().getOrThrow()
            assertEquals(listOf(q1.id), bookmarkOnly.questionsBySubject.values.flatten().map { it.id })
            assertFalse(bookmarkOnlyRepo.toggleFlag(q1))
            assertNull(bookmarkOnlyRepo.addQuestionReport(q1, "typo"))
            val emptyExport = JSONObject(
                bookmarkOnlyRepo.exportFlaggedAndReportsJson(nowMillis = 7L)
            )
            assertEquals(0, emptyExport.getJSONArray("flags").length())
            assertEquals(0, emptyExport.getJSONArray("reports").length())
        } finally {
            db.close()
        }
    }

    // ---- Single-subject mock ----

    @Test
    fun `single subject mock validates counts with standard 40 minute wiring`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = UserPreferencesRepository(context)
            val repo = buildRepo(db, prefs)
            val physics = (0 until 45).map { i ->
                question(
                    id = "mock_phy_$i",
                    subject = "physics",
                    year = "2024",
                    topic = "Mechanics",
                    stem = "Physics mock $i",
                    createdAt = 1000L + i
                )
            }
            val english = (0 until 45).map { i ->
                question(
                    id = "mock_eng_$i",
                    subject = "english",
                    year = "2024",
                    topic = "Concord",
                    stem = "English mock $i",
                    createdAt = 2000L + i
                )
            }
            val math = (0 until 5).map { i ->
                question(
                    id = "mock_math_$i",
                    subject = "mathematics",
                    year = "2024",
                    topic = "Algebra",
                    stem = "Math mock $i",
                    createdAt = 3000L + i
                )
            }
            db.questionDao().upsertAll(physics + english + math)

            val session = repo.startSingleSubjectMock(
                subjectSlug = "physics",
                questionCount = 40,
                durationMinutes = 40
            ).getOrThrow()
            assertEquals("Physics Mock (40 Qs • 40 min)", session.entity.title)
            assertEquals(ExamMode.STANDARD_40.name, session.entity.mode)
            assertFalse(session.entity.isPracticeMode)
            assertEquals(listOf("physics"), session.subjects)
            assertEquals(40, session.questionsBySubject["physics"]?.size)
            assertNull(session.questionsBySubject["english"])
            assertEquals(40, session.questionsBySubject.values.sumOf { it.size })
            assertEquals(2400, session.entity.remainingSeconds)
            assertEquals("physics", session.entity.subjectsCsv)
            assertTrue(session.questionsBySubject["physics"]!!.all { it.subject == "physics" })
            assertTrue(repo.recentHistory.first().isEmpty())

            val custom = repo.startSingleSubjectMock(
                subjectSlug = "mathematics",
                questionCount = 5,
                durationMinutes = 7
            ).getOrThrow()
            assertEquals("Mathematics Mock (5 Qs • 7 min)", custom.entity.title)
            assertEquals(5, custom.questionsBySubject["mathematics"]?.size)
            assertEquals(420, custom.entity.remainingSeconds)
            assertEquals(ExamMode.STANDARD_40.name, custom.entity.mode)
            assertFalse(custom.entity.isPracticeMode)

            val tooMany = repo.startSingleSubjectMock("physics", questionCount = 46)
            assertTrue(tooMany.isFailure)
            assertTrue(tooMany.exceptionOrNull()?.message?.isNotBlank() == true)

            val invalid = repo.startSingleSubjectMock("astrology")
            assertTrue(invalid.isFailure)
            assertTrue(invalid.exceptionOrNull()?.message?.isNotBlank() == true)
        } finally {
            db.close()
        }
    }

    @Test
    fun `single subject english mock excludes outdated novel questions`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = UserPreferencesRepository(context)
            val repo = buildRepo(db, prefs)
            val valid = (0 until 40).map { i ->
                question(
                    id = "eng_valid_$i",
                    subject = "english",
                    year = "2024",
                    topic = "Concord",
                    stem = "Valid English $i",
                    createdAt = 100L + i
                )
            }
            val novel = question(
                id = "eng_novel",
                subject = "english",
                year = "2024",
                topic = "Past Question (2024)",
                stem = "A question about Sweet Sixteen by Bolaji Abdullahi",
                createdAt = 500L
            )
            db.questionDao().upsertAll(valid + listOf(novel))

            // 41 stored but the retired-novel row is filtered like standard exams.
            val failure = repo.startSingleSubjectMock("english", questionCount = 41)
            assertTrue(failure.isFailure)
            assertTrue(failure.exceptionOrNull()?.message?.isNotBlank() == true)

            val ok = repo.startSingleSubjectMock("english", questionCount = 40).getOrThrow()
            assertEquals(40, ok.questionsBySubject["english"]?.size)
            assertTrue(ok.questionsBySubject["english"]!!.none { it.id == novel.id })
            assertEquals("Use of English Mock (40 Qs • 40 min)", ok.entity.title)
        } finally {
            db.close()
        }
    }
}
