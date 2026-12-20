package com.example.data.ai

import com.example.data.local.QuestionEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.AiProviderConfig
import com.example.data.model.JambSubject
import com.example.data.model.QuestionSource
import com.example.data.remote.AlocSyllabusPolicy
import com.example.data.remote.MultiProviderAiService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

sealed interface AiStreamChunk {
    data class Partial(val text: String) : AiStreamChunk
    data class Complete(val fullText: String) : AiStreamChunk
}

data class TopicDrillResult(
    val subject: String,
    val topic: String,
    val questions: List<QuestionEntity>,
    val isSampleMode: Boolean
)

/** One message in the AI study-coach chat thread. */
data class CoachTurn(
    val fromStudent: Boolean,
    val text: String
)

/**
 * Unified AI boundary routing Explain-with-AI and Weak-Topic Drill generation
 * through the user's selected provider & API key in Settings (or Sample fallback if unconfigured).
 */
interface AiTutorRepository {
    val activeNoticeFlow: Flow<String>
    val isConfiguredFlow: Flow<Boolean>

    suspend fun teachTopic(subjectSlug: String, topic: String): Result<String>

    fun explainQuestionStream(
        question: QuestionEntity,
        studentPicked: String?,
        focus: String = "FULL"
    ): Flow<AiStreamChunk>

    suspend fun generateTopicDrill(
        subjectSlug: String,
        topic: String,
        count: Int = 10
    ): Result<TopicDrillResult>

    suspend fun testConnection(config: AiProviderConfig): Result<String>

    /**
     * Study-coach reply grounded in the student's own snapshot ([studentContext] is the
     * prompt block from [StudentContext.toPromptBlock]).
     */
    fun askCoach(
        question: String,
        studentContext: String,
        history: List<CoachTurn> = emptyList()
    ): Flow<AiStreamChunk>
}

class UnifiedAiTutorRepository(
    private val prefsRepo: UserPreferencesRepository,
    private val remoteService: MultiProviderAiService
) : AiTutorRepository {

    private val sampleFallback = SampleAiTutorRepository()

    override val isConfiguredFlow: Flow<Boolean> = prefsRepo.effectiveAiProviderConfig.map { it.isConfigured }

    override val activeNoticeFlow: Flow<String> = prefsRepo.effectiveAiProviderConfig.map { cfg ->
        if (cfg.isConfigured) {
            "Live AI Active: ${cfg.provider.displayName} (${cfg.effectiveModel})"
        } else {
            sampleFallback.statusNotice
        }
    }

    override suspend fun teachTopic(subjectSlug: String, topic: String): Result<String> {
        val config = prefsRepo.effectiveAiProviderConfig.first()
        if (!config.isConfigured) {
            return Result.failure(
                IllegalStateException("Add a Gemini API key in Settings to generate a deep-dive lesson. Offline study notes are available on the Learn tab.")
            )
        }
        return remoteService.teachTopic(config, subjectSlug, topic)
    }

    override fun explainQuestionStream(
        question: QuestionEntity,
        studentPicked: String?,
        focus: String
    ): Flow<AiStreamChunk> = flow {
        if (focus == "FULL" && !question.aiExplanation.isNullOrBlank()) {
            emit(AiStreamChunk.Complete(question.aiExplanation))
            return@flow
        }

        val cfg = prefsRepo.effectiveAiProviderConfig.first()
        if (!cfg.isConfigured) {
            sampleFallback.explainQuestionStream(question, studentPicked, focus).collect { emit(it) }
            return@flow
        }

        val result = remoteService.explainQuestion(cfg, question, studentPicked, focus)
        result.onSuccess { fullText ->
            val words = fullText.split(" ")
            val builder = StringBuilder()
            for (i in words.indices) {
                if (i > 0) builder.append(' ')
                builder.append(words[i])
                if (i % 8 == 0 || i == words.lastIndex) {
                    emit(AiStreamChunk.Partial(builder.toString()))
                    delay(18)
                }
            }
            emit(AiStreamChunk.Complete(fullText))
        }.onFailure { err ->
            throw err
        }
    }

    override suspend fun generateTopicDrill(
        subjectSlug: String,
        topic: String,
        count: Int
    ): Result<TopicDrillResult> {
        val cfg = prefsRepo.effectiveAiProviderConfig.first()
        if (!cfg.isConfigured) {
            return sampleFallback.generateTopicDrill(subjectSlug, topic, count)
        }

        val cleanTopic = topic.trim().ifEmpty { "Core Syllabus Review" }
        return remoteService.generateTopicDrill(cfg, subjectSlug, cleanTopic, count).map { questions ->
            TopicDrillResult(
                subject = subjectSlug,
                topic = cleanTopic,
                questions = questions,
                isSampleMode = false
            )
        }
    }

    override suspend fun testConnection(config: AiProviderConfig): Result<String> {
        return remoteService.testConnection(config)
    }

    override fun askCoach(
        question: String,
        studentContext: String,
        history: List<CoachTurn>
    ): Flow<AiStreamChunk> = flow {
        if (question.isBlank()) {
            emit(AiStreamChunk.Complete("Type a question for the coach first."))
            return@flow
        }
        val cfg = prefsRepo.effectiveAiProviderConfig.first()
        if (!cfg.isConfigured) {
            sampleFallback.coachStream(question, studentContext, history).collect { emit(it) }
            return@flow
        }

        val result = remoteService.coachAnswer(cfg, question, studentContext, history)
        result.onSuccess { fullText ->
            val words = fullText.split(" ")
            val builder = StringBuilder()
            for (i in words.indices) {
                if (i > 0) builder.append(' ')
                builder.append(words[i])
                if (i % 8 == 0 || i == words.lastIndex) {
                    emit(AiStreamChunk.Partial(builder.toString()))
                    delay(18)
                }
            }
            emit(AiStreamChunk.Complete(fullText))
        }.onFailure { err ->
            throw err
        }
    }
}

class SampleAiTutorRepository {
    val statusNotice: String =
        "Sample Tutor Mode — Add a Gemini, Groq, OpenRouter, or Custom API key in Settings for live AI responses."

    fun explainQuestionStream(
        question: QuestionEntity,
        studentPicked: String?,
        focus: String = "FULL"
    ): Flow<AiStreamChunk> = flow {
        val subjectName = JambSubject.fromSlug(question.subject).displayName
        val correctLetter = question.correctOption.uppercase()
        val correctText = question.optionText(question.correctOption)
        val pickedUpper = studentPicked?.uppercase()

        val wrongOptionNote = when {
            pickedUpper.isNullOrBlank() ->
                "• Your Selection: You skipped this question. In UTME CBT, eliminate clearly impossible choices first so you never leave marks blank."
            pickedUpper == correctLetter ->
                "• Your Selection ($pickedUpper): Spot on! You picked the right answer ($correctText)."
            else ->
                "• Why Option $pickedUpper (${question.optionText(studentPicked)}) is Wrong: It misses the core rule tested in $subjectName (${question.topic.ifBlank { "UTME syllabus" }}). Re-check the key condition or formula before locking your answer."
        }

        val coreBreakdown = if (question.baseExplanation.isNotBlank()) {
            question.baseExplanation
        } else {
            "Identify the core $subjectName principle in the stem, substitute known quantities or apply the grammar/syllabus rule carefully, and verify units or context against option $correctLetter."
        }

        val fullText = buildString {
            appendLine("[Sample AI Tutor Preview — Add an API key in Settings for Live AI]")
            appendLine()
            appendLine("1. Correct Answer: Option $correctLetter — $correctText")
            appendLine()
            appendLine("2. Step-by-Step Breakdown ($subjectName):")
            appendLine(coreBreakdown)
            appendLine()
            appendLine("3. Option Check:")
            appendLine(wrongOptionNote)
            appendLine()
            append("Tip: Save this concept to your quick revision notes and retry similar items in Topic AI.")
        }

        val words = fullText.split(" ")
        val builder = StringBuilder()
        for (i in words.indices) {
            if (i > 0) builder.append(' ')
            builder.append(words[i])
            if (i % 6 == 0 || i == words.lastIndex) {
                emit(AiStreamChunk.Partial(builder.toString()))
                delay(30)
            }
        }
        emit(AiStreamChunk.Complete(fullText))
    }

    /**
     * Offline coach reply used until the student adds an API key. It reads the same
     * snapshot block the live model gets so the advice is still grounded in real data.
     */
    fun coachStream(
        question: String,
        studentContext: String,
        history: List<CoachTurn>
    ): Flow<AiStreamChunk> = flow {
        val lines = studentContext.lines()
        fun find(prefix: String): String =
            lines.firstOrNull { it.contains(prefix, ignoreCase = true) }
                ?.substringAfter(prefix)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: "nothing recorded yet"

        val weakTopics = find("Top weak topics:")
        val mistakes = find("Unmastered mistakes:")
        val exams = find("Recent exams:")
        val accuracy = find("Average accuracy:")

        val fullText = buildString {
            appendLine("[Sample Coach — add an API key in Settings for live, personalised replies]")
            appendLine()
            appendLine("Your device data right now:")
            appendLine("• Weakest topics: $weakTopics")
            appendLine("• Unmastered mistakes: $mistakes")
            appendLine("• Recent exams: $exams")
            appendLine("• Accuracy: $accuracy")
            appendLine()
            appendLine("Do this next (about 25 minutes):")
            appendLine("1. Open Mistake Bank and redo your top weak topic until you get 3 in a row right.")
            appendLine("2. Do one 10-question timed drill on that topic in Topic AI.")
            appendLine("3. Log the one rule you keep forgetting in your notes, then move on.")
            appendLine()
            append("You asked: \"${question.trim().take(120)}\" — with a live key I can answer that in full detail.")
        }

        val words = fullText.split(" ")
        val builder = StringBuilder()
        for (i in words.indices) {
            if (i > 0) builder.append(' ')
            builder.append(words[i])
            if (i % 6 == 0 || i == words.lastIndex) {
                emit(AiStreamChunk.Partial(builder.toString()))
                delay(24)
            }
        }
        emit(AiStreamChunk.Complete(fullText))
    }

    suspend fun generateTopicDrill(
        subjectSlug: String,
        topic: String,
        count: Int
    ): Result<TopicDrillResult> {
        delay(550)
        val cleanTopic = topic.trim().ifEmpty { "Core Syllabus Review" }
        val subject = JambSubject.fromSlug(subjectSlug)
        val now = System.currentTimeMillis()
        val safeTopicKey = cleanTopic.lowercase().replace(Regex("[^a-z0-9]+"), "_").take(24)

        val templates = buildSampleQuestionsForTopic(subject, cleanTopic, count, now, safeTopicKey)
        return Result.success(
            TopicDrillResult(
                subject = subject.slug,
                topic = cleanTopic,
                questions = templates,
                isSampleMode = true
            )
        )
    }

    private fun buildSampleQuestionsForTopic(
        subject: JambSubject,
        topic: String,
        count: Int,
        timestamp: Long,
        topicKey: String
    ): List<QuestionEntity> {
        val bank = when {
            subject == JambSubject.ENGLISH && AlocSyllabusPolicy.isLekkiHeadmasterTopic(topic) -> listOf(
                Triple(
                    "Who is the author of the JAMB Use of English novel <i>The Lekki Headmaster</i>?",
                    listOf("Khadija Abubakar Jalli", "Kabir Alabi Garba", "Bolaji Abdullahi", "Sarah Ladipo Manyika"),
                    "b"
                ),
                Triple(
                    "What is the real name of the protagonist affectionately called 'The Lekki Headmaster'?",
                    listOf("Mr. Oyelana", "Mr. Adewale Adebepo", "Mr. Audu", "Chief Didi Ogba"),
                    "b"
                ),
                Triple(
                    "At which institution does Bepo spend roughly 24 years shaping young minds as principal?",
                    listOf("Forcados High School", "Stardom Schools, Lekki", "Lafiya Model College", "Victoria Island Academy"),
                    "b"
                ),
                Triple(
                    "Why does Bepo's wife, Seri, persistently urge him to relocate to the United Kingdom?",
                    listOf(
                        "She and their daughters already live in the UK and she wants the family reunited with better foreign income",
                        "She wants him to retire permanently from teaching",
                        "He lost his administrative post at Stardom Schools",
                        "Stardom Schools transferred its campus to London"
                    ),
                    "a"
                ),
                Triple(
                    "Which major contemporary Nigerian theme drives the central conflict in <i>The Lekki Headmaster</i>?",
                    listOf(
                        "Royal succession disputes in rural villages",
                        "The 'Japa' emigration wave versus patriotism and commitment to nation-building",
                        "Pre-colonial trade rivalries along the Niger",
                        "Campus cultism and examination malpractice"
                    ),
                    "b"
                ),
                Triple(
                    "Who serves as the pragmatic Managing Director of Stardom Schools alongside Bepo?",
                    listOf("Mrs. Ibidun Gloss", "Mrs. Ignatius", "Ummi Bello", "Vanessa Richardson"),
                    "a"
                ),
                Triple(
                    "What subject does Mr. Audu—the colleague who humorously idolizes migrating abroad—teach at Stardom Schools?",
                    listOf("Physics", "Fine Arts", "Government", "Chemistry"),
                    "b"
                ),
                Triple(
                    "What decisive moment causes Bepo to abandon his planned flight to London at the climax of the novel?",
                    listOf(
                        "A storm cancels all international departures",
                        "A disturbing nightmare depicting life abroad as a 'New Slavery' awakens his sense of purpose",
                        "His passport expires at the airport counter",
                        "His daughters ask him not to visit them"
                    ),
                    "b"
                ),
                Triple(
                    "In staffroom debates with Mr. Oyelana and Mr. Fafore, how does Bepo primarily view the teaching profession?",
                    listOf(
                        "As a temporary stepping stone before visa approval",
                        "As a sacred calling vital to national development despite economic challenges",
                        "As purely a commercial venture with no moral duty",
                        "As an occupation unsuitable for experienced leaders"
                    ),
                    "b"
                ),
                Triple(
                    "Which leadership quality earns Mr. Adewale Adebepo deep respect among parents, teachers, and students?",
                    listOf(
                        "Harsh authoritarian punishment",
                        "Empathy, integrity, resilience, and balanced conflict resolution",
                        "Indifference toward staffroom debates",
                        "Favouritism toward wealthy parents"
                    ),
                    "b"
                )
            )
            subject == JambSubject.ENGLISH -> listOf(
                Triple(
                    "In a UTME sentence testing <b>$topic</b>: 'Each of the candidates _____ expected to bring a valid slip.'",
                    listOf("are", "is", "were", "have been"),
                    "b"
                ),
                Triple(
                    "Which sentence demonstrates accurate grammatical usage under <b>$topic</b>?",
                    listOf(
                        "Neither Ada nor her friends was late.",
                        "The committee has submitted its report.",
                        "Everyone have received their timetable.",
                        "Bread and butter are my favorite breakfast."
                    ),
                    "b"
                )
            )
            subject == JambSubject.PHYSICS -> listOf(
                Triple(
                    "[Sample Drill — $topic] A body accelerates uniformly from rest at 4 m/s<sup>2</sup> for 5 s. What distance does it cover?",
                    listOf("20 m", "40 m", "50 m", "100 m"),
                    "c"
                ),
                Triple(
                    "[Sample Drill — $topic] Which physical quantity is a vector quantity?",
                    listOf("Electric potential", "Work done", "Momentum", "Temperature"),
                    "c"
                )
            )
            subject == JambSubject.CHEMISTRY -> listOf(
                Triple(
                    "[Sample Drill — $topic] Which homologous series has the general molecular formula C<sub>n</sub>H<sub>2n+2</sub>?",
                    listOf("Alkanes", "Alkenes", "Alkynes", "Alkanols"),
                    "a"
                ),
                Triple(
                    "[Sample Drill — $topic] What happens at the cathode during electrolysis?",
                    listOf("Oxidation occurs", "Reduction occurs", "Anions lose electrons", "Catalyst decomposes"),
                    "b"
                )
            )
            subject == JambSubject.MATHEMATICS -> listOf(
                Triple(
                    "[Sample Drill — $topic] Solve for x if 3x − 7 = 2x + 5.",
                    listOf("2", "10", "12", "−12"),
                    "c"
                ),
                Triple(
                    "[Sample Drill — $topic] If f(x) = x<sup>2</sup> + 4x, find f'(x) at x = 3.",
                    listOf("6", "10", "12", "21"),
                    "b"
                )
            )
            else -> listOf(
                Triple(
                    "[Sample Drill — $topic] Which approach best aligns with JAMB UTME syllabus expectations for ${subject.displayName}?",
                    listOf(
                        "Memorizing unrelated dates without context",
                        "Applying core definitions and past-question principles to scenarios",
                        "Skipping stem keywords during timed drills",
                        "Ignoring negative or exception markers in questions"
                    ),
                    "b"
                ),
                Triple(
                    "[Sample Drill — $topic] When reviewing ${subject.displayName} questions under UTME conditions, what should you check first?",
                    listOf(
                        "Key qualifying words such as 'EXCEPT', 'NOT', or units",
                        "Option D exclusively",
                        "Questions from unrelated subjects",
                        "Unverified rumors outside the syllabus"
                    ),
                    "a"
                )
            )
        }

        val isLekkiNovel = subject == JambSubject.ENGLISH && AlocSyllabusPolicy.isLekkiHeadmasterTopic(topic)
        return (0 until count).map { idx ->
            val template = bank[idx % bank.size]
            val qNum = idx + 1
            val explanationText = if (isLekkiNovel) {
                "[The Lekki Headmaster Study Note] Option ${template.third.uppercase()} (${template.second[template.third[0] - 'a']}) aligns with Kabir Alabi Garba's JAMB Use of English novel 'The Lekki Headmaster', set at Stardom Schools, Lekki, following Principal Adewale Adebepo (Bepo)."
            } else {
                "[Sample Tutor Explanation for $topic] Apply the core ${subject.displayName} rule on '$topic' to confirm option ${template.third.uppercase()}. Add an API key in Settings for dynamically generated questions."
            }
            QuestionEntity(
                id = "ai_${subject.slug}_${topicKey}_${timestamp}_$qNum",
                subject = subject.slug,
                year = if (isLekkiNovel) "JAMB Novel" else "Sample AI",
                source = QuestionSource.AI_DRILL.name,
                topic = topic,
                section = if (isLekkiNovel) {
                    "Current JAMB English Novel • The Lekki Headmaster"
                } else {
                    "Sample Drill ($topic) • Add API key in Settings for Live AI"
                },
                questionHtml = "Q$qNum. ${template.first}",
                optionA = template.second[0],
                optionB = template.second[1],
                optionC = template.second[2],
                optionD = template.second[3],
                correctOption = template.third,
                baseExplanation = explanationText,
                createdAt = timestamp - idx
            )
        }
    }
}
