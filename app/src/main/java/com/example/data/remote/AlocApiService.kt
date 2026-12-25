package com.example.data.remote

import android.os.Build
import com.example.data.local.QuestionEntity
import com.example.data.model.QuestionSource
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.Calendar

object AlocSyllabusPolicy {
    /**
     * Rolling span while the device clock is below [FIXED_MAX_YEAR]. Once the
     * clock reaches the 2025 ceiling the window pins to 2015..2025 (11 years),
     * so raising the ceiling to the 2025 UTME keeps the 2015 bundled cells
     * inside the window instead of purging them.
     */
    const val WINDOW_YEARS_SPAN = 10

    /** JAMB UTME splits: Use of English = 60 items, every other subject = 40. */
    const val FULL_UTME_ENGLISH_COUNT = 60
    const val FULL_UTME_ELECTIVE_COUNT = 40

    /**
     * Collapses runs of whitespace so ALOC HTML arrives readable instead of
     * padded with tabs/newlines from the upstream CMS.
     */
    fun normalizeText(raw: String): String =
        raw.replace(Regex("[ \\t\\x0B\\f\\r]+"), " ").trim()

    /**
     * The offline pack is pinned to the years JAMB has published, now
     * 2015..2025 (2025 UTME included) with legacy biology/English earlier.
     */
    const val FIXED_MIN_YEAR = 2015
    const val FIXED_MAX_YEAR = 2025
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

    private val HTML_TAG_PATTERN = Regex("<[^>]*>")
    private val WHITESPACE_PATTERN = Regex("\\s+")

    /**
     * True when [html] still shows at least one character after tags are
     * stripped, the common entities are decoded and whitespace is collapsed.
     * A row whose stem renders blank is incomplete and must never be shown,
     * counted or studied by a student.
     */
    fun hasVisibleQuestionText(html: String): Boolean {
        val withoutTags = HTML_TAG_PATTERN.replace(html, " ")
        val decoded = withoutTags
            .replace("&nbsp;", " ", ignoreCase = true)
            .replace("&amp;", "&", ignoreCase = true)
            .replace("&lt;", "<", ignoreCase = true)
            .replace("&gt;", ">", ignoreCase = true)
            .replace("&#39;", "'", ignoreCase = true)
            .replace("&quot;", "\"", ignoreCase = true)
        return decoded.replace(WHITESPACE_PATTERN, " ").trim().isNotEmpty()
    }

    fun currentYear(): Int {
        val deviceYear = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            LocalDate.now().year
        } else {
            Calendar.getInstance().get(Calendar.YEAR)
        }
        return minOf(deviceYear, FIXED_MAX_YEAR)
    }

    /**
     * Inclusive lower bound. Below the 2025 ceiling it rolls ten years back
     * from the device clock; at or past the ceiling it pins to [FIXED_MIN_YEAR]
     * (2015), so the 2015 bundled cells survive cleanup on a 2025+ device clock.
     */
    fun minAllowedYear(referenceYear: Int = currentYear()): Int =
        if (referenceYear >= FIXED_MAX_YEAR) FIXED_MIN_YEAR
        else referenceYear - WINDOW_YEARS_SPAN + 1

    /**
     * Effective newest year for the rolling window. The offline pack is pinned
     * to 2015..2025, so a reference year beyond [FIXED_MAX_YEAR] clamps down to
     * 2025 instead of fetching future years ALOC has not published.
     */
    fun windowMaxYear(referenceYear: Int = currentYear()): Int =
        minOf(referenceYear, FIXED_MAX_YEAR)

    fun rollingYearsDescending(referenceYear: Int = currentYear()): List<Int> =
        (windowMaxYear(referenceYear) downTo minAllowedYear(referenceYear)).toList()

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
        // ALOC also spells the title "Forcado High School" (without the s).
        Regex("\\blast\\s+days\\s+at\\s+forcado(?:s)?(?:\\s+high\\s+school)?\\b", RegexOption.IGNORE_CASE),
        Regex("\\bforcado(?:s)?\\s+high\\s+school\\b", RegexOption.IGNORE_CASE),
        Regex("\\bforcado(?:s)?\\b", RegexOption.IGNORE_CASE),
        Regex("\\bthe\\s+potter'?s\\s+wheel\\b", RegexOption.IGNORE_CASE),
        Regex("\\bpotter'?s\\s+wheel\\b", RegexOption.IGNORE_CASE),
        // Distinctive authors and character clusters of retired JAMB Use of English texts
        Regex("\\bbolaji\\s+abdullahi\\b", RegexOption.IGNORE_CASE),
        Regex("\\bkhadijat?\\s+abubakar\\s+jalli\\b", RegexOption.IGNORE_CASE),
        Regex("\\bjalli\\b", RegexOption.IGNORE_CASE),
        Regex("\\bsarah\\s+ladipo\\s+manyika\\b", RegexOption.IGNORE_CASE),
        // 2017 rows quote "S. L. Manyika's INDEPENDENCE" / "S.I Manyika's INDEPENDENCE".
        Regex("\\bmanyika\\b", RegexOption.IGNORE_CASE),
        Regex("\\bchukwuemeka\\s+ike\\b", RegexOption.IGNORE_CASE),
        Regex("\\bchike\\s+momah\\b", RegexOption.IGNORE_CASE),
        Regex("\\bobuosa\\b", RegexOption.IGNORE_CASE),
        Regex("\\bummi\\b.*\\b(salma|bint|jamila|talle|omar)\\b|\\b(salma|bint|talle)\\b.*\\bummi\\b", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
        Regex("\\bsalma\\b.*\\b(khadi|labaran|habib|zaki|lafiya)\\b", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
        Regex("\\baliya\\b.*\\bmr\\s+bello\\b|\\baliyu\\b.*\\bbello\\b.*\\bsweet\\b", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
        Regex("\\btayo\\s+ajayi\\b|\\bvanessa\\s+richardson\\b", RegexOption.IGNORE_CASE),
        // In Dependence rows that name only the characters/novel ("Tayo met Vanessa").
        Regex("\\bvanessa\\b.*\\b(tayo|charlie|novel|independence)\\b|\\b(tayo|charlie|novel|independence)\\b.*\\bvanessa\\b", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
        Regex("\\bjide\\s+middleton\\b|\\befe\\s+ekpo\\b|\\bnene\\s+ekpo\\b", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
        Regex("\\bobuosa\\b.*\\b(ike|ikechukwu|teacher\\s+zaccheus)\\b|\\bteacher\\s+zaccheus\\b", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
        // 2013/2014 The Successors (Jerry Agada). The 2013 archive also stores
        // the apostrophe mojibaked ("Agadaâ€™s"), so distinctive character names
        // and the "based on ... The Successors" framing back up the author
        // rule. A bare "the successor(s)" rule is deliberately NOT used: that
        // phrase is ordinary English a comprehension passage can contain.
        Regex("\\bjerry\\s+agada\\b", RegexOption.IGNORE_CASE),
        Regex(
            "\\bterkura\\b|\\bifenne\\b|\\bow[io]{2}cho\\b|\\btorkwase\\b|\\bokoh\\b|\\bonyilo\\b|\\bmifa\\b",
            RegexOption.IGNORE_CASE
        ),
        Regex(
            "\\bbased\\s+on\\b[^.]{0,60}\\bthe\\s+successors?\\b",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ),
        // 2017 In Dependence rows whose stem omits the author and the novel
        // title and carries only the plot or topic. Every rule is paired with
        // a second cue from the same question so a generic passage (Negritude,
        // a Nigerian film, a student's paper) and the 2013 "Novel laureate"
        // vocab row or Abuja pottery passage are never filtered.
        Regex(
            "\\bnegritude\\b[^.]*\\bnovel\\b|\\bnovel\\b[^.]*\\bnegritude\\b",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ),
        Regex("\\bmr\\.?\\s+richardson\\b", RegexOption.IGNORE_CASE),
        Regex(
            "\\barticle\\s+published\\s+in\\s+(?:the\\s+)?student'?s?\\s+paper\\b",
            RegexOption.IGNORE_CASE
        ),
        Regex(
            "\\bfrancis\\b.*\\b(ike|simon|margery|charlie)\\b|\\b(ike|simon|margery|charlie)\\b.*\\bfrancis\\b",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ),
        Regex(
            "\\b(simon|margery)\\b.*\\b(ike|francis|charlie)\\b|\\b(ike|francis|charlie)\\b.*\\b(simon|margery)\\b",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
    )

    fun isOutdatedEnglishNovelQuestion(
        subjectSlug: String,
        questionHtml: String,
        section: String = "",
        options: List<String> = emptyList(),
        explanation: String = "",
        examYear: Int? = null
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

/** Parses bundled ALOC response JSON into local question rows. */
class AlocApiClient {

    /** Strict whitelist — the eight JAMB subjects the app supports. */
    private val ALLOWED_SUBJECT_SLUGS = setOf(
        "english", "mathematics", "physics", "biology", "chemistry",
        "crk", "government", "literature"
    )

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
            // Check Literature before English: ALOC labels it "Literature in English".
            normalized.contains("literature") || normalized.contains("literary") -> "literature"
            normalized.contains("english") -> "english"
            normalized.contains("math") -> "mathematics"
            normalized.contains("phys") -> "physics"
            normalized.contains("chem") -> "chemistry"
            normalized.contains("biol") -> "biology"
            normalized.contains("crk") || normalized.contains("christian") -> "crk"
            normalized.contains("government") || normalized.contains("govt") -> "government"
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
            if (!AlocSyllabusPolicy.hasVisibleQuestionText(questionText)) {
                filteredOut++
                continue
            }

            val optionObj = obj.optJSONObject("option")
            val optA = AlocSyllabusPolicy.normalizeText(optionObj?.optString("a") ?: obj.optString("option_a"))
            val optB = AlocSyllabusPolicy.normalizeText(optionObj?.optString("b") ?: obj.optString("option_b"))
            val optC = AlocSyllabusPolicy.normalizeText(optionObj?.optString("c") ?: obj.optString("option_c"))
            val optD = AlocSyllabusPolicy.normalizeText(optionObj?.optString("d") ?: obj.optString("option_d"))
            if (optA.isBlank() || optB.isBlank() || optC.isBlank() || optD.isBlank()) {
                filteredOut++
                continue
            }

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
                    explanation = explanation,
                    examYear = parsedYear
                )
            ) {
                filteredOut++
                continue
            }

            val rawId = obj.opt("id")?.toString()?.takeIf { it.isNotBlank() } ?: "${now}_$i"
            val answer = AlocSyllabusPolicy.normalizeText(obj.optString("answer"))
                .lowercase().take(1)
            if (answer != "a" && answer != "b" && answer != "c" && answer != "d") {
                filteredOut++
                continue
            }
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
