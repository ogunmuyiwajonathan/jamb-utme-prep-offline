package com.example

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.UnifiedAiTutorRepository
import com.example.data.local.NaijaPrepDatabase
import com.example.data.local.QuestionEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.QuestionSource
import com.example.data.remote.MultiProviderAiService
import com.example.data.repository.StudyRepository
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomExamCountTest {

    private fun buildRepository(
        db: NaijaPrepDatabase,
        prefs: UserPreferencesRepository
    ) = StudyRepository(
        questionDao = db.questionDao(),
        mistakeDao = db.mistakeDao(),
        activeExamDao = db.activeExamDao(),
        examHistoryDao = db.examHistoryDao(),
        bookmarkDao = db.bookmarkDao(),
        aiCacheDao = db.aiCacheDao(),
        topicLessonDao = db.topicLessonDao(),
        prefsRepo = prefs,
        aiTutorRepository = UnifiedAiTutorRepository(prefs, MultiProviderAiService())
    )

    private fun seedQuestions(subject: String, count: Int): List<QuestionEntity> =
        (0 until count).map { index ->
            QuestionEntity(
                id = "count_test_${subject}_$index",
                subject = subject,
                year = "2024",
                source = QuestionSource.STARTER.name,
                topic = "Count Test Topic",
                section = "",
                questionHtml = "Practice question $index for $subject?",
                optionA = "Option A",
                optionB = "Option B",
                optionC = "Option C",
                optionD = "Option D",
                correctOption = "a",
                imageUrl = null,
                baseExplanation = "",
                createdAt = 1000L + index
            )
        }

    private fun awaitMain(timeoutMs: Long = 10_000L, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return true
            Thread.sleep(25)
        }
        return condition()
    }

    @Test
    fun `english uses its own count and electives share the other count`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val prefs = UserPreferencesRepository(context)
            val repo = buildRepository(db, prefs)
            db.questionDao().upsertAll(
                seedQuestions("english", 6) +
                    seedQuestions("mathematics", 5) +
                    seedQuestions("physics", 5) +
                    seedQuestions("chemistry", 5)
            )

            val session = repo.startCustomExam(
                englishQuestionCount = 3,
                otherQuestionCount = 2,
                timeMinutes = 30,
                subjects = listOf("english", "mathematics", "physics", "chemistry")
            ).getOrThrow()

            assertEquals(3, session.questionsBySubject["english"]?.size)
            assertEquals(2, session.questionsBySubject["mathematics"]?.size)
            assertEquals(2, session.questionsBySubject["physics"]?.size)
            assertEquals(2, session.questionsBySubject["chemistry"]?.size)
            assertEquals(9, session.questionsBySubject.values.sumOf { it.size })
            assertTrue(session.entity.title.contains("Custom Exam (9 Qs)"))
            assertEquals(30 * 60, session.entity.remainingSeconds)
        } finally {
            db.close()
        }
    }

    @Test
    fun `practice accepts more than four explicit subjects without touching saved prefs`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val prefs = UserPreferencesRepository(context)
            val savedCombo = listOf("english", "mathematics", "chemistry", "physics")
            prefs.saveSelectedSubjects(savedCombo)
            assertEquals(savedCombo, prefs.selectedSubjects.first())

            val repo = buildRepository(db, prefs)
            val practiceSubjects = listOf("english", "mathematics", "physics", "chemistry", "biology", "government")
            db.questionDao().upsertAll(
                seedQuestions("english", 6) +
                    seedQuestions("mathematics", 5) +
                    seedQuestions("physics", 5) +
                    seedQuestions("chemistry", 5) +
                    seedQuestions("biology", 5) +
                    seedQuestions("government", 5)
            )

            val session = repo.startCustomExam(
                englishQuestionCount = 2,
                otherQuestionCount = 1,
                timeMinutes = 30,
                isPracticeMode = true,
                subjects = practiceSubjects
            ).getOrThrow()

            assertEquals(practiceSubjects, session.subjects)
            assertEquals(2, session.questionsBySubject["english"]?.size)
            practiceSubjects.drop(1).forEach { slug ->
                assertEquals("$slug should have 1 question", 1, session.questionsBySubject[slug]?.size)
            }
            assertEquals(7, session.questionsBySubject.values.sumOf { it.size })
            assertTrue(session.entity.title.contains("Custom Practice (7 Qs)"))
            assertTrue(session.entity.isPracticeMode)
            // The saved 4-subject UTME combo stays untouched.
            assertEquals(savedCombo, prefs.selectedSubjects.first())
        } finally {
            db.close()
        }
    }

    @Test
    fun `practice english only session returns the requested english count`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val prefs = UserPreferencesRepository(context)
            val repo = buildRepository(db, prefs)
            db.questionDao().upsertAll(seedQuestions("english", 6))

            val session = repo.startCustomExam(
                englishQuestionCount = 4,
                otherQuestionCount = 1,
                timeMinutes = 30,
                isPracticeMode = true,
                subjects = listOf("english")
            ).getOrThrow()

            assertEquals(listOf("english"), session.subjects)
            assertEquals(4, session.questionsBySubject["english"]?.size)
            assertEquals(4, session.questionsBySubject.values.sumOf { it.size })
            assertTrue(session.entity.title.contains("Custom Practice (4 Qs)"))
        } finally {
            db.close()
        }
    }

    @Test
    fun `viewmodel practice keeps saved combo while custom exam saves new combo`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val prefs = UserPreferencesRepository(context)
            val savedCombo = listOf("english", "biology", "chemistry", "physics")
            prefs.saveSelectedSubjects(savedCombo)
            val repo = buildRepository(db, prefs)
            db.questionDao().upsertAll(
                seedQuestions("english", 6) +
                    seedQuestions("mathematics", 5) +
                    seedQuestions("physics", 5) +
                    seedQuestions("chemistry", 5) +
                    seedQuestions("biology", 5) +
                    seedQuestions("government", 5)
            )

            val vm = MainViewModel(repo)

            var practiceReady = false
            vm.startCustomExamWithSubjects(
                englishQuestionCount = 2,
                otherQuestionCount = 1,
                timeMinutes = 30,
                subjects = listOf("english", "mathematics", "physics", "chemistry", "biology", "government"),
                isPracticeMode = true,
                examYear = "AUTO"
            ) { practiceReady = true }
            assertTrue("practice session never became ready", awaitMain { practiceReady })
            assertEquals(savedCombo, prefs.selectedSubjects.first())

            val customCombo = listOf("english", "mathematics", "chemistry", "physics")
            var customReady = false
            vm.startCustomExamWithSubjects(
                englishQuestionCount = 3,
                otherQuestionCount = 2,
                timeMinutes = 45,
                subjects = customCombo,
                isPracticeMode = false,
                examYear = "AUTO"
            ) { customReady = true }
            assertTrue("custom session never became ready", awaitMain { customReady })
            assertEquals(customCombo, prefs.selectedSubjects.first())

            val session = repo.loadActiveExamSession().getOrThrow()
            assertNotNull(session.entity.title)
            assertEquals(3, session.questionsBySubject["english"]?.size)
            assertEquals(2, session.questionsBySubject["mathematics"]?.size)
        } finally {
            db.close()
        }
    }
}
