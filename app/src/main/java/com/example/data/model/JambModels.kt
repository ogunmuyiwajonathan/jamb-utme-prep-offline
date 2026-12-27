package com.example.data.model

enum class JambSubject(
    val slug: String,
    val displayName: String,
    val shortCode: String,
    val suggestedTopics: List<String>
) {
    ENGLISH(
        slug = "english",
        displayName = "Use of English",
        shortCode = "ENG",
        suggestedTopics = listOf(
            "The Lekki Headmaster (JAMB Novel)",
            "Concord & Agreement",
            "Oral English & Stress",
            "Idioms & Lexis",
            "Figures of Speech"
        )
    ),
    PHYSICS(
        slug = "physics",
        displayName = "Physics",
        shortCode = "PHY",
        suggestedTopics = listOf("Projectile Motion", "Current Electricity", "Wave Optics & Lenses", "Thermodynamics")
    ),
    CHEMISTRY(
        slug = "chemistry",
        displayName = "Chemistry",
        shortCode = "CHM",
        suggestedTopics = listOf("Organic Chemistry", "Electrolysis & Redox", "Chemical Equilibrium", "Gas Laws & Stoichiometry")
    ),
    MATHEMATICS(
        slug = "mathematics",
        displayName = "Mathematics",
        shortCode = "MTH",
        suggestedTopics = listOf("Quadratic Equations", "Differentiation & Calculus", "Trigonometry", "Probability & Matrices")
    ),
    BIOLOGY(
        slug = "biology",
        displayName = "Biology",
        shortCode = "BIO",
        suggestedTopics = listOf("Genetics & Heredity", "Cell Physiology", "Ecology & Biomes", "Human Circulatory System")
    ),
    CRK(
        slug = "crk",
        displayName = "Christian Religious Knowledge",
        shortCode = "CRK",
        suggestedTopics = listOf(
            "The Bible & Authorship",
            "The Patriarchs & Covenant",
            "Kingship & Prophets",
            "The Life & Teachings of Jesus",
            "The Early Church & Christian Living"
        )
    ),
    GOVERNMENT(
        slug = "government",
        displayName = "Government",
        shortCode = "GOV",
        suggestedTopics = listOf(
            "Basic Concepts of Government",
            "Constitution & Constitutionalism",
            "Federalism",
            "Public Administration",
            "Electoral Systems & Political Parties"
        )
    ),
    LITERATURE(
        slug = "literature",
        displayName = "Literature in English",
        shortCode = "LIT",
        suggestedTopics = listOf(
            "Drama & Dramatic Techniques",
            "Poetry & Poetic Devices",
            "Prose & Narrative Techniques",
            "African Literature",
            "Non-African Literature"
        )
    );

    companion object {
        val DEFAULT_FOUR = listOf(ENGLISH.slug, BIOLOGY.slug, CHEMISTRY.slug, PHYSICS.slug)

        // All 8 supported subjects for subject picker (English + 7 electives)
        val ALL_SUBJECTS: List<JambSubject> = entries.toList()

        fun fromSlug(slug: String): JambSubject {
            return entries.firstOrNull { it.slug.equals(slug, ignoreCase = true) } ?: ENGLISH
        }

        fun ensureEnglishCompulsory(subjects: List<String>): List<String> {
            val engSlug = ENGLISH.slug
            val distinct = subjects.map { it.trim().lowercase() }.distinct()
            val electives = distinct.filter { it != engSlug }
            val chosenElectives = electives.take(3)
            val result = mutableListOf(engSlug)
            result.addAll(chosenElectives)
            val defaults = listOf(BIOLOGY.slug, CHEMISTRY.slug, PHYSICS.slug, MATHEMATICS.slug)
            for (def in defaults) {
                if (result.size >= 4) break
                if (!result.contains(def)) {
                    result.add(def)
                }
            }
            return result
        }

        /**
         * Keeps exactly what the student picked: Use of English plus up to three electives.
         * Unlike ensureEnglishCompulsory this never pads missing electives with defaults, so a
         * student can freely deselect and select subjects in Settings.
         */
        fun normalizeChosenSubjects(subjects: List<String>): List<String> {
            val engSlug = ENGLISH.slug
            val valid = entries.map { it.slug }.toSet()
            val electives = subjects.map { it.trim().lowercase() }
                .filter { it in valid && it != engSlug }
                .distinct()
                .take(3)
            return listOf(engSlug) + electives
        }

        // For practice mode: any number of valid subjects, no English forced
        fun ensureMinimumSubjects(subjects: List<String>): List<String> {
            return subjects.filter { slug -> entries.any { it.slug == slug } }.distinct()
        }
    }
}

data class CourseRequirement(
    val courseName: String,
    val category: String,
    val electives: List<JambSubject>
) {
    val fullSubjectSlugs: List<String>
        get() = JambSubject.ensureEnglishCompulsory(electives.map { it.slug })
}

object CourseRequirements {
    val ALL = listOf(
        CourseRequirement("Engineering / Comp Sci / Tech", "Engineering & Sci", listOf(JambSubject.MATHEMATICS, JambSubject.PHYSICS, JambSubject.CHEMISTRY)),
        CourseRequirement("Science & Medical Prep", "Science", listOf(JambSubject.PHYSICS, JambSubject.CHEMISTRY, JambSubject.MATHEMATICS))
    )
}

enum class ExamMode(
    val title: String,
    val subtitle: String,
    val durationMinutes: Int,
    val englishCount: Int,
    val electiveCount: Int
) {
    FULL_UTME(
        title = "Full UTME (180 Qs)",
        subtitle = "60 English + 40 per subject • 120 mins",
        durationMinutes = 120,
        englishCount = 60,
        electiveCount = 40
    ),
    STANDARD_40(
        title = "Standard 40/Sub (160 Qs)",
        subtitle = "40 questions per subject • 120 mins",
        durationMinutes = 120,
        englishCount = 40,
        electiveCount = 40
    ),
    QUICK_20(
        title = "Quick Drill (80 Qs)",
        subtitle = "20 questions per subject • 60 mins",
        durationMinutes = 60,
        englishCount = 20,
        electiveCount = 20
    ),
    SPRINT_10(
        title = "Sprint Drill (40 Qs)",
        subtitle = "10 questions per subject • 30 mins",
        durationMinutes = 30,
        englishCount = 10,
        electiveCount = 10
    ),
    MISTAKE_RETAKE(
        title = "Mistake Bank Retake",
        subtitle = "Targeted drill on missed questions",
        durationMinutes = 25,
        englishCount = 40,
        electiveCount = 40
    ),
    TOPIC_DRILL(
        title = "Topic Mini-Quiz",
        subtitle = "10 focused syllabus questions • 12 mins",
        durationMinutes = 12,
        englishCount = 10,
        electiveCount = 10
    ),
    DAILY_SPRINT(
        title = "Daily JAMB Sprint",
        subtitle = "10 mixed questions • 10 mins",
        durationMinutes = 10,
        englishCount = 3,
        electiveCount = 2
    );

    fun targetCountFor(subjectSlug: String): Int {
        return if (subjectSlug.equals(JambSubject.ENGLISH.slug, ignoreCase = true)) {
            englishCount
        } else {
            electiveCount
        }
    }
}

enum class QuestionSource(val label: String) {
    STARTER("Starter Pack"),
    ALOC("ALOC Past Q"),
    AI_DRILL("AI Topic Drill")
}

object GeminiModelOptions {
    val ALL = listOf(
        "gemini-3.5-flash-lite",
        "gemma-3-27b-it",
        "gemini-3.8-flash",
        "gemini-3.6-flash"
    )
    val DEFAULT = "gemini-3.5-flash-lite"
}

enum class AiProvider(
    val displayName: String,
    val defaultModel: String,
    val defaultBaseUrl: String,
    val apiKeyHint: String,
    val defaultApiKey: String = ""
) {
    GEMINI_1(
        displayName = "Gemini Key 1",
        defaultModel = "gemini-3.5-flash-lite",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/",
        apiKeyHint = "AQ...",
        defaultApiKey = ""
    ),
    GEMINI_2(
        displayName = "Gemini Key 2",
        defaultModel = "gemini-3.5-flash-lite",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/",
        apiKeyHint = "AQ...",
        defaultApiKey = ""
    ),
    GROQ(
        displayName = "Groq",
        defaultModel = "llama-3.3-70b-versatile",
        defaultBaseUrl = "https://api.groq.com/openai/v1/",
        apiKeyHint = "gsk_...",
        defaultApiKey = ""
    ),
    OPENROUTER(
        displayName = "OpenRouter",
        defaultModel = "google/gemma-4-31b-it:free",
        defaultBaseUrl = "https://openrouter.ai/api/v1/",
        apiKeyHint = "sk-or-..."
    ),
    CUSTOM_OPENAI(
        displayName = "Custom Provider (e.g. Groq 2)",
        defaultModel = "gpt-4o-mini",
        defaultBaseUrl = "https://api.openai.com/v1/",
        apiKeyHint = "API Key"
    );

    companion object {
        fun fromName(name: String?): AiProvider {
            return entries.firstOrNull { it.name == name } ?: GEMINI_1
        }
    }
}

data class AiProviderConfig(
    val provider: AiProvider = AiProvider.GEMINI_1,
    val apiKey: String = "",
    val modelName: String = AiProvider.GEMINI_1.defaultModel,
    val customBaseUrl: String = AiProvider.CUSTOM_OPENAI.defaultBaseUrl,
    val geminiVisionApiKey: String = "",
    val geminiVisionModel: String = "gemini-3.5-flash-lite",
    val openrouterApiKey: String = "",
    val openrouterVisionModel: String = "google/gemma-4-31b-it:free"
) {
    val isConfigured: Boolean
        get() = apiKey.isNotBlank() || geminiVisionApiKey.isNotBlank() || openrouterApiKey.isNotBlank()

    val effectiveModel: String
        get() = modelName.trim().ifEmpty { provider.defaultModel }

    val effectiveBaseUrl: String
        get() {
            val raw = if (provider == AiProvider.CUSTOM_OPENAI) {
                customBaseUrl.trim().ifEmpty { provider.defaultBaseUrl }
            } else {
                provider.defaultBaseUrl
            }
            return if (raw.endsWith("/")) raw else "$raw/"
        }
}

data class StudyStreakInfo(
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val lastPracticeEpochDay: Long = -1L,
    val practicedToday: Boolean = false
)

data class SessionScorePoint(
    val sessionIndex: Int,
    val title: String,
    val scoreOutOf400: Int,
    val correct: Int,
    val total: Int,
    val completedAt: Long
)

/** One mock's answering pace, derived from elapsed time / question count. */
data class PacePoint(
    val title: String,
    val secondsPerQuestion: Int,
    val completedAt: Long,
    val totalQuestions: Int
)

data class SubjectProficiencyPoint(
    val subjectSlug: String,
    val shortCode: String,
    val subjectName: String,
    val totalCorrect: Int,
    val totalAttempted: Int,
    val accuracyPercent: Int
)

data class SubjectScoreSummary(
    val subjectSlug: String,
    val subjectName: String,
    val correct: Int,
    val total: Int,
    val scaledOver100: Int
)

sealed interface UiState<out T> {
    data object Idle : UiState<Nothing>
    data object Loading : UiState<Nothing>
    data class Streaming(val partialText: String) : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class ThemeMode(val displayName: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark");

    companion object {
        fun fromName(name: String?): ThemeMode {
            return entries.firstOrNull { it.name == name } ?: SYSTEM
        }
    }
}


