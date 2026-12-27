package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.UnifiedAiTutorRepository
import com.example.data.local.ActiveExamEntity
import com.example.data.local.MistakeEntryEntity
import com.example.data.local.NaijaPrepDatabase
import com.example.data.local.QuestionEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.ExamMode
import com.example.data.remote.MultiProviderAiService
import com.example.data.repository.LoadedExamSession
import com.example.data.repository.StudyRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Covers the v1.2.0 fast-submit path: one exam submit must grade in memory and write
 * everything (mistakes, retake masteries, history) in one batch transaction, and a
 * repeated submit must stay idempotent.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GradingBatchTest {

    private fun question(index: Int): QuestionEntity = QuestionEntity(
        id = "grade_q_$index",
        subject = "physics",
        year = "2024",
        source = "test",
        topic = "Mechanics",
        section = "",
        questionHtml = "<p>Question $index?</p>",
        optionA = "One",
        optionB = "Two",
        optionC = "Three",
        optionD = "Four",
        correctOption = "a",
        createdAt = index.toLong()
    )

    private fun repoFor(db: NaijaPrepDatabase, prefs: UserPreferencesRepository): StudyRepository =
        StudyRepository(
            questionDao = db.questionDao(),
            mistakeDao = db.mistakeDao(),
            activeExamDao = db.activeExamDao(),
            examHistoryDao = db.examHistoryDao(),
            bookmarkDao = db.bookmarkDao(),
            aiCacheDao = db.aiCacheDao(),
            topicLessonDao = db.topicLessonDao(),
            prefsRepo = prefs,
            aiTutorRepository = UnifiedAiTutorRepository(prefs, MultiProviderAiService()),
            database = db
        )

    private fun session(
        mode: ExamMode,
        title: String,
        questions: List<QuestionEntity>
    ) = LoadedExamSession(
        entity = ActiveExamEntity(
            mode = mode.name,
            title = title,
            subjectsCsv = "physics",
            questionIdsBySubjectJson = "{}",
            answersJson = "{}",
            flaggedIdsJson = "[]",
            remainingSeconds = 0,
            currentSubject = "physics",
            currentIndexInSubject = 0,
            isSubmitted = false
        ),
        subjects = listOf("physics"),
        questionsBySubject = mapOf("physics" to questions),
        answers = emptyMap(),
        flaggedIds = emptySet()
    )

    @Test
    fun `one submit grades a full exam in one batch write and stays idempotent`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = UserPreferencesRepository(context)
            val repo = repoFor(db, prefs)
            val questions = (1..60).map { question(it) }
            db.questionDao().upsertAll(questions)

            // Pre-existing rows prove the batch merges with old spaced-repetition state.
            db.mistakeDao().upsertMistake(
                MistakeEntryEntity(
                    questionId = "grade_q_11",
                    subject = "physics",
                    lastPickedOption = "c",
                    wrongCount = 3,
                    lastMissedAt = 10L,
                    mastered = false,
                    easeFactor = 2.1,
                    intervalDays = 4,
                    repetitions = 3,
                    dueEpochDay = 17000L,
                    topic = "Mechanics"
                )
            )
            db.mistakeDao().upsertMistake(
                MistakeEntryEntity(
                    questionId = "grade_q_12",
                    subject = "physics",
                    lastPickedOption = "d",
                    wrongCount = 1,
                    lastMissedAt = 20L,
                    mastered = true,
                    topic = "Mechanics"
                )
            )

            // 10 answered correctly, 50 wrong or skipped.
            val answers: Map<String, String> =
                questions.take(10).associate { it.id to "a" } +
                    questions.drop(10).associate { it.id to "b" }

            // Real flow: starting the exam has already persisted the active exam row.
            val examSession = session(ExamMode.FULL_UTME, "Batch Grading Exam", questions)
            db.activeExamDao().saveActiveExam(examSession.entity)

            val summaries = repo.submitAndGradeExam(
                session = examSession,
                answers = answers,
                flaggedIds = emptySet(),
                remainingSeconds = 0,
                currentSubject = "physics",
                currentIndexInSubject = 0,
                elapsedSeconds = 300
            )

            assertEquals(1, summaries.size)
            assertEquals(10, summaries.first().correct)
            assertEquals(60, summaries.first().total)

            // 50 missed questions → one mistake row each; the 10 correct ones are absent.
            val unmastered = db.mistakeDao().getUnmasteredMistakesOnce()
            assertEquals(50, unmastered.size)
            assertEquals(50, unmastered.map { it.entry.questionId }.distinct().size)
            for (i in 1..10) {
                assertNull(db.mistakeDao().getMistakeById("grade_q_$i"))
            }

            // Existing mistake: count increments once, SM-2 schedule kept, picked updated.
            val q11 = db.mistakeDao().getMistakeById("grade_q_11")!!
            assertEquals(4, q11.wrongCount)
            assertFalse(q11.mastered)
            assertEquals("b", q11.lastPickedOption)
            assertEquals(2.1, q11.easeFactor, 0.001)
            assertEquals(4, q11.intervalDays)
            assertEquals(3, q11.repetitions)
            assertEquals(17000L, q11.dueEpochDay)
            assertEquals("Mechanics", q11.topic)

            // Mastered mistake that is missed again reopens in the bank.
            val q12 = db.mistakeDao().getMistakeById("grade_q_12")!!
            assertFalse(q12.mastered)
            assertEquals(2, q12.wrongCount)

            val history = db.examHistoryDao().getRecentHistoryOnce()
            assertEquals(1, history.size)
            assertEquals(10, history.first().totalCorrect)
            assertEquals(60, history.first().totalQuestions)

            // A second submit (double tap / race) must not duplicate history or mistakes.
            val second = repo.submitAndGradeExam(
                session = session(ExamMode.FULL_UTME, "Batch Grading Exam", questions),
                answers = answers,
                flaggedIds = emptySet(),
                remainingSeconds = 0,
                currentSubject = "physics",
                currentIndexInSubject = 0,
                elapsedSeconds = 300
            )
            assertEquals(10, second.first().correct)
            assertEquals(50, db.mistakeDao().getUnmasteredMistakesOnce().size)
            assertEquals(4, db.mistakeDao().getMistakeById("grade_q_11")!!.wrongCount)
            assertEquals(1, db.examHistoryDao().getRecentHistoryOnce().size)
        } finally {
            db.close()
        }
    }

    @Test
    fun `mistake retake submit masteries correct answers and records wrong ones in one batch`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = UserPreferencesRepository(context)
            val repo = repoFor(db, prefs)
            val questions = (1..4).map { question(it) }
            db.questionDao().upsertAll(questions)
            questions.forEach { q ->
                db.mistakeDao().upsertMistake(
                    MistakeEntryEntity(
                        questionId = q.id,
                        subject = q.subject,
                        lastPickedOption = "c",
                        wrongCount = 2,
                        mastered = false,
                        topic = q.topic
                    )
                )
            }

            val answers = mapOf(
                "grade_q_1" to "a",
                "grade_q_2" to "a",
                "grade_q_3" to "a",
                "grade_q_4" to "d" // wrong (correct is a)
            )
            repo.submitAndGradeExam(
                session = session(ExamMode.MISTAKE_RETAKE, "Mistake Retake", questions),
                answers = answers,
                flaggedIds = emptySet(),
                remainingSeconds = 0,
                currentSubject = "physics",
                currentIndexInSubject = 0
            )

            for (i in 1..3) {
                val entry = db.mistakeDao().getMistakeById("grade_q_$i")!!
                assertTrue("q$i should graduate", entry.mastered)
            }
            val q4 = db.mistakeDao().getMistakeById("grade_q_4")!!
            assertFalse(q4.mastered)
            assertEquals(3, q4.wrongCount)
            assertEquals("d", q4.lastPickedOption)
            assertEquals(1, db.examHistoryDao().getRecentHistoryOnce().size)
        } finally {
            db.close()
        }
    }
}
