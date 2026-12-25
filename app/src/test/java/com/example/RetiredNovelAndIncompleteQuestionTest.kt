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
import org.json.JSONArray
import org.json.JSONObject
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

    // ---- cleanup-v3: remaining pre-Lekki bundled English novel rows ----

    private data class NovelRow(
        val label: String,
        val year: Int,
        val id: String,
        val question: String,
        val section: String,
        val options: List<String>,
        val solution: String
    )

    /**
     * Mirrors [AlocApiClient.parseAlocResponse]: each field is normalized with
     * [AlocSyllabusPolicy.normalizeText] before the policy sees it.
     */
    private fun flaggedAsParsed(row: NovelRow, subject: String = "english"): Boolean =
        AlocSyllabusPolicy.isOutdatedEnglishNovelQuestion(
            subjectSlug = subject,
            questionHtml = AlocSyllabusPolicy.normalizeText(row.question),
            section = AlocSyllabusPolicy.normalizeText(row.section)
                .takeIf { !it.equals("null", ignoreCase = true) }.orEmpty(),
            options = row.options.map { AlocSyllabusPolicy.normalizeText(it) },
            explanation = AlocSyllabusPolicy.normalizeText(row.solution)
                .takeIf { !it.equals("null", ignoreCase = true) }.orEmpty(),
            examYear = row.year
        )

    // ---- rows added in cleanup-v3 (copied verbatim from app/src/main/assets/alocpack/english) ----

    private val newlyFlaggedNovelRows = listOf(
        NovelRow(
            label = "successors_2013_inferred_terkura",
            year = 2013,
            id = "e28580a2-490f-491b-a7be-1d618b239b84",
            question = """It can be inferred from the novel that Mr, 
Eze was Terkura Atsenâ€™s""",
            section = """<b>Questions 31 - 35 are based on Jerry Agadaâ€™s 
The Successors.</b>""",
            options = listOf(
                """business partner""",
                """uncle""",
                """role model""",
                """boss."""
            ),
            solution = """"""
        ),
        NovelRow(
            label = "successors_2013_ifenne_politics",
            year = 2013,
            id = "f6da73dd-7056-445f-b95b-d56400d005c7",
            question = """From the novel, David thought Ifenne 
should be involved in politics because he 
wanted him to â€¦â€¦â€¦""",
            section = """<b>Questions 31 - 35 are based on Jerry Agadaâ€™s 
The Successors.</b>""",
            options = listOf(
                """make a â€˜nameâ€™ for posterity""",
                """rig the election for someone""",
                """take part in the election process""",
                """extort money from the people"""
            ),
            solution = """"""
        ),
        NovelRow(
            label = "successors_2013_owiocho_civil_war",
            year = 2013,
            id = "ad8574a5-13ac-47ed-ab1d-b93fdcfa0ef1",
            question = """The civil war created business opportunities 
for people like Owiocho because""",
            section = """<b>Questions 31 - 35 are based on Jerry Agadaâ€™s 
The Successors.</b>""",
            options = listOf(
                """he became the supplier of all essential 
commodities""",
                """the Ibos were conscripted into the army""",
                """the exit of the Ibos created a vacuum""",
                """the Ibos had ventured into other businesses."""
            ),
            solution = """"""
        ),
        NovelRow(
            label = "successors_2013_ifenne_future_bright",
            year = 2013,
            id = "8dc15c60-b7ea-4fc4-87b8-2d97d9c98b93",
            question = """My boy, your future is bright, you can be 
anything you want to be â€¦.
The statement above was made because Ifenne 
â€˜had""",
            section = """<b>Questions 31 - 35 are based on Jerry Agadaâ€™s 
The Successors.</b>""",
            options = listOf(
                """purchased his first bus""",
                """been working for others to make profit""",
                """been planning to excel""",
                """proven himself faithful and committed"""
            ),
            solution = """"""
        ),
        NovelRow(
            label = "successors_2013_ibo_competitors",
            year = 2013,
            id = "174fe6c7-1be3-42c7-adac-151a0ac02654",
            question = """The departure of Ibo competitors to the 
East had favoured""",
            section = """<b>Questions 31 - 35 are based on Jerry Agadaâ€™s 
The Successors.</b>""",
            options = listOf(
                """Okohâ€™s marriage""",
                """Mama Okohâ€™s business""",
                """Torkwase at Otukpo""",
                """Sgt. Onyilo in the war front"""
            ),
            solution = """"""
        ),
        NovelRow(
            label = "successors_2013_owoicho_civil_war",
            year = 2013,
            id = "jambpro_english_22890",
            question = """<p>The civil war created business opportunities for people like Owoicho because</p>""",
            section = """The question is based on Jerry Agada's The Successors.""",
            options = listOf(
                """<p style="letter-spacing: 0.4992px;">The Ibos were conscripted into the army</p>""",
                """<p style="letter-spacing: 0.4992px;">The exit of the Ibos created a vacuum</p>""",
                """<p style="letter-spacing: 0.4992px;">The Ibos had ventured into other businesses</p>""",
                """<p><span style="letter-spacing: 0.4992px;">He became the supplier of all essential commodities</span><br></p>"""
            ),
            solution = """"""
        ),
        NovelRow(
            label = "successors_2014_okoh_meh_marriage",
            year = 2014,
            id = "jambpro_english_17636",
            question = """<p>The entertainment expenses for Okoh Ameh's traditional marriage rites were paid for by</p>""",
            section = """Questions are based on Jerry Agada's 'The Successor'.""",
            options = listOf(
                """<p>OkohAme's parents</p>""",
                """<p>The bride's parents</p>""",
                """<p>Okoh Ameh&nbsp;</p>""",
                """<p>Terkura Atsen</p>"""
            ),
            solution = """"""
        ),
        NovelRow(
            label = "successors_2014_mifa_bob_marley",
            year = 2014,
            id = "jambpro_english_17638",
            question = """<p>Mifa's friend asserted that Bob Marley and other reggae stars were&nbsp;<span style="font-size: 0.875rem; letter-spacing: 0.0312rem;">good because they</span></p>""",
            section = """Questions are based on Jerry Agada's 'The Successor'.""",
            options = listOf(
                """<p>Smoke Indian hemp</p>""",
                """<p>Were gainfully employed</p>""",
                """<p>Listened to their parents</p>""",
                """<p>Went to school</p>"""
            ),
            solution = """"""
        ),
        NovelRow(
            label = "successors_2014_terkura_balance_money",
            year = 2014,
            id = "jambpro_english_17639",
            question = """<p>From the novel, what did Terkura do with the balance of the money Chief Ofega paid him?</p>""",
            section = """Questions are based on Jerry Agada's 'The Successor'.""",
            options = listOf(
                """<p>He married another wife</p>""",
                """<p>He bought a beautiful house</p>""",
                """<p>He invested it in business</p>""",
                """<p>He bought two cars to his father</p>"""
            ),
            solution = """"""
        ),
        NovelRow(
            label = "successors_2014_makurdi_prominent",
            year = 2014,
            id = "jambpro_english_17640",
            question = """<p>Makurdi became more prominent because of the&nbsp;</p>""",
            section = """Questions are based on Jerry Agada's 'The Successor'.""",
            options = listOf(
                """<p>Road</p>""",
                """<p>Bridge</p>""",
                """<p>International hotle</p>""",
                """<p>Railway</p>"""
            ),
            solution = """"""
        ),
        NovelRow(
            label = "successors_2014_maria_husband_hotel",
            year = 2014,
            id = "jambpro_english_17642",
            question = """<p>In the novel, Maria's tolerance of her husband spending half the night on duty at the hotel was considered a</p>""",
            section = """Questions are based on Jerry Agada's 'The Successor'.""",
            options = listOf(
                """<p>Way of taking a great risk&nbsp;</p>""",
                """<p>Way to remedy all marital problems</p>""",
                """<p>Necessary price for the success of their marriage</p>""",
                """<p>The bad thing that couples should discourage</p>"""
            ),
            solution = """"""
        ),
        NovelRow(
            label = "independence_2017_nigerian_film",
            year = 2017,
            id = "jambpro_english_14079",
            question = """<p>From the novel, the Nigerian film shown created mixed reactions in</p>""",
            section = """""",
            options = listOf(
                """<p>Simon</p>""",
                """<p>Ike</p>""",
                """<p>Francis</p>""",
                """<p>Margery</p>"""
            ),
            solution = """<p class="MsoNormal">The answer is B Ike one of the minor characters in the
text<o:p></o:p></p>"""
        ),
        NovelRow(
            label = "independence_2017_negritude",
            year = 2017,
            id = "jambpro_english_14080",
            question = """<p>The mention of Negritude, in the novel, is an example of&nbsp;</p>""",
            section = """""",
            options = listOf(
                """<p>African contribution to democracy&nbsp;</p>""",
                """<p>African tribal custom</p>""",
                """<p>African contribution to western civilization</p>""",
                """<p>African adoption of western culture&nbsp;</p>"""
            ),
            solution = """<p class="MsoNormal">The answer is C African contribution to Western civilization
as highlighted in the text&nbsp;<o:p></o:p></p>"""
        ),
        NovelRow(
            label = "independence_2017_cross_cultural_breeding",
            year = 2017,
            id = "jambpro_english_14082",
            question = """<p>Who among the following emphasized the importance of cross-cultural breeding?</p>""",
            section = """""",
            options = listOf(
                """<p>Senghor</p>""",
                """<p>Cesaire</p>""",
                """<p>Charlie</p>""",
                """<p>Simon</p>"""
            ),
            solution = """<p class="MsoNormal">The answer is A <b>Senghor</b> a reference to Leopold Senghor a
famous scholar<o:p></o:p></p>"""
        ),
        NovelRow(
            label = "independence_2017_lumumba",
            year = 2017,
            id = "jambpro_english_14083",
            question = """<p>Mr. Richardson's daughter was bothered about Lumumba and thus wanted to go to</p>""",
            section = """""",
            options = listOf(
                """<p>Gabon</p>""",
                """<p>Congo</p>""",
                """<p>Togo</p>""",
                """<p>Guinea</p>"""
            ),
            solution = """<p class="MsoNormal">The answer is D Guinea an Afro country<o:p></o:p></p>"""
        ),
        NovelRow(
            label = "independence_2017_students_paper",
            year = 2017,
            id = "jambpro_english_14086",
            question = """<p>The article published in student's paper criticized women for</p>""",
            section = """""",
            options = listOf(
                """<p>Playing music always&nbsp;</p>""",
                """<p>Overdressing</p>""",
                """<p>Distracting the men</p>""",
                """<p>Partying</p>"""
            ),
            solution = """<p class="MsoNormal">The answer is D Partying as highlighted in the text&nbsp;<o:p></o:p></p>"""
        ),
        NovelRow(
            label = "independence_2017_francis_pointed_out",
            year = 2017,
            id = "jambpro_english_14087",
            question = """<p>In the novel, Francis pointed out to Ike that Nigerians</p>""",
            section = """""",
            options = listOf(
                """<p>Were inexperienced in western democracy</p>""",
                """<p>Had taken control of their own affairs</p>""",
                """<p>Should know their history better</p>""",
                """<p>Should speak with one voice&nbsp;</p>"""
            ),
            solution = """<p class="MsoNormal">The answer is D Should speak with one voice as highlighted in
the text&nbsp;<o:p></o:p></p>"""
        ),
    )

    private val protectedPassageRows = listOf(
        NovelRow(
            label = "protected_2013_novel_laureate_vocab",
            year = 2013,
            id = "9c4a03f6-53dc-4d4e-93a7-2334cbfb863c",
            question = """The Novel laureate's activity in the field of science is <u>heinous</u>""",
            section = """In each of questions 46 to 55, choose the option <b>opposite</b> in meaning to the word or phrase underlined.""",
            options = listOf(
                """Laudable""",
                """Deplorable""",
                """forgettable""",
                """Indelible"""
            ),
            solution = """"""
        ),
        NovelRow(
            label = "protected_2013_abuja_pottery",
            year = 2013,
            id = "jambpro_english_22864",
            question = """<div>Which of the following was a reason for choosing Abuja as pottery centre?</div>""",
            section = """Read the passage and answer the question.

<p>&nbsp;In 1951, the Government decided to start a Pottery Training Centre where new and more advantaged technical methods, especially glazing, could be taught. The centre was intended to serve the whole of the defunct Northern Region, and there were several reasons for choosing Abuja.</p><p><br></p><p>The first was the excellence of the traditional pottery made in the Emirate. Secondly, firewood is plentiful; this is a most important consideration, because in the making of glazed pottery, more firewood than clay is required. Thirdly, there are good clays, and good local sources for the raw materials needed for the glazes. Fourthly, water, which is another important raw material, is plentiful. Finally, Abuja is in a central position for the whole region and is a town where learners from many different parts can find a congenial temporary home, and where the Emir and his Council are actively interested in the project.</p><p><br></p><p>&nbsp; &nbsp;Nearly all the making is done by a process called 'throwing', so called because the lumps of clay are thrown the potter onto a wheel-head. They are weigh out so that each pot will be roughly the same size; for example, for making pint-sized jugs, the lumps of clay will be one and a half kilogrammes.</p><p><br></p><p>The potter sits on the saddle of the wheel and spins it by pushing a pedal with his left foot. He has a bowl of water, a loofah, a bamboo knife, a pointed stick or porcupine quill, a wooden-smoothing tool which potters call a rib, and a piece of wire-like object that is used for wedging. He makes the wheel-heal slightly damp, and throws the lumps into the middle. The first work is to force the lump to the centre, then he presses his thumb into the middle of the lump, using water to keep it slippery.</p><p><br></p><p>When the bottom is of the right thickness, he begins to draw up the walls until they are of the right height. Then he shapes the belly and shoulder of the pot. He trims off any waste clay. In this way, a small and medium-sized pot can be made quickly and accurately.</p><p><br></p><p>Adapted from Robert, J.M.E and Smith, L.E.M (1978) Testing English language, AUP</p>""",
            options = listOf(
                """<p>It was the only place for pot makers</p>""",
                """<p>Its proximity to raw materials</p>""",
                """<p>It was the only place for glazed project</p>""",
                """<p>Its medium sized pot project</p>"""
            ),
            solution = """<p>The passage mentions several reasons for choosing Abuja as the location for the pottery training center. </p><p>One of these reasons is the availability of raw materials needed for pottery making, especially for glazing. </p><p>The passage highlights that Abuja has good clays and local sources for the raw materials required for glazes, indicating its proximity to these essential resources.&nbsp;<br></p>"""
        ),
        NovelRow(
            label = "protected_2020_independent_university",
            year = 2020,
            id = "0fd748c0-0603-4435-86fb-9a459ab21b58",
            question = """It is important for university to be independent so that they can________""",
            section = """The financing of the university will always be a vexatious problem not only because of the need for it to maintain a level of independence that allows for the thriving of intellectual pursuit but also for the size of the funding that is required to maintain an acceptable level of infrastructure in a modern university. The experience of the Nigerian university in recent years has, in this regard, been almost alarming. The funding levels requited constitute sufficient reasons for diversifying the sources. Even if the government was in a position on its own to meet all of the university's financial requirements, I consider it desirable that every effort be made to reduce such contribution in the interest of university autonomy. I also hold the view that the university should seek to become dependent, in a substantial way, on funds generated from within. In other words, the sources of funding the university should be diversified as much as possible. Based on this principle, Â·we can identify four sources - government, industry, students, and individual philanthropists. I must add quickly that each source has its own set of problems in its continuous interaction with the university, which ought to be addressed here. <br><br>
Of all the four major sources of financing university education mentioned above, contribution through fees from the students involves intricate issues of special concern If government gives as an expression of its obligation to promote the general welfare of society if industry gives in order to enhance its chances of procurement of needed human information and material resources, as well as enhance its social responsibility if the general public gives as an indication of voluntary support for a worthy social cause, students (and by inference, their parents) should give in order to purchase an economic good for meeting their own felt need in the expectation that they will be satisfied with the product purchased. . <br><br>

[Adapted from Onosode, GO: 'The politics of Managing People, Prospects and Poverty: The Role of the University, 1990 OAU Convocation}""",
            options = listOf(
                """attract funds from industries""",
                """determine their goals""",
                """be left to expand without any hindrances""",
                """carry out effective research"""
            ),
            solution = """"""
        ),
        NovelRow(
            label = "protected_2025_lekki_first",
            year = 2025,
            id = "jambpro_english_38554",
            question = """<p>What was the common ritual at the morning assembly at Stardom on Tuesdays and&nbsp;<span style="font-size: 0.875rem; letter-spacing: 0.0312rem;">Thursdays?&nbsp;</span></p><div><br></div>""",
            section = """From the novel; The Lekki Headmaster.""",
            options = listOf(
                """<p>Christian and Muslim Prayers.</p>""",
                """<p>Words of Exaltation.</p>""",
                """<p style="letter-spacing: 0.4992px;">The second stanza of the national anthem.</p>""",
                """<p><span style="letter-spacing: 0.4992px;">The principal's address.</span></p>"""
            ),
            solution = """<p>On Tuesdays and Thursdays, Stardom Schools recited the second stanza of the national anthem:<b> "Oh God of creation, direct our noble cause..."</b> This can be found on page 6 of the novel.</p><div><br></div>"""
        ),
    )

    @Test
    fun `remaining bundled english novel rows from 2013 2014 and 2017 are flagged`() {
        assertEquals(17, newlyFlaggedNovelRows.size)
        assertEquals(17, newlyFlaggedNovelRows.map { it.id }.toSet().size)
        assertEquals(12, newlyFlaggedNovelRows.count { it.id.startsWith("jambpro_english_") })
        newlyFlaggedNovelRows.forEach { row ->
            assertTrue(
                "expected retired novel flag for ${row.label} (${row.id})",
                flaggedAsParsed(row)
            )
        }
        // The exact asset text is what the policy receives, including the
        // mojibaked 2013 apostrophe that the author-only rule cannot rely on.
        assertTrue(newlyFlaggedNovelRows.any { it.section.contains("Agadaâ€™s") })
        assertTrue(newlyFlaggedNovelRows.any { it.question.contains("Mr. Richardson's daughter") })
    }

    @Test
    fun `protected bundled english passages are not flagged by the retired novel policy`() {
        assertEquals(4, protectedPassageRows.size)
        assertEquals(4, protectedPassageRows.map { it.id }.toSet().size)
        protectedPassageRows.forEach { row ->
            assertFalse(
                "protected passage must not be filtered: ${row.label} (${row.id})",
                flaggedAsParsed(row)
            )
        }
    }

    @Test
    fun `successors 2013 row from the bundled asset is dropped by parser and cleanup`() = runBlocking {
        val successors = newlyFlaggedNovelRows.first {
            it.id == "e28580a2-490f-491b-a7be-1d618b239b84"
        }

        // Parser path: the exact asset fields in an ALOC payload are filtered out.
        val payload = JSONObject().put(
            "data",
            JSONArray().put(
                JSONObject()
                    .put("id", successors.id)
                    .put("question", successors.question)
                    .put("section", successors.section)
                    .put(
                        "option",
                        JSONObject()
                            .put("a", successors.options[0])
                            .put("b", successors.options[1])
                            .put("c", successors.options[2])
                            .put("d", successors.options[3])
                    )
                    .put("answer", "c")
                    .put("solution", successors.solution)
                    .put("examyear", successors.year.toString())
                    .put("subject", "english")
            )
        ).toString()
        val batch = AlocApiClient().parseAlocResponse(
            rawJson = payload,
            subjectSlug = "english",
            minYear = AlocSyllabusPolicy.BUNDLED_ENGLISH_MIN_YEAR
        )
        assertTrue(batch.questions.isEmpty())
        assertEquals(1, batch.filteredOutCount)

        // Stored-row path: ineligible for students, deleted by cleanup with its mistake.
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = UserPreferencesRepository(context)
            val repo = buildRepo(db, prefs)
            val storedSuccessors = q(
                id = "aloc_english_${successors.id}",
                year = successors.year.toString(),
                section = AlocSyllabusPolicy.normalizeText(successors.section),
                stem = AlocSyllabusPolicy.normalizeText(successors.question),
                optionA = AlocSyllabusPolicy.normalizeText(successors.options[0]),
                optionB = AlocSyllabusPolicy.normalizeText(successors.options[1]),
                optionC = AlocSyllabusPolicy.normalizeText(successors.options[2]),
                optionD = AlocSyllabusPolicy.normalizeText(successors.options[3]),
                correctOption = "c"
            )
            val validRow = q(id = "cleanup_valid_neighbour")
            assertFalse(storedSuccessors.isEligibleForStudents())
            assertTrue(validRow.isEligibleForStudents())

            db.questionDao().upsertAll(listOf(storedSuccessors, validRow))
            db.mistakeDao().upsertMistake(mistake(storedSuccessors))
            assertEquals(1, repo.cleanupOutdatedAlocQuestions(referenceYear = 2027))
            assertNull(db.questionDao().getQuestionById(storedSuccessors.id))
            assertNull(db.mistakeDao().getMistakeById(storedSuccessors.id))
            assertNotNull(db.questionDao().getQuestionById(validRow.id))
        } finally {
            db.close()
        }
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
                "cleanup-v2|${AlocSyllabusPolicy.currentYear()}|pack-v1"
            )

            val staleBlankStem = q(id = "stale_blank_stem", stem = "<p></p>")
            db.questionDao().upsertAll(listOf(staleBlankStem))
            repo.ensureStarterQuestionsSeeded()
            assertTrue(
                db.questionDao().getAllAlocQuestions().none { it.id == staleBlankStem.id }
            )
            assertEquals(
                "cleanup-v3|${AlocSyllabusPolicy.currentYear()}|pack-v1",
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
                "cleanup-v3|${AlocSyllabusPolicy.currentYear()}|test-pack"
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
