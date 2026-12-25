package com.example

import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.SampleAiTutorRepository
import com.example.data.ai.UnifiedAiTutorRepository
import com.example.data.local.BookmarkedQuestionEntity
import com.example.data.local.BundledAlocImporter
import com.example.data.local.MistakeEntryEntity
import com.example.data.local.NaijaPrepDatabase
import com.example.data.local.QuestionEntity
import com.example.data.local.StarterQuestionSeeder
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.AiProvider
import com.example.data.model.AiProviderConfig
import com.example.data.model.ExamMode
import com.example.data.model.QuestionSource
import com.example.data.model.ThemeMode
import com.example.data.remote.AlocApiClient
import com.example.data.remote.AlocSyllabusPolicy
import com.example.data.remote.MultiProviderAiService
import com.example.data.reminder.StudyReminderNotifier
import com.example.data.reminder.encodeArmedMinutes
import com.example.data.reminder.parseArmedMinutes
import com.example.data.update.AppUpdateRepository
import com.example.data.update.UpdateState
import com.example.data.update.extractSha256FromText
import com.example.data.update.hasPendingUpdateAction
import com.example.data.update.resolveDownloadTarget
import com.example.data.update.shouldReopenUpdateOverlayOnForcedCheck
import com.example.data.repository.StudyRepository
import com.example.ui.viewmodel.PerformanceDashboardViewModel
import com.example.ui.components.formatQuestionHtml
import com.example.ui.viewmodel.ExamScreenState
import com.example.ui.viewmodel.ExamViewModel
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.RapidFlashcardUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("NaijaPrep 2027", appName)
    }

    @Test
    fun `starter seeder includes all four default subjects`() {
        val questions = StarterQuestionSeeder.buildStarterQuestions()
        val subjects = questions.map { it.subject }.toSet()
        assertTrue(subjects.containsAll(listOf("english", "physics", "chemistry", "mathematics")))
        assertTrue(questions.size >= 40)
    }

    @Test
    fun `html formatter strips tags and decodes entities`() {
        val formatted = formatQuestionHtml("H<sub>2</sub>O &amp; 10 m/s<sup>2</sup>")
        assertEquals("H2O & 10 m/s2", formatted.text)
    }

    @Test
    fun `full utme mode targets 60 english and 40 electives`() {
        assertEquals(60, ExamMode.FULL_UTME.targetCountFor("english"))
        assertEquals(40, ExamMode.FULL_UTME.targetCountFor("physics"))
    }

    @Test
    fun `ai provider config applies smart defaults and normalizes custom base url`() {
        assertEquals("gemini-3.5-flash-lite", AiProvider.GEMINI_1.defaultModel)
        assertEquals("llama-3.3-70b-versatile", AiProvider.GROQ.defaultModel)
        assertEquals("google/gemma-4-31b-it:free", AiProvider.OPENROUTER.defaultModel)

        val customConfig = AiProviderConfig(
            provider = AiProvider.CUSTOM_OPENAI,
            apiKey = "sk-test-123",
            modelName = "",
            customBaseUrl = "https://my-proxy.example.com/v1"
        )
        assertTrue(customConfig.isConfigured)
        assertEquals("gpt-4o-mini", customConfig.effectiveModel)
        assertEquals("https://my-proxy.example.com/v1/", customConfig.effectiveBaseUrl)
    }

    @Test
    fun `user preferences persists multi-provider ai config and tracks study streak`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesRepository(context)

        val savedConfig = AiProviderConfig(
            provider = AiProvider.GROQ,
            apiKey = "gsk_sample_key",
            modelName = "llama-3.3-70b-versatile"
        )
        prefs.saveAiProviderConfig(savedConfig)
        val loadedConfig = prefs.aiProviderConfig.first()
        assertEquals(AiProvider.GROQ, loadedConfig.provider)
        assertEquals("gsk_sample_key", loadedConfig.apiKey)
        assertEquals("llama-3.3-70b-versatile", loadedConfig.modelName)

        val dayMs = 86_400_000L
        val baseDay = 20_000L * dayMs + 43_200_000L // midday UTC to avoid boundary issues

        assertEquals(1, prefs.recordCompletedPracticeSession(baseDay))
        assertEquals(1, prefs.recordCompletedPracticeSession(baseDay + 3_600_000L))
        assertEquals(2, prefs.recordCompletedPracticeSession(baseDay + dayMs))
        assertEquals(1, prefs.recordCompletedPracticeSession(baseDay + (4L * dayMs)))

        // Note: DataStore streakInfo evaluates against System.currentTimeMillis()
        val nowStreak = prefs.recordCompletedPracticeSession(System.currentTimeMillis())
        val streakInfo = prefs.studyStreakInfo.first()
        assertTrue(nowStreak >= 1)
        assertTrue(streakInfo.practicedToday)
        assertTrue(streakInfo.longestStreak >= 2)
        assertFalse(streakInfo.currentStreak == 0)
    }

    @Test
    fun `rapid flashcard deck snapshot filters mistakes and toggles mastery`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val prefs = UserPreferencesRepository(context)
            val repo = StudyRepository(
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
            repo.ensureStarterQuestionsSeeded()

            val physicsQ = db.questionDao().getQuestionsForSubject("physics").first()
            val englishQ = db.questionDao().getQuestionsForSubject("english").first()

            db.mistakeDao().upsertMistake(
                MistakeEntryEntity(
                    questionId = physicsQ.id,
                    subject = "physics",
                    lastPickedOption = "b",
                    wrongCount = 2,
                    lastMissedAt = 1000L,
                    mastered = false
                )
            )
            db.mistakeDao().upsertMistake(
                MistakeEntryEntity(
                    questionId = englishQ.id,
                    subject = "english",
                    lastPickedOption = "c",
                    wrongCount = 1,
                    lastMissedAt = 2000L,
                    mastered = false
                )
            )

            val allCards = repo.getUnmasteredMistakesSnapshot(null)
            assertEquals(2, allCards.size)
            assertEquals(1, repo.getUnmasteredMistakesSnapshot("physics").size)

            repo.setMistakeMastered(physicsQ.id, true)
            assertEquals(1, repo.getUnmasteredMistakesSnapshot(null).size)

            repo.setMistakeMastered(physicsQ.id, false)
            assertEquals(2, repo.getUnmasteredMistakesSnapshot(null).size)

            val uiState = RapidFlashcardUiState(
                isLoading = false,
                deck = emptyList(),
                initialDeckSize = 2,
                masteredCount = 2,
                reviewedCount = 4,
                totalRecallMs = 10_000L
            )
            assertTrue(uiState.isSessionComplete)
            assertEquals(2.5f, uiState.averageRecallSeconds, 0.01f)
            assertEquals(0, uiState.remainingCount)
        } finally {
            db.close()
        }
    }

    @Test
    fun `pomodoro focus mode prompts 5 min break at 30 mins and pauses exam timer during break`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesRepository(context)
        assertFalse(prefs.pomodoroFocusEnabled.first())
        prefs.savePomodoroFocusEnabled(true)
        assertTrue(prefs.pomodoroFocusEnabled.first())

        var state = ExamScreenState(
            isLoading = false,
            remainingSeconds = 7200,
            pomodoroEnabled = true,
            pomodoroContinuousSeconds = ExamViewModel.POMODORO_WORK_SECONDS - 1
        )

        // Reaching 30 minutes triggers break prompt
        state = ExamViewModel.advanceExamTimerTick(state)
        assertTrue(state.showPomodoroBreakPrompt)
        assertEquals(ExamViewModel.POMODORO_WORK_SECONDS, state.pomodoroContinuousSeconds)
        assertEquals(7199, state.remainingSeconds)

        // While break prompt is showing, timers stay frozen
        val frozen = ExamViewModel.advanceExamTimerTick(state)
        assertEquals(7199, frozen.remainingSeconds)

        // During active 5-min break, break clock counts down while exam clock pauses
        var onBreak = frozen.copy(
            showPomodoroBreakPrompt = false,
            isOnPomodoroBreak = true,
            pomodoroBreakRemainingSeconds = 300
        )
        onBreak = ExamViewModel.advanceExamTimerTick(onBreak)
        assertEquals(299, onBreak.pomodoroBreakRemainingSeconds)
        assertEquals(7199, onBreak.remainingSeconds)
    }

    @Test
    fun `theme mode persists light dark and system choices in datastore`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesRepository(context)

        assertEquals(ThemeMode.SYSTEM, prefs.themeMode.first())
        prefs.saveThemeMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, prefs.themeMode.first())
        prefs.saveThemeMode(ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, prefs.themeMode.first())
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromName("invalid_mode"))
    }

    @Test
    fun `rolling aloc window shifts dynamically and filters outdated english novels`() {
        assertEquals(2015, AlocSyllabusPolicy.minAllowedYear(2024))
        assertEquals(2015, AlocSyllabusPolicy.minAllowedYear(2026))

        val years2024 = AlocSyllabusPolicy.rollingYearsDescending(2024)
        assertEquals((2024 downTo 2015).toList(), years2024)

        // Reference years past the pinned max never fetch future years; with
        // the ceiling raised to 2025 the window is pinned to 2015..2025 and the
        // 2015 floor is kept so the oldest bundled cells are never dropped.
        assertEquals((2025 downTo 2015).toList(), AlocSyllabusPolicy.rollingYearsDescending(2026))
        assertEquals((2025 downTo 2015).toList(), AlocSyllabusPolicy.rollingYearsDescending(2030))
        assertEquals(2025, AlocSyllabusPolicy.windowMaxYear(2026))

        val sampleJson = """
            {
              "data": [
                {
                  "id": 101,
                  "question": "Old 2015 question",
                  "option": {"a": "A", "b": "B", "c": "C", "d": "D"},
                  "answer": "a",
                  "examyear": "2015"
                },
                {
                  "id": 102,
                  "question": "In Sweet Sixteen, why did Mr Bello write the letter to Aliya?",
                  "option": {"a": "Birthday", "b": "Wedding", "c": "Exam", "d": "Travel"},
                  "answer": "a",
                  "examyear": "2021"
                },
                {
                  "id": 103,
                  "question": "In The Life Changer, what happened to Salma at the university?",
                  "option": {"a": "Sports", "b": "Expulsion", "c": "Scholarship", "d": "Award"},
                  "answer": "b",
                  "examyear": "2022"
                },
                {
                  "id": 104,
                  "question": "In The Lekki Headmaster, how long did Bepo serve at Stardom Schools?",
                  "option": {"a": "5 years", "b": "12 years", "c": "24 years", "d": "40 years"},
                  "answer": "c",
                  "examyear": "2025"
                },
                {
                  "id": 105,
                  "question": "Neither the principal nor the teachers ____ present yesterday.",
                  "option": {"a": "was", "b": "were", "c": "is", "d": "are"},
                  "answer": "b",
                  "examyear": "2016"
                }
              ]
            }
        """.trimIndent()

        val client = AlocApiClient()
        val batch2026 = client.parseAlocResponse(sampleJson, subjectSlug = "english", minYear = 2016)
        assertEquals(2, batch2026.questions.size)
        assertEquals(3, batch2026.filteredOutCount)
        assertEquals(listOf("aloc_english_104", "aloc_english_105"), batch2026.questions.map { it.id })

        val batch2027 = client.parseAlocResponse(sampleJson, subjectSlug = "english", minYear = 2017)
        assertEquals(1, batch2027.questions.size)
        assertEquals(4, batch2027.filteredOutCount)
        assertEquals("aloc_english_104", batch2027.questions.single().id)
    }

    @Test
    fun `cleanupOutdatedAlocQuestions purges old years and retired english novels while keeping starter pack`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val prefs = UserPreferencesRepository(context)
            val repo = StudyRepository(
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
            repo.ensureStarterQuestionsSeeded()
            val starterCount = db.questionDao().countTotal()

            val alocOldYear = QuestionEntity(
                id = "aloc_physics_old_2014",
                subject = "physics",
                year = "2014",
                source = QuestionSource.ALOC.name,
                topic = "Past Question (2014)",
                section = "",
                questionHtml = "Old 2014 physics question",
                optionA = "1",
                optionB = "2",
                optionC = "3",
                optionD = "4",
                correctOption = "a",
                imageUrl = null,
                baseExplanation = "",
                createdAt = 100L
            )
            val alocOldNovel = QuestionEntity(
                id = "aloc_english_old_novel",
                subject = "english",
                year = "2020",
                source = QuestionSource.ALOC.name,
                topic = "Past Question (2020)",
                section = "Based on In Dependence",
                questionHtml = "How did Tayo Ajayi meet Vanessa Richardson?",
                optionA = "Oxford",
                optionB = "Lagos",
                optionC = "Abuja",
                optionD = "Paris",
                correctOption = "a",
                imageUrl = null,
                baseExplanation = "",
                createdAt = 101L
            )
            val alocRecent = QuestionEntity(
                id = "aloc_english_recent_2024",
                subject = "english",
                year = "2024",
                source = QuestionSource.ALOC.name,
                topic = "Past Question (2024)",
                section = "",
                questionHtml = "Choose the word opposite in meaning to candid.",
                optionA = "frank",
                optionB = "deceitful",
                optionC = "open",
                optionD = "bold",
                correctOption = "b",
                imageUrl = null,
                baseExplanation = "",
                createdAt = 102L
            )
            db.questionDao().upsertAll(listOf(alocOldYear, alocOldNovel, alocRecent))
            db.mistakeDao().upsertMistake(
                MistakeEntryEntity(
                    questionId = alocOldYear.id,
                    subject = "physics",
                    lastPickedOption = "b",
                    wrongCount = 1,
                    lastMissedAt = 100L
                )
            )

            val removed = repo.cleanupOutdatedAlocQuestions(referenceYear = 2027)
            assertEquals(2, removed)
            assertEquals(starterCount + 1, db.questionDao().countTotal())
            assertNull(db.questionDao().getQuestionById(alocOldYear.id))
            assertNull(db.questionDao().getQuestionById(alocOldNovel.id))
            assertNotNull(db.questionDao().getQuestionById(alocRecent.id))
            assertNull(db.mistakeDao().getMistakeById(alocOldYear.id))
        } finally {
            db.close()
        }
    }

    @Test
    fun `cleanup keeps legacy bundled biology years despite the 2015 UTME window`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val prefs = UserPreferencesRepository(context)
            val repo = StudyRepository(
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
            val legacyBiology = QuestionEntity(
                id = "aloc_biology_legacy_2003",
                subject = "biology",
                year = "2003",
                source = QuestionSource.ALOC.name,
                topic = "Past Question (2003)",
                section = "",
                questionHtml = "Which organelle is the site of photosynthesis?",
                optionA = "Chloroplast",
                optionB = "Ribosome",
                optionC = "Mitochondrion",
                optionD = "Nucleus",
                correctOption = "a",
                imageUrl = null,
                baseExplanation = "",
                createdAt = 200L
            )
            db.questionDao().upsertAll(listOf(legacyBiology))

            val removed = repo.cleanupOutdatedAlocQuestions(referenceYear = 2027)
            assertEquals(0, removed)
            assertNotNull(db.questionDao().getQuestionById(legacyBiology.id))
        } finally {
            db.close()
        }
    }

    @Test
    fun `cleanup keeps bundled english 2013 and 2014 cells but purges earlier english years`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val prefs = UserPreferencesRepository(context)
            val repo = StudyRepository(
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
            fun alocQuestion(id: String, subject: String, year: Int, text: String) = QuestionEntity(
                id = id,
                subject = subject,
                year = year.toString(),
                source = QuestionSource.ALOC.name,
                topic = "Past Question ($year)",
                section = "",
                questionHtml = text,
                optionA = "A",
                optionB = "B",
                optionC = "C",
                optionD = "D",
                correctOption = "a",
                imageUrl = null,
                baseExplanation = "",
                createdAt = 300L
            )
            val english2012 = alocQuestion("aloc_english_legacy_2012", "english", 2012, "Earlier English question outside the bundle.")
            val english2013 = alocQuestion("aloc_english_legacy_2013", "english", 2013, "Bundled 2013 English comprehension question.")
            val english2014 = alocQuestion("aloc_english_legacy_2014", "english", 2014, "Bundled 2014 English lexis question.")
            val physics2013 = alocQuestion("aloc_physics_old_2013", "physics", 2013, "Physics question that stays outside the window.")
            db.questionDao().upsertAll(listOf(english2012, english2013, english2014, physics2013))

            val removed = repo.cleanupOutdatedAlocQuestions(referenceYear = 2027)
            assertEquals(2, removed)
            assertNull(db.questionDao().getQuestionById(english2012.id))
            assertNull(db.questionDao().getQuestionById(physics2013.id))
            assertNotNull(db.questionDao().getQuestionById(english2013.id))
            assertNotNull(db.questionDao().getQuestionById(english2014.id))
        } finally {
            db.close()
        }
    }

    @Test
    fun `english potters wheel novel questions are retired at parse and cleanup for every year`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val prefs = UserPreferencesRepository(context)
            val repo = StudyRepository(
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

            // Parse-time: The Potter's Wheel is a retired/pre-Lekki novel in 2013 too.
            val sampleJson = """
                {
                  "data": [
                    {
                      "id": 201,
                      "question": "In The Potter's Wheel, why did the village elder oppose the new teacher?",
                      "option": {"a": "A", "b": "B", "c": "C", "d": "D"},
                      "answer": "a",
                      "section": "Questions 21 - 30 are based on Chukwuemeka Ike's The Potter's Wheel",
                      "examyear": "2013"
                    },
                    {
                      "id": 202,
                      "question": "In The Potter's Wheel, what did the protagonist study?",
                      "option": {"a": "A", "b": "B", "c": "C", "d": "D"},
                      "answer": "b",
                      "section": "Questions 21 - 30 are based on Chukwuemeka Ike's The Potter's Wheel",
                      "examyear": "2014"
                    }
                  ]
                }
            """.trimIndent()
            val client = AlocApiClient()
            val batch = client.parseAlocResponse(
                rawJson = sampleJson,
                subjectSlug = "english",
                requestedYear = 2013,
                minYear = AlocSyllabusPolicy.BUNDLED_MIN_YEAR
            )
            assertTrue(batch.questions.isEmpty())
            assertEquals(2, batch.filteredOutCount)
            assertTrue(
                AlocSyllabusPolicy.isOutdatedEnglishNovelQuestion(
                    subjectSlug = "english",
                    questionHtml = "In The Potter's Wheel",
                    section = "Chukwuemeka Ike's The Potter's Wheel",
                    examYear = 2013
                )
            )
            assertTrue(
                AlocSyllabusPolicy.isOutdatedEnglishNovelQuestion(
                    subjectSlug = "english",
                    questionHtml = "In The Potter's Wheel",
                    section = "Chukwuemeka Ike's The Potter's Wheel",
                    examYear = 2014
                )
            )

            fun novelQuestion(id: String, year: Int) = QuestionEntity(
                id = id,
                subject = "english",
                year = year.toString(),
                source = QuestionSource.ALOC.name,
                topic = "Past Question ($year)",
                section = "Questions 21 - 30 are based on Chukwuemeka Ike's The Potter's Wheel",
                questionHtml = "In The Potter's Wheel, what happened in Chapter 2?",
                optionA = "A",
                optionB = "B",
                optionC = "C",
                optionD = "D",
                correctOption = "a",
                imageUrl = null,
                baseExplanation = "",
                createdAt = 400L
            )
            val kept2013 = novelQuestion("aloc_english_potter_2013", 2013)
            val filtered2014 = novelQuestion("aloc_english_potter_2014", 2014)
            db.questionDao().upsertAll(listOf(kept2013, filtered2014))

            val removed = repo.cleanupOutdatedAlocQuestions(referenceYear = 2027)
            assertEquals(2, removed)
            assertNull(db.questionDao().getQuestionById(kept2013.id))
            assertNull(db.questionDao().getQuestionById(filtered2014.id))
        } finally {
            db.close()
        }
    }

    @Test
    fun `blank option legacy aloc rows are quarantined from counts listing and search then cleaned up`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val prefs = UserPreferencesRepository(context)
            val repo = StudyRepository(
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
            val valid = QuestionEntity(
                id = "aloc_biology_valid_2013",
                subject = "biology",
                year = "2013",
                source = QuestionSource.ALOC.name,
                topic = "Past Question (2013)",
                section = "",
                questionHtml = "Which organelle is the site of photosynthesis?",
                optionA = "Chloroplast",
                optionB = "Ribosome",
                optionC = "Mitochondrion",
                optionD = "Nucleus",
                correctOption = "a",
                imageUrl = null,
                baseExplanation = "",
                createdAt = 500L
            )
            val blankOption = QuestionEntity(
                id = "aloc_biology_blank_option_2013",
                subject = "biology",
                year = "2013",
                source = QuestionSource.ALOC.name,
                topic = "Past Question (2013)",
                section = "",
                questionHtml = "Malformed mitosis keyword question with missing option D",
                optionA = "Prophase",
                optionB = "Metaphase",
                optionC = "Anaphase",
                optionD = "   ",
                correctOption = "a",
                imageUrl = null,
                baseExplanation = "",
                createdAt = 501L
            )
            val tabOption = QuestionEntity(
                id = "aloc_biology_tab_option_2013",
                subject = "biology",
                year = "2013",
                source = QuestionSource.ALOC.name,
                topic = "Past Question (2013)",
                section = "",
                questionHtml = "Malformed tab and newline whitespace option question",
                optionA = "Prophase",
                optionB = "Metaphase",
                optionC = "Anaphase",
                optionD = "\t\n",
                correctOption = "a",
                imageUrl = null,
                baseExplanation = "",
                createdAt = 502L
            )
            db.questionDao().upsertAll(listOf(valid, blankOption, tabOption))

            // Listing/year/ids all hide the malformed rows (spaces and ASCII tab/newline).
            assertEquals(listOf(valid.id), db.questionDao().getQuestionsForSubject("biology").map { it.id })
            assertEquals(listOf(valid.id), db.questionDao().getQuestionsForSubjectYear("biology", "2013").map { it.id })
            assertEquals(listOf(valid.id), db.questionDao().getQuestionsByIds(listOf(valid.id, blankOption.id, tabOption.id)).map { it.id })
            assertNull(db.questionDao().getQuestionById(blankOption.id))
            assertNull(db.questionDao().getQuestionById(tabOption.id))

            // Counts exclude it (subject totals and offline year totals).
            assertEquals(1, db.questionDao().countTotal())
            val subjectCounts = db.questionDao().observeSubjectCounts().first().associateBy { it.subject }
            assertEquals(1, subjectCounts["biology"]?.totalCount)
            assertEquals(1, subjectCounts["biology"]?.alocCount)
            val yearCounts = db.questionDao().observeAlocYearCounts().first()
            assertEquals(1, yearCounts.single().questionCount)

            // Search cannot surface it, valid rows remain searchable.
            assertTrue(db.questionDao().searchQuestions("%malformed mitosis keyword%", "", 20).isEmpty())
            assertEquals(
                listOf(valid.id),
                db.questionDao().searchQuestions("%photosynthesis%", "", 20).map { it.id }
            )

            // Bookmarks exclude quarantined rows from lists, ids and counts.
            listOf(valid, blankOption, tabOption).forEach { q ->
                db.bookmarkDao().upsert(
                    BookmarkedQuestionEntity(
                        questionId = q.id,
                        subject = "biology",
                        topic = "Past Question (2013)"
                    )
                )
            }
            assertEquals(listOf(valid.id), db.bookmarkDao().getBookmarkedIds())
            assertEquals(1, db.bookmarkDao().observeBookmarkCount().first())
            assertEquals(listOf(valid.id), db.bookmarkDao().observeBookmarks().first().map { it.questionId })
            assertEquals(listOf(valid.id), db.bookmarkDao().getBookmarksForSubject("biology").map { it.questionId })

            // Unmastered mistake aggregates for the AI coach exclude quarantined rows.
            listOf(valid, blankOption, tabOption).forEach { q ->
                db.mistakeDao().upsertMistake(
                    MistakeEntryEntity(
                        questionId = q.id,
                        subject = "biology",
                        lastPickedOption = "b",
                        wrongCount = 1,
                        lastMissedAt = 600L,
                        mastered = false,
                        topic = if (q.id == valid.id) "Cell Biology" else "Malformed Quarantine"
                    )
                )
            }
            val topicCounts = db.mistakeDao().getUnmasteredTopicCounts(8)
            assertEquals(1, topicCounts.size)
            assertEquals("Cell Biology", topicCounts.single().topic)
            assertEquals(1, topicCounts.single().questionCount)
            val mistakeSubjectCounts = db.mistakeDao().getUnmasteredSubjectCounts()
            assertEquals(1, mistakeSubjectCounts.size)
            assertEquals("biology", mistakeSubjectCounts.single().subject)
            assertEquals(1, mistakeSubjectCounts.single().questionCount)

            // Cleanup deletes malformed ALOC rows and their mistakes; the valid row survives.
            assertEquals(2, repo.cleanupOutdatedAlocQuestions(referenceYear = 2027))
            assertTrue(db.questionDao().getAllAlocQuestions().none { it.id == blankOption.id })
            assertTrue(db.questionDao().getAllAlocQuestions().none { it.id == tabOption.id })
            assertNotNull(db.questionDao().getQuestionById(valid.id))
            assertNull(db.mistakeDao().getMistakeById(blankOption.id))
            assertNull(db.mistakeDao().getMistakeById(tabOption.id))
            assertNotNull(db.mistakeDao().getMistakeById(valid.id))
        } finally {
            db.close()
        }
    }

    @Test
    fun `bundled importer includes legacy biology cells from assets`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val prefs = UserPreferencesRepository(context)
            val importer = BundledAlocImporter(
                context = context,
                questionDao = db.questionDao(),
                prefsRepo = prefs
            )
            val inserted = importer.importIfNeeded()
            assertTrue("expected bundled questions to import, got $inserted", inserted > 1000)
            val biology = db.questionDao().getAllAlocQuestions().filter { it.subject == "biology" }
            assertTrue("expected legacy biology questions, got ${biology.size}", biology.size >= 300)
            assertTrue(biology.any { it.year == "2003" })
            assertTrue(biology.any { it.questionHtml.contains("photosynthesis", ignoreCase = true) })
        } finally {
            db.close()
        }
    }

    @Test
    fun `lekki headmaster sample ai drill returns 10 grounded questions`() = runBlocking {
        val sample = SampleAiTutorRepository()
        val drill = sample.generateTopicDrill(
            subjectSlug = "english",
            topic = "The Lekki Headmaster (JAMB Novel)",
            count = 10
        ).getOrThrow()

        assertEquals(10, drill.questions.size)
        assertTrue(drill.questions.any { it.baseExplanation.contains("Kabir Alabi Garba", ignoreCase = true) })
        assertTrue(drill.questions.any { it.questionHtml.contains("Stardom Schools", ignoreCase = true) || it.optionB.contains("Stardom Schools", ignoreCase = true) })
        assertTrue(drill.questions.none { it.questionHtml.contains("Sweet Sixteen", ignoreCase = true) || it.questionHtml.contains("Life Changer", ignoreCase = true) })
    }

    @Test
    fun `migration 2 to 3 preserves existing exam history data`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "test_migration_2_3.db"
        context.deleteDatabase(dbName)

        val openHelper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS exam_history (" +
                                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                                "mode TEXT NOT NULL, " +
                                "title TEXT NOT NULL, " +
                                "totalCorrect INTEGER NOT NULL, " +
                                "totalQuestions INTEGER NOT NULL, " +
                                "utmeScaledScore INTEGER NOT NULL, " +
                                "breakdownJson TEXT NOT NULL, " +
                                "timingJson TEXT NOT NULL DEFAULT '{}', " +
                                "completedAt INTEGER NOT NULL)"
                        )
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS active_exam_state (" +
                                "id INTEGER PRIMARY KEY NOT NULL DEFAULT 1, " +
                                "mode TEXT NOT NULL, " +
                                "title TEXT NOT NULL, " +
                                "subjectsCsv TEXT NOT NULL, " +
                                "questionIdsBySubjectJson TEXT NOT NULL, " +
                                "answersJson TEXT NOT NULL, " +
                                "flaggedIdsJson TEXT NOT NULL, " +
                                "remainingSeconds INTEGER NOT NULL, " +
                                "currentSubject TEXT NOT NULL, " +
                                "currentIndexInSubject INTEGER NOT NULL, " +
                                "isSubmitted INTEGER NOT NULL, " +
                                "timeSpentJson TEXT NOT NULL DEFAULT '{}', " +
                                "startedAt INTEGER NOT NULL)"
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )

        val dbV2 = openHelper.writableDatabase
        dbV2.execSQL(
            "INSERT INTO exam_history (id, mode, title, totalCorrect, totalQuestions, utmeScaledScore, breakdownJson, timingJson, completedAt) " +
                "VALUES (1, 'FULL_UTME', 'UTME 2025', 120, 180, 260, '{}', '{}', 1700000000000)"
        )
        dbV2.close()

        val openHelperV3 = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                    override fun onCreate(db: SupportSQLiteDatabase) {}
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                        if (oldVersion == 2 && newVersion == 3) {
                            NaijaPrepDatabase.MIGRATION_2_3.migrate(db)
                        }
                    }
                })
                .build()
        )

        val dbV3 = openHelperV3.readableDatabase
        val cursor = dbV3.query("SELECT id, title, isPracticeMode FROM exam_history WHERE id = 1")
        assertTrue(cursor.moveToFirst())
        assertEquals("UTME 2025", cursor.getString(cursor.getColumnIndexOrThrow("title")))
        assertEquals(0, cursor.getInt(cursor.getColumnIndexOrThrow("isPracticeMode")))
        cursor.close()
        dbV3.close()
    }

    @Test
    fun `practice sessions never appear in stats averages or 400 figures`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val prefs = UserPreferencesRepository(context)
            val repo = StudyRepository(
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

            // Insert 1 official Exam Mode session (280/400)
            db.examHistoryDao().insertHistory(
                com.example.data.local.ExamHistoryEntity(
                    mode = "FULL_UTME",
                    title = "Full UTME Exam",
                    totalCorrect = 140,
                    totalQuestions = 180,
                    utmeScaledScore = 280,
                    breakdownJson = "[]",
                    isPracticeMode = false
                )
            )

            // Insert 2 Practice Mode sessions
            db.examHistoryDao().insertHistory(
                com.example.data.local.ExamHistoryEntity(
                    mode = "QUICK_20",
                    title = "Quick Practice",
                    totalCorrect = 18,
                    totalQuestions = 20,
                    utmeScaledScore = 0,
                    breakdownJson = "[]",
                    isPracticeMode = true
                )
            )

            val vm = PerformanceDashboardViewModel(repo)
            // WhileSubscribed upstream runs on Dispatchers.Main; keep a collector alive
            // and pump the Robolectric main looper so stateIn can emit.
            var state: com.example.ui.viewmodel.PerformanceDashboardState? = null
            val collector = CoroutineScope(Dispatchers.Main).launch {
                vm.uiState.collect { if (it.totalSessions > 0) state = it }
            }
            try {
                val deadline = System.currentTimeMillis() + 10_000L
                while (state == null && System.currentTimeMillis() < deadline) {
                    shadowOf(Looper.getMainLooper()).idle()
                    Thread.sleep(25)
                }
            } finally {
                collector.cancel()
            }
            assertNotNull("dashboard never emitted history state", state)
            state!!

            // Dashboard average and best must strictly equal 280, ignore practice 0 scores
            assertEquals(1, state.last10Sessions.size)
            assertEquals(280, state.averageScore)
            assertEquals(280, state.bestScore)
            assertEquals(280, state.last10Sessions.single().scoreOutOf400)
        } finally {
            db.close()
        }
    }

    @Test
    fun `onboarding gate waits for loaded profile then stays complete after save`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val prefs = UserPreferencesRepository(context)
            val repo = StudyRepository(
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
            val vm = MainViewModel(repo)

            // Before DataStore answers, the gate must stay "not loaded" (splash), never onboarding.
            assertFalse(vm.hubState.value.profileLoaded)

            // HubUiState is WhileSubscribed, so keep a collector alive while we idle the main looper.
            val collector = CoroutineScope(Dispatchers.Main).launch { vm.hubState.collect { } }
            try {
                fun awaitLoadedAfter(save: Boolean) {
                    val deadline = System.currentTimeMillis() + 10_000L
                    while (System.currentTimeMillis() < deadline) {
                        shadowOf(Looper.getMainLooper()).idle()
                        val state = vm.hubState.value
                        if (state.profileLoaded && (!save || state.studentProfile.hasCompletedOnboarding)) return
                        Thread.sleep(25)
                    }
                }

                awaitLoadedAfter(save = false)
                assertTrue(vm.hubState.value.profileLoaded)
                assertEquals(
                    prefs.studentProfile.first().hasCompletedOnboarding,
                    vm.hubState.value.studentProfile.hasCompletedOnboarding
                )

                prefs.saveStudentProfile("Nancy", 300, listOf("english", "biology", "chemistry", "physics"))
                awaitLoadedAfter(save = true)
                assertTrue(vm.hubState.value.profileLoaded)
                assertEquals("Nancy", vm.hubState.value.studentProfile.studentName)
                assertTrue(vm.hubState.value.studentProfile.hasCompletedOnboarding)
            } finally {
                collector.cancel()
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun `retry after failed download resolves sha256 and version from remembered target`() {
        val remembered = UpdateState.Available(
            version = "1.2.0",
            notes = "notes",
            apkUrl = "https://example.com/app-update-v1.2.0.apk",
            sizeBytes = 1234L,
            sha256 = "a".repeat(64)
        )

        // Dialog is in Error after a failed download: no Available state, only the remembered target.
        val (sha, version) = resolveDownloadTarget(
            requestedUrl = remembered.apkUrl,
            requestedSha = null,
            requestedVersion = null,
            available = null,
            remembered = remembered
        )
        assertEquals(remembered.sha256, sha)
        assertEquals(remembered.version, version)

        // A remembered target for a different URL never leaks its checksum/version.
        val (otherSha, otherVersion) = resolveDownloadTarget(
            requestedUrl = "https://example.com/other.apk",
            requestedSha = null,
            requestedVersion = null,
            available = null,
            remembered = remembered
        )
        assertNull(otherSha)
        assertNull(otherVersion)

        // A live Available state wins over the remembered target.
        val available = remembered.copy(version = "1.3.0", sha256 = "b".repeat(64))
        val (liveSha, liveVersion) = resolveDownloadTarget(
            requestedUrl = remembered.apkUrl,
            requestedSha = null,
            requestedVersion = null,
            available = available,
            remembered = remembered
        )
        assertEquals(available.sha256, liveSha)
        assertEquals(available.version, liveVersion)

        // A live Available state for a different URL must not supply its checksum/version.
        val mismatchedAvailable = available.copy(
            apkUrl = "https://example.com/app-update-v9.9.9.apk",
            version = "1.4.0",
            sha256 = "c".repeat(64)
        )
        val (mismatchSha, mismatchVersion) = resolveDownloadTarget(
            requestedUrl = remembered.apkUrl,
            requestedSha = null,
            requestedVersion = null,
            available = mismatchedAvailable,
            remembered = remembered
        )
        assertEquals(remembered.sha256, mismatchSha)
        assertEquals(remembered.version, mismatchVersion)

        val (unmatchedSha, unmatchedVersion) = resolveDownloadTarget(
            requestedUrl = "https://example.com/other.apk",
            requestedSha = null,
            requestedVersion = null,
            available = mismatchedAvailable,
            remembered = remembered
        )
        assertNull(unmatchedSha)
        assertNull(unmatchedVersion)
    }

    @Test
    fun `sha256 fallback accepts hyphenated and equals release body formats`() {
        val lower = "a1b2c3d4".repeat(8)
        val mixed = "aB1cD2e3".repeat(8)
        assertEquals(lower, extractSha256FromText("SHA-256: $lower"))
        assertEquals(mixed.lowercase(), extractSha256FromText("sha256=$mixed"))
        assertEquals(mixed.lowercase(), extractSha256FromText("sha-256 = $mixed"))
        assertEquals(lower, extractSha256FromText("SHA256:$lower"))

        val releaseNotes = """
            NaijaPrep v1.1.1
            - Reminder improvements
            SHA-256: $lower
            Download the APK below.
        """.trimIndent()
        assertEquals(lower, extractSha256FromText(releaseNotes))

        assertNull(extractSha256FromText("SHA-256: not-a-hash"))
        assertNull(extractSha256FromText("SHA-256: " + "a".repeat(63)))
        assertNull(extractSha256FromText("no checksum here"))
        assertNull(extractSha256FromText("   "))
        assertNull(extractSha256FromText(null))
    }

    @Test
    fun `inactivity hours persist clamped between six and one hundred sixty eight hours`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesRepository(context)
        val original = prefs.reminderSettings.first()
        try {
            prefs.saveReminderSettings(original.copy(inactivityHours = 48))
            assertEquals(48, prefs.reminderSettings.first().inactivityHours)
            prefs.saveReminderSettings(original.copy(inactivityHours = 1))
            assertEquals(6, prefs.reminderSettings.first().inactivityHours)
            prefs.saveReminderSettings(original.copy(inactivityHours = 999))
            assertEquals(168, prefs.reminderSettings.first().inactivityHours)
        } finally {
            prefs.saveReminderSettings(original)
            // saveReminderSettings removes dismissedEpochDay while reminders are
            // enabled, so restore that part of the snapshot too for later tests.
            if (original.dismissedEpochDay >= 0L) {
                prefs.markRemindersDoneForToday()
            } else {
                prefs.clearRemindersDoneForToday()
            }
        }
    }

    @Test
    fun `armed reminder minutes encode dedupe and reject invalid values`() {
        assertEquals("390,1110", encodeArmedMinutes(listOf(1110, 390, 390, -5, 1440)))
        assertEquals("", encodeArmedMinutes(emptyList()))
        assertEquals(setOf(390, 1110), parseArmedMinutes(" 1110, 390 ,bad,-1,1440 "))
        assertEquals(emptySet<Int>(), parseArmedMinutes(null))
        assertEquals(emptySet<Int>(), parseArmedMinutes(""))
    }

    @Test
    fun `reminder deep link is consumed once and never replays on recreation`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(StudyReminderNotifier.EXTRA_NAVIGATE_TO, StudyReminderNotifier.NAV_DAILY_SPRINT)

        assertEquals(StudyReminderNotifier.NAV_DAILY_SPRINT, consumeDeepLinkTarget(intent))
        assertFalse(intent.hasExtra(StudyReminderNotifier.EXTRA_NAVIGATE_TO))

        // Recreation or a later onNewIntent sees no extra, so the sprint cannot restart.
        assertNull(consumeDeepLinkTarget(intent))
        assertNull(consumeDeepLinkTarget(Intent(context, MainActivity::class.java)))
        assertNull(consumeDeepLinkTarget(null))
    }

    @Test
    fun `update repository is shared across activity re creation`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertSame(
            AppUpdateRepository.getInstance(context),
            AppUpdateRepository.getInstance(context)
        )
    }

    @Test
    fun `ready to install update stays reachable from pill settings and forced check`() {
        val apk = java.io.File("app-update-v1.2.0.apk")
        val available = UpdateState.Available(
            version = "1.2.0",
            notes = "notes",
            apkUrl = "https://example.com/a.apk",
            sizeBytes = 1L,
            sha256 = "a".repeat(64)
        )
        // Pill and Settings render an entry for Available, Downloading and ReadyToInstall.
        assertTrue(available.hasPendingUpdateAction())
        assertTrue(UpdateState.Downloading(0.5f).hasPendingUpdateAction())
        assertTrue(UpdateState.ReadyToInstall(apk).hasPendingUpdateAction())
        assertFalse(UpdateState.Idle.hasPendingUpdateAction())
        assertFalse(UpdateState.Checking.hasPendingUpdateAction())
        assertFalse(UpdateState.UpToDate.hasPendingUpdateAction())
        assertFalse(UpdateState.Error("boom").hasPendingUpdateAction())

        // Forced Check cannot replace an active download/ready APK: it must
        // reopen the overlay/install path instead of returning silently.
        assertTrue(UpdateState.ReadyToInstall(apk).shouldReopenUpdateOverlayOnForcedCheck())
        assertTrue(UpdateState.Downloading(0.2f).shouldReopenUpdateOverlayOnForcedCheck())
        assertFalse(available.shouldReopenUpdateOverlayOnForcedCheck())
        assertFalse(UpdateState.Idle.shouldReopenUpdateOverlayOnForcedCheck())
        assertFalse(UpdateState.UpToDate.shouldReopenUpdateOverlayOnForcedCheck())
        assertFalse(UpdateState.Error("boom").shouldReopenUpdateOverlayOnForcedCheck())
    }
}
