package com.example.data.remote

import android.os.Build
import com.example.data.local.QuestionEntity
import com.example.data.model.QuestionSource
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import kotlinx.coroutines.delay
import java.io.IOException
import java.time.LocalDate
import java.util.Calendar
import java.util.concurrent.TimeUnit

object AlocSyllabusPolicy {
    const val DEFAULT_CALLS_PER_SUBJECT = 6
    const val WINDOW_YEARS_SPAN = 10

    /** JAMB UTME splits: Use of English = 60 items, every other subject = 40. */
    const val FULL_UTME_ENGLISH_COUNT = 60
    const val FULL_UTME_ELECTIVE_COUNT = 40

    /** Pause between API calls so a fast loop does not trip ALOC rate limiting. */
    const val REQUEST_THROTTLE_MS = 300L

    /** Attempts for a single call on transient network failures. */
    const val NETWORK_RETRY_ATTEMPTS = 3

    /** How many times we will re-query to top a subject/year up to its quota. */
    const val MAX_TOP_UP_CALLS = 3

    fun targetCountFor(subjectSlug: String): Int =
        if (subjectSlug.equals("english", ignoreCase = true)) {
            FULL_UTME_ENGLISH_COUNT
        } else {
            FULL_UTME_ELECTIVE_COUNT
        }

    /**
     * Collapses runs of whitespace so ALOC HTML arrives readable instead of
     * padded with tabs/newlines from the upstream CMS.
     */
    fun normalizeText(raw: String): String =
        raw.replace(Regex("[ \\t\\x0B\\f\\r]+"), " ").trim()

    /** The offline pack is pinned to the ten years JAMB has actually published. */
    const val FIXED_MIN_YEAR = 2015
    const val FIXED_MAX_YEAR = 2024
    /**
     * The bundled biology pack stops at 2012 because ALOC's current API has no
     * biology rows in the 2015+ window. Bundled biology years are kept as legacy
     * content and must never be filtered out by [FIXED_MIN_YEAR] or purged by
     * cleanup.
     */
    const val LEGACY_BIOLOGY_MIN_YEAR = 2001
    const val BUNDLED_MIN_YEAR = LEGACY_BIOLOGY_MIN_YEAR

    /**
     * The bundled English pack includes 2013 and 2014 cells from the v1 archive.
     * Those two years predate the 2015 window floor, so cleanup keeps English
     * rows from 2013 upward; earlier English years still use the window floor.
     */
    const val BUNDLED_ENGLISH_MIN_YEAR = 2013

    fun currentYear(): Int {
        val deviceYear = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            LocalDate.now().year
        } else {
            Calendar.getInstance().get(Calendar.YEAR)
        }
        return minOf(deviceYear, FIXED_MAX_YEAR)
    }

    /**
     * Inclusive lower bound. For the pinned window this is exactly 2015, so ten
     * years (2015..2024) survive cleanup; a device clock past 2024 cannot
     * silently drop the oldest bundled year.
     */
    fun minAllowedYear(referenceYear: Int = currentYear()): Int =
        if (referenceYear >= FIXED_MAX_YEAR) FIXED_MIN_YEAR
        else referenceYear - WINDOW_YEARS_SPAN + 1

    fun rollingYearsDescending(referenceYear: Int = currentYear()): List<Int> =
        (referenceYear downTo minAllowedYear(referenceYear)).toList()

    fun parseExamYear(rawYear: String?): Int? {
        if (rawYear.isNullOrBlank()) return null
        val match = Regex("\\b(19\\d{2}|20\\d{2})\\b").find(rawYear) ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    fun isWithinRollingWindow(rawYear: String?, minYear: Int = minAllowedYear()): Boolean {
        val parsed = parseExamYear(rawYear) ?: return false
        return parsed >= minYear
    }

    private val OUTDATED_ENGLISH_NOVEL_PATTERNS = listOf(
        Regex("\\bsweet\\s+sixteen\\b", RegexOption.IGNORE_CASE),
        Regex("\\bthe\\s+life\\s+changer\\b", RegexOption.IGNORE_CASE),
        Regex("\\blife\\s+changer\\b", RegexOption.IGNORE_CASE),
        Regex("\\bin\\s+dependence\\b", RegexOption.IGNORE_CASE),
        Regex("\\blast\\s+days\\s+at\\s+forcados(?:\\s+high\\s+school)?\\b", RegexOption.IGNORE_CASE),
        Regex("\\bforcados\\s+high\\s+school\\b", RegexOption.IGNORE_CASE),
        Regex("\\bthe\\s+potter'?s\\s+wheel\\b", RegexOption.IGNORE_CASE),
        Regex("\\bpotter'?s\\s+wheel\\b", RegexOption.IGNORE_CASE),
        // Distinctive authors and character clusters of retired JAMB Use of English texts
        Regex("\\bbolaji\\s+abdullahi\\b", RegexOption.IGNORE_CASE),
        Regex("\\bkhadija\\s+abubakar\\s+jalli\\b", RegexOption.IGNORE_CASE),
        Regex("\\bsarah\\s+ladipo\\s+manyika\\b", RegexOption.IGNORE_CASE),
        Regex("\\bchukwuemeka\\s+ike\\b", RegexOption.IGNORE_CASE),
        Regex("\\bchike\\s+momah\\b", RegexOption.IGNORE_CASE),
        Regex("\\bummi\\b.*\\b(salma|bint|jamila|talle|omar)\\b|\\b(salma|bint|talle)\\b.*\\bummi\\b", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
        Regex("\\bsalma\\b.*\\b(khadi|labaran|habib|zaki|lafiya)\\b", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
        Regex("\\baliya\\b.*\\bmr\\s+bello\\b|\\baliyu\\b.*\\bbello\\b.*\\bsweet\\b", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
        Regex("\\btayo\\s+ajayi\\b|\\bvanessa\\s+richardson\\b", RegexOption.IGNORE_CASE),
        Regex("\\bjide\\s+middleton\\b|\\befe\\s+ekpo\\b|\\bnene\\s+ekpo\\b", RegexOption.IGNORE_CASE),
        Regex("\\bobuosa\\b.*\\b(ike|ikechukwu|teacher\\s+zaccheus)\\b|\\bteacher\\s+zaccheus\\b", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    )

    fun isOutdatedEnglishNovelQuestion(
        subjectSlug: String,
        questionHtml: String,
        section: String = "",
        options: List<String> = emptyList(),
        explanation: String = ""
    ): Boolean {
        if (!subjectSlug.equals("english", ignoreCase = true)) return false
        val combined = buildString {
            append(questionHtml).append(' ')
            append(section).append(' ')
            options.forEach { append(it).append(' ') }
            append(explanation)
        }
        return OUTDATED_ENGLISH_NOVEL_PATTERNS.any { it.containsMatchIn(combined) }
    }

    fun isLekkiHeadmasterTopic(topic: String): Boolean {
        return topic.contains("lekki headmaster", ignoreCase = true)
    }
}

data class AlocYearBatch(
    val questions: List<QuestionEntity>,
    val filteredOutCount: Int
)

class AlocFetchException(
    val isLimitOrAuthError: Boolean,
    message: String
) : IllegalStateException(message)

interface AlocRetrofitService {
    // Base URL already includes /api/v2/ so the path is just the resource.
    @GET("m")
    suspend fun fetchMultipleQuestions(
        @Header("AccessToken") accessToken: String,
        @Header("Accept") accept: String = "application/json",
        @Query("subject") subject: String,
        @Query("type") type: String = "utme",
        @Query("year") year: Int? = null
    ): Response<ResponseBody>
}

open class AlocApiClient {

    private val okHttpClient: OkHttpClient by lazy {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(logging)
            .build()
    }

    private val api: AlocRetrofitService by lazy {
        Retrofit.Builder()
            .baseUrl("https://questions.aloc.com.ng/api/v2/")
            .client(okHttpClient)
            .build()
            .create(AlocRetrofitService::class.java)
    }

    open suspend fun fetchQuestionsForYear(
        accessToken: String,
        subjectSlug: String,
        year: Int?,
        minYear: Int = AlocSyllabusPolicy.minAllowedYear(),
        targetCount: Int = AlocSyllabusPolicy.targetCountFor(subjectSlug)
    ): Result<AlocYearBatch> {
        val cleanToken = accessToken.trim()
        if (cleanToken.isEmpty()) {
            return Result.failure(
                AlocFetchException(
                    isLimitOrAuthError = true,
                    message = "Please enter your ALOC AccessToken in Settings first."
                )
            )
        }

        val target = targetCount
            .takeIf { it > 0 }
            ?: AlocSyllabusPolicy.targetCountFor(subjectSlug)

        // ALOC can hand back a partial page per call. Re-query and merge by the
        // upstream id until English holds 60 unique items and others hold 40.
        val merged = LinkedHashMap<String, QuestionEntity>()
        var filteredOut = 0
        var calls = 0

        while (merged.size < target && calls < AlocSyllabusPolicy.MAX_TOP_UP_CALLS) {
            if (calls > 0) delay(AlocSyllabusPolicy.REQUEST_THROTTLE_MS)
            calls++

            val batch = executeWithRetry(cleanToken, subjectSlug, year, minYear)
                ?: return Result.failure(
                    AlocFetchException(
                        isLimitOrAuthError = false,
                        message = "Network error while contacting questions.aloc.com.ng."
                    )
                )

            if (batch.isFailure) {
                val err = batch.exceptionOrNull()
                if (calls > 1 && err is AlocFetchException && err.isLimitOrAuthError) {
                    // Keep what we already have instead of losing a good download.
                    break
                }
                return Result.failure(err ?: IllegalStateException("ALOC request failed."))
            }

            val value = batch.getOrNull() ?: break
            filteredOut += value.filteredOutCount
            if (value.questions.isEmpty()) break

            value.questions.forEach { question ->
                if (!merged.containsKey(question.id)) merged[question.id] = question
            }
        }

        return Result.success(
            AlocYearBatch(
                questions = merged.values.take(target).toList(),
                filteredOutCount = filteredOut
            )
        )
    }

    /**
     * Runs one ALOC call, retrying transient network failures with a short
     * backoff. Returns null when every attempt failed; auth/credit failures
     * and HTTP error statuses come back as failed results.
     */
    private suspend fun executeWithRetry(
        token: String,
        subjectSlug: String,
        year: Int?,
        minYear: Int
    ): Result<AlocYearBatch>? {
        var lastNetworkError: IOException? = null

        repeat(AlocSyllabusPolicy.NETWORK_RETRY_ATTEMPTS) { attempt ->
            if (attempt > 0) delay(AlocSyllabusPolicy.REQUEST_THROTTLE_MS * (attempt + 1L))
            try {
                val response = api.fetchMultipleQuestions(
                    accessToken = token,
                    subject = mapSubjectForAloc(subjectSlug),
                    type = "utme",
                    year = year
                )

                if (!response.isSuccessful) {
                    when (response.code()) {
                        // Year not uploaded yet; treat as empty rather than an error.
                        404 -> return Result.success(AlocYearBatch(emptyList(), 0))
                        401, 403 -> return Result.failure(
                            AlocFetchException(
                                true,
                                "Invalid or expired ALOC AccessToken (HTTP ${response.code()}). Swap in a new ALOC key and tap Resume Sync."
                            )
                        )
                        429 -> return Result.failure(
                            AlocFetchException(
                                true,
                                "ALOC key credit/rate limit reached (HTTP 429). Swap in another ALOC key and tap Resume Sync."
                            )
                        )
                        else -> lastNetworkError = IOException("ALOC server error (HTTP ${response.code()}).")
                    }
                    return@repeat
                }

                val rawBody = response.body()?.string().orEmpty()
                if (rawBody.isBlank()) {
                    return Result.success(AlocYearBatch(emptyList(), 0))
                }

                return Result.success(
                    parseAlocResponse(
                        rawJson = rawBody,
                        subjectSlug = subjectSlug,
                        requestedYear = year,
                        minYear = minYear
                    )
                )
            } catch (io: IOException) {
                lastNetworkError = io
            }
        }

        // Out of attempts on a socket failure — let the caller decide.
        return if (lastNetworkError == null) null
        else Result.failure(
            AlocFetchException(
                false,
                lastNetworkError.localizedMessage
                    ?: "Network error while contacting questions.aloc.com.ng."
            )
        )
    }

    suspend fun fetchQuestionsForSubject(
        accessToken: String,
        subjectSlug: String,
        minYear: Int = AlocSyllabusPolicy.minAllowedYear()
    ): Result<List<QuestionEntity>> {
        return fetchQuestionsForYear(
            accessToken = accessToken,
            subjectSlug = subjectSlug,
            year = null,
            minYear = minYear
        ).mapCatching { batch ->
            if (batch.questions.isEmpty()) {
                throw IllegalStateException("No recent UTME questions (>= $minYear) found in ALOC response for $subjectSlug.")
            }
            batch.questions
        }
    }

    /** Strict whitelist — only JAMB's five core subjects are ever queried. */
    private val ALLOWED_SUBJECT_SLUGS = setOf("english", "mathematics", "physics", "biology", "chemistry")

    private fun mapSubjectForAloc(slug: String): String =
        slug.lowercase().takeIf { it in ALLOWED_SUBJECT_SLUGS } ?: "english"

    /**
     * ALOC echoes a human-readable subject back on each item. Map it onto one of
     * our own slugs so stored rows stay consistent with local grouping; when ALOC
     * omits, garbles, or labels it with a phrase we do not recognise, keep the
     * slug we actually requested rather than mis-bucketing the question.
     */
    private fun resolveSubjectSlug(rawSubject: String, fallback: String): String {
        if (rawSubject.isBlank() || rawSubject.equals("null", ignoreCase = true)) return fallback
        val normalized = rawSubject.lowercase().replace(Regex("[^a-z]"), "")
        if (normalized.isEmpty()) return fallback
        val resolved = when {
            normalized.contains("english") -> "english"
            normalized.contains("math") -> "mathematics"
            normalized.contains("phys") -> "physics"
            normalized.contains("chem") -> "chemistry"
            normalized.contains("biol") -> "biology"
            else -> fallback
        }
        return resolved.takeIf { it in ALLOWED_SUBJECT_SLUGS } ?: fallback
    }

    internal fun parseAlocResponse(
        rawJson: String,
        subjectSlug: String,
        requestedYear: Int? = null,
        minYear: Int = AlocSyllabusPolicy.minAllowedYear()
    ): AlocYearBatch {
        val root = JSONObject(rawJson)
        val dataNode = root.opt("data") ?: return AlocYearBatch(emptyList(), 0)

        val itemsArray: JSONArray = when (dataNode) {
            is JSONArray -> dataNode
            is JSONObject -> JSONArray().apply { put(dataNode) }
            else -> return AlocYearBatch(emptyList(), 0)
        }

        val now = System.currentTimeMillis()
        val result = ArrayList<QuestionEntity>(itemsArray.length())
        var filteredOut = 0

        for (i in 0 until itemsArray.length()) {
            val obj = itemsArray.optJSONObject(i) ?: continue
            val questionText = AlocSyllabusPolicy.normalizeText(obj.optString("question"))
            if (questionText.isEmpty()) continue

            val optionObj = obj.optJSONObject("option")
            val optA = AlocSyllabusPolicy.normalizeText(optionObj?.optString("a") ?: obj.optString("option_a"))
            val optB = AlocSyllabusPolicy.normalizeText(optionObj?.optString("b") ?: obj.optString("option_b"))
            val optC = AlocSyllabusPolicy.normalizeText(optionObj?.optString("c") ?: obj.optString("option_c"))
            val optD = AlocSyllabusPolicy.normalizeText(optionObj?.optString("d") ?: obj.optString("option_d"))
            if (optA.isEmpty() && optB.isEmpty() && optC.isEmpty() && optD.isEmpty()) continue

            val rawYearField = obj.optString("examyear").ifBlank { obj.optString("year") }.trim()
            val parsedYear = AlocSyllabusPolicy.parseExamYear(rawYearField) ?: requestedYear
            if (parsedYear == null || parsedYear < minYear) {
                filteredOut++
                continue
            }

            val section = AlocSyllabusPolicy.normalizeText(obj.optString("section")).takeIf {
                !it.equals("null", ignoreCase = true)
            }.orEmpty()
            val explanation = AlocSyllabusPolicy.normalizeText(
                obj.optString("solution").ifBlank { obj.optString("explanation") }
            ).takeIf { !it.equals("null", ignoreCase = true) }.orEmpty()

            if (
                AlocSyllabusPolicy.isOutdatedEnglishNovelQuestion(
                    subjectSlug = subjectSlug,
                    questionHtml = questionText,
                    section = section,
                    options = listOf(optA, optB, optC, optD),
                    explanation = explanation
                )
            ) {
                filteredOut++
                continue
            }

            val rawId = obj.opt("id")?.toString()?.takeIf { it.isNotBlank() } ?: "${now}_$i"
            val answer = AlocSyllabusPolicy.normalizeText(obj.optString("answer"))
                .lowercase().take(1).ifEmpty { "a" }
            val imageUrl = obj.optString("image").takeIf {
                it.isNotBlank() && !it.equals("null", ignoreCase = true)
            }
            val yearLabel = parsedYear.toString()
            val resolvedSubject = resolveSubjectSlug(
                rawSubject = AlocSyllabusPolicy.normalizeText(obj.optString("subject")),
                fallback = subjectSlug
            )

            result.add(
                QuestionEntity(
                    id = "aloc_${subjectSlug}_$rawId",
                    subject = resolvedSubject,
                    year = yearLabel,
                    source = QuestionSource.ALOC.name,
                    topic = "Past Question ($yearLabel)",
                    section = section,
                    questionHtml = questionText,
                    optionA = optA,
                    optionB = optB,
                    optionC = optC,
                    optionD = optD,
                    correctOption = answer,
                    imageUrl = imageUrl,
                    baseExplanation = explanation,
                    createdAt = now - i
                )
            )
        }
        return AlocYearBatch(questions = result, filteredOutCount = filteredOut)
    }
}
