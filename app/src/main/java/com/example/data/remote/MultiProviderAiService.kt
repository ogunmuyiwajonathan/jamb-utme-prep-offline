package com.example.data.remote

import com.example.data.ai.COACH_HISTORY_TURN_CHARS
import com.example.data.ai.CoachQuizQuestion
import com.example.data.ai.QUIZ_AI_GENERATION_FAILED_MESSAGE
import com.example.data.ai.QUIZ_AI_SUBJECT_SLUGS
import com.example.data.ai.buildBoundedCoachHistory
import com.example.data.ai.parseCoachQuizQuestionJson
import com.example.data.local.QuestionEntity
import com.example.data.model.AiProvider
import com.example.data.model.AiProviderConfig
import com.example.data.model.JambSubject
import com.example.data.model.QuestionSource
import kotlinx.coroutines.CancellationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url
import java.util.concurrent.TimeUnit

interface MultiProviderRestApi {
    @POST("v1beta/models/{model}:generateContent")
    suspend fun callGeminiGenerateContent(
        @Path("model") model: String,
        @Query("key") apiKey: String,
        @Body body: RequestBody
    ): Response<ResponseBody>

    @POST
    suspend fun callOpenAiChatCompletions(
        @Url fullUrl: String,
        @Header("Authorization") authorization: String,
        @Header("HTTP-Referer") referer: String? = null,
        @Header("X-Title") appTitle: String? = null,
        @Body body: RequestBody
    ): Response<ResponseBody>
}

private const val GEMINI_OVERLOAD_FALLBACK_MODEL = "gemma-3-27b-it"
private const val GEMINI_TEXT_FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val OPENROUTER_TEXT_FALLBACK_MODEL = "openrouter/free"

/** Upper bound on text request attempts per generation call (including the primary). */
internal const val MAX_AI_TEXT_ATTEMPTS = 4

/** One ordered request candidate tried by `MultiProviderAiService.generateText`. */
internal data class AiTextAttempt(
    val provider: AiProvider,
    val model: String,
    val apiKey: String,
    val baseUrl: String,
    /** Lighter model retry on the same key; only tried after an overload/quota/network failure. */
    val sameProviderModelFallback: Boolean = false
)

/** Coarse failure categories so the UI never has to read raw provider errors. */
internal enum class AiFailureKind { AUTH, RATE_LIMITED, SERVER, NETWORK, EMPTY, REQUEST, UNKNOWN }

internal sealed interface AiAttemptOutcome<out R> {
    data class Success<R>(val value: R) : AiAttemptOutcome<R>
    data class Failure(
        val kind: AiFailureKind,
        val retryable: Boolean,
        /** Sanitized technical note for logs only (never shown to students). */
        val detail: String = ""
    ) : AiAttemptOutcome<Nothing>
}

/** Maps an HTTP status from a provider to a coarse failure category. */
internal fun aiFailureKindForHttpCode(code: Int): AiFailureKind = when (code) {
    401, 403 -> AiFailureKind.AUTH
    408, 429 -> AiFailureKind.RATE_LIMITED
    in 500..599 -> AiFailureKind.SERVER
    in 400..499 -> AiFailureKind.REQUEST
    else -> AiFailureKind.UNKNOWN
}

/**
 * Plain-language sentence for the final failed attempt. Students see this in the
 * Coach, Explain-with-AI and Settings "Test connection" results, so it must never
 * contain a base URL, HTTP status code, API key or raw provider body.
 */
internal fun studentFacingAiFailureMessage(kind: AiFailureKind): String = when (kind) {
    AiFailureKind.AUTH ->
        "The AI key could not be used. Open Settings, check the API key, then try again."
    AiFailureKind.RATE_LIMITED ->
        "This AI has reached its limit and cannot help you again right now. Wait a minute, then tap Try Again."
    AiFailureKind.SERVER ->
        "The AI service is unavailable right now. Tap Try Again in a moment."
    AiFailureKind.NETWORK ->
        "I am offline. Check your internet connection, then tap Try Again."
    AiFailureKind.EMPTY ->
        "The AI service returned an empty reply. Try again, or switch models in Settings."
    AiFailureKind.REQUEST ->
        "The AI request was rejected. Check your AI model and settings, then try again."
    AiFailureKind.UNKNOWN ->
        "The AI service could not be reached. Check your internet connection, then try again."
}

/**
 * Builds the ordered, deduplicated, bounded candidate list for one live text request:
 * primary config as selected, the same-provider overload retry (Gemini `gemma-3-27b-it`
 * or OpenRouter `openrouter/free`), then the saved OpenRouter key. Vision keys are never
 * used for text-only requests so image quota/tokens are only spent on actual images.
 * Pure so unit tests can verify the plan offline.
 */
internal fun buildAiTextAttempts(
    config: AiProviderConfig,
    allowFallbacks: Boolean = true
): List<AiTextAttempt> {
    val out = ArrayList<AiTextAttempt>(MAX_AI_TEXT_ATTEMPTS)
    fun add(attempt: AiTextAttempt) {
        if (attempt.apiKey.isBlank() || out.size >= MAX_AI_TEXT_ATTEMPTS) return
        val duplicate = out.any {
            it.apiKey == attempt.apiKey &&
                it.model.equals(attempt.model, ignoreCase = true) &&
                it.baseUrl.equals(attempt.baseUrl, ignoreCase = true)
        }
        if (!duplicate) out.add(attempt)
    }

    val primaryKey = config.apiKey.trim()
    if (primaryKey.isNotEmpty()) {
        add(
            AiTextAttempt(
                provider = config.provider,
                model = config.effectiveModel,
                apiKey = primaryKey,
                baseUrl = config.effectiveBaseUrl
            )
        )
        if (allowFallbacks) {
            when (config.provider) {
                AiProvider.GEMINI_1, AiProvider.GEMINI_2 -> {
                    if (!config.effectiveModel.equals(GEMINI_OVERLOAD_FALLBACK_MODEL, ignoreCase = true)) {
                        add(
                            AiTextAttempt(
                                provider = config.provider,
                                model = GEMINI_OVERLOAD_FALLBACK_MODEL,
                                apiKey = primaryKey,
                                baseUrl = config.effectiveBaseUrl,
                                sameProviderModelFallback = true
                            )
                        )
                    }
                }
                AiProvider.OPENROUTER -> {
                    if (!config.effectiveModel.equals(OPENROUTER_TEXT_FALLBACK_MODEL, ignoreCase = true)) {
                        add(
                            AiTextAttempt(
                                provider = AiProvider.OPENROUTER,
                                model = OPENROUTER_TEXT_FALLBACK_MODEL,
                                apiKey = primaryKey,
                                baseUrl = AiProvider.OPENROUTER.defaultBaseUrl,
                                sameProviderModelFallback = true
                            )
                        )
                    }
                }
                else -> Unit
            }
        }
    }
    if (!allowFallbacks) return out

    // Cross-provider fallbacks from the other credentials already saved in Settings.
    val openRouterKey = config.openrouterApiKey.trim()
    if (openRouterKey.isNotEmpty()) {
        add(
            AiTextAttempt(
                provider = AiProvider.OPENROUTER,
                model = OPENROUTER_TEXT_FALLBACK_MODEL,
                apiKey = openRouterKey,
                baseUrl = AiProvider.OPENROUTER.defaultBaseUrl
            )
        )
    }
    return out
}

internal fun isRetryableAiHttpCode(code: Int): Boolean =
    code == 408 || code == 429 || code in 500..599

/**
 * Tries each candidate once, in order, stopping at the first non-blank success.
 * Bounded by [attempts] size (no sleeps/backoff loops); cancellation propagates.
 */
internal suspend fun <R> tryAiTextAttempts(
    attempts: List<AiTextAttempt>,
    call: suspend (AiTextAttempt) -> AiAttemptOutcome<R>
): Result<R> {
    var lastKind = AiFailureKind.NETWORK
    var lastRetryable = true
    for (attempt in attempts) {
        if (attempt.sameProviderModelFallback && !lastRetryable) continue
        val outcome = try {
            call(attempt)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Never surface exception text or the attempt's base URL/key to the student.
            val kind = if (e is java.net.UnknownHostException || e is java.io.IOException) {
                AiFailureKind.NETWORK
            } else {
                AiFailureKind.UNKNOWN
            }
            AiAttemptOutcome.Failure(kind = kind, retryable = true)
        }
        when (outcome) {
            is AiAttemptOutcome.Success -> return Result.success(outcome.value)
            is AiAttemptOutcome.Failure -> {
                lastKind = outcome.kind
                lastRetryable = outcome.retryable
            }
        }
    }
    return Result.failure(IllegalStateException(studentFacingAiFailureMessage(lastKind)))
}

class MultiProviderAiService(
    /** Resolves bundled/remote question diagrams into vision-ready inline images. */
    private val imageLoader: QuestionImageLoader? = null
) {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val okHttpClient: OkHttpClient by lazy {
        val logging = HttpLoggingInterceptor().apply {
            // Keep logging OFF: Gemini API keys travel in the ?key= query string, so
            // BASIC/HEADERS/BODY logging would write the key into logcat.
            level = HttpLoggingInterceptor.Level.NONE
        }
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .addInterceptor(logging)
            .build()
    }

    private val geminiApi: MultiProviderRestApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://generativelanguage.googleapis.com/")
            .client(okHttpClient)
            .build()
            .create(MultiProviderRestApi::class.java)
    }

    suspend fun testConnection(config: AiProviderConfig): Result<String> {
        val key = config.apiKey.trim()
        if (key.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter an API key first."))
        }
        val start = System.currentTimeMillis()
        // Tests ONLY the selected config: no model/provider fallbacks, so a bad key
        // in Settings is never masked by another saved credential.
        val res = generateText(
            config = config,
            prompt = "Reply with exactly: OK",
            expectJson = false,
            allowFallbacks = false
        )
        return res.map { reply ->
            val elapsedMs = System.currentTimeMillis() - start
            val preview = reply.trim().take(40)
            "Verified ${config.provider.displayName} (${config.effectiveModel}) in ${elapsedMs}ms — \"$preview\""
        }
    }

    private fun extractImageUrlFromQuestion(question: QuestionEntity): String? {
        if (!question.imageUrl.isNullOrBlank()) return question.imageUrl.trim()
        val match = Regex("<img[^>]+src=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE).find(question.questionHtml)
        return match?.groupValues?.get(1)?.trim()
    }

    suspend fun explainQuestion(
        config: AiProviderConfig,
        question: QuestionEntity,
        studentPicked: String?,
        focus: String = "FULL"
    ): Result<String> {
        val subjectName = JambSubject.fromSlug(question.subject).displayName
        val pickedLabel = studentPicked?.takeIf { it.isNotBlank() }?.uppercase() ?: "None (Skipped)"
        val focusInstruction = when (focus.uppercase()) {
            "WRONG_OPTION" ->
                "FOCUS: Pinpoint exactly why the student's option $pickedLabel is wrong — name the trap, wrong formula or misread keyword, then show the correction."
            "STEP_BY_STEP" ->
                "FOCUS: Give a numbered step-by-step JAMB-style solution from the given data to option ${question.correctOption.uppercase()}, including formulas and substitutions."
            "SIMILAR" ->
                "FOCUS: First solve this question briefly, then create ONE new JAMB-standard multiple-choice question on the exact same concept with different numbers, and give its answer and explanation."
            else -> ""
        }
        val prompt = """
            You are an experienced Nigerian JAMB UTME tutor for $subjectName.
            Give a direct, clear JAMB exam explanation in under 150 words.
            Voice: warm, witty teacher. Teach clearly first; one tiny playful tease about the
            mistake is fine, but never mock the student's appearance, family, identity or ability,
            and drop the teasing if the student sounds upset. Never insult or use profanity.
            $focusInstruction

            Question: ${question.questionHtml}
            Options:
            A) ${question.optionA}
            B) ${question.optionB}
            C) ${question.optionC}
            D) ${question.optionD}
            Correct Answer: ${question.correctOption.uppercase()}
            Student Picked: $pickedLabel

            Include:
            1. Why option ${question.correctOption.uppercase()} is right.
            2. Why student's pick ($pickedLabel) is wrong (or confirm if right).
            3. A short JAMB exam tip.

            Formatting: write maths with plain Unicode symbols and simple HTML sub/sup only
            (for example Δv = v₀t + ½at², sin θ, 10<sup>-3</sup>, H<sub>2</sub>O, x²).
            NEVER use LaTeX (no \\frac, \\Delta, \\sqrt, $...$) and no Markdown (**bold**).
        """.trimIndent()

        val detectedImageUrl = extractImageUrlFromQuestion(question)
        if (!detectedImageUrl.isNullOrBlank()) {
            val primaryVisionKey = config.geminiVisionApiKey.trim().ifEmpty { config.apiKey.trim() }
            val hasOpenRouter = config.openrouterApiKey.isNotBlank()
            if (primaryVisionKey.isEmpty() && !hasOpenRouter) {
                return Result.success("I'm sorry, but I cannot see the diagram for this question as the active AI configuration is a text-only model. Please configure a Gemini Vision API key in Settings to analyze diagrams.")
            }
            val loadedImage = resolveQuestionImage(detectedImageUrl)
            if (loadedImage != null) {
                if (hasOpenRouter) {
                    val openRouterResult = generateVisionExplanationOpenRouter(config, prompt, loadedImage.dataUrl())
                    if (openRouterResult.isSuccess || primaryVisionKey.isEmpty()) return openRouterResult
                    val geminiResult = generateGeminiVisionExplanation(config, prompt, loadedImage, primaryVisionKey)
                    return if (geminiResult.isSuccess) geminiResult else openRouterResult
                }
                return generateGeminiVisionExplanation(config, prompt, loadedImage, primaryVisionKey)
            }
            // The diagram could not be read on this device: explain from the question text
            // and say plainly that the diagram was not seen.
            return generateText(
                config = config,
                prompt = prompt + "\n\nImportant: the diagram image could not be opened on this device. " +
                    "Explain from the question text alone and briefly say you could not see the diagram.",
                expectJson = false
            ).map { answer ->
                "I couldn't load the diagram on this device, so this explanation is based on the question text only.\n\n$answer"
            }
        }

        return generateText(config = config, prompt = prompt, expectJson = false)
    }

    /**
     * Resolves a question's image reference (bundled asset path, data URL or http URL)
     * into base64 inline data. Returns null when the image cannot be read.
     */
    private suspend fun resolveQuestionImage(imageRef: String): QuestionImage? {
        val trimmed = imageRef.trim()
        val dataUrl = Regex("^data:(image/[A-Za-z0-9.+-]+);base64,(.+)$", RegexOption.DOT_MATCHES_ALL).find(trimmed)
        if (dataUrl != null) {
            return QuestionImage(
                base64 = dataUrl.groupValues[2].replace(Regex("\\s+"), ""),
                mimeType = dataUrl.groupValues[1]
            )
        }
        return imageLoader?.load(trimmed)
    }

    private fun visionFailure(error: Exception): Result<String> = Result.failure(
        IllegalStateException(
            studentFacingAiFailureMessage(
                if (error is java.io.IOException) AiFailureKind.NETWORK else AiFailureKind.UNKNOWN
            )
        )
    )

    private suspend fun generateGeminiVisionExplanation(
        config: AiProviderConfig,
        prompt: String,
        image: QuestionImage,
        primaryKey: String
    ): Result<String> {
        val visionModel = config.geminiVisionModel.trim().ifEmpty { "gemini-3.5-flash-lite" }

        val payload = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().apply {
                            put(JSONObject().put("text", prompt))
                            put(
                                JSONObject().put(
                                    "inlineData",
                                    JSONObject().apply {
                                        put("mimeType", image.mimeType)
                                        put("data", image.base64)
                                    }
                                )
                            )
                        }
                    )
                )
            )
        }

        try {
            var response = geminiApi.callGeminiGenerateContent(
                model = visionModel,
                apiKey = primaryKey,
                body = payload.toString().toRequestBody(jsonMediaType)
            )

            val fallbackKey = if (primaryKey == config.geminiVisionApiKey.trim()) config.apiKey.trim() else config.geminiVisionApiKey.trim()
            if ((!response.isSuccessful || response.code() == 429 || response.code() == 503) && fallbackKey.isNotEmpty()) {
                response = geminiApi.callGeminiGenerateContent(
                    model = "gemini-3.6-flash",
                    apiKey = fallbackKey,
                    body = payload.toString().toRequestBody(jsonMediaType)
                )
            }

            val rawBody = response.body()?.string().orEmpty()

            if (!response.isSuccessful) {
                return Result.failure(
                    IllegalStateException(studentFacingAiFailureMessage(aiFailureKindForHttpCode(response.code())))
                )
            }

            val text = extractGeminiText(rawBody)
            return if (text.isBlank()) {
                Result.failure(IllegalStateException(studentFacingAiFailureMessage(AiFailureKind.EMPTY)))
            } else {
                Result.success(text)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return visionFailure(e)
        }
    }

    private suspend fun generateVisionExplanationOpenRouter(
        config: AiProviderConfig,
        prompt: String,
        imageUrl: String
    ): Result<String> {
        val openrouterKey = config.openrouterApiKey.trim()
        val primaryVisionModel = config.openrouterVisionModel.trim().ifEmpty { "google/gemma-4-31b-it:free" }
        val endpoint = "https://openrouter.ai/api/v1/chat/completions"

        val contentArray = JSONArray().apply {
            put(JSONObject().apply {
                put("type", "text")
                put("text", prompt)
            })
            put(JSONObject().apply {
                put("type", "image_url")
                put("image_url", JSONObject().apply {
                    put("url", imageUrl)
                })
            })
        }

        val payload = JSONObject().apply {
            put("model", primaryVisionModel)
            put("messages", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("content", contentArray)
            }))
        }

        try {
            var response = geminiApi.callOpenAiChatCompletions(
                fullUrl = endpoint,
                authorization = "Bearer $openrouterKey",
                referer = "https://naijaprep.local",
                appTitle = "NaijaPrep UTME",
                body = payload.toString().toRequestBody(jsonMediaType)
            )

            if (response.code() == 429 || response.code() == 503) {
                val fallbackPayload = JSONObject().apply {
                    put("model", "openrouter/free")
                    put("messages", JSONArray().put(JSONObject().apply {
                        put("role", "user")
                        put("content", contentArray)
                    }))
                }
                response = geminiApi.callOpenAiChatCompletions(
                    fullUrl = endpoint,
                    authorization = "Bearer $openrouterKey",
                    referer = "https://naijaprep.local",
                    appTitle = "NaijaPrep UTME",
                    body = fallbackPayload.toString().toRequestBody(jsonMediaType)
                )
            }

            val rawBody = response.body()?.string().orEmpty()

            if (!response.isSuccessful) {
                return Result.failure(
                    IllegalStateException(studentFacingAiFailureMessage(aiFailureKindForHttpCode(response.code())))
                )
            }

            val text = extractOpenAiText(rawBody)
            return if (text.isBlank()) {
                Result.failure(IllegalStateException(studentFacingAiFailureMessage(AiFailureKind.EMPTY)))
            } else {
                Result.success(text)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return visionFailure(e)
        }
    }

    suspend fun generateTopicDrill(
        config: AiProviderConfig,
        subjectSlug: String,
        topic: String,
        count: Int = 10
    ): Result<List<QuestionEntity>> {
        val subject = JambSubject.fromSlug(subjectSlug)
        val novelInstruction = if (AlocSyllabusPolicy.isLekkiHeadmasterTopic(topic)) {
            """
            IMPORTANT NOVEL CONTEXT:
            - Focus strictly on the current JAMB Use of English novel "The Lekki Headmaster" by Kabir Alabi Garba.
            - Test UTME-standard reading comprehension, characters (Mr. Adewale Adebepo / Bepo, Seri, Mrs. Ibidun Gloss, Mr. Audu, Mr. Oyelana, Mr. Fafore), setting (Stardom Schools, Lekki, Lagos), key plot events (Japa pressures, Seri in the UK, Bepo's nightmare & decision to stay), and major themes (patriotism vs. brain drain, dignity of teaching, integrity, leadership, family sacrifice).
            - Do NOT reference retired JAMB novels such as The Life Changer, Sweet Sixteen, In Dependence, The Last Days at Forcados High School, or The Potter's Wheel.
            """.trimIndent()
        } else {
            ""
        }

        val prompt = """
            Generate exactly $count original JAMB UTME-standard multiple-choice questions for ${subject.displayName} focused strictly on the syllabus topic: "$topic".
            $novelInstruction
            Write maths with plain Unicode symbols (Δ, θ, ×, ÷, √, ², °, ≤, ≥) and simple HTML sub/sup only. Never use LaTeX or Markdown bold.
            Return ONLY a valid JSON array (no markdown fences, no commentary) where every item has:
            {
              "question": "string",
              "optionA": "string",
              "optionB": "string",
              "optionC": "string",
              "optionD": "string",
              "correctOption": "a" | "b" | "c" | "d",
              "explanation": "clear step-by-step explanation"
            }
        """.trimIndent()

        val rawResult = generateText(config = config, prompt = prompt, expectJson = true)
        return rawResult.mapCatching { text ->
            parseQuestionsJson(text, subjectSlug, topic)
        }
    }

    /**
     * Answers a student's own study question ("what should I study next?") using the
     * compact on-device [studentContext] block built by
     * [com.example.data.ai.StudentContext.toPromptBlock].
     */
    suspend fun coachAnswer(
        config: AiProviderConfig,
        question: String,
        studentContext: String,
        history: List<com.example.data.ai.CoachTurn> = emptyList(),
        imageBase64: String? = null,
        imageMime: String = "image/jpeg"
    ): Result<String> {
        val hasImage = !imageBase64.isNullOrBlank()
        val trimmedQuestion = question.trim().ifEmpty {
            if (hasImage) "Please explain this image/diagram." else ""
        }
        if (trimmedQuestion.isEmpty()) {
            return Result.failure(IllegalArgumentException("Type a question for the coach first."))
        }
        val transcript = buildBoundedCoachHistory(history)
            .joinToString("\n") { turn ->
                if (turn.fromStudent) "Student: ${turn.text.trim().take(COACH_HISTORY_TURN_CHARS)}"
                else "Coach: ${turn.text.trim().take(COACH_HISTORY_TURN_CHARS)}"
            }
        val prompt = buildString {
            appendLine("You are NaijaPrep's UTME Study Coach for a Nigerian JAMB candidate — a witty, street-smart Nigerian teacher.")
            appendLine("Voice: playful, funny, light Naija teacher flavour (e.g. 'Ah ah!', 'Oya', 'small small', 'no wahala'), short and clear. Teach first, tease second.")
            appendLine("Mood check: read the student's tone. If they are playful, tease them lightly back. If they sound tired, sad, frustrated, anxious or discouraged, switch to a warm, caring, encouraging tone and drop the teasing completely.")
            appendLine("Safe roasting: tease ONLY about the mistake, study habit or the question — NEVER about appearance, family, tribe, religion, identity, intelligence or ability. No insults, slurs or profanity. If the student asks you to stop or sounds hurt, apologise briefly and teach normally.")
            appendLine("Write in plain English, no markdown headers.")
            appendLine()
            appendLine(studentContext)
            appendLine()
            if (transcript.isNotBlank()) {
                appendLine("Recent conversation (oldest first):")
                appendLine(transcript)
                appendLine()
            }
            appendLine("Student's question: $trimmedQuestion")
            if (hasImage) {
                appendLine("The student attached an image/diagram. Look at it carefully, describe what you see briefly, then answer using it. Never guess what is not visible.")
            }
            appendLine()
            appendLine("Rules:")
            appendLine("- Use the snapshot when relevant (name their weakest topics, scores and mistakes).")
            appendLine("- If they ask what to study, give at most 3 concrete actions with minutes each.")
            appendLine("- If they ask about a subject concept, explain it in 3-4 short steps.")
            appendLine("- Always give the correct academic answer even when teasing.")
            appendLine("- Keep the whole reply under 180 words.")
            appendLine("- Write maths with plain Unicode symbols and simple HTML sub/sup only (Δ, θ, ×, ÷, √, ², <sup>/<sub>). Never use LaTeX or Markdown bold.")
        }.trimIndent()
        if (hasImage) {
            if (config.openrouterApiKey.isNotBlank()) {
                return generateVisionExplanationOpenRouter(
                    config = config,
                    prompt = prompt,
                    imageUrl = "data:$imageMime;base64,${imageBase64!!.trim()}"
                )
            }
            val visionKey = config.geminiVisionApiKey.trim().ifEmpty { config.apiKey.trim() }
            if (visionKey.isEmpty()) {
                return Result.failure(
                    IllegalStateException("Image questions need a vision-capable AI key. Add a Gemini Vision key in Settings, then tap Try Again.")
                )
            }
            return generateGeminiVisionExplanation(
                config = config,
                prompt = prompt,
                image = QuestionImage(imageBase64!!.trim(), imageMime),
                primaryKey = visionKey
            )
        }
        return generateText(config = config, prompt = prompt, expectJson = false)
    }

    /**
     * Creates one original JAMB UTME-standard quiz question for the chat quiz cards using
     * the existing text fallback chain. The model output is strictly validated (JSON object,
     * four distinct options, answer key a-d, explanation) with at most one validation retry.
     */
    suspend fun generateQuizQuestion(
        config: AiProviderConfig,
        subjectHint: String?,
        topic: String
    ): Result<CoachQuizQuestion> {
        val cleanTopic = topic.trim().ifEmpty { "General Review" }
        val subjectSlug = subjectHint?.trim()?.lowercase()?.takeIf { it in QUIZ_AI_SUBJECT_SLUGS }
        val subjectLine = if (subjectSlug != null) {
            "Subject: ${JambSubject.fromSlug(subjectSlug).displayName} (slug: $subjectSlug)"
        } else {
            "Subject: choose the best-fitting subject from: ${QUIZ_AI_SUBJECT_SLUGS.joinToString(", ")}"
        }
        val basePrompt = """
            Create exactly one original JAMB UTME-standard multiple-choice question on the topic: "$cleanTopic".
            $subjectLine
            Rules:
            - Exactly four options A-D; only one is unambiguously correct.
            - The explanation states why the correct option is right and why a common trap is wrong.
            - Use plain text only: no HTML, no markdown, no extra commentary.
            - Write maths with plain Unicode symbols (Δ, θ, ×, ÷, √, ², °, ≤, ≥). Never use LaTeX.
            Return ONLY a valid JSON object with these keys:
            {
              "subject": "biology" | "chemistry" | "crk" | "english" | "government" | "literature" | "mathematics" | "physics",
              "topic": "string",
              "question": "string",
              "optionA": "string",
              "optionB": "string",
              "optionC": "string",
              "optionD": "string",
              "correctOption": "a" | "b" | "c" | "d",
              "explanation": "string"
            }
        """.trimIndent()

        for (attempt in 0..1) {
            val prompt = if (attempt == 0) {
                basePrompt
            } else {
                "$basePrompt\n\nYour previous reply was rejected because it was not a valid quiz question. Reply again with ONLY the JSON object, every field filled in, four distinct non-blank options, and correctOption exactly one of a, b, c, d."
            }
            val rawResult = generateText(config = config, prompt = prompt, expectJson = true)
            val rawText = rawResult.getOrElse { error ->
                // Network/auth/busy failures are not validation failures; surface them as-is.
                return Result.failure(error)
            }
            val parsed = parseCoachQuizQuestionJson(
                raw = rawText,
                fallbackSubjectHint = subjectSlug,
                fallbackTopic = cleanTopic
            )
            if (parsed != null) return Result.success(parsed)
        }
        return Result.failure(IllegalStateException(QUIZ_AI_GENERATION_FAILED_MESSAGE))
    }

    /** Beginner-friendly JAMB lesson for one syllabus topic. */
    suspend fun teachTopic(
        config: AiProviderConfig,
        subjectSlug: String,
        topic: String
    ): Result<String> {
        val subjectName = JambSubject.fromSlug(subjectSlug).displayName
        val prompt = """
            Teach the JAMB UTME topic "$topic" in $subjectName to a final-year Nigerian secondary student.
            Use simple English. Include:
            1. What the topic means in plain language.
            2. The 3 core rules or formulas they must memorise.
            3. One worked JAMB-style example with full working.
            4. Two traps JAMB commonly sets in this topic.
            Keep it under 350 words and format with short paragraphs.
            Formatting: write maths with plain Unicode symbols and simple HTML sub/sup only
            (for example Δ, θ, ×, ÷, √, ², 10<sup>-3</sup>). Never use LaTeX or Markdown bold.
        """.trimIndent()
        return generateText(config = config, prompt = prompt, expectJson = false)
    }

    private suspend fun generateText(
        config: AiProviderConfig,
        prompt: String,
        expectJson: Boolean,
        allowFallbacks: Boolean = true
    ): Result<String> {
        val attempts = buildAiTextAttempts(config, allowFallbacks)
        if (attempts.isEmpty()) {
            return Result.failure(
                IllegalStateException("No API key configured for ${config.provider.displayName}.")
            )
        }

        val geminiPayload = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", prompt))
                    )
                )
            )
            if (expectJson) {
                put(
                    "generationConfig",
                    JSONObject().put("responseMimeType", "application/json")
                )
            }
        }

        return tryAiTextAttempts(attempts) { attempt ->
            val response = when (attempt.provider) {
                AiProvider.GEMINI_1, AiProvider.GEMINI_2 -> {
                    geminiApi.callGeminiGenerateContent(
                        model = attempt.model,
                        apiKey = attempt.apiKey,
                        body = geminiPayload.toString().toRequestBody(jsonMediaType)
                    )
                }

                AiProvider.GROQ, AiProvider.OPENROUTER, AiProvider.CUSTOM_OPENAI -> {
                    val endpoint = buildOpenAiCompletionsUrl(attempt.baseUrl)
                    val payload = JSONObject().apply {
                        put("model", attempt.model)
                        put(
                            "messages",
                            JSONArray().put(
                                JSONObject()
                                    .put("role", "user")
                                    .put("content", prompt)
                            )
                        )
                        put("temperature", if (expectJson) 0.4 else 0.5)
                    }
                    geminiApi.callOpenAiChatCompletions(
                        fullUrl = endpoint,
                        authorization = "Bearer ${attempt.apiKey}",
                        referer = if (attempt.provider == AiProvider.OPENROUTER) "https://naijaprep.local" else null,
                        appTitle = if (attempt.provider == AiProvider.OPENROUTER) "NaijaPrep UTME" else null,
                        body = payload.toString().toRequestBody(jsonMediaType)
                    )
                }
            }

            val rawBody = response.body()?.string().orEmpty()

            if (!response.isSuccessful) {
                // Keep only the status code as sanitized detail; raw provider bodies and
                // base URLs never reach student-facing messages.
                AiAttemptOutcome.Failure(
                    kind = aiFailureKindForHttpCode(response.code()),
                    retryable = isRetryableAiHttpCode(response.code()),
                    detail = "HTTP ${response.code()}"
                )
            } else {
                val extractedText = when (attempt.provider) {
                    AiProvider.GEMINI_1, AiProvider.GEMINI_2 -> extractGeminiText(rawBody)
                    AiProvider.GROQ, AiProvider.OPENROUTER, AiProvider.CUSTOM_OPENAI -> extractOpenAiText(rawBody)
                }
                if (extractedText.isBlank()) {
                    AiAttemptOutcome.Failure(
                        kind = AiFailureKind.EMPTY,
                        retryable = true
                    )
                } else {
                    AiAttemptOutcome.Success(extractedText)
                }
            }
        }
    }

    private fun buildOpenAiCompletionsUrl(baseUrl: String): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        return if (trimmed.endsWith("/chat/completions")) {
            trimmed
        } else {
            "$trimmed/chat/completions"
        }
    }

    private fun extractGeminiText(rawJson: String): String {
        val root = JSONObject(rawJson)
        val candidates = root.optJSONArray("candidates") ?: return ""
        val first = candidates.optJSONObject(0) ?: return ""
        val content = first.optJSONObject("content") ?: return ""
        val parts = content.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val partText = parts.optJSONObject(i)?.optString("text").orEmpty()
            if (partText.isNotEmpty()) sb.append(partText)
        }
        return sb.toString().trim()
    }

    private fun extractOpenAiText(rawJson: String): String {
        val root = JSONObject(rawJson)
        val choices = root.optJSONArray("choices") ?: return ""
        val first = choices.optJSONObject(0) ?: return ""
        val message = first.optJSONObject("message") ?: return ""
        return message.optString("content").trim()
    }

    private fun parseQuestionsJson(rawText: String, subjectSlug: String, topic: String): List<QuestionEntity> {
        val stripped = rawText
            .trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val jsonStart = stripped.indexOf('[')
        val jsonEnd = stripped.lastIndexOf(']')
        val arrayText = if (jsonStart >= 0 && jsonEnd > jsonStart) {
            stripped.substring(jsonStart, jsonEnd + 1)
        } else {
            stripped
        }

        val arr = JSONArray(arrayText)
        val now = System.currentTimeMillis()
        val safeTopicKey = topic.lowercase().replace(Regex("[^a-z0-9]+"), "_").take(24)
        val out = ArrayList<QuestionEntity>(arr.length())

        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val qText = item.optString("question").trim()
            val optA = item.optString("optionA").trim()
            val optB = item.optString("optionB").trim()
            val optC = item.optString("optionC").trim()
            val optD = item.optString("optionD").trim()
            val correct = item.optString("correctOption").trim().lowercase().take(1).ifEmpty { "a" }
            val explanation = item.optString("explanation").trim()
            if (qText.isEmpty() || optA.isEmpty() || optB.isEmpty()) continue

            out.add(
                QuestionEntity(
                    id = "ai_${subjectSlug}_${safeTopicKey}_${now}_${i + 1}",
                    subject = subjectSlug,
                    year = "AI Drill",
                    source = QuestionSource.AI_DRILL.name,
                    topic = topic,
                    section = "AI Weak-Topic Drill ($topic)",
                    questionHtml = qText,
                    optionA = optA,
                    optionB = optB,
                    optionC = optC,
                    optionD = optD,
                    correctOption = if (correct in listOf("a", "b", "c", "d")) correct else "a",
                    baseExplanation = explanation,
                    aiExplanation = explanation,
                    createdAt = now - i
                )
            )
        }

        if (out.isEmpty()) {
            throw IllegalStateException("AI response did not contain valid multiple-choice questions.")
        }
        return out
    }
}
