package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.UnifiedAiTutorRepository
import com.example.data.local.BookmarkedQuestionEntity
import com.example.data.local.MistakeEntryEntity
import com.example.data.local.NaijaPrepDatabase
import com.example.data.local.QuestionEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.ExamMode
import com.example.data.model.QuestionSearchFilters
import com.example.data.model.QuestionSource
import com.example.data.remote.AlocApiClient
import com.example.data.remote.AlocSyllabusPolicy
import com.example.data.remote.MultiProviderAiService
import com.example.data.repository.StudyRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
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
 * Task 2 regression coverage:
 * - every retired/pre-Lekki JAMB English novel is filtered (2013 Potter's Wheel included)
 * - ordinary passages containing the word "independence" are not false positives
 * - incomplete questions (blank visible stem, blank option, invalid answer key) are
 *   skipped by the parser, deleted by ALOC cleanup, and hidden from every student path
 * - list/search/topic/diagram counts describe the same eligible set
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RetiredNovelAndIncompleteQuestionTest {

    @After
    fun tearDown() {
        StudyRepository.clearParsedOfflineCache()
    }

    private fun buildRepo(
        db: NaijaPrepDatabase,
        prefs: UserPreferencesRepository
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
        bundledImporter = null,
        flagDao = db.flagDao(),
        reportDao = db.questionReportDao()
    )

    private fun q(
        id: String,
        subject: String = "english",
        year: String = "2024",
        source: QuestionSource = QuestionSource.ALOC,
        topic: String = "Topic",
        section: String = "",
        stem: String = "Question stem $id",
        optionA: String = "Option A",
        optionB: String = "Option B",
        optionC: String = "Option C",
        optionD: String = "Option D",
        correctOption: String = "a",
        imageUrl: String? = null,
        createdAt: Long = 1000L
    ): QuestionEntity = QuestionEntity(
        id = id,
        subject = subject,
        year = year,
        source = source.name,
        topic = topic,
        section = section,
        questionHtml = stem,
        optionA = optionA,
        optionB = optionB,
        optionC = optionC,
        optionD = optionD,
        correctOption = correctOption,
        imageUrl = imageUrl,
        baseExplanation = "Explanation for $id",
        createdAt = createdAt
    )

    private fun mistake(
        question: QuestionEntity,
        wrongCount: Int = 1,
        lastMissedAt: Long = 100L
    ) = MistakeEntryEntity(
        questionId = question.id,
        subject = question.subject,
        lastPickedOption = "b",
        wrongCount = wrongCount,
        lastMissedAt = lastMissedAt,
        mastered = false,
        topic = question.topic
    )

    // ---- Part A: policy pattern set ----

    @Test
    fun `retired novel policy flags all pre-lekki jamb english texts without false positives`() {
        fun flagged(
            stem: String,
            section: String = "",
            options: List<String> = emptyList(),
            explanation: String = "",
            year: Int? = null,
            subject: String = "english"
        ): Boolean = AlocSyllabusPolicy.isOutdatedEnglishNovelQuestion(
            subjectSlug = subject,
            questionHtml = stem,
            section = section,
            options = options,
            explanation = explanation,
            examYear = year
        )

        // 2013 Potter's Wheel is now retired like every other pre-Lekki English novel.
        assertTrue(
            flagged(
                "In The Potter's Wheel, why did the village elder oppose the new teacher?",
                section = "Questions 21 - 30 are based on Chukwuemeka Ike's The Potter's Wheel",
                year = 2013
            )
        )
        // 2017 Manyika / INDEPENDENCE (S. L. and the S.I typo).
        assertTrue(flagged("This question is based on S. L. Manyika's INDEPENDENCE"))
        assertTrue(flagged("This question is based on S.I Manyika's INDEPENDENCE"))
        assertTrue(flagged("In the novel, why was Vanessa upset with her father?", year = 2017))
        // 2015/2016 Forcados (including the ALOC 'Forcado' typo).
        assertTrue(
            flagged(
                "The question is based on A.H Mohammend's \"The Last Days at Forcado High School\"."
            )
        )
        assertTrue(flagged("This question is from the novel 'The Last Days at Forcados High school'."))
        // 2020 In Dependence.
        assertTrue(
            flagged(
                "How did Tayo Ajayi meet Vanessa Richardson?",
                section = "Based on In Dependence"
            )
        )
        // 2019/2020 Sweet Sixteen and 2022 The Life Changer (Jalli / Khadijat spellings).
        assertTrue(flagged("Questions are based on Bolaji Abdullahi's \"Sweet Sixteen\""))
        assertTrue(
            flagged(
                "This question is based on Khadijat Abubakar Jalli's novel, \"The Life Changer\""
            )
        )
        assertTrue(
            flagged("In the novel, why did Salma hide in Ummi's room?", year = 2022)
        )

        // Ordinary passages / current Lekki text must never be false positives.
        assertFalse(flagged("Nigeria gained independence in 1960."))
        assertFalse(
            flagged("The colony achieved independence from Britain after the Second World War.")
        )
        assertFalse(
            flagged("The financing of the university will always be a vexatious problem " +
                "because of the need to maintain a level of independence.")
        )
        assertFalse(
            flagged("Which of the following was a reason for choosing Abuja as pottery centre?")
        )
        assertFalse(
            flagged("In 1951, the Government decided to start a Pottery Training Centre where " +
                "new and more advantaged technical methods, especially glazing, could be taught.")
        )
        assertFalse(
            flagged("In The Lekki Headmaster, how long did Bepo serve at Stardom Schools?", year = 2025)
        )
        // Non-English subjects are never filtered by the English novel policy.
        assertFalse(flagged("In The Potter's Wheel, what was the theme?", subject = "literature"))
    }

    // ---- Part B: visible stem + completeness helpers ----

    @Test
    fun `visible stem and completeness helpers classify blank stems options and answer keys`() {
        assertFalse(AlocSyllabusPolicy.hasVisibleQuestionText(""))
        assertFalse(AlocSyllabusPolicy.hasVisibleQuestionText("<p></p>"))
        assertFalse(AlocSyllabusPolicy.hasVisibleQuestionText("<p><br></p>"))
        assertFalse(AlocSyllabusPolicy.hasVisibleQuestionText("<p>&nbsp;</p>"))
        assertFalse(AlocSyllabusPolicy.hasVisibleQuestionText("<div> \n \t </div>"))
        assertFalse(AlocSyllabusPolicy.hasVisibleQuestionText("<p><span></span></p>"))
        assertTrue(AlocSyllabusPolicy.hasVisibleQuestionText("<p>Hello &amp; welcome</p>"))
        assertTrue(AlocSyllabusPolicy.hasVisibleQuestionText("&#39;Quoted&#39; stem"))

        val valid = q("helper_valid")
        assertTrue(valid.isUsableForStudents())
        assertTrue(valid.isCompleteForStudents())
        assertTrue(valid.isEligibleForStudents())

        val blankStem = valid.copy(id = "helper_blank_stem", questionHtml = "<p><br></p>")
        assertTrue("options/answer still look usable", blankStem.isUsableForStudents())
        assertFalse(blankStem.isCompleteForStudents())
        assertFalse(blankStem.isEligibleForStudents())

        val blankOption = valid.copy(id = "helper_blank_option", optionD = " \t\n")
        assertFalse(blankOption.isUsableForStudents())
        assertFalse(blankOption.isCompleteForStudents())
        assertFalse(blankOption.isEligibleForStudents())

        val badKey = valid.copy(id = "helper_bad_key", correctOption = "e")
        assertFalse(badKey.isUsableForStudents())
        assertFalse(badKey.isCompleteForStudents())
        assertFalse(badKey.isEligibleForStudents())

        val retiredNovel = valid.copy(
            id = "helper_retired_novel",
            section = "Based on In Dependence",
            questionHtml = "In the novel, how did Tayo meet Vanessa?"
        )
        assertTrue(retiredNovel.isCompleteForStudents())
        assertFalse(retiredNovel.isEligibleForStudents())

        val lekki = valid.copy(
            id = "helper_lekki",
            year = "2025",
            questionHtml = "In The Lekki Headmaster, how long did Bepo serve at Stardom Schools?"
        )
        assertTrue(lekki.isEligibleForStudents())
    }

    @Test
    fun `parser skips blank stems blank options bad keys and retired novels with filtered count`() {
        val sample = """
            {
              "data": [
                {
                  "id": "lekki",
                  "question": "In The Lekki Headmaster, how long did Bepo serve at Stardom Schools?",
                  "option": {"a": "5 years", "b": "12 years", "c": "24 years", "d": "40 years"},
                  "answer": "c",
                  "examyear": "2025"
                },
                {
                  "id": "generic_independence",
                  "question": "Nigeria gained independence in 1960.",
                  "option": {"a": "1960", "b": "1950", "c": "1970", "d": "1945"},
                  "answer": "a",
                  "examyear": "2024"
                },
                {
                  "id": "potter_2013",
                  "question": "In The Potter's Wheel, why did the village elder oppose the new teacher?",
                  "section": "Questions 21 - 30 are based on Chukwuemeka Ike's The Potter's Wheel",
                  "option": {"a": "A", "b": "B", "c": "C", "d": "D"},
                  "answer": "a",
                  "examyear": "2013"
                },
                {
                  "id": "manyika_2017",
                  "question": "This question is based on S. L. Manyika's INDEPENDENCE",
                  "option": {"a": "A", "b": "B", "c": "C", "d": "D"},
                  "answer": "a",
                  "examyear": "2017"
                },
                {
                  "id": "blank_stem",
                  "question": "<p><br></p>",
                  "option": {"a": "A", "b": "B", "c": "C", "d": "D"},
                  "answer": "a",
                  "examyear": "2024"
                },
                {
                  "id": "entity_blank_stem",
                  "question": "&nbsp;",
                  "option": {"a": "A", "b": "B", "c": "C", "d": "D"},
                  "answer": "a",
                  "examyear": "2024"
                },
                {
                  "id": "blank_option",
                  "question": "Question with a missing option",
                  "option": {"a": "A", "b": "B", "c": "C", "d": "   "},
                  "answer": "a",
                  "examyear": "2024"
                },
                {
                  "id": "bad_answer",
                  "question": "Question with an invalid answer key",
                  "option": {"a": "A", "b": "B", "c": "C", "d": "D"},
                  "answer": "e",
                  "examyear": "2024"
                }
              ]
            }
        """.trimIndent()

        val batch = AlocApiClient().parseAlocResponse(
            rawJson = sample,
            subjectSlug = "english",
            minYear = AlocSyllabusPolicy.BUNDLED_ENGLISH_MIN_YEAR
        )

        assertEquals(
            listOf("aloc_english_lekki", "aloc_english_generic_independence"),
            batch.questions.map { it.id }
        )
        assertEquals(6, batch.filteredOutCount)
        assertTrue(batch.questions.all { it.questionHtml.isNotBlank() })
        assertTrue(batch.questions.all { it.optionA.isNotBlank() && it.optionD.isNotBlank() })
    }

    // ---- Part B: cleanup ----

    @Test
    fun `cleanup deletes retired novels including 2013 and incomplete aloc rows plus mistakes`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = UserPreferencesRepository(context)
            val repo = buildRepo(db, prefs)

            val removedRows = listOf(
                q(
                    id = "cleanup_potter_2013",
                    year = "2013",
                    section = "Questions 21 - 30 are based on Chukwuemeka Ike's The Potter's Wheel",
                    stem = "In The Potter's Wheel, why did the village elder oppose the new teacher?"
                ),
                q(
                    id = "cleanup_manyika_2017",
                    year = "2017",
                    section = "This question is based on S. L. Manyika's INDEPENDENCE",
                    stem = "What did the college food taste like?"
                ),
                q(
                    id = "cleanup_independence_2020",
                    year = "2020",
                    section = "Based on In Dependence",
                    stem = "How did Tayo Ajayi meet Vanessa Richardson?"
                ),
                q(id = "cleanup_blank_stem", stem = "<p><br></p>"),
                q(id = "cleanup_entity_blank_stem", stem = "<p>&nbsp;</p>"),
                q(id = "cleanup_blank_option", optionD = " \t\n"),
                q(id = "cleanup_bad_key", correctOption = "e")
            )
            val keptRows = listOf(
                q(id = "cleanup_valid"),

                q(
                    id = "cleanup_generic_independence",
                    stem = "Nigeria gained independence in 1960."
                ),
                q(
                    id = "cleanup_lekki_2025",
                    year = "2025",
                    stem = "In The Lekki Headmaster, how long did Bepo serve at Stardom Schools?"
                ),
                q(
                    id = "cleanup_abuja_2013",
                    year = "2013",
                    stem = "Which of the following was a reason for choosing Abuja as pottery centre?"
                )
            )
            db.questionDao().upsertAll(removedRows + keptRows)
            removedRows.forEachIndexed { index, row ->
                db.mistakeDao().upsertMistake(mistake(row, lastMissedAt = 100L + index))
            }
            keptRows.forEachIndexed { index, row ->
                db.mistakeDao().upsertMistake(mistake(row, lastMissedAt = 500L + index))
            }

            val removed = repo.cleanupOutdatedAlocQuestions(referenceYear = 2027)
            assertEquals(removedRows.size, removed)
            assertEquals(
                keptRows.map { it.id }.toSet(),
                db.questionDao().getAllAlocQuestions().map { it.id }.toSet()
            )
            removedRows.forEach { assertNull(db.mistakeDao().getMistakeById(it.id)) }
            keptRows.forEach { assertNotNull(db.mistakeDao().getMistakeById(it.id)) }
        } finally {
            db.close()
        }
    }

    @Test
    fun `cleanup version bump reruns once and same signature skips later invalid rows`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = UserPreferencesRepository(context)
            val repo = buildRepo(db, prefs)
            prefs.saveBundledAlocImportVersion("pack-v1")
            prefs.saveAlocCleanupSignature(
                "cleanup-v1|${AlocSyllabusPolicy.currentYear()}|pack-v1"
            )

            val staleBlankStem = q(id = "stale_blank_stem", stem = "<p></p>")
            db.questionDao().upsertAll(listOf(staleBlankStem))
            repo.ensureStarterQuestionsSeeded()
            assertTrue(
                db.questionDao().getAllAlocQuestions().none { it.id == staleBlankStem.id }
            )
            assertEquals(
                "cleanup-v2|${AlocSyllabusPolicy.currentYear()}|pack-v1",
                prefs.alocCleanupSignature.first()
            )

            // Same signature now: ALOC rows are not scanned again on next launch.
            val laterBlankOption = q(id = "later_blank_option", optionB = "  ")
            db.questionDao().upsertAll(listOf(laterBlankOption))
            repo.ensureStarterQuestionsSeeded()
            assertTrue(
                "same signature must skip cleanup",
                db.questionDao().getAllAlocQuestions().any { it.id == laterBlankOption.id }
            )
        } finally {
            db.close()
        }
    }

    // ---- Part B: every student-facing repository path ----

    @Test
    fun `repository student paths and counts only expose eligible questions`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = UserPreferencesRepository(context)
            val repo = buildRepo(db, prefs)
            // Keep the in-test rows untouched by the launch cleanup scan so the
            // repository-level eligibility filters themselves are exercised.
            prefs.saveBundledAlocImportVersion("test-pack")
            prefs.saveAlocCleanupSignature(
                "cleanup-v2|${AlocSyllabusPolicy.currentYear()}|test-pack"
            )
            prefs.saveSelectedSubjects(listOf("english"))

            val validConcord = q(
                id = "valid_concord",
                topic = "Concord",
                stem = "Choose the word opposite in meaning to candid."
            )
            val validLekki = q(
                id = "valid_lekki",
                year = "2025",
                topic = "Lekki Headmaster",
                stem = "In The Lekki Headmaster, how long did Bepo serve at Stardom Schools?",
                correctOption = "c"
            )
            val validIndependence = q(
                id = "valid_independence",
                topic = "Independence",
                stem = "Nigeria gained independence in 1960."
            )
            val oldIndependence = q(
                id = "old_independence",
                year = "2020",
                topic = "In Dependence",
                section = "Based on In Dependence",
                stem = "How did Tayo Ajayi meet Vanessa Richardson?"
            )
            val oldPotter = q(
                id = "old_potter",
                year = "2013",
                topic = "Potter Wheel",
                section = "Questions 21 - 30 are based on Chukwuemeka Ike's The Potter's Wheel",
                stem = "In The Potter's Wheel, why did the village elder oppose the new teacher?"
            )
            val blankStem = q(
                id = "blank_stem",
                topic = "BlankStem",
                stem = "<p></p>"
            )
            val blankOption = q(
                id = "blank_option",
                topic = "BlankOption",
                stem = "Malformed blank option question",
                optionD = " \t"
            )
            val badKey = q(
                id = "bad_key",
                topic = "BadKey",
                stem = "Malformed bad key question",
                correctOption = "e"
            )
            val validDiagram = q(
                id = "valid_diagram",
                topic = "Diagrams",
                stem = "Valid diagram question",
                imageUrl = "diagram://valid.png"
            )
            val oldDiagramNovel = q(
                id = "old_diagram_novel",
                topic = "Diagrams",
                stem = "In Sweet Sixteen, why did Mr Bello write the letter to Aliya?",
                imageUrl = "diagram://novel.png"
            )
            val blankStemDiagram = q(
                id = "blank_stem_diagram",
                topic = "Diagrams",
                stem = "<p><br></p>",
                imageUrl = "diagram://blank.png"
            )
            val aiValid = q(
                id = "ai_valid",
                source = QuestionSource.AI_DRILL,
                topic = "DrillTopic",
                stem = "AI drill valid question"
            )
            val aiBlankStem = q(
                id = "ai_blank_stem",
                source = QuestionSource.AI_DRILL,
                topic = "DrillTopic",
                stem = "<p></p>"
            )
            val allRows = listOf(
                validConcord, validLekki, validIndependence, oldIndependence, oldPotter,
                blankStem, blankOption, badKey, validDiagram, oldDiagramNovel,
                blankStemDiagram, aiValid, aiBlankStem
            )
            db.questionDao().upsertAll(allRows)

            val eligibleIds = setOf(
                validConcord.id,
                validLekki.id,
                validIndependence.id,
                validDiagram.id,
                aiValid.id
            )
            val ineligibleIds = allRows.map { it.id }.toSet() - eligibleIds

            // Past topic counts / past-question topic drill / cached topic list.
            assertEquals(
                mapOf(
                    "Concord" to 1,
                    "Lekki Headmaster" to 1,
                    "Independence" to 1,
                    "Diagrams" to 1
                ),
                repo.getPastTopicCounts("english")
            )
            assertTrue(repo.startPastQuestionTopicDrill("english", "In Dependence").isFailure)
            assertTrue(repo.startPastQuestionTopicDrill("english", "BlankStem").isFailure)
            val concordDrill = repo.startPastQuestionTopicDrill("english", "Concord").getOrThrow()
            assertEquals(
                listOf(validConcord.id),
                concordDrill.questionsBySubject.values.flatten().map { it.id }
            )
            val diagramTopic = repo.startPastQuestionTopicDrill("english", "Diagrams").getOrThrow()
            assertEquals(
                listOf(validDiagram.id),
                diagramTopic.questionsBySubject.values.flatten().map { it.id }
            )
            assertEquals(
                listOf(validDiagram.id),
                repo.getTopicQuestions("english", "Diagrams").map { it.id }
            )

            // Saved AI drill list filters incomplete rows too.
            val savedDrill = repo.startSavedTopicDrill("english", "DrillTopic").getOrThrow()
            assertEquals(
                listOf(aiValid.id),
                savedDrill.questionsBySubject.values.flatten().map { it.id }
            )

            // Bookmarks + flags lists and combined practice.
            val bookmarkedRows = allRows.filter {
                it.id in setOf(
                    validConcord.id, validLekki.id, oldIndependence.id, blankStem.id,
                    blankOption.id, badKey.id, oldDiagramNovel.id, blankStemDiagram.id, aiValid.id
                )
            }
            bookmarkedRows.forEach { row ->
                db.bookmarkDao().upsert(
                    BookmarkedQuestionEntity(
                        questionId = row.id,
                        subject = row.subject,
                        topic = row.topic,
                        savedAt = 100L + row.id.hashCode().toLong()
                    )
                )
                repo.setQuestionFlagged(row, true)
            }
            val expectedSaved = setOf(validConcord.id, validLekki.id, aiValid.id)
            assertEquals(expectedSaved, repo.getBookmarkedQuestions().map { it.id }.toSet())
            assertEquals(expectedSaved, repo.getFlaggedQuestions().map { it.id }.toSet())
            assertEquals(
                expectedSaved,
                repo.startBookmarkPractice().getOrThrow()
                    .questionsBySubject.values.flatten().map { it.id }.toSet()
            )
            assertEquals(
                expectedSaved,
                repo.startBookmarkFlagPractice(limit = 20).getOrThrow()
                    .questionsBySubject.values.flatten().map { it.id }.toSet()
            )

            // Mistake feeds and mistake retake.
            allRows.forEachIndexed { index, row ->
                db.mistakeDao().upsertMistake(mistake(row, lastMissedAt = 1000L + index))
            }
            val expectedMistakes = setOf(
                validConcord.id, validLekki.id, validIndependence.id, validDiagram.id, aiValid.id
            )
            assertEquals(
                expectedMistakes,
                repo.unmasteredMistakes.first().map { it.entry.questionId }.toSet()
            )
            assertEquals(
                expectedMistakes,
                repo.getUnmasteredMistakesSnapshot().map { it.entry.questionId }.toSet()
            )
            val retake = repo.startMistakeRetake().getOrThrow()
            assertEquals(
                expectedMistakes,
                retake.questionsBySubject.values.flatten().map { it.id }.toSet()
            )

            // Diagram count and practice agree on the eligible diagram set.
            assertEquals(1, repo.countDiagramQuestions(listOf("english")))
            val diagramPractice = repo.startDiagramPractice(listOf("english"), limit = 10).getOrThrow()
            assertEquals(
                setOf(validDiagram.id),
                diagramPractice.questionsBySubject.values.flatten().map { it.id }.toSet()
            )

            // Exam builders use the same eligible pool.
            val fullExam = repo.startStandardExam(ExamMode.FULL_UTME).getOrThrow()
            val fullExamIds = fullExam.questionsBySubject.values.flatten().map { it.id }.toSet()
            assertEquals(eligibleIds, fullExamIds)
            assertTrue(fullExamIds.none { it in ineligibleIds })

            val customExam = repo.startCustomExam(
                englishQuestionCount = 100,
                otherQuestionCount = 10,
                timeMinutes = 20,
                subjects = listOf("english")
            ).getOrThrow()
            assertEquals(
                eligibleIds,
                customExam.questionsBySubject.values.flatten().map { it.id }.toSet()
            )

            val mockOk = repo.startSingleSubjectMock(
                subjectSlug = "english",
                questionCount = eligibleIds.size,
                durationMinutes = 5
            ).getOrThrow()
            assertEquals(
                eligibleIds,
                mockOk.questionsBySubject.values.flatten().map { it.id }.toSet()
            )
            assertTrue(
                repo.startSingleSubjectMock(
                    subjectSlug = "english",
                    questionCount = eligibleIds.size + 1,
                    durationMinutes = 5
                ).isFailure
            )

            // Daily sprint only picks eligible ALOC rows.
            prefs.saveSelectedSubjects(listOf("english", "physics", "chemistry", "mathematics"))
            val sprint = repo.startDailySprint().getOrThrow()
            val sprintIds = sprint.questionsBySubject.values.flatten().map { it.id }.toSet()
            assertEquals(
                setOf(validConcord.id, validLekki.id, validIndependence.id, validDiagram.id),
                sprintIds
            )

            // Filtered search paging/totals/topics stay consistent with eligible rows.
            val expectedOrder = listOf(
                validLekki.id, validIndependence.id, validDiagram.id, validConcord.id, aiValid.id
            )
            val page1 = repo.searchQuestionPage(
                QuestionSearchFilters(subjectSlug = "english"), limit = 2, offset = 0
            )
            assertEquals(expectedOrder.subList(0, 2), page1.items.map { it.id })
            assertEquals(5, page1.total)
            assertTrue(page1.hasMore)
            assertEquals(2, page1.nextOffset)

            val page2 = repo.searchQuestionPage(
                QuestionSearchFilters(subjectSlug = "english"), limit = 2, offset = 2
            )
            assertEquals(expectedOrder.subList(2, 4), page2.items.map { it.id })
            assertEquals(5, page2.total)
            assertTrue(page2.hasMore)
            assertEquals(4, page2.nextOffset)

            val page3 = repo.searchQuestionPage(
                QuestionSearchFilters(subjectSlug = "english"), limit = 2, offset = 4
            )
            assertEquals(expectedOrder.subList(4, 5), page3.items.map { it.id })
            assertEquals(5, page3.total)
            assertFalse(page3.hasMore)
            assertEquals(5, page3.nextOffset)

            val diagramPage = repo.searchQuestionPage(
                QuestionSearchFilters(subjectSlug = "english", hasDiagramOnly = true)
            )
            assertEquals(listOf(validDiagram.id), diagramPage.items.map { it.id })
            assertEquals(1, diagramPage.total)

            assertEquals(
                listOf("Concord", "Diagrams", "DrillTopic", "Independence", "Lekki Headmaster"),
                repo.getSearchTopics(QuestionSearchFilters(subjectSlug = "english"))
            )
            assertEquals(
                listOf("Concord", "Diagrams", "DrillTopic", "Independence", "Lekki Headmaster"),
                repo.getSearchTopics(
                    QuestionSearchFilters(subjectSlug = "english", topic = "In Dependence")
                )
            )
            assertTrue(repo.getSearchTopics(QuestionSearchFilters(query = "Sweet Sixteen")).isEmpty())

            assertEquals(
                listOf(validConcord.id),
                repo.searchQuestions("candid", "english").map { it.id }
            )
            assertTrue(repo.searchQuestions("BlankStem", "english").isEmpty())
            assertTrue(repo.searchQuestions("In Dependence", "english").isEmpty())

            val searchPractice = repo.startSearchPractice(
                QuestionSearchFilters(subjectSlug = "english"),
                limit = 40
            ).getOrThrow()
            assertEquals(
                eligibleIds,
                searchPractice.questionsBySubject.values.flatten().map { it.id }.toSet()
            )
            assertEquals("Search Practice (5 Qs)", searchPractice.entity.title)
        } finally {
            db.close()
        }
    }
}
