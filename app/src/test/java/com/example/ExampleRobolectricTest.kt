package com.example

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.SampleAiTutorRepository
import com.example.data.ai.UnifiedAiTutorRepository
import com.example.data.local.BundledAlocImporter
import com.example.data.local.MistakeEntryEntity
import com.example.data.local.NaijaPrepDatabase
import com.example.data.local.QuestionEntity
import com.example.data.local.StarterQuestionSeeder
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.AiProvider
import com.example.data.model.AiProviderConfig
import com.example.data.model.AlocSyncCheckpoint
import com.example.data.model.ExamMode
import com.example.data.model.QuestionSource
import com.example.data.model.SubjectSyncStatus
import com.example.data.model.ThemeMode
import com.example.data.remote.AlocApiClient
import com.example.data.remote.AlocFetchException
import com.example.data.remote.AlocSyllabusPolicy
import com.example.data.remote.AlocYearBatch
import com.example.data.remote.MultiProviderAiService
import com.example.data.repository.AlocSyncProgressSnapshot
import com.example.data.repository.StudyRepository
import com.example.ui.components.calculateAlocSyncProgressPercent
import com.example.ui.viewmodel.PerformanceDashboardViewModel
import com.example.ui.components.formatQuestionHtml
import com.example.ui.components.resolveSubjectSyncStates
import com.example.ui.viewmodel.AlocDownloadState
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
                alocApiClient = AlocApiClient(),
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
    fun `rolling 10 year aloc window shifts dynamically and filters outdated english novels`() {
        assertEquals(2015, AlocSyllabusPolicy.minAllowedYear(2024))
        assertEquals(2015, AlocSyllabusPolicy.minAllowedYear(2026))

        val years2024 = AlocSyllabusPolicy.rollingYearsDescending(2024)
        assertEquals((2024 downTo 2015).toList(), years2024)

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
                alocApiClient = AlocApiClient(),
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
                alocApiClient = AlocApiClient(),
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
                alocApiClient = AlocApiClient(),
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
    fun `aloc offline downloader pauses on key limit and resumes with new key without restarting`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val prefs = UserPreferencesRepository(context)
            prefs.clearAlocSyncCheckpoint()

            val callLog = mutableListOf<Triple<String, String, Int?>>()
            val fakeAlocClient = object : AlocApiClient() {
                override suspend fun fetchQuestionsForYear(
                    accessToken: String,
                    subjectSlug: String,
                    year: Int?,
                    minYear: Int,
                    targetCount: Int
                ): Result<AlocYearBatch> {
                    callLog.add(Triple(accessToken, subjectSlug, year))
                    if (accessToken == "key_1" && subjectSlug == "physics" && year == 2024) {
                        return Result.failure(
                            AlocFetchException(
                                isLimitOrAuthError = true,
                                message = "ALOC key limit reached (HTTP 429)"
                            )
                        )
                    }
                    val q = QuestionEntity(
                        id = "aloc_${subjectSlug}_${year}",
                        subject = subjectSlug,
                        year = year.toString(),
                        source = QuestionSource.ALOC.name,
                        topic = "Past Question ($year)",
                        section = "",
                        questionHtml = "Sample $subjectSlug question for $year",
                        optionA = "A",
                        optionB = "B",
                        optionC = "C",
                        optionD = "D",
                        correctOption = "a",
                        imageUrl = null,
                        baseExplanation = "",
                        createdAt = System.currentTimeMillis()
                    )
                    return Result.success(AlocYearBatch(questions = listOf(q), filteredOutCount = 0))
                }
            }

            val repo = StudyRepository(
                questionDao = db.questionDao(),
                mistakeDao = db.mistakeDao(),
                activeExamDao = db.activeExamDao(),
                examHistoryDao = db.examHistoryDao(),
                bookmarkDao = db.bookmarkDao(),
                aiCacheDao = db.aiCacheDao(),
                topicLessonDao = db.topicLessonDao(),
                prefsRepo = prefs,
                alocApiClient = fakeAlocClient,
                aiTutorRepository = UnifiedAiTutorRepository(prefs, MultiProviderAiService())
            )
            val subjects = listOf("english", "physics")

            // Tap 1 with key_1: completes all 6 years of english (2026..2021), then hits 429 on physics 2024
            val firstReport = repo.downloadAlocOfflinePack(
                token = "key_1",
                subjects = subjects,
                callsPerSubject = 6,
                referenceYear = 2026,
                onProgress = { _ -> }
            ).getOrThrow()

            assertNotNull(firstReport.pausedCheckpoint)
            assertEquals(1, firstReport.pausedCheckpoint?.subjectIndex)
            assertEquals(2, firstReport.pausedCheckpoint?.yearIndex) // 2026(0), 2025(1), 2024(2)
            assertEquals(8, firstReport.totalFetched) // 6 english + 2 physics (2026, 2025)
            assertEquals(8, firstReport.successfullyFetchedUnits)
            assertEquals(22, firstReport.totalExpectedUnits) // 2 subjects * 11 years
            assertEquals("Physics (2024)", firstReport.pausedCheckpoint?.resumedFromLabel)
            assertFalse(firstReport.isKeySwapResumed)
            assertEquals(SubjectSyncStatus.SYNCED, firstReport.subjectStates["english"]?.status)
            assertEquals(6, firstReport.subjectStates["english"]?.completedBatches)
            assertEquals(SubjectSyncStatus.PAUSED, firstReport.subjectStates["physics"]?.status)
            assertEquals("2024", firstReport.subjectStates["physics"]?.currentYearLabel)

            // Swap ALOC key in settings without resetting checkpoint
            repo.saveAlocToken("key_2")
            assertTrue(prefs.alocSyncCheckpoint.first().keySwapped)
            callLog.clear()

            // Tap 2 with key_2: must resume directly at physics 2024..2021 (4 calls) without repeating english or physics 2026/2025
            val snapshots = mutableListOf<AlocSyncProgressSnapshot>()
            val resumeReport = repo.downloadAlocOfflinePack(
                token = "key_2",
                subjects = subjects,
                callsPerSubject = 6,
                referenceYear = 2026,
                onProgress = { snapshots.add(it) }
            ).getOrThrow()

            assertNull(resumeReport.pausedCheckpoint)
            assertFalse(resumeReport.completedFullWindowCycle)
            assertTrue(resumeReport.isKeySwapResumed)
            assertEquals("Physics (2024)", resumeReport.resumedFromLabel)
            assertEquals(12, resumeReport.successfullyFetchedUnits)
            assertEquals(22, resumeReport.totalExpectedUnits)
            assertEquals(SubjectSyncStatus.DOWNLOADING, snapshots.first().subjectStates["physics"]?.status)
            assertEquals(SubjectSyncStatus.SYNCED, resumeReport.subjectStates["physics"]?.status)
            assertEquals(6, resumeReport.subjectStates["physics"]?.completedBatches)
            assertTrue(snapshots.first().isKeySwapResumed)
            assertEquals("Physics (2024)", snapshots.first().resumedFromLabel)
            assertEquals(8, snapshots.first().successfullyFetched)
            assertEquals(12, snapshots.last().successfullyFetched)
            assertEquals(4, snapshots.last().savedQuestionsInSession)
            assertEquals(4, callLog.size)
            assertEquals(listOf(2024, 2023, 2022, 2021), callLog.map { it.third })
            assertTrue(callLog.all { it.first == "key_2" && it.second == "physics" })

            // Tap 3 rotates to remaining 5 years in window (2020..2016) across both subjects
            callLog.clear()
            val rotateReport = repo.downloadAlocOfflinePack(
                token = "key_2",
                subjects = subjects,
                callsPerSubject = 6,
                referenceYear = 2026,
                onProgress = { _ -> }
            ).getOrThrow()

            assertTrue(rotateReport.completedFullWindowCycle)
            assertEquals(22, rotateReport.successfullyFetchedUnits)
            assertEquals(22, rotateReport.totalExpectedUnits)
            assertEquals(10, callLog.size) // 5 remaining years * 2 subjects
            assertEquals(listOf(2020, 2019, 2018, 2017, 2016), callLog.filter { it.second == "english" }.map { it.third })
            assertEquals(listOf(2020, 2019, 2018, 2017, 2016), callLog.filter { it.second == "physics" }.map { it.third })
        } finally {
            db.close()
        }
    }

    @Test
    fun `four subject sync grid resolves idle paused queued and synced states per subject`() {
        val subjects = listOf("english", "physics", "chemistry", "mathematics")
        val pausedCheckpoint = AlocSyncCheckpoint(
            windowMinYear = 2015,
            roundStartYearIndex = 0,
            subjectIndex = 1,
            yearIndex = 2,
            isPausedMidCycle = true,
            pausedReason = "HTTP 429"
        )
        val pausedGrid = resolveSubjectSyncStates(
            selectedSubjects = subjects,
            checkpoint = pausedCheckpoint,
            subjectCounts = emptyMap(),
            downloadState = AlocDownloadState.Idle,
            referenceYear = 2026
        )

        assertEquals(4, pausedGrid.size)
        assertEquals(SubjectSyncStatus.SYNCED, pausedGrid[0].status)
        assertEquals(6, pausedGrid[0].completedBatches)
        assertEquals(SubjectSyncStatus.PAUSED, pausedGrid[1].status)
        assertEquals("2024", pausedGrid[1].currentYearLabel)
        assertEquals(SubjectSyncStatus.QUEUED, pausedGrid[2].status)
        assertEquals(SubjectSyncStatus.QUEUED, pausedGrid[3].status)
    }

    @Test
    fun `aloc sync progress percentage calculates strictly as successfullyFetched over totalExpected times 100`() {
        assertEquals(0f, calculateAlocSyncProgressPercent(0, 0), 0.01f)
        assertEquals(0f, calculateAlocSyncProgressPercent(0, 44), 0.01f)
        assertEquals(25f, calculateAlocSyncProgressPercent(11, 44), 0.01f)
        assertEquals(50f, calculateAlocSyncProgressPercent(22, 44), 0.01f)
        assertEquals(100f, calculateAlocSyncProgressPercent(44, 44), 0.01f)
        assertEquals(100f, calculateAlocSyncProgressPercent(60, 44), 0.01f)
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
                alocApiClient = AlocApiClient(),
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
                alocApiClient = AlocApiClient(),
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
}
