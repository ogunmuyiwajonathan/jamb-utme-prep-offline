package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AiStreamChunk
import com.example.data.ai.AiTutorRepository
import com.example.data.ai.COACH_QUIZ_EXPLAIN_PREFIX
import com.example.data.ai.COACH_QUIZ_NEXT_PREFIX
import com.example.data.ai.COACH_QUIZ_SELECT_PREFIX
import com.example.data.ai.QUIZ_AI_NOT_CONFIGURED_MESSAGE
import com.example.data.ai.QUIZ_NO_MATCH_AND_AI_FAILED_MESSAGE
import com.example.data.ai.CoachChatStore
import com.example.data.ai.CoachQuizAnswer
import com.example.data.ai.CoachQuizControlCommand
import com.example.data.ai.CoachQuizQuestion
import com.example.data.ai.CoachQuizRequest
import com.example.data.ai.CoachQuizRequestKind
import com.example.data.ai.CoachTurn
import com.example.data.ai.StudentContext
import com.example.data.ai.StoredCoachTurn
import com.example.data.ai.TopicDrillResult
import com.example.data.ai.UnifiedAiTutorRepository
import com.example.data.ai.bankQuestionToCoachQuiz
import com.example.data.ai.buildQuizExplainPrompt
import com.example.data.ai.computeQuizRoundScore
import com.example.data.ai.htmlToPlainText
import com.example.data.ai.parseCoachQuizQuestionJson
import com.example.data.ai.parseCoachQuizRequest
import com.example.data.ai.parseQuizControlCommand
import com.example.data.ai.pickBankQuizQuestion
import com.example.data.ai.resolveQuizTarget
import com.example.data.ai.roundScoreLine
import com.example.data.ai.subjectDisplayLabel
import com.example.data.local.NaijaPrepDatabase
import com.example.data.local.QuestionEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.AiProviderConfig
import com.example.data.remote.MultiProviderAiService
import com.example.data.repository.StudyRepository
import com.example.ui.viewmodel.AiCoachViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CoachQuizTest {

    // ---- Parser ------------------------------------------------------------

    @Test
    fun `parser recognises generic quiz requests`() {
        listOf(
            "quiz me",
            "Quiz me?",
            "test me",
            "ask me a question",
            "give me a question",
            "start quiz",
            "start a quiz",
            "please quiz me",
            "can you quiz me",
            "quiz me please"
        ).forEach { input ->
            val parsed = parseCoachQuizRequest(input)
            assertEquals("input: $input", CoachQuizRequestKind.NEW_QUIZ, parsed?.kind)
            assertNull("input: $input", parsed?.topic)
        }
    }

    @Test
    fun `parser recognises topic quiz requests`() {
        fun topicOf(input: String): String? = parseCoachQuizRequest(input)?.topic

        assertEquals("photosynthesis", topicOf("give me a question on photosynthesis"))
        assertEquals("photosynthesis", topicOf("give me a question about photosynthesis?"))
        assertEquals("the mole concept", topicOf("give me a question in the mole concept"))
        assertEquals("biology", topicOf("give me a question for biology"))
        assertEquals("organic chemistry", topicOf("give me a question from organic chemistry"))
        assertEquals("electrolysis", topicOf("quiz me on Electrolysis")?.lowercase())
        assertEquals("Electrolysis", topicOf("quiz me on Electrolysis"))
        assertEquals("the Lekki Headmaster", topicOf("test me about the Lekki Headmaster"))
        assertEquals("quadratic equations", topicOf("ask me a question on quadratic equations, please"))
        parseCoachQuizRequest("quiz me on Electrolysis")?.let {
            assertEquals(CoachQuizRequestKind.NEW_QUIZ, it.kind)
        }
        // Topic-less trailing preposition degrades to a generic quiz instead of failing.
        val bare = parseCoachQuizRequest("quiz me on")
        assertEquals(CoachQuizRequestKind.NEW_QUIZ, bare?.kind)
        assertNull(bare?.topic)
    }

    @Test
    fun `parser recognises next question requests`() {
        listOf(
            "next question",
            "Next question?",
            "another question",
            "give me another question",
            "ask me another",
            "one more question",
            "next question please",
            "please give me a new question"
        ).forEach { input ->
            val parsed = parseCoachQuizRequest(input)
            assertEquals("input: $input", CoachQuizRequestKind.NEXT_QUESTION, parsed?.kind)
        }
    }

    @Test
    fun `parser never hijacks ordinary study questions or empty input`() {
        listOf(
            "explain photosynthesis",
            "what is a mole?",
            "why am I losing marks?",
            "how do I answer a question on electrolysis in JAMB",
            "can you explain how to quiz me effectively when I study alone at night for UTME exams every single day",
            "",
            "   ",
            "???",
            "next topic"
        ).forEach { input ->
            assertNull("input: $input", parseCoachQuizRequest(input))
        }
    }

    @Test
    fun `parser recognises card control tokens`() {
        assertEquals(
            CoachQuizControlCommand.Next("round_1"),
            parseQuizControlCommand(COACH_QUIZ_NEXT_PREFIX + "round_1")
        )
        assertEquals(
            CoachQuizControlCommand.Next(""),
            parseQuizControlCommand(COACH_QUIZ_NEXT_PREFIX)
        )
        assertEquals(
            CoachQuizControlCommand.Explain(42L),
            parseQuizControlCommand(COACH_QUIZ_EXPLAIN_PREFIX + "42")
        )
        assertEquals(
            CoachQuizControlCommand.Select(7L, "b"),
            parseQuizControlCommand("${COACH_QUIZ_SELECT_PREFIX}7:b")
        )
        assertNull(parseQuizControlCommand("${COACH_QUIZ_SELECT_PREFIX}7:z"))
        assertNull(parseQuizControlCommand("${COACH_QUIZ_SELECT_PREFIX}notanid:b"))
        assertNull(parseQuizControlCommand("${COACH_QUIZ_EXPLAIN_PREFIX}abc"))
        assertNull(parseQuizControlCommand("explain more about this question"))
    }

    // ---- HTML -> plain text + bank mapping ---------------------------------

    @Test
    fun `bank question maps to readable text only quiz card`() {
        val entity = sampleBankQuestion(
            id = "q1",
            html = "<p>Which ion is discharged at the <b>cathode</b>?</p>",
            optionA = "H<sup>+</sup>",
            optionB = "OH<sup>-</sup>",
            optionC = "Cl<sup>-</sup>",
            optionD = "Na<sup>+</sup>",
            explanation = "<i>Cations</i> gain electrons &amp; are reduced: 2&times; e<sup>-</sup>",
            year = "2021",
            subject = "chemistry"
        )
        val quiz = bankQuestionToCoachQuiz(entity)
        assertNotNull(quiz)
        quiz!!
        assertEquals("Which ion is discharged at the cathode?", quiz.questionText)
        assertEquals(listOf("H⁺", "OH⁻", "Cl⁻", "Na⁺"), quiz.options)
        assertEquals("Cations gain electrons & are reduced: 2× e⁻", quiz.explanation)
        assertEquals("a", quiz.correctOption)
        assertEquals("Chemistry", quiz.subjectLabel)
        assertEquals("chemistry", quiz.subjectSlug)
        assertEquals("From JAMB 2021 · Chemistry", quiz.sourceLabel)
        assertEquals("q1", quiz.bankQuestionId)
        assertFalse(quiz.isAiGenerated)
        assertFalse(quiz.questionText.contains("<"))
        assertFalse(quiz.explanation.contains("<"))
    }

    @Test
    fun `bank source label covers blank and JAMB-prefixed years`() {
        val blankYear = bankQuestionToCoachQuiz(sampleBankQuestion(year = ""))!!
        assertEquals("From past questions · Chemistry", blankYear.sourceLabel)
        val prefixed = bankQuestionToCoachQuiz(sampleBankQuestion(year = "JAMB 2019"))!!
        assertEquals("From JAMB 2019 · Chemistry", prefixed.sourceLabel)
        assertEquals("Chemistry", subjectDisplayLabel("chemistry"))
        assertEquals("Use of English", subjectDisplayLabel("english"))
        assertEquals("Christian Religious Knowledge", subjectDisplayLabel("crk"))
        assertEquals("Mixed subjects", subjectDisplayLabel(null))
    }

    @Test
    fun `bank mapping skips image and unusable questions`() {
        assertNull(bankQuestionToCoachQuiz(sampleBankQuestion(imageUrl = "https://example.com/diagram.png")))
        assertNull(bankQuestionToCoachQuiz(sampleBankQuestion(optionB = "   ")))
        assertNull(bankQuestionToCoachQuiz(sampleBankQuestion(correctOption = "e")))
        assertNull(bankQuestionToCoachQuiz(sampleBankQuestion(explanation = "   ")))
        assertNull(bankQuestionToCoachQuiz(sampleBankQuestion(html = "<b></b>")))
        assertNull(bankQuestionToCoachQuiz(sampleBankQuestion(optionA = "<i></i>")))
    }

    @Test
    fun `picker excludes seen ids and prefers deterministic text-only match`() {
        val image = sampleBankQuestion(id = "a0", imageUrl = "https://example.com/x.png")
        val first = sampleBankQuestion(id = "b1")
        val second = sampleBankQuestion(id = "c2")
        val bad = sampleBankQuestion(id = "a5", explanation = "")
        val picked1 = pickBankQuizQuestion(listOf(second, image, bad, first), emptySet())
        assertEquals("b1", picked1?.bankQuestionId)

        val picked2 = pickBankQuizQuestion(listOf(second, image, bad, first), setOf("b1"))
        assertEquals("c2", picked2?.bankQuestionId)

        // Case-insensitive seen exclusion still walks forward.
        val picked3 = pickBankQuizQuestion(listOf(first, second), setOf("b1", "c2"))
        assertNull(picked3)

        // Only image/unusable matches: no bank card, caller must fall back to AI.
        assertNull(pickBankQuizQuestion(listOf(image, bad), emptySet()))
    }

    @Test
    fun `plain text conversion handles sup sub fallback and entities`() {
        assertEquals("H₂O and CO₂", htmlToPlainText("<b>H<sub>2</sub>O</b> and CO<sub>2</sub>"))
        assertEquals("x² + y³", htmlToPlainText("x<sup>2</sup> + y<sup>3</sup>"))
        assertEquals("^θ angle", htmlToPlainText("<sup>θ</sup> angle"))
        assertEquals("_foo bar", htmlToPlainText("<sub>foo</sub> bar"))
        assertEquals("Line one\nLine two", htmlToPlainText("Line one<br/>Line two"))
        assertEquals("A & B < C", htmlToPlainText("A &amp; B &lt; C"))
        assertEquals("No tags here", htmlToPlainText("<script>alert(1)</script>No <i>tags</i> here"))
        assertEquals("", htmlToPlainText("   "))
    }

    // ---- Target resolution -------------------------------------------------

    @Test
    fun `target resolution prefers explicit topic then weakest topic then selected subject`() {
        val explicit = resolveQuizTarget(
            CoachQuizRequest(CoachQuizRequestKind.NEW_QUIZ, "Electrolysis"),
            contextWithWeakTopic()
        )
        assertNull(explicit.subjectSlug)
        assertEquals("Electrolysis", explicit.topic)

        val weakest = resolveQuizTarget(CoachQuizRequest(CoachQuizRequestKind.NEW_QUIZ), contextWithWeakTopic())
        assertEquals("chemistry", weakest.subjectSlug)
        assertEquals("Chemistry", weakest.subjectLabel)
        assertEquals("Electrolysis", weakest.topic)

        val noWeak = contextWithWeakTopic().copy(weakestTopics = emptyList(), subjects = listOf("mathematics"))
        val selected = resolveQuizTarget(CoachQuizRequest(CoachQuizRequestKind.NEW_QUIZ), noWeak)
        assertEquals("mathematics", selected.subjectSlug)
        assertEquals("Mathematics", selected.subjectLabel)
        assertEquals("Number Bases", selected.topic)

        val noContext = resolveQuizTarget(CoachQuizRequest(CoachQuizRequestKind.NEW_QUIZ), null)
        assertEquals("english", noContext.subjectSlug)
        assertEquals("Comprehension & Summary", noContext.topic)
    }

    @Test
    fun `target resolution maps typed subject words to that subject`() {
        val chemRequested = resolveQuizTarget(
            CoachQuizRequest(CoachQuizRequestKind.NEW_QUIZ, subjectSlug = "chemistry"),
            contextWithWeakTopic()
        )
        assertEquals("chemistry", chemRequested.subjectSlug)
        assertEquals("Chemistry", chemRequested.subjectLabel)
        assertEquals("Electrolysis", chemRequested.topic)

        val typedChemistry = resolveQuizTarget(
            CoachQuizRequest(CoachQuizRequestKind.NEW_QUIZ, "Chemistry"),
            null
        )
        assertEquals("chemistry", typedChemistry.subjectSlug)
        assertEquals("Chemistry", typedChemistry.subjectLabel)
        assertEquals("Atomic Structure & Bonding", typedChemistry.topic)

        val typedMaths = resolveQuizTarget(CoachQuizRequest(CoachQuizRequestKind.NEW_QUIZ, "maths"), null)
        assertEquals("mathematics", typedMaths.subjectSlug)
        assertEquals("Number Bases", typedMaths.topic)

        val typedCrk = resolveQuizTarget(CoachQuizRequest(CoachQuizRequestKind.NEW_QUIZ, "CRK"), null)
        assertEquals("crk", typedCrk.subjectSlug)
        assertEquals("Christian Religious Knowledge", typedCrk.subjectLabel)
        assertEquals("The Bible & Authorship", typedCrk.topic)

        val typedEnglish = resolveQuizTarget(
            CoachQuizRequest(CoachQuizRequestKind.NEW_QUIZ, "use of english"),
            null
        )
        assertEquals("english", typedEnglish.subjectSlug)
        assertEquals("Use of English", typedEnglish.subjectLabel)
        assertEquals("Comprehension & Summary", typedEnglish.topic)

        val typedLiterature = resolveQuizTarget(
            CoachQuizRequest(CoachQuizRequestKind.NEW_QUIZ, "literature in english"),
            null
        )
        assertEquals("literature", typedLiterature.subjectSlug)

        // A subject word with the student's weak topic in that subject keeps the weak topic.
        val bioWeak = contextWithWeakTopic().copy(
            weakestTopics = listOf("Biology · Genetics" to 2, "Chemistry · Electrolysis" to 4)
        )
        val biology = resolveQuizTarget(CoachQuizRequest(CoachQuizRequestKind.NEW_QUIZ, "Biology"), bioWeak)
        assertEquals("biology", biology.subjectSlug)
        assertEquals("Biology", biology.subjectLabel)
        assertEquals("Genetics", biology.topic)

        // Free topics that are not subject names stay cross-subject.
        val freeTopic = resolveQuizTarget(
            CoachQuizRequest(CoachQuizRequestKind.NEW_QUIZ, "Electrolysis"),
            contextWithWeakTopic()
        )
        assertNull(freeTopic.subjectSlug)
        assertEquals("Electrolysis", freeTopic.topic)
    }

    // ---- AI JSON validation ------------------------------------------------

    @Test
    fun `ai quiz json parses valid fenced payload and sanitises html`() {
        val raw = """
            Sure, here is your question:
            ```json
            {
              "subject": "chemistry",
              "topic": "Electrolysis",
              "question": "<b>Which</b> ion is discharged at the <i>cathode</i>?",
              "optionA": "H<sup>+</sup>",
              "optionB": "OH<sup>-</sup>",
              "optionC": "Cl<sup>-</sup>",
              "optionD": "Na<sup>+</sup>",
              "correctOption": "A",
              "explanation": "Cations gain electrons &amp; are reduced at the cathode."
            }
            ```
            Hope that helps!
        """.trimIndent()
        val quiz = parseCoachQuizQuestionJson(raw, fallbackSubjectHint = null, fallbackTopic = "Electrolysis", nowMillis = 1234L)
        assertNotNull(quiz)
        quiz!!
        assertEquals("Which ion is discharged at the cathode?", quiz.questionText)
        assertEquals(listOf("H⁺", "OH⁻", "Cl⁻", "Na⁺"), quiz.options)
        assertEquals("a", quiz.correctOption)
        assertEquals("Cations gain electrons & are reduced at the cathode.", quiz.explanation)
        assertEquals("chemistry", quiz.subjectSlug)
        assertEquals("Chemistry", quiz.subjectLabel)
        assertEquals("Electrolysis", quiz.topic)
        assertEquals("AI-generated · Chemistry", quiz.sourceLabel)
        assertTrue(quiz.isAiGenerated)
        assertNull(quiz.bankQuestionId)
        assertTrue(quiz.id.startsWith("ai_quiz_1234_"))
        assertTrue(quiz.isValid)
    }

    @Test
    fun `ai quiz json rejects every invalid shape`() {
        val base = validAiJson()
        assertNull(parseCoachQuizQuestionJson("not json at all", "chemistry", "Electrolysis"))
        assertNull(parseCoachQuizQuestionJson("""{"question": "Q"}""", "chemistry", "Electrolysis"))
        assertNull(parseCoachQuizQuestionJson(replace(base, "question", "   "), "chemistry", "Electrolysis"))
        assertNull(parseCoachQuizQuestionJson(replace(base, "optionD", ""), "chemistry", "Electrolysis"))
        assertNull(parseCoachQuizQuestionJson(replace(base, "optionB", "H+"), "chemistry", "Electrolysis"))
        assertNull(parseCoachQuizQuestionJson(replace(base, "correctOption", "e"), "chemistry", "Electrolysis"))
        assertNull(parseCoachQuizQuestionJson(replace(base, "explanation", " "), "chemistry", "Electrolysis"))
        // Missing option key is rejected.
        val missing = JSONObject(base).apply { remove("optionC") }.toString()
        assertNull(parseCoachQuizQuestionJson(missing, "chemistry", "Electrolysis"))
    }

    @Test
    fun `ai quiz json falls back to hinted subject and topic when model drifts`() {
        val raw = """
            {
              "subject": "astrophysics",
              "topic": "",
              "question": "What is the pH of a neutral solution at 25 C?",
              "optionA": "7",
              "optionB": "1",
              "optionC": "14",
              "optionD": "0",
              "correctOption": "a",
              "explanation": "Pure water ionises equally, giving pH 7 at 25 C."
            }
        """.trimIndent()
        val quiz = parseCoachQuizQuestionJson(raw, fallbackSubjectHint = "chemistry", fallbackTopic = "Acids and Bases")
        assertNotNull(quiz)
        assertEquals("chemistry", quiz!!.subjectSlug)
        assertEquals("Chemistry", quiz.subjectLabel)
        assertEquals("Acids and Bases", quiz.topic)

        val noHint = parseCoachQuizQuestionJson(raw, fallbackSubjectHint = null, fallbackTopic = "Acids and Bases")
        assertNotNull(noHint)
        assertNull(noHint!!.subjectSlug)
        assertEquals("Mixed subjects", noHint.subjectLabel)
        assertEquals("AI-generated · Mixed subjects", noHint.sourceLabel)
    }

    // ---- Scoring + explain prompt -----------------------------------------

    @Test
    fun `correctness and round score are computed purely from answered quiz messages`() {
        val q1 = sampleQuiz(id = "q1", correct = "b")
        val q2 = sampleQuiz(id = "q2", correct = "c")
        val q3 = sampleQuiz(id = "q3", correct = "a")
        assertTrue(q1.isCorrect("B"))
        assertFalse(q1.isCorrect("a"))
        assertEquals("", q1.optionText("z"))
        assertEquals("Option B", q1.optionText("b"))

        val answers = listOf(
            CoachQuizAnswer("round_1", q1, "b"), // correct
            CoachQuizAnswer("round_1", q2, "a"), // wrong
            CoachQuizAnswer("round_1", q3, "a"), // correct
            CoachQuizAnswer("round_1", q3, null), // unanswered duplicate ignored
            CoachQuizAnswer("round_2", q1, "a"), // other round ignored
            CoachQuizAnswer("round_1", null, "a") // plain message ignored
        )
        assertEquals(2 to 3, computeQuizRoundScore("round_1", answers))
        assertEquals("Round score: 2/3 correct", roundScoreLine("round_1", answers))
        assertNull(roundScoreLine("round_2", answers.subList(0, 4)))
        assertEquals("Round score: 0/1 correct", roundScoreLine("round_2", answers))
        assertNull(roundScoreLine("round_3", answers))
        assertNull(roundScoreLine(null, answers))

        val correctOnly = listOf(CoachQuizAnswer("r", q1, "b"))
        assertEquals("Round score: 1/1 correct", roundScoreLine("r", correctOnly))
        assertNull(roundScoreLine("r", emptyList()))
    }

    @Test
    fun `explain prompt includes question options correct answer selection and explanation`() {
        val quiz = sampleQuiz(id = "q1", correct = "b")
        val prompt = buildQuizExplainPrompt(quiz, "c")
        assertTrue(prompt.contains(quiz.questionText))
        assertTrue(prompt.contains("A) ${quiz.options[0]}"))
        assertTrue(prompt.contains("B) ${quiz.options[1]}"))
        assertTrue(prompt.contains("C) ${quiz.options[2]}"))
        assertTrue(prompt.contains("D) ${quiz.options[3]}"))
        assertTrue(prompt.contains("Correct answer: B) ${quiz.options[1]}"))
        assertTrue(prompt.contains("Student picked: C) ${quiz.options[2]} (incorrect)"))
        assertTrue(prompt.contains("Explanation given: ${quiz.explanation}"))

        val correctPrompt = buildQuizExplainPrompt(quiz, "b")
        assertTrue(correctPrompt.contains("Student picked: B) ${quiz.options[1]} (correct)"))

        val unanswered = buildQuizExplainPrompt(quiz, null)
        assertTrue(unanswered.contains("Student picked: no answer yet"))
    }

    // ---- Store persistence -------------------------------------------------

    @Test
    fun `chat store round trips quiz payload selection and round id`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = CoachChatStore(context)
        store.clear()
        val quiz = sampleQuiz(id = "bank_q1", correct = "c")
        val turns = listOf(
            StoredCoachTurn(fromStudent = true, text = "Quiz me on Electrolysis", id = 1L, roundId = "round_7"),
            StoredCoachTurn(fromStudent = false, text = "", id = 2L, quiz = quiz, selectedOption = "b", roundId = "round_7"),
            StoredCoachTurn(fromStudent = false, text = "Plain reply", id = 3L)
        )
        assertTrue(store.save(turns))

        val loaded = store.load()
        assertEquals(3, loaded.size)
        // Student round turns keep their round id so restore can group the round.
        assertEquals("round_7", loaded[0].roundId)
        assertNull(loaded[0].quiz)
        // Quiz-only assistant turn survives because the quiz payload is valid.
        val quizTurn = loaded[1]
        assertEquals("", quizTurn.text)
        assertNotNull(quizTurn.quiz)
        assertEquals(quiz.questionText, quizTurn.quiz!!.questionText)
        assertEquals(quiz.options, quizTurn.quiz!!.options)
        assertEquals(quiz.correctOption, quizTurn.quiz!!.correctOption)
        assertEquals(quiz.explanation, quizTurn.quiz!!.explanation)
        assertEquals(quiz.sourceLabel, quizTurn.quiz!!.sourceLabel)
        assertEquals(quiz.bankQuestionId, quizTurn.quiz!!.bankQuestionId)
        assertEquals(quiz.subjectSlug, quizTurn.quiz!!.subjectSlug)
        assertEquals(quiz.topic, quizTurn.quiz!!.topic)
        assertFalse(quizTurn.quiz!!.isAiGenerated)
        assertEquals("b", quizTurn.selectedOption)
        assertEquals("round_7", quizTurn.roundId)
        // Plain turn keeps nulls.
        assertNull(loaded[2].quiz)
        assertNull(loaded[2].selectedOption)
        assertNull(loaded[2].roundId)
        assertEquals("Plain reply", loaded[2].text)
        assertTrue(store.clear())
    }

    @Test
    fun `chat store still loads legacy json without quiz fields`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = CoachChatStore(context)
        val prefs = context.getSharedPreferences(CoachChatStore.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(
            CoachChatStore.KEY_TURNS,
            """[{"fromStudent":true,"text":"Legacy Q","id":1},{"fromStudent":false,"text":"Legacy A"}]"""
        ).commit()

        val loaded = store.load()
        assertEquals(2, loaded.size)
        assertEquals("Legacy Q", loaded[0].text)
        assertEquals(1L, loaded[0].id)
        assertTrue(loaded[0].fromStudent)
        assertNull(loaded[0].quiz)
        assertNull(loaded[0].selectedOption)
        assertNull(loaded[0].roundId)
        assertEquals("Legacy A", loaded[1].text)
        assertNull(loaded[1].id)
        assertFalse(loaded[1].fromStudent)
    }

    @Test
    fun `chat store degrades gracefully on corrupt quiz objects`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = CoachChatStore(context)
        val prefs = context.getSharedPreferences(CoachChatStore.PREFS_NAME, Context.MODE_PRIVATE)
        val raw = """
            [
              {"fromStudent":true,"text":"Keep this turn","id":1,
               "quiz":{"id":"bad","questionText":"Q","options":["a","b"],"correctOption":"a","explanation":"e"}},
              {"fromStudent":false,"text":"","id":2,
               "quiz":{"options":["a","b"]}},
              {"fromStudent":false,"text":"","id":3,
               "quiz":{"id":"quiz_ok","questionText":"Valid Q","options":["A1","B2","C3","D4"],
                        "correctOption":"c","explanation":"Because","subjectSlug":"chemistry",
                        "subjectLabel":"Chemistry","topic":"Electrolysis",
                        "sourceLabel":"AI-generated · Chemistry","isAiGenerated":true},
               "selectedOption":"z","roundId":"round_3"},
              {"fromStudent":true,"text":"   ","id":4}
            ]
        """.trimIndent()
        prefs.edit().putString(CoachChatStore.KEY_TURNS, raw).commit()

        val loaded = store.load()
        assertEquals(2, loaded.size)
        // Invalid quiz is ignored, but the non-blank text turn is kept.
        assertEquals("Keep this turn", loaded[0].text)
        assertNull(loaded[0].quiz)
        // Valid quiz with blank text is kept; invalid selection is dropped, round id stays.
        assertNotNull(loaded[1].quiz)
        assertEquals("Valid Q", loaded[1].quiz!!.questionText)
        assertNull(loaded[1].selectedOption)
        assertEquals("round_3", loaded[1].roundId)
    }

    @Test
    fun `chat store caps at sixty turns and skips blank plain turns`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = CoachChatStore(context)
        val quiz = sampleQuiz(id = "q1")
        val turns = (1..70).map { i ->
            if (i % 2 == 0) {
                StoredCoachTurn(false, "", id = i.toLong(), quiz = quiz, roundId = "r1")
            } else {
                StoredCoachTurn(true, "turn $i", id = i.toLong())
            }
        } + StoredCoachTurn(true, "   ", id = 999L)
        assertTrue(store.save(turns))

        val loaded = store.load()
        assertEquals(60, loaded.size)
        assertEquals(11L, loaded.first().id)
        assertEquals(70L, loaded.last().id)
        assertTrue(loaded.any { it.quiz != null && it.id == 70L })
        assertFalse(loaded.any { it.id == 999L })
    }

    // ---- ViewModel + persistence integration -------------------------------

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `restore maps quiz selection and round so scores survive restart`() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        var db: NaijaPrepDatabase? = null
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val inMemoryDb = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
                .allowMainThreadQueries().build()
            db = inMemoryDb
            val repo = buildStudyRepository(context, inMemoryDb, RecordingTutor("Sample reply"))
            val store = CoachChatStore(context, UnconfinedTestDispatcher())
            store.clear()
            store.save(
                listOf(
                    StoredCoachTurn(true, "Quiz me on Electrolysis", id = 1L, roundId = "round_9"),
                    StoredCoachTurn(
                        false,
                        "",
                        id = 2L,
                        quiz = sampleQuiz(id = "q_restore", correct = "b"),
                        selectedOption = "b",
                        roundId = "round_9"
                    ),
                    StoredCoachTurn(true, "Next question", id = 3L, roundId = "round_9")
                )
            )

            val vm = AiCoachViewModel(repo, store)
            val restored = vm.uiState.value.messages
            assertEquals(3, restored.size)
            assertEquals(listOf(1L, 2L, 3L), restored.map { it.id })
            val quizMsg = restored.first { it.quiz != null }
            assertEquals("q_restore", quizMsg.quiz!!.id)
            assertEquals("b", quizMsg.selectedOption)
            assertEquals("round_9", quizMsg.roundId)
            assertEquals("round_9", restored.first().roundId)

            val answers = restored.map { CoachQuizAnswer(it.roundId, it.quiz, it.selectedOption) }
            assertEquals("Round score: 1/1 correct", roundScoreLine("round_9", answers))

            // Restored ids do not collide with new messages.
            vm.updateInput("Explain titration")
            vm.send()
            waitUntil {
                !vm.uiState.value.isReplying &&
                    vm.uiState.value.messages.any {
                        !it.fromStudent && it.text.contains("Sample reply")
                    } &&
                    vm.uiState.value.snapshotSummary.isNotBlank()
            }
            val ids = vm.uiState.value.messages.map { it.id }
            assertEquals(ids.size, ids.toSet().size)
            assertTrue(vm.uiState.value.messages.any { it.fromStudent && it.text == "Explain titration" })
            assertEquals(restored.size + 2, vm.uiState.value.messages.size)
            // The restored quiz card is still answered and intact after the new turn.
            assertEquals("b", vm.uiState.value.messages[1].selectedOption)
        } finally {
            db?.close()
            Dispatchers.resetMain()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `bank first quiz answers lock persists and next question excludes asked ids`() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        var db: NaijaPrepDatabase? = null
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val inMemoryDb = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
                .allowMainThreadQueries().build()
            db = inMemoryDb
            inMemoryDb.questionDao().upsertAll(
                listOf(
                    sampleBankQuestion(
                        id = "q1",
                        html = "<b>Which ion</b> is discharged at the cathode?",
                        optionA = "H<sup>+</sup>",
                        optionB = "OH<sup>-</sup>",
                        optionC = "Cl<sup>-</sup>",
                        optionD = "Na<sup>+</sup>",
                        explanation = "Cations gain electrons &amp; are reduced.",
                        topic = "Electrolysis",
                        subject = "chemistry",
                        year = "2021"
                    )
                )
            )
            val prefs = UserPreferencesRepository(context)
            prefs.saveUseCustomAiKeys(true)
            prefs.saveAiProviderConfig(AiProviderConfig())
            val repo = buildStudyRepository(context, inMemoryDb, UnifiedAiTutorRepository(prefs, MultiProviderAiService()))
            val store = CoachChatStore(context, UnconfinedTestDispatcher())
            store.clear()

            val vm = AiCoachViewModel(repo, store)
            vm.updateInput("Quiz me on Electrolysis")
            vm.send()
            assertTrue(vm.uiState.value.messages.any { it.isQuizLoading })
            waitUntil { vm.uiState.value.messages.any { it.quiz != null } }

            val quizMsg = vm.uiState.value.messages.first { it.quiz != null }
            assertFalse(vm.uiState.value.isReplying)
            assertFalse(vm.uiState.value.messages.any { it.isQuizLoading })
            val quiz = quizMsg.quiz!!
            assertEquals("q1", quiz.bankQuestionId)
            assertEquals("From JAMB 2021 · Chemistry", quiz.sourceLabel)
            assertEquals("Which ion is discharged at the cathode?", quiz.questionText)
            assertEquals("a", quiz.correctOption)
            assertFalse(quiz.isAiGenerated)
            assertNotNull(quizMsg.roundId)
            assertEquals(quizMsg.roundId, vm.uiState.value.messages.first { it.fromStudent }.roundId)

            // Option tap travels through the card control token and locks the card.
            vm.send("${COACH_QUIZ_SELECT_PREFIX}${quizMsg.id}:b")
            assertEquals("b", vm.uiState.value.messages.first { it.id == quizMsg.id }.selectedOption)
            vm.send("${COACH_QUIZ_SELECT_PREFIX}${quizMsg.id}:a")
            assertEquals("b", vm.uiState.value.messages.first { it.id == quizMsg.id }.selectedOption)
            assertEquals(
                "Round score: 0/1 correct",
                roundScoreLine(
                    quizMsg.roundId,
                    vm.uiState.value.messages.map { CoachQuizAnswer(it.roundId, it.quiz, it.selectedOption) }
                )
            )

            // Selected answer and quiz card are saved to the thread file.
            waitUntil {
                val raw = context.getSharedPreferences(CoachChatStore.PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(CoachChatStore.KEY_TURNS, null).orEmpty()
                raw.contains("\"selectedOption\":\"b\"") && raw.contains("\"quiz\"")
            }

            // Next question excludes the already-asked bank id and falls back to AI.
            // No live key is configured, so the honest unconfigured message is shown.
            val roundId = quizMsg.roundId!!
            vm.send("$COACH_QUIZ_NEXT_PREFIX$roundId")
            waitUntil { vm.uiState.value.error != null }
            assertEquals(QUIZ_AI_NOT_CONFIGURED_MESSAGE, vm.uiState.value.error)
            assertFalse(vm.uiState.value.isReplying)
            assertFalse(vm.uiState.value.messages.any { it.isQuizLoading })
            assertEquals(1, vm.uiState.value.messages.count { it.quiz != null })
            val nextBubble = vm.uiState.value.messages.lastOrNull { it.fromStudent }
            assertEquals("Next question", nextBubble?.text)
            assertEquals(roundId, nextBubble?.roundId)

            // No practice stats were written: the questions table is untouched.
            assertEquals(1, inMemoryDb.questionDao().countTotal())
            waitUntil { vm.uiState.value.snapshotSummary.isNotBlank() }
        } finally {
            db?.close()
            Dispatchers.resetMain()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `new quiz request starts a new round and explain more streams through coach`() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        var db: NaijaPrepDatabase? = null
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val inMemoryDb = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
                .allowMainThreadQueries().build()
            db = inMemoryDb
            val tutor = RecordingTutor(reply = "Deeper explanation of the trap.")
            val prefs = UserPreferencesRepository(context)
            prefs.saveUseCustomAiKeys(true)
            prefs.saveAiProviderConfig(AiProviderConfig())
            val repo = buildStudyRepository(context, inMemoryDb, tutor)
            val store = CoachChatStore(context, UnconfinedTestDispatcher())
            store.clear()
            val quiz = sampleQuiz(id = "q_restored", correct = "b")
            store.save(
                listOf(
                    StoredCoachTurn(true, "Quiz me", id = 1L, roundId = "round_a"),
                    StoredCoachTurn(false, "", id = 2L, quiz = quiz, selectedOption = "c", roundId = "round_a")
                )
            )

            val vm = AiCoachViewModel(repo, store)
            val quizMsg = vm.uiState.value.messages.first { it.quiz != null }
            vm.explainQuizMore(quizMsg.id)
            waitUntil { vm.uiState.value.messages.any { it.text == "Deeper explanation of the trap." } && !vm.uiState.value.isReplying }

            assertEquals(1, tutor.asked.size)
            val (prompt, history) = tutor.asked.first()
            assertTrue(prompt.contains(quiz.questionText))
            assertTrue(prompt.contains("A) ${quiz.options[0]}"))
            assertTrue(prompt.contains("Correct answer: B) ${quiz.options[1]}"))
            assertTrue(prompt.contains("Student picked: C) ${quiz.options[2]} (incorrect)"))
            assertTrue(prompt.contains("Explanation given: ${quiz.explanation}"))
            assertTrue(history.none { it.text.isBlank() })
            assertTrue(history.none { it.text == "Finding a question…" })
            assertTrue(vm.uiState.value.messages.any { it.fromStudent && it.text == "Explain more about this question" })
            assertTrue(vm.uiState.value.messages.any { !it.fromStudent && it.text == "Deeper explanation of the trap." })

            waitUntil {
                val raw = context.getSharedPreferences(CoachChatStore.PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(CoachChatStore.KEY_TURNS, null).orEmpty()
                raw.contains("Deeper explanation of the trap.")
            }

            // A normal study question still works mid-quiz and marks a brand new round.
            vm.send("Explain photosynthesis")
            waitUntil {
                !vm.uiState.value.isReplying && tutor.asked.size == 2 &&
                    vm.uiState.value.snapshotSummary.isNotBlank()
            }
            val secondPrompt = tutor.asked[1].first
            assertEquals("Explain photosynthesis", secondPrompt)
            assertEquals(2, tutor.asked.size)
            val lastReply = vm.uiState.value.messages.lastOrNull { !it.fromStudent && it.text.startsWith("Deeper") }
            assertNotNull(lastReply)
        } finally {
            db?.close()
            Dispatchers.resetMain()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `failed quiz request retries same round and typed next question continues round`() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        var db: NaijaPrepDatabase? = null
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val inMemoryDb = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
                .allowMainThreadQueries().build()
            db = inMemoryDb
            val tutor = QuizRetryTutor("Coach reply")
            val prefs = UserPreferencesRepository(context)
            prefs.saveUseCustomAiKeys(true)
            prefs.saveAiProviderConfig(AiProviderConfig())
            val repo = buildStudyRepository(context, inMemoryDb, tutor)
            val store = CoachChatStore(context, UnconfinedTestDispatcher())
            store.clear()
            val vm = AiCoachViewModel(repo, store)

            // First attempt: no bank rows and live AI fails -> plain error, no placeholder left.
            vm.updateInput("Quiz me on Electrolysis")
            vm.send()
            waitUntil { vm.uiState.value.error != null && !vm.uiState.value.isReplying }
            assertEquals(QUIZ_NO_MATCH_AND_AI_FAILED_MESSAGE, vm.uiState.value.error)
            assertFalse(vm.uiState.value.messages.any { it.isQuizLoading })
            assertTrue(vm.uiState.value.messages.none { it.quiz != null })
            val firstRound = vm.uiState.value.messages.first { it.fromStudent }.roundId
            assertNotNull(firstRound)

            // Retry reuses the saved request context and now shows the AI quiz card.
            vm.retryLast()
            waitUntil { vm.uiState.value.messages.any { it.quiz != null } && !vm.uiState.value.isReplying }
            val card = vm.uiState.value.messages.first { it.quiz != null }
            assertEquals(firstRound, card.roundId)
            assertTrue(card.quiz!!.isAiGenerated)
            assertEquals("AI-generated · Chemistry", card.quiz!!.sourceLabel)
            assertEquals("Electrolysis", card.quiz!!.topic)
            assertEquals(2, tutor.quizCalls)
            assertNull(vm.uiState.value.error)
            assertEquals(1, vm.uiState.value.messages.count { it.fromStudent && it.text == "Quiz me on Electrolysis" })

            // Typed "next question" continues the same round even when generation fails.
            tutor.failNext = true
            vm.updateInput("next question")
            vm.send()
            waitUntil { vm.uiState.value.error != null && !vm.uiState.value.isReplying }
            val nextBubble = vm.uiState.value.messages.last { it.fromStudent }
            assertEquals("Next question", nextBubble.text)
            assertEquals(firstRound, nextBubble.roundId)
            assertFalse(vm.uiState.value.messages.any { it.isQuizLoading })
            waitUntil { vm.uiState.value.snapshotSummary.isNotBlank() }
        } finally {
            db?.close()
            Dispatchers.resetMain()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `quiz me mode sends typed subject as subject targeted quiz and exits mode`() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        var db: NaijaPrepDatabase? = null
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val inMemoryDb = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
                .allowMainThreadQueries().build()
            db = inMemoryDb
            val tutor = QuizRetryTutor("Coach reply").apply { failNext = false }
            val repo = buildStudyRepository(context, inMemoryDb, tutor)
            val store = CoachChatStore(context, UnconfinedTestDispatcher())
            store.clear()
            val vm = AiCoachViewModel(repo, store)

            // Tapping Quiz me enters compose mode without sending any message.
            vm.startQuiz()
            assertTrue(vm.uiState.value.quizMeMode)
            assertTrue(vm.uiState.value.messages.isEmpty())

            // Cancel leaves quiz mode, clears the draft and sends nothing.
            vm.updateInput("Chemis")
            vm.cancelQuizMe()
            assertFalse(vm.uiState.value.quizMeMode)
            assertEquals("", vm.uiState.value.input)
            assertTrue(vm.uiState.value.messages.isEmpty())

            // A blank send keeps quiz mode open so the student can finish typing.
            vm.beginQuizMe()
            vm.updateInput("   ")
            vm.send()
            assertTrue(vm.uiState.value.quizMeMode)
            assertTrue(vm.uiState.value.messages.isEmpty())

            // Typing a subject in quiz mode starts a subject-targeted quiz and exits quiz mode.
            vm.updateInput("Chemistry")
            vm.send()
            assertFalse(vm.uiState.value.quizMeMode)
            waitUntil {
                vm.uiState.value.messages.any { it.quiz != null } && !vm.uiState.value.isReplying
            }
            val subjectBubble = vm.uiState.value.messages.first { it.fromStudent }
            assertEquals("Quiz me on Chemistry", subjectBubble.text)
            val subjectCard = vm.uiState.value.messages.first { it.quiz != null }
            assertEquals("chemistry", subjectCard.quiz!!.subjectSlug)
            assertEquals("Atomic Structure & Bonding", subjectCard.quiz!!.topic)
            assertEquals("chemistry", tutor.lastSubjectHint)
            assertEquals("Atomic Structure & Bonding", tutor.lastTopic)

            // Typing a free topic in quiz mode starts a topic quiz.
            val countBefore = vm.uiState.value.messages.size
            vm.beginQuizMe()
            vm.updateInput("Electrolysis")
            vm.send()
            assertFalse(vm.uiState.value.quizMeMode)
            waitUntil {
                vm.uiState.value.messages.count { it.quiz != null } == 2 && !vm.uiState.value.isReplying
            }
            val topicBubble = vm.uiState.value.messages.drop(countBefore).first { it.fromStudent }
            assertEquals("Quiz me on Electrolysis", topicBubble.text)
            val topicCard = vm.uiState.value.messages.last { it.quiz != null }
            assertEquals("Electrolysis", topicCard.quiz!!.topic)
            assertNull(tutor.lastSubjectHint)
            assertEquals("Electrolysis", tutor.lastTopic)

            // Typed generic "quiz me" in normal mode opens quiz mode instead of sending a bubble.
            val beforeGeneric = vm.uiState.value.messages.size
            vm.updateInput("quiz me")
            vm.send()
            assertTrue(vm.uiState.value.quizMeMode)
            assertEquals("", vm.uiState.value.input)
            assertEquals(beforeGeneric, vm.uiState.value.messages.size)
            vm.cancelQuizMe()
            assertFalse(vm.uiState.value.quizMeMode)
        } finally {
            db?.close()
            Dispatchers.resetMain()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `quiz mode subject request uses a chemistry bank question over other subjects`() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        var db: NaijaPrepDatabase? = null
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val inMemoryDb = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
                .allowMainThreadQueries().build()
            db = inMemoryDb
            inMemoryDb.questionDao().upsertAll(
                listOf(
                    sampleBankQuestion(
                        id = "chem_atomic",
                        html = "<b>Which</b> particle determines the atomic number?",
                        optionA = "Proton",
                        optionB = "Neutron",
                        optionC = "Electron",
                        optionD = "Nucleon",
                        correctOption = "a",
                        explanation = "The number of protons defines the atomic number.",
                        topic = "Atomic Structure & Bonding",
                        subject = "chemistry"
                    ),
                    sampleBankQuestion(
                        id = "phys_atomic",
                        html = "<b>Which</b> particle determines the atomic number?",
                        optionA = "Proton",
                        optionB = "Neutron",
                        optionC = "Electron",
                        optionD = "Nucleon",
                        correctOption = "a",
                        explanation = "The number of protons defines the atomic number.",
                        topic = "Atomic Structure & Bonding",
                        subject = "physics"
                    )
                )
            )
            val tutor = QuizRetryTutor("Coach reply").apply { failNext = false }
            val repo = buildStudyRepository(context, inMemoryDb, tutor)
            val store = CoachChatStore(context, UnconfinedTestDispatcher())
            store.clear()
            val vm = AiCoachViewModel(repo, store)

            vm.beginQuizMe()
            vm.updateInput("Chemistry")
            vm.send()
            waitUntil {
                vm.uiState.value.messages.any { it.quiz != null } && !vm.uiState.value.isReplying
            }
            val card = vm.uiState.value.messages.first { it.quiz != null }.quiz!!
            assertEquals("chem_atomic", card.bankQuestionId)
            assertEquals("chemistry", card.subjectSlug)
            assertEquals("Chemistry", card.subjectLabel)
            assertEquals("Atomic Structure & Bonding", card.topic)
            assertEquals("Quiz me on Chemistry", vm.uiState.value.messages.first { it.fromStudent }.text)
            assertEquals(0, tutor.quizCalls)
        } finally {
            db?.close()
            Dispatchers.resetMain()
        }
    }

    // ---- Helpers -----------------------------------------------------------

    private fun sampleBankQuestion(
        id: String = "q1",
        html: String = "Which ion is discharged at the cathode?",
        optionA: String = "H+",
        optionB: String = "OH-",
        optionC: String = "Cl-",
        optionD: String = "Na+",
        correctOption: String = "a",
        explanation: String = "Cations gain electrons at the cathode.",
        year: String = "2021",
        subject: String = "chemistry",
        topic: String = "Electrolysis",
        imageUrl: String? = null
    ) = QuestionEntity(
        id = id,
        subject = subject,
        year = year,
        source = "ALOC",
        topic = topic,
        section = "",
        questionHtml = html,
        optionA = optionA,
        optionB = optionB,
        optionC = optionC,
        optionD = optionD,
        correctOption = correctOption,
        imageUrl = imageUrl,
        baseExplanation = explanation
    )

    private fun sampleQuiz(
        id: String = "q1",
        correct: String = "b",
        question: String = "Which ion is discharged at the cathode?"
    ) = CoachQuizQuestion(
        id = id,
        questionText = question,
        options = listOf("Option A", "Option B", "Option C", "Option D"),
        correctOption = correct,
        explanation = "Cations gain electrons at the cathode.",
        subjectSlug = "chemistry",
        subjectLabel = "Chemistry",
        topic = "Electrolysis",
        sourceLabel = "From JAMB 2021 · Chemistry",
        bankQuestionId = id,
        isAiGenerated = false
    )

    private fun contextWithWeakTopic(): StudentContext = StudentContext(
        studentName = "Ada",
        targetScore = 300,
        subjects = listOf("chemistry", "physics"),
        unmasteredBySubject = emptyList(),
        weakestTopics = listOf("Chemistry · Electrolysis" to 4),
        recentExams = emptyList(),
        subjectAccuracy = emptyList()
    )

    private fun validAiJson(): String = """
        {
          "subject": "chemistry",
          "topic": "Electrolysis",
          "question": "Which ion is discharged at the cathode?",
          "optionA": "H+",
          "optionB": "OH-",
          "optionC": "Cl-",
          "optionD": "Na+",
          "correctOption": "a",
          "explanation": "Cations gain electrons at the cathode."
        }
    """.trimIndent()

    private fun replace(json: String, key: String, value: String): String {
        val obj = JSONObject(json)
        obj.put(key, value)
        return obj.toString()
    }

    private fun buildStudyRepository(
        context: Context,
        db: NaijaPrepDatabase,
        tutor: AiTutorRepository = UnifiedAiTutorRepository(UserPreferencesRepository(context), MultiProviderAiService())
    ): StudyRepository {
        val prefs = UserPreferencesRepository(context)
        return StudyRepository(
            questionDao = db.questionDao(),
            mistakeDao = db.mistakeDao(),
            activeExamDao = db.activeExamDao(),
            examHistoryDao = db.examHistoryDao(),
            bookmarkDao = db.bookmarkDao(),
            aiCacheDao = db.aiCacheDao(),
            topicLessonDao = db.topicLessonDao(),
            prefsRepo = prefs,
            aiTutorRepository = tutor
        )
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition() && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        assertTrue("Condition not met within ${timeoutMs}ms", condition())
    }

    private open class RecordingTutor(private val reply: String) : AiTutorRepository {
        val asked = mutableListOf<Pair<String, List<CoachTurn>>>()

        override val activeNoticeFlow: Flow<String> = flowOf("Live AI Active")
        override val isConfiguredFlow: Flow<Boolean> = flowOf(true)

        override suspend fun teachTopic(subjectSlug: String, topic: String): Result<String> =
            Result.success("Lesson")

        override fun explainQuestionStream(
            question: QuestionEntity,
            studentPicked: String?,
            focus: String
        ): Flow<AiStreamChunk> = flowOf(AiStreamChunk.Complete("Explanation"))

        override suspend fun generateTopicDrill(
            subjectSlug: String,
            topic: String,
            count: Int
        ): Result<TopicDrillResult> = Result.failure(IllegalStateException("Not used in quiz tests"))

        override suspend fun testConnection(config: AiProviderConfig): Result<String> =
            Result.success("Connected")

        override fun askCoach(
            question: String,
            studentContext: String,
            history: List<CoachTurn>
        ): Flow<AiStreamChunk> {
            asked.add(question to history)
            return flowOf(
                AiStreamChunk.Partial(reply.take(6)),
                AiStreamChunk.Complete(reply)
            )
        }
    }

    /** Fails the first live quiz generation, then returns a valid AI question. */
    private class QuizRetryTutor(reply: String) : RecordingTutor(reply) {
        var failNext = true
        var quizCalls = 0
        var lastSubjectHint: String? = null
        var lastTopic: String? = null

        override suspend fun generateCoachQuizQuestion(
            subjectHint: String?,
            topic: String
        ): Result<CoachQuizQuestion> {
            quizCalls++
            lastSubjectHint = subjectHint
            lastTopic = topic
            if (failNext) {
                failNext = false
                return Result.failure(IllegalStateException("Live AI is unreachable right now."))
            }
            return Result.success(
                CoachQuizQuestion(
                    id = "ai_quiz_test_$quizCalls",
                    questionText = "What is the pH of a neutral solution at 25 C?",
                    options = listOf("7", "1", "14", "0"),
                    correctOption = "a",
                    explanation = "Pure water ionises equally, giving pH 7 at 25 C.",
                    subjectSlug = subjectHint ?: "chemistry",
                    subjectLabel = "Chemistry",
                    topic = topic,
                    sourceLabel = "AI-generated · Chemistry",
                    bankQuestionId = null,
                    isAiGenerated = true
                )
            )
        }
    }
}
