package com.example.data.ai

import com.example.data.local.QuestionEntity
import com.example.data.model.JambSubject
import com.example.data.model.JambTopicTaxonomy
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs

/**
 * Chat quiz cards: pure data model, request parser, bank mapping, AI JSON validation
 * and scoring helpers for the interactive quiz questions inside the AI Study Coach.
 *
 * Nothing in this file touches the database: quiz rounds are chat-only and never write
 * streaks, mistakes, exam history or performance stats.
 */

internal val QUIZ_OPTION_LETTERS = listOf("a", "b", "c", "d")

/** Tokens the screen sends back through the existing suggestion channel for card actions. */
internal const val COACH_QUIZ_NEXT_PREFIX = "__coach_quiz_next__:"
internal const val COACH_QUIZ_EXPLAIN_PREFIX = "__coach_quiz_explain__:"
internal const val COACH_QUIZ_SELECT_PREFIX = "__coach_quiz_select__:"

internal const val QUIZ_LOADING_TEXT = "Finding a question…"
internal const val QUIZ_GENERIC_STUDENT_TEXT = "Quiz me"
internal const val QUIZ_NEXT_STUDENT_TEXT = "Next question"
internal const val QUIZ_EXPLAIN_STUDENT_TEXT = "Explain more about this question"

/** Plain failure when neither the bank nor live AI can supply a question. */
internal const val QUIZ_NO_MATCH_AND_AI_FAILED_MESSAGE =
    "I couldn't find a past question for that topic, and I couldn't create one right now. Check your connection, then tap Retry."

/** Honest message when the student has not configured a live AI key and the bank had no match. */
internal const val QUIZ_AI_NOT_CONFIGURED_MESSAGE =
    "Live AI isn't set up yet, so I can't create a new question for that topic. Add an API key in Settings, or try a topic from your past questions."

/** Plain failure when live AI replied but no valid question could be read from it. */
internal const val QUIZ_AI_GENERATION_FAILED_MESSAGE =
    "I couldn't create a new quiz question right now. Check your connection, then tap Retry."

/** Subject slugs accepted from AI output; mirrors the subjects the app knows about. */
internal val QUIZ_AI_SUBJECT_SLUGS = listOf(
    "biology", "chemistry", "crk", "english", "government", "literature", "mathematics", "physics"
)

internal const val QUIZ_ID_MAX = 96
internal const val QUIZ_QUESTION_MAX = 1200
internal const val QUIZ_OPTION_MAX = 400
internal const val QUIZ_EXPLANATION_MAX = 2000
internal const val QUIZ_TOPIC_MAX = 80
internal const val QUIZ_LABEL_MAX = 80
private const val QUIZ_REQUEST_MAX_CHARS = 90

/** One ready-to-render quiz question attached to a coach message. */
data class CoachQuizQuestion(
    val id: String,
    val questionText: String,
    val options: List<String>,
    val correctOption: String,
    val explanation: String,
    val subjectSlug: String?,
    val subjectLabel: String,
    val topic: String,
    val sourceLabel: String,
    val bankQuestionId: String? = null,
    val isAiGenerated: Boolean = false
) {
    fun optionText(letter: String): String {
        val index = quizOptionIndex(letter) ?: return ""
        return options.getOrElse(index) { "" }
    }

    fun isCorrect(letter: String): Boolean =
        letter.trim().lowercase(Locale.US) == correctOption.trim().lowercase(Locale.US)

    /** Strict shape check used for persisted and AI-generated questions. */
    val isValid: Boolean
        get() = id.isNotBlank() &&
            questionText.isNotBlank() &&
            options.size == 4 &&
            options.all { it.isNotBlank() } &&
            options.map { it.trim().lowercase(Locale.US) }.distinct().size == 4 &&
            correctOption.trim().lowercase(Locale.US) in QUIZ_OPTION_LETTERS &&
            explanation.isNotBlank()

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id.trim().take(QUIZ_ID_MAX))
        put("questionText", questionText.trim().take(QUIZ_QUESTION_MAX))
        put("options", JSONArray(options.take(4).map { it.trim().take(QUIZ_OPTION_MAX) }))
        put("correctOption", correctOption.trim().lowercase(Locale.US))
        put("explanation", explanation.trim().take(QUIZ_EXPLANATION_MAX))
        put("subjectSlug", subjectSlug.orEmpty().trim().take(32))
        put("subjectLabel", subjectLabel.trim().take(QUIZ_LABEL_MAX))
        put("topic", topic.trim().take(QUIZ_TOPIC_MAX))
        put("sourceLabel", sourceLabel.trim().take(QUIZ_LABEL_MAX))
        put("bankQuestionId", bankQuestionId.orEmpty().trim().take(120))
        put("isAiGenerated", isAiGenerated)
    }

    companion object {
        /** Corrupt or invalid stored quiz objects return null so the caller can degrade safely. */
        fun fromJson(obj: JSONObject?): CoachQuizQuestion? {
            if (obj == null) return null
            return try {
                val optionsArray = obj.optJSONArray("options") ?: return null
                if (optionsArray.length() != 4) return null
                val options = (0 until 4).map {
                    optionsArray.optString(it).trim().take(QUIZ_OPTION_MAX)
                }
                val correct = obj.optString("correctOption").trim().lowercase(Locale.US)
                val slug = obj.optString("subjectSlug").trim().lowercase(Locale.US)
                    .takeIf { it.isNotEmpty() }?.take(32)
                val parsed = CoachQuizQuestion(
                    id = obj.optString("id").trim().take(QUIZ_ID_MAX),
                    questionText = obj.optString("questionText").trim().take(QUIZ_QUESTION_MAX),
                    options = options,
                    correctOption = correct,
                    explanation = obj.optString("explanation").trim().take(QUIZ_EXPLANATION_MAX),
                    subjectSlug = slug,
                    subjectLabel = obj.optString("subjectLabel").trim().take(QUIZ_LABEL_MAX),
                    topic = obj.optString("topic").trim().take(QUIZ_TOPIC_MAX),
                    sourceLabel = obj.optString("sourceLabel").trim().take(QUIZ_LABEL_MAX),
                    bankQuestionId = obj.optString("bankQuestionId").trim().takeIf { it.isNotEmpty() }?.take(120),
                    isAiGenerated = obj.optBoolean("isAiGenerated", false)
                )
                if (!parsed.isValid) return null
                parsed.copy(
                    subjectLabel = parsed.subjectLabel.ifBlank { subjectDisplayLabel(parsed.subjectSlug) },
                    topic = parsed.topic.ifBlank { JambTopicTaxonomy.GENERAL_TOPIC },
                    sourceLabel = parsed.sourceLabel.ifBlank {
                        if (parsed.isAiGenerated) "AI-generated · ${parsed.subjectLabel}" else "From past questions · ${parsed.subjectLabel}"
                    }
                )
            } catch (e: Exception) {
                null
            }
        }
    }
}

internal fun quizOptionIndex(letter: String): Int? {
    val clean = letter.trim().lowercase(Locale.US)
    if (clean.length != 1) return null
    val index = clean[0] - 'a'
    return if (index in 0..3) index else null
}

// ---- Trigger parsing -------------------------------------------------------

enum class CoachQuizRequestKind { NEW_QUIZ, NEXT_QUESTION }

data class CoachQuizRequest(
    val kind: CoachQuizRequestKind,
    val topic: String? = null,
    /** Explicitly chosen subject slug (from quiz mode typing a subject name). */
    val subjectSlug: String? = null
)

/** Card actions travel through the existing suggestion callback as reserved tokens. */
sealed interface CoachQuizControlCommand {
    /** [roundId] is blank when the student typed "next question" instead of tapping a card. */
    data class Next(val roundId: String) : CoachQuizControlCommand
    data class Explain(val messageId: Long) : CoachQuizControlCommand
    data class Select(val messageId: Long, val option: String) : CoachQuizControlCommand
}

internal fun parseQuizControlCommand(text: String): CoachQuizControlCommand? {
    val trimmed = text.trim()
    return when {
        trimmed.startsWith(COACH_QUIZ_EXPLAIN_PREFIX) ->
            trimmed.removePrefix(COACH_QUIZ_EXPLAIN_PREFIX).trim().toLongOrNull()
                ?.let { CoachQuizControlCommand.Explain(it) }

        trimmed.startsWith(COACH_QUIZ_NEXT_PREFIX) ->
            CoachQuizControlCommand.Next(trimmed.removePrefix(COACH_QUIZ_NEXT_PREFIX).trim())

        trimmed.startsWith(COACH_QUIZ_SELECT_PREFIX) -> {
            val payload = trimmed.removePrefix(COACH_QUIZ_SELECT_PREFIX).trim()
            val separator = payload.lastIndexOf(':')
            if (separator <= 0) return null
            val id = payload.substring(0, separator).trim().toLongOrNull() ?: return null
            val option = payload.substring(separator + 1).trim().lowercase(Locale.US)
            if (option !in QUIZ_OPTION_LETTERS) return null
            CoachQuizControlCommand.Select(id, option)
        }

        else -> null
    }
}

private val QUIZ_LEAD_IN_REGEX =
    Regex("^(?:please\\s+|can\\s+you\\s+|could\\s+you\\s+|would\\s+you\\s+|kindly\\s+)", RegexOption.IGNORE_CASE)
private val QUIZ_TRAILING_PLEASE_REGEX = Regex("\\s+(?:please|now)$", RegexOption.IGNORE_CASE)

private val QUIZ_NEXT_PATTERNS = listOf(
    Regex("^(?:next|another)\\s+(?:question|one)$"),
    Regex("^(?:next|another)\\s+question\\s+please$"),
    Regex("^(?:give|ask|send)\\s+me\\s+(?:another|one\\s+more|a\\s+new)\\s+question$"),
    Regex("^(?:give|ask|send)\\s+me\\s+another$"),
    Regex("^one\\s+more\\s+question$")
)

private val QUIZ_TOPIC_PATTERNS = listOf(
    Regex("^(?:quiz|test)\\s+me\\s+(?:on|about|in|for|from|regarding)(?:\\s+(.+))?$", RegexOption.IGNORE_CASE),
    Regex("^(?:ask\\s+me|give\\s+me)\\s+(?:a\\s+)?question\\s+(?:on|about|in|for|from|regarding)(?:\\s+(.+))?$", RegexOption.IGNORE_CASE)
)

private val QUIZ_GENERIC_PATTERNS = listOf(
    Regex("^quiz\\s+me$"),
    Regex("^quiz\\s+me\\s+now$"),
    Regex("^test\\s+me$"),
    Regex("^start(?:\\s+(?:a|the|my))?\\s+quiz$"),
    Regex("^ask\\s+me\\s+a\\s+question$"),
    Regex("^give\\s+me\\s+a\\s+question$"),
    Regex("^give\\s+me\\s+a\\s+quiz$")
)

/**
 * Recognises natural quiz requests while leaving ordinary study questions ("explain
 * photosynthesis", "what is a mole?") untouched. Returns null for anything that is not
 * clearly a quiz command.
 */
fun parseCoachQuizRequest(text: String): CoachQuizRequest? {
    val prepared = prepareQuizInput(text) ?: return null
    val original = prepared.first
    val normalized = prepared.second
    if (normalized.length > QUIZ_REQUEST_MAX_CHARS) return null

    if (QUIZ_NEXT_PATTERNS.any { it.matches(normalized) }) {
        return CoachQuizRequest(CoachQuizRequestKind.NEXT_QUESTION)
    }

    // Topic patterns run on the original-case text so "Electrolysis" stays readable.
    QUIZ_TOPIC_PATTERNS.forEach { pattern ->
        val match = pattern.find(original)
        if (match != null) {
            val topic = cleanQuizTopic(match.groupValues.last())
            return if (topic == null) {
                CoachQuizRequest(CoachQuizRequestKind.NEW_QUIZ)
            } else {
                CoachQuizRequest(CoachQuizRequestKind.NEW_QUIZ, topic)
            }
        }
    }

    if (QUIZ_GENERIC_PATTERNS.any { it.matches(normalized) }) {
        return CoachQuizRequest(CoachQuizRequestKind.NEW_QUIZ)
    }
    return null
}

/** Returns the trimmed/punctuation-cleaned text (case preserved) and its lowercase twin. */
private fun prepareQuizInput(raw: String): Pair<String, String>? {
    var original = raw.trim().replace(Regex("\\s+"), " ")
    original = QUIZ_LEAD_IN_REGEX.replace(original, "")
    repeat(2) {
        while (original.isNotEmpty() && original.last() in charArrayOf('?', '!', '.', ',')) {
            original = original.dropLast(1).trimEnd()
        }
        original = QUIZ_TRAILING_PLEASE_REGEX.replace(original, "").trim()
    }
    if (original.isEmpty()) return null
    return original to original.lowercase(Locale.US)
}

private fun cleanQuizTopic(raw: String): String? {
    val cleaned = raw.trim().trim('?', '!', '.', ',', ':', ';', '"', '\'').trim()
    if (cleaned.isEmpty()) return null
    if (cleaned.all { !it.isLetterOrDigit() }) return null
    return cleaned.take(QUIZ_TOPIC_MAX)
}

// ---- Target resolution -----------------------------------------------------

data class CoachQuizTarget(
    val subjectSlug: String?,
    val subjectLabel: String,
    val topic: String
)

internal fun quizTargetFromQuestion(quiz: CoachQuizQuestion): CoachQuizTarget =
    CoachQuizTarget(subjectSlug = quiz.subjectSlug, subjectLabel = quiz.subjectLabel, topic = quiz.topic)

/**
 * Chooses what topic/subject a quiz request should be answered from. A subject-targeted
 * request quizzes that subject (preferring the student's weakest topic in it, else the
 * first syllabus topic). An explicit topic mentioning a subject name is treated the same
 * way; any other explicit topic searches across all subjects. A generic request prefers
 * the student's weakest topic and falls back to the first syllabus topic of their first
 * selected subject.
 */
internal fun resolveQuizTarget(
    request: CoachQuizRequest,
    context: StudentContext?
): CoachQuizTarget {
    val requestedSlug = request.subjectSlug
        ?.trim()
        ?.lowercase(Locale.US)
        ?.takeIf { it.isNotEmpty() }
        ?.takeIf { slug ->
            JambSubject.entries.any { it.slug == slug } || slug in QUIZ_AI_SUBJECT_SLUGS
        }
    if (requestedSlug != null) {
        return subjectQuizTarget(requestedSlug, context)
    }

    val explicitTopic = request.topic?.trim()?.takeIf { it.isNotEmpty() }
    if (explicitTopic != null) {
        val subjectFromTopic = subjectSlugFromTopicText(explicitTopic)
        if (subjectFromTopic != null) {
            return subjectQuizTarget(subjectFromTopic, context)
        }
        return CoachQuizTarget(
            subjectSlug = null,
            subjectLabel = "All subjects",
            topic = explicitTopic.take(QUIZ_TOPIC_MAX)
        )
    }

    val weakest = context?.weakestTopics?.firstOrNull()?.first?.trim().orEmpty()
    if (weakest.isNotEmpty()) {
        val parts = weakest.split("·", limit = 2).map { it.trim() }
        val subjectPart = if (parts.size == 2) parts[0] else ""
        val topicPart = if (parts.size == 2) parts[1] else weakest
        if (topicPart.isNotBlank()) {
            val slug = JambSubject.entries.firstOrNull { it.displayName.equals(subjectPart, ignoreCase = true) }?.slug
                ?: JambSubject.entries.firstOrNull { it.slug.equals(subjectPart, ignoreCase = true) }?.slug
            val label = slug?.let { subjectDisplayLabel(it) } ?: subjectPart.ifBlank { "All subjects" }
            return CoachQuizTarget(
                subjectSlug = slug,
                subjectLabel = label,
                topic = topicPart.take(QUIZ_TOPIC_MAX)
            )
        }
    }

    val selected = context?.subjects?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
    val defaultSlug = selected.firstOrNull() ?: JambSubject.DEFAULT_FOUR.first()
    val syllabus = JambTopicTaxonomy.topicsFor(defaultSlug)
    val defaultTopic = syllabus.firstOrNull { it != JambTopicTaxonomy.GENERAL_TOPIC }
        ?: JambTopicTaxonomy.GENERAL_TOPIC
    return CoachQuizTarget(
        subjectSlug = defaultSlug,
        subjectLabel = subjectDisplayLabel(defaultSlug),
        topic = defaultTopic
    )
}

private val QUIZ_SUBJECT_TOPIC_ALIASES = mapOf(
    "maths" to "mathematics",
    "math" to "mathematics",
    "english language" to "english",
    "use of english" to "english",
    "literature in english" to "literature",
    "christian religious knowledge" to "crk",
    "c.r.k" to "crk"
)

/** Maps a typed subject name/code ("Chemistry", "CRK", "maths") to its subject slug, else null. */
internal fun subjectSlugFromTopicText(raw: String?): String? {
    val cleaned = raw?.let { normalizeQuizSubjectText(it) } ?: return null
    if (cleaned.isEmpty()) return null
    JambSubject.entries.firstOrNull { subject ->
        cleaned == subject.slug ||
            cleaned == subject.displayName.lowercase(Locale.US) ||
            cleaned == subject.shortCode.lowercase(Locale.US)
    }?.let { return it.slug }
    return QUIZ_SUBJECT_TOPIC_ALIASES[cleaned]
}

private fun normalizeQuizSubjectText(raw: String): String =
    raw.trim().replace(Regex("\\s+"), " ").lowercase(Locale.US)

/** Builds a subject-targeted quiz: weakest matching topic in that subject, else syllabus first. */
private fun subjectQuizTarget(slug: String, context: StudentContext?): CoachQuizTarget {
    val known = JambSubject.entries.firstOrNull { it.slug == slug }
    val label = known?.displayName ?: subjectDisplayLabel(slug)
    val weakestTopic = context?.weakestTopics?.firstNotNullOfOrNull { entry ->
        val parts = entry.first.trim().split("·", limit = 2).map { it.trim() }
        val subjectPart = if (parts.size == 2) parts[0] else ""
        val topicPart = if (parts.size == 2) parts[1] else entry.first.trim()
        val matches = subjectPart.isNotEmpty() && (
            subjectPart.equals(slug, ignoreCase = true) ||
                subjectPart.equals(label, ignoreCase = true) ||
                (known != null && subjectPart.equals(known.displayName, ignoreCase = true)) ||
                (known != null && subjectPart.equals(known.shortCode, ignoreCase = true)) ||
                subjectDisplayLabel(subjectPart).equals(label, ignoreCase = true)
            )
        topicPart.takeIf { matches && it.isNotBlank() }
    }
    val topic = weakestTopic?.take(QUIZ_TOPIC_MAX)
        ?: JambTopicTaxonomy.topicsFor(slug)
            .firstOrNull { it.isNotBlank() && it != JambTopicTaxonomy.GENERAL_TOPIC }
        ?: JambTopicTaxonomy.GENERAL_TOPIC
    return CoachQuizTarget(
        subjectSlug = slug,
        subjectLabel = label,
        topic = topic
    )
}

// ---- Bank mapping ----------------------------------------------------------

internal fun subjectDisplayLabel(slug: String?): String {
    val norm = slug?.trim()?.lowercase(Locale.US).orEmpty()
    if (norm.isEmpty()) return "Mixed subjects"
    JambSubject.entries.firstOrNull { it.slug == norm }?.let { return it.displayName }
    return when (norm) {
        "crk" -> "CRK"
        "government" -> "Government"
        "literature" -> "Literature in English"
        else -> norm.replaceFirstChar { it.uppercase(Locale.US) }
    }
}

internal fun coachQuizBankSourceLabel(year: String, subjectLabel: String): String {
    val cleanYear = year.trim()
    return when {
        cleanYear.isEmpty() -> "From past questions · $subjectLabel"
        cleanYear.startsWith("JAMB", ignoreCase = true) -> "From $cleanYear · $subjectLabel"
        else -> "From JAMB $cleanYear · $subjectLabel"
    }
}

/**
 * Converts one past-question bank row into a chat quiz card, or null when it cannot be
 * used as a text-only multiple-choice card (missing options, bad answer key, no
 * explanation, or an image-dependent question).
 */
internal fun bankQuestionToCoachQuiz(question: QuestionEntity): CoachQuizQuestion? {
    if (!question.isEligibleForStudents()) return null
    if (!question.imageUrl.isNullOrBlank()) return null

    val stem = htmlToPlainText(question.questionHtml)
    if (stem.isBlank()) return null
    val explanation = htmlToPlainText(question.baseExplanation)
    if (explanation.isBlank()) return null
    val options = listOf(question.optionA, question.optionB, question.optionC, question.optionD)
        .map { htmlToPlainText(it) }
    if (options.any { it.isBlank() }) return null
    val correct = question.correctOption.trim().lowercase(Locale.US)
    if (correct !in QUIZ_OPTION_LETTERS) return null

    val slug = question.subject.trim().lowercase(Locale.US).takeIf { it.isNotEmpty() }
    val label = subjectDisplayLabel(slug)
    val topic = question.topic.trim().take(QUIZ_TOPIC_MAX).ifBlank { JambTopicTaxonomy.GENERAL_TOPIC }
    return CoachQuizQuestion(
        id = "bank_${question.id.take(QUIZ_ID_MAX - 5)}",
        questionText = stem.take(QUIZ_QUESTION_MAX),
        options = options.map { it.take(QUIZ_OPTION_MAX) },
        correctOption = correct,
        explanation = explanation.take(QUIZ_EXPLANATION_MAX),
        subjectSlug = slug,
        subjectLabel = label,
        topic = topic,
        sourceLabel = coachQuizBankSourceLabel(question.year, label),
        bankQuestionId = question.id,
        isAiGenerated = false
    )
}

/**
 * Picks the first usable text-only bank question whose id has not been asked in this
 * round yet. Deterministic (sorted by id) so tests are stable and "Next question" simply
 * walks on to the next unused row.
 */
internal fun pickBankQuizQuestion(
    candidates: List<QuestionEntity>,
    excludedBankIds: Set<String>
): CoachQuizQuestion? = candidates
    .asSequence()
    .filter { it.id !in excludedBankIds }
    .sortedBy { it.id }
    .mapNotNull { bankQuestionToCoachQuiz(it) }
    .firstOrNull()

// ---- AI JSON validation ----------------------------------------------------

internal fun parseCoachQuizQuestionJson(
    raw: String,
    fallbackSubjectHint: String?,
    fallbackTopic: String,
    nowMillis: Long = System.currentTimeMillis()
): CoachQuizQuestion? {
    val jsonText = extractQuizJsonObject(raw) ?: return null
    val obj = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null

    val question = htmlToPlainText(obj.optString("question"))
    if (question.isBlank()) return null
    val options = listOf("optionA", "optionB", "optionC", "optionD")
        .map { key -> htmlToPlainText(obj.optString(key)) }
    if (options.any { it.isBlank() }) return null
    if (options.map { it.lowercase(Locale.US) }.distinct().size != 4) return null
    val correct = obj.optString("correctOption").trim().lowercase(Locale.US)
    if (correct !in QUIZ_OPTION_LETTERS) return null
    val explanation = htmlToPlainText(obj.optString("explanation"))
    if (explanation.isBlank()) return null

    val rawSubject = obj.optString("subject").trim().lowercase(Locale.US)
    val hintedSubject = fallbackSubjectHint?.trim()?.lowercase(Locale.US).orEmpty()
    val subjectSlug = when {
        rawSubject in QUIZ_AI_SUBJECT_SLUGS -> rawSubject
        rawSubject.isNotEmpty() && JambSubject.entries.any { it.slug == rawSubject } -> rawSubject
        hintedSubject in QUIZ_AI_SUBJECT_SLUGS -> hintedSubject
        else -> null
    }
    val rawTopic = obj.optString("topic").trim()
    val topic = rawTopic.ifEmpty { fallbackTopic.trim().ifEmpty { JambTopicTaxonomy.GENERAL_TOPIC } }
    val label = subjectDisplayLabel(subjectSlug)
    val questionText = question.take(QUIZ_QUESTION_MAX)
    val quiz = CoachQuizQuestion(
        id = "ai_quiz_${nowMillis}_${abs(questionText.lowercase(Locale.US).hashCode())}",
        questionText = questionText,
        options = options.map { it.take(QUIZ_OPTION_MAX) },
        correctOption = correct,
        explanation = explanation.take(QUIZ_EXPLANATION_MAX),
        subjectSlug = subjectSlug,
        subjectLabel = label,
        topic = topic.take(QUIZ_TOPIC_MAX),
        sourceLabel = "AI-generated · $label",
        bankQuestionId = null,
        isAiGenerated = true
    )
    return quiz.takeIf { it.isValid }
}

private fun extractQuizJsonObject(raw: String): String? {
    var cleaned = raw.trim()
    if (cleaned.startsWith("```")) {
        cleaned = cleaned.removePrefix("```json").removePrefix("```JSON")
            .removePrefix("```").removeSuffix("```").trim()
    }
    val start = cleaned.indexOf('{')
    val end = cleaned.lastIndexOf('}')
    if (start < 0 || end <= start) return null
    return cleaned.substring(start, end + 1)
}

// ---- Scoring and explain prompt -------------------------------------------

/** Answer state of one chat message, enough to compute a round score. */
data class CoachQuizAnswer(
    val roundId: String?,
    val question: CoachQuizQuestion?,
    val selectedOption: String?
)

internal fun computeQuizRoundScore(
    roundId: String,
    answers: List<CoachQuizAnswer>
): Pair<Int, Int> {
    val answered = answers.filter {
        val picked = it.selectedOption?.trim()?.lowercase(Locale.US) ?: ""
        it.roundId == roundId &&
            it.question != null &&
            picked in QUIZ_OPTION_LETTERS
    }
    val correct = answered.count { entry ->
        val question = entry.question ?: return@count false
        question.isCorrect(entry.selectedOption.orEmpty())
    }
    return correct to answered.size
}

internal fun roundScoreLine(roundId: String?, answers: List<CoachQuizAnswer>): String? {
    if (roundId.isNullOrBlank()) return null
    val (correct, answered) = computeQuizRoundScore(roundId, answers)
    if (answered <= 0) return null
    return "Round score: $correct/$answered correct"
}

/** Builds the coach prompt sent when the student taps "Explain more" on a quiz card. */
internal fun buildQuizExplainPrompt(quiz: CoachQuizQuestion, selectedOption: String?): String {
    val correctLetter = quiz.correctOption.trim().lowercase(Locale.US)
    val picked = selectedOption?.trim()?.lowercase(Locale.US)?.takeIf { it in QUIZ_OPTION_LETTERS }
    return buildString {
        appendLine("Explain more about this quiz question so I understand it fully.")
        appendLine()
        appendLine("Question: ${quiz.questionText}")
        appendLine("Options:")
        QUIZ_OPTION_LETTERS.forEach { letter ->
            appendLine("${letter.uppercase(Locale.US)}) ${quiz.optionText(letter)}")
        }
        appendLine("Correct answer: ${correctLetter.uppercase(Locale.US)}) ${quiz.optionText(correctLetter)}")
        if (picked != null) {
            val verdict = if (quiz.isCorrect(picked)) "correct" else "incorrect"
            appendLine("Student picked: ${picked.uppercase(Locale.US)}) ${quiz.optionText(picked)} ($verdict)")
        } else {
            appendLine("Student picked: no answer yet")
        }
        appendLine("Explanation given: ${quiz.explanation}")
        appendLine()
        append("Give a clear step-by-step explanation, point out the trap JAMB sets on this kind of question, and keep it under 160 words.")
    }
}

// ---- HTML -> readable plain text ------------------------------------------

private val QUIZ_BR_REGEX = Regex("(?i)<br\\s*/?>")
private val QUIZ_PARA_BREAK_REGEX = Regex("(?i)</p>\\s*<p[^>]*>")
private val QUIZ_SCRIPT_BLOCK_REGEX = Regex("(?is)<(script|style)[^>]*>.*?</\\1>")
private val QUIZ_TAG_REGEX = Regex("<[^>]+>")
private val QUIZ_NUMERIC_ENTITY_REGEX = Regex("&#(x?)([0-9a-fA-F]+);")
private val QUIZ_SPACE_RUN_REGEX = Regex("[ \\t\\u00A0]+")
private val QUIZ_NEWLINE_RUN_REGEX = Regex("\\n{3,}")

private val QUIZ_SUPERSCRIPT_CHARS = mapOf(
    '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
    '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
    '+' to '⁺', '-' to '⁻', '−' to '⁻', '=' to '⁼', '(' to '⁽', ')' to '⁾',
    'n' to 'ⁿ', 'i' to 'ⁱ', 'x' to 'ˣ', 'a' to 'ᵃ', 'b' to 'ᵇ', 'c' to 'ᶜ',
    'd' to 'ᵈ', 'e' to 'ᵉ', 'f' to 'ᶠ', 'g' to 'ᵍ', 'h' to 'ʰ', 'j' to 'ʲ',
    'k' to 'ᵏ', 'l' to 'ˡ', 'm' to 'ᵐ', 'o' to 'ᵒ', 'p' to 'ᵖ', 'r' to 'ʳ',
    's' to 'ˢ', 't' to 'ᵗ', 'u' to 'ᵘ', 'v' to 'ᵛ', 'w' to 'ʷ', 'y' to 'ʸ', 'z' to 'ᶻ'
)

private val QUIZ_SUBSCRIPT_CHARS = mapOf(
    '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
    '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
    '+' to '₊', '-' to '₋', '−' to '₋', '=' to '₌', '(' to '₍', ')' to '₎',
    'a' to 'ₐ', 'e' to 'ₑ', 'h' to 'ₕ', 'i' to 'ᵢ', 'j' to 'ⱼ', 'k' to 'ₖ',
    'l' to 'ₗ', 'm' to 'ₘ', 'n' to 'ₙ', 'o' to 'ₒ', 'p' to 'ₚ', 'r' to 'ᵣ',
    's' to 'ₛ', 't' to 'ₜ', 'u' to 'ᵤ', 'v' to 'ᵥ', 'x' to 'ₓ'
)

/**
 * Converts bank/AI HTML snippets (sup, sub, bold, breaks, entities) into readable plain
 * text so raw tags never show inside a chat quiz card.
 */
internal fun htmlToPlainText(raw: String): String {
    if (raw.isBlank()) return ""
    var s = raw
        .replace(QUIZ_SCRIPT_BLOCK_REGEX, " ")
        .replace(QUIZ_BR_REGEX, "\n")
        .replace(QUIZ_PARA_BREAK_REGEX, "\n\n")
    s = convertScriptTags(s, "sup") { inner -> renderSuperscript(inner) }
    s = convertScriptTags(s, "sub") { inner -> renderSubscript(inner) }
    s = QUIZ_TAG_REGEX.replace(s, "")
    s = decodeQuizEntities(s)
    return s
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .lines()
        .joinToString("\n") { it.replace(QUIZ_SPACE_RUN_REGEX, " ").trim() }
        .replace(QUIZ_NEWLINE_RUN_REGEX, "\n\n")
        .trim()
}

private fun convertScriptTags(input: String, tag: String, render: (String) -> String): String {
    val regex = Regex("(?is)<$tag\\b[^>]*>(.*?)</$tag>")
    return regex.replace(input) { match ->
        val inner = decodeQuizEntities(QUIZ_TAG_REGEX.replace(match.groupValues[1], "")).trim()
        if (inner.isEmpty()) "" else render(inner)
    }
}

private fun renderSuperscript(inner: String): String {
    val mapped = buildString {
        for (ch in inner) {
            if (ch == ' ') continue
            val sup = QUIZ_SUPERSCRIPT_CHARS[ch] ?: return@buildString
            append(sup)
        }
    }
    if (mapped.isNotEmpty() && inner.none { it != ' ' && it !in QUIZ_SUPERSCRIPT_CHARS }) return mapped
    return if (inner.any { it.isWhitespace() }) "^($inner)" else "^$inner"
}

private fun renderSubscript(inner: String): String {
    val mapped = buildString {
        for (ch in inner) {
            if (ch == ' ') continue
            val sub = QUIZ_SUBSCRIPT_CHARS[ch] ?: return@buildString
            append(sub)
        }
    }
    if (mapped.isNotEmpty() && inner.none { it != ' ' && it !in QUIZ_SUBSCRIPT_CHARS }) return mapped
    return if (inner.any { it.isWhitespace() }) "_($inner)" else "_$inner"
}

private fun decodeQuizEntities(input: String): String {
    var out = input
        .replace("&nbsp;", " ")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&times;", "×")
        .replace("&divide;", "÷")
        .replace("&plusmn;", "±")
        .replace("&deg;", "°")
        .replace("&rarr;", "→")
        .replace("&larr;", "←")
        .replace("&minus;", "−")
        .replace("&sup2;", "²")
        .replace("&sup3;", "³")
        .replace("&frac12;", "½")
        .replace("&frac14;", "¼")
    out = QUIZ_NUMERIC_ENTITY_REGEX.replace(out) { match ->
        val hex = match.groupValues[1] == "x"
        val code = match.groupValues[2].toIntOrNull(if (hex) 16 else 10) ?: return@replace match.value
        if (code in 32..0x10FFFF) String(Character.toChars(code)) else " "
    }
    // Decode &amp; last so "&amp;lt;" does not become a tag-like "<".
    return out.replace("&amp;", "&")
}
