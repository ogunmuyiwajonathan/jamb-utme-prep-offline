package com.example.data.remote

import com.example.data.local.QuestionEntity
import com.example.data.model.AiProvider
import com.example.data.model.AiProviderConfig
import com.example.data.model.JambSubject
import com.example.data.model.QuestionSource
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

class MultiProviderAiService {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val okHttpClient: OkHttpClient by lazy {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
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
        val res = generateText(
            config = config,
            prompt = "Reply with exactly: OK",
            expectJson = false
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
        """.trimIndent()

        val detectedImageUrl = extractImageUrlFromQuestion(question)
        if (!detectedImageUrl.isNullOrBlank()) {
            val primaryVisionKey = config.geminiVisionApiKey.trim().ifEmpty { config.apiKey.trim() }
            if (primaryVisionKey.isEmpty() && config.openrouterApiKey.isBlank() && config.provider == AiProvider.GROQ) {
                return Result.success("I'm sorry, but I cannot see the diagram for this question as the active AI configuration is a text-only model. Please configure a Gemini Vision API key in Settings to analyze diagrams.")
            }
            if (config.openrouterApiKey.isNotBlank()) {
                return generateVisionExplanationOpenRouter(config, prompt, detectedImageUrl)
            }
            if (primaryVisionKey.isNotEmpty()) {
                return generateGeminiVisionExplanation(config, prompt, detectedImageUrl, primaryVisionKey)
            }
        }

        return generateText(config = config, prompt = prompt, expectJson = false)
    }

    private suspend fun generateGeminiVisionExplanation(
        config: AiProviderConfig,
        prompt: String,
        imageUrl: String,
        primaryKey: String
    ): Result<String> {
        val visionModel = config.geminiVisionModel.trim().ifEmpty { "gemini-3.5-flash-lite" }
        val rawBase64 = imageUrl.replace(Regex("^data:image/[a-zA-Z]+;base64,"), "").trim()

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
                                        put("mimeType", "image/jpeg")
                                        put("data", rawBase64)
                                    }
                                )
                            )
                        }
                    )
                )
            )
        }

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
        val errorBody = response.errorBody()?.string().orEmpty()

        if (!response.isSuccessful) {
            val parsedError = extractErrorMessage(errorBody).ifBlank {
                "HTTP ${response.code()} from Gemini Vision"
            }
            return Result.failure(IllegalStateException(parsedError))
        }

        val text = extractGeminiText(rawBody)
        return if (text.isBlank()) {
            Result.failure(IllegalStateException("Gemini Vision returned an empty response."))
        } else {
            Result.success(text)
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
        val errorBody = response.errorBody()?.string().orEmpty()

        if (!response.isSuccessful) {
            val parsedError = extractErrorMessage(errorBody).ifBlank {
                "HTTP ${response.code()} from OpenRouter Vision"
            }
            return Result.failure(IllegalStateException(parsedError))
        }

        val text = extractOpenAiText(rawBody)
        return if (text.isBlank()) {
            Result.failure(IllegalStateException("OpenRouter Vision returned an empty response."))
        } else {
            Result.success(text)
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
        history: List<com.example.data.ai.CoachTurn> = emptyList()
    ): Result<String> {
        val trimmedQuestion = question.trim()
        if (trimmedQuestion.isEmpty()) {
            return Result.failure(IllegalArgumentException("Type a question for the coach first."))
        }
        val transcript = history
            .filter { it.text.isNotBlank() }
            .takeLast(6)
            .joinToString("\n") { turn ->
                if (turn.fromStudent) "Student: ${turn.text.trim().take(400)}"
                else "Coach: ${turn.text.trim().take(400)}"
            }
        val prompt = buildString {
            appendLine("You are NaijaPrep's UTME Study Coach for a Nigerian JAMB candidate.")
            appendLine("Be direct, encouraging and practical. Write in plain English, no markdown headers.")
            appendLine()
            appendLine(studentContext)
            appendLine()
            if (transcript.isNotBlank()) {
                appendLine("Recent conversation (oldest first):")
                appendLine(transcript)
                appendLine()
            }
            appendLine("Student's question: $trimmedQuestion")
            appendLine()
            appendLine("Rules:")
            appendLine("- Use the snapshot when relevant (name their weakest topics, scores and mistakes).")
            appendLine("- If they ask what to study, give at most 3 concrete actions with minutes each.")
            appendLine("- If they ask about a subject concept, explain it in 3-4 short steps.")
            appendLine("- Keep the whole reply under 180 words.")
        }.trimIndent()
        return generateText(config = config, prompt = prompt, expectJson = false)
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
        """.trimIndent()
        return generateText(config = config, prompt = prompt, expectJson = false)
    }

    private suspend fun generateText(
        config: AiProviderConfig,
        prompt: String,
        expectJson: Boolean
    ): Result<String> {
        val key = config.apiKey.trim()
        if (key.isEmpty()) {
            return Result.failure(IllegalStateException("No API key configured for ${config.provider.displayName}."))
        }

        return try {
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
            var response = when (config.provider) {
                AiProvider.GEMINI_1, AiProvider.GEMINI_2 -> {
                    geminiApi.callGeminiGenerateContent(
                        model = config.effectiveModel,
                        apiKey = key,
                        body = geminiPayload.toString().toRequestBody(jsonMediaType)
                    )
                }

                AiProvider.GROQ, AiProvider.OPENROUTER, AiProvider.CUSTOM_OPENAI -> {
                    val endpoint = buildOpenAiCompletionsUrl(config.effectiveBaseUrl)
                    val payload = JSONObject().apply {
                        put("model", config.effectiveModel)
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
                        authorization = "Bearer $key",
                        referer = if (config.provider == AiProvider.OPENROUTER) "https://naijaprep.local" else null,
                        appTitle = if (config.provider == AiProvider.OPENROUTER) "NaijaPrep UTME" else null,
                        body = payload.toString().toRequestBody(jsonMediaType)
                    )
                }
            }

            // Gemini's primary model is often overloaded; retry once on the lighter
            // fallback before surfacing an error to the student.
            if (
                (response.code() == 429 || response.code() == 503) &&
                (config.provider == AiProvider.GEMINI_1 || config.provider == AiProvider.GEMINI_2) &&
                !config.effectiveModel.equals("gemma-3-27b-it", ignoreCase = true)
            ) {
                response = geminiApi.callGeminiGenerateContent(
                    model = "gemma-3-27b-it",
                    apiKey = key,
                    body = geminiPayload.toString().toRequestBody(jsonMediaType)
                )
            }

            val rawBody = response.body()?.string().orEmpty()
            val errorBody = response.errorBody()?.string().orEmpty()

            if (!response.isSuccessful) {
                val parsedError = extractErrorMessage(errorBody).ifBlank {
                    "HTTP ${response.code()} from ${config.provider.displayName}"
                }
                return Result.failure(IllegalStateException(parsedError))
            }

            val extractedText = when (config.provider) {
                AiProvider.GEMINI_1, AiProvider.GEMINI_2 -> extractGeminiText(rawBody)
                AiProvider.GROQ, AiProvider.OPENROUTER, AiProvider.CUSTOM_OPENAI -> extractOpenAiText(rawBody)
            }

            if (extractedText.isBlank()) {
                Result.failure(IllegalStateException("${config.provider.displayName} returned an empty response."))
            } else {
                Result.success(extractedText)
            }
        } catch (e: Exception) {
            val friendlyMsg = if (e is java.net.UnknownHostException || e is java.io.IOException) {
                "No internet connection: Unable to reach ${config.provider.displayName} (${config.effectiveBaseUrl}). Please check your Wi-Fi or mobile data."
            } else {
                e.localizedMessage ?: "Network error contacting ${config.provider.displayName}."
            }
            Result.failure(IllegalStateException(friendlyMsg))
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

    private fun extractErrorMessage(errorJson: String): String {
        if (errorJson.isBlank()) return ""
        return try {
            val obj = JSONObject(errorJson)
            obj.optJSONObject("error")?.optString("message")
                ?: obj.optString("message")
        } catch (_: Exception) {
            errorJson.take(200)
        }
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
