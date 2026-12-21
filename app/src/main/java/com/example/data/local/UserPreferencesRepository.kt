package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import com.example.data.model.AiProvider
import com.example.data.model.AiProviderConfig
import com.example.data.model.AlocSyncCheckpoint
import com.example.data.model.ExamMode
import com.example.data.model.JambSubject
import com.example.data.model.StudyStreakInfo
import com.example.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.util.Calendar
import java.util.TimeZone

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "naijaprep_prefs")

class UserPreferencesRepository(private val context: Context) {

    companion object {
        // No keys are stored in source. Keys come from DataStore (entered in Settings),
        // a local .env injected at build time, or the user's own GitHub release config.
        const val DEFAULT_ALOC_KEY = ""
    }

    /** Corrupt or unreadable prefs fall back to defaults instead of stalling every flow. */
    private val preferencesFlow: Flow<Preferences> = context.dataStore.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    private object Keys {
        val SELECTED_SUBJECTS = stringPreferencesKey("selected_subjects")
        val ALOC_TOKEN = stringPreferencesKey("aloc_access_token")
        val PREFERRED_EXAM_MODE = stringPreferencesKey("preferred_exam_mode")
        val LAST_ALOC_SYNC_AT = longPreferencesKey("last_aloc_sync_at")

        // Study Streak Keys
        val STREAK_CURRENT = intPreferencesKey("study_streak_current")
        val STREAK_LONGEST = intPreferencesKey("study_streak_longest")
        val STREAK_LAST_EPOCH_DAY = longPreferencesKey("study_streak_last_epoch_day")

        // Multi-Provider AI Keys
        val AI_PROVIDER = stringPreferencesKey("ai_provider")
        val AI_API_KEY = stringPreferencesKey("ai_api_key")
        val AI_MODEL_NAME = stringPreferencesKey("ai_model_name")
        val AI_CUSTOM_BASE_URL = stringPreferencesKey("ai_custom_base_url")
        val GEMINI_VISION_API_KEY = stringPreferencesKey("gemini_vision_api_key")
        val GEMINI_VISION_MODEL = stringPreferencesKey("gemini_vision_model")
        val OPENROUTER_API_KEY = stringPreferencesKey("openrouter_api_key")
        val OPENROUTER_VISION_MODEL = stringPreferencesKey("openrouter_vision_model")
        val USE_CUSTOM_AI_KEYS = booleanPreferencesKey("use_custom_ai_keys")

        // Exam Pomodoro Focus Mode
        val POMODORO_FOCUS_ENABLED = booleanPreferencesKey("pomodoro_focus_enabled")

        // App Appearance Theme Mode
        val THEME_MODE = stringPreferencesKey("theme_mode")

        // Resumable ALOC Sync Checkpoint Keys
        val ALOC_SYNC_MIN_YEAR = intPreferencesKey("aloc_sync_min_year")
        val ALOC_SYNC_ROUND_START_YEAR_IDX = intPreferencesKey("aloc_sync_round_start_year_idx")
        val ALOC_SYNC_SUBJECT_IDX = intPreferencesKey("aloc_sync_subject_idx")
        val ALOC_SYNC_YEAR_IDX = intPreferencesKey("aloc_sync_year_idx")
        val ALOC_SYNC_PAUSED_MID_CYCLE = booleanPreferencesKey("aloc_sync_paused_mid_cycle")
        val ALOC_SYNC_PAUSED_REASON = stringPreferencesKey("aloc_sync_paused_reason")
        val ALOC_SYNC_PAUSED_TOKEN_FP = stringPreferencesKey("aloc_sync_paused_token_fp")
        val ALOC_SYNC_KEY_SWAPPED = booleanPreferencesKey("aloc_sync_key_swapped")
        val ALOC_SYNC_RESUMED_FROM_LABEL = stringPreferencesKey("aloc_sync_resumed_from_label")
        val ALOC_SYNC_SUCCESSFULLY_FETCHED = intPreferencesKey("aloc_sync_successfully_fetched")
        val ALOC_SYNC_TOTAL_EXPECTED = intPreferencesKey("aloc_sync_total_expected")

        // One-time import marker for the bundled ALOC asset pack.
        val BUNDLED_ALOC_IMPORT_VERSION = stringPreferencesKey("bundled_aloc_import_version")

        // Daily 10-question sprint history.
        val LAST_SPRINT_EPOCH_DAY = longPreferencesKey("last_sprint_epoch_day")
        val SPRINT_HISTORY = stringPreferencesKey("sprint_history")

        // First-launch student profile.
        val STUDENT_NAME = stringPreferencesKey("student_name")
        val TARGET_JAMB_SCORE = intPreferencesKey("target_jamb_score")
        val HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("has_completed_onboarding")

        // Topics graduated after scoring 80%+ on their past-question drill.
        val MASTERED_TOPICS = stringPreferencesKey("mastered_topics")

        // 16-week plan and study reminders.
        val REMINDERS_ENABLED = booleanPreferencesKey("reminders_enabled")
        val REMINDER_HOUR = intPreferencesKey("reminder_hour")
        val REMINDER_MINUTE = intPreferencesKey("reminder_minute")
        val PLAN_PROGRESS = stringPreferencesKey("plan_progress")
        val FLASHCARD_INTERVALS = stringPreferencesKey("flashcard_intervals")
    }

    data class SprintInfo(
        val lastSprintEpochDay: Long = -1L,
        val sprintDays: List<Long> = emptyList(),
        val completedToday: Boolean = false
    )

    data class StudentProfile(
        val studentName: String = "",
        val targetJambScore: Int = 280,
        val hasCompletedOnboarding: Boolean = false
    )

    val selectedSubjects: Flow<List<String>> = preferencesFlow.map { prefs ->
        val raw = prefs[Keys.SELECTED_SUBJECTS]
        if (raw.isNullOrBlank()) {
            JambSubject.DEFAULT_FOUR
        } else {
            val parsed = raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            if (parsed.size == 4) JambSubject.ensureEnglishCompulsory(parsed) else JambSubject.DEFAULT_FOUR
        }
    }

    val alocToken: Flow<String> = preferencesFlow.map { prefs ->
        // Settings overrides, then a build-time secret, then the bundled default key.
        prefs[Keys.ALOC_TOKEN]?.takeIf { it.isNotBlank() }
            ?: BuildConfig.ALOC_ACCESS_TOKEN.takeIf { it.isNotBlank() }
            ?: DEFAULT_ALOC_KEY
    }

    val preferredExamMode: Flow<ExamMode> = preferencesFlow.map { prefs ->
        val raw = prefs[Keys.PREFERRED_EXAM_MODE]
        ExamMode.entries.firstOrNull { it.name == raw } ?: ExamMode.FULL_UTME
    }

    val lastAlocSyncAt: Flow<Long> = preferencesFlow.map { prefs ->
        prefs[Keys.LAST_ALOC_SYNC_AT] ?: 0L
    }

    val studyStreakInfo: Flow<StudyStreakInfo> = preferencesFlow.map { prefs ->
        val storedCurrent = prefs[Keys.STREAK_CURRENT] ?: 0
        val storedLongest = prefs[Keys.STREAK_LONGEST] ?: 0
        val lastDay = prefs[Keys.STREAK_LAST_EPOCH_DAY] ?: -1L
        val today = currentLocalEpochDay()

        val effectiveCurrent = when {
            lastDay < 0L -> 0
            today - lastDay <= 1L -> storedCurrent
            else -> 0
        }
        StudyStreakInfo(
            currentStreak = effectiveCurrent,
            longestStreak = maxOf(storedLongest, effectiveCurrent),
            lastPracticeEpochDay = lastDay,
            practicedToday = lastDay == today
        )
    }

    val studentProfile: Flow<StudentProfile> = preferencesFlow.map { prefs ->
        StudentProfile(
            studentName = prefs[Keys.STUDENT_NAME].orEmpty(),
            targetJambScore = (prefs[Keys.TARGET_JAMB_SCORE] ?: 280).coerceIn(160, 400),
            hasCompletedOnboarding = prefs[Keys.HAS_COMPLETED_ONBOARDING] ?: false
        )
    }

    val masteredTopics: Flow<Set<String>> = preferencesFlow.map { prefs ->
        prefs[Keys.MASTERED_TOPICS].orEmpty()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    val reminderSettings: Flow<Triple<Boolean, Int, Int>> = preferencesFlow.map { prefs ->
        Triple(
            prefs[Keys.REMINDERS_ENABLED] ?: true,
            prefs[Keys.REMINDER_HOUR] ?: 18,
            prefs[Keys.REMINDER_MINUTE] ?: 30
        )
    }

    val planProgress: Flow<Set<Int>> = preferencesFlow.map { prefs ->
        prefs[Keys.PLAN_PROGRESS].orEmpty()
            .split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..16 }
            .toSet()
    }

    suspend fun saveReminderSettings(enabled: Boolean, hour: Int, minute: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.REMINDERS_ENABLED] = enabled
            prefs[Keys.REMINDER_HOUR] = hour.coerceIn(0, 23)
            prefs[Keys.REMINDER_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    val flashcardIntervals: Flow<Map<String, Int>> = preferencesFlow.map { prefs ->
        prefs[Keys.FLASHCARD_INTERVALS].orEmpty()
            .split(",")
            .mapNotNull { entry ->
                val parts = entry.split(":")
                if (parts.size == 2) parts[0] to (parts[1].toIntOrNull() ?: 0) else null
            }
            .toMap()
    }

    /** SM-2 style: correct grows the interval, wrong resets it to one day. */
    suspend fun recordFlashcardReview(cardId: String, gotIt: Boolean) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.FLASHCARD_INTERVALS].orEmpty()
                .split(",")
                .mapNotNull { entry ->
                    val parts = entry.split(":")
                    if (parts.size == 2) parts[0] to (parts[1].toIntOrNull() ?: 0) else null
                }.toMap().toMutableMap()
            val previous = current[cardId] ?: 0
            current[cardId] = if (gotIt) (if (previous == 0) 1 else (previous * 2).coerceAtMost(30)) else 0
            prefs[Keys.FLASHCARD_INTERVALS] = current.entries.take(120)
                .joinToString(",") { "${it.key}:${it.value}" }
        }
    }

    suspend fun toggleWeekDone(week: Int) {
        if (week !in 1..16) return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.PLAN_PROGRESS].orEmpty()
                .split(",")
                .mapNotNull { it.trim().toIntOrNull() }
                .toSet()
            val updated = if (week in current) current - week else current + week
            prefs[Keys.PLAN_PROGRESS] = updated.sorted().take(16).joinToString(",")
        }
    }

    suspend fun markTopicMastered(subjectSlug: String, topic: String) {
        val key = "$subjectSlug|$topic"
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.MASTERED_TOPICS].orEmpty()
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
            prefs[Keys.MASTERED_TOPICS] = (current + key).take(120).joinToString(",")
        }
    }

    suspend fun saveStudentProfile(
        name: String,
        targetScore: Int,
        subjects: List<String>? = null
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.STUDENT_NAME] = name.trim().take(40)
            prefs[Keys.TARGET_JAMB_SCORE] = targetScore.coerceIn(160, 400)
            prefs[Keys.HAS_COMPLETED_ONBOARDING] = true
            if (subjects != null && subjects.size == 4) {
                prefs[Keys.SELECTED_SUBJECTS] = ensureEnglishCompulsory(subjects).joinToString(",")
            }
        }
    }

    private fun ensureEnglishCompulsory(subjects: List<String>): List<String> {
        val english = JambSubject.ENGLISH.slug
        val distinct = subjects.map { it.trim().lowercase() }.distinct()
        val result = mutableListOf(english)
        distinct.filter { it != english }.take(3).forEach { result.add(it) }
        return result.take(4)
    }

    val sprintInfo: Flow<SprintInfo> = preferencesFlow.map { prefs ->
        val history = prefs[Keys.SPRINT_HISTORY].orEmpty()
            .split(",")
            .mapNotNull { it.trim().toLongOrNull() }
            .distinct()
            .sorted()
        SprintInfo(
            lastSprintEpochDay = prefs[Keys.LAST_SPRINT_EPOCH_DAY] ?: -1L,
            sprintDays = history,
            completedToday = (prefs[Keys.LAST_SPRINT_EPOCH_DAY] ?: -1L) == currentLocalEpochDay()
        )
    }

    val aiProviderConfig: Flow<AiProviderConfig> = preferencesFlow.map { prefs ->
        val rawProvider = prefs[Keys.AI_PROVIDER]
        val provider = if (rawProvider.isNullOrBlank()) AiProvider.GEMINI_1 else AiProvider.fromName(rawProvider)
        val apiKey = prefs[Keys.AI_API_KEY]?.takeIf { it.isNotBlank() } ?: ""
        val model = prefs[Keys.AI_MODEL_NAME]?.takeIf { it.isNotBlank() } ?: provider.defaultModel
        val baseUrl = prefs[Keys.AI_CUSTOM_BASE_URL]?.takeIf { it.isNotBlank() }
            ?: provider.defaultBaseUrl
        val geminiVisionKey = prefs[Keys.GEMINI_VISION_API_KEY]?.takeIf { it.isNotBlank() } ?: ""
        val geminiVisionModel = prefs[Keys.GEMINI_VISION_MODEL]?.takeIf { it.isNotBlank() } ?: "gemini-3.5-flash-lite"
        val openrouterKey = prefs[Keys.OPENROUTER_API_KEY]?.takeIf { it.isNotBlank() } ?: ""
        val openrouterVision = prefs[Keys.OPENROUTER_VISION_MODEL]?.takeIf { it.isNotBlank() } ?: "google/gemma-4-31b-it:free"
        AiProviderConfig(
            provider = provider,
            apiKey = apiKey,
            modelName = model,
            customBaseUrl = baseUrl,
            geminiVisionApiKey = geminiVisionKey,
            geminiVisionModel = geminiVisionModel,
            openrouterApiKey = openrouterKey,
            openrouterVisionModel = openrouterVision
        )
    }

    /** OFF by default: requests then use the build-time keys embedded in the APK. */
    val useCustomAiKeys: Flow<Boolean> = preferencesFlow.map { prefs ->
        prefs[Keys.USE_CUSTOM_AI_KEYS] ?: false
    }

    /**
     * Keys actually sent to AI providers. The raw [aiProviderConfig] (used by Settings)
     * deliberately stays empty so built-in keys are never shown or prefilled in the UI.
     */
    val effectiveAiProviderConfig: Flow<AiProviderConfig> = combine(
        aiProviderConfig,
        useCustomAiKeys
    ) { config, useCustom ->
        if (useCustom) config else config.copy(
            apiKey = BuildConfig.BUILTIN_GEMINI_API_KEY,
            geminiVisionApiKey = BuildConfig.BUILTIN_GEMINI_API_KEY,
            openrouterApiKey = BuildConfig.BUILTIN_OPENROUTER_API_KEY
        )
    }

    val pomodoroFocusEnabled: Flow<Boolean> = preferencesFlow.map { prefs ->
        prefs[Keys.POMODORO_FOCUS_ENABLED] ?: false
    }

    val themeMode: Flow<ThemeMode> = preferencesFlow.map { prefs ->
        ThemeMode.fromName(prefs[Keys.THEME_MODE])
    }

    val alocSyncCheckpoint: Flow<AlocSyncCheckpoint> = preferencesFlow.map { prefs ->
        AlocSyncCheckpoint(
            windowMinYear = prefs[Keys.ALOC_SYNC_MIN_YEAR] ?: 0,
            roundStartYearIndex = prefs[Keys.ALOC_SYNC_ROUND_START_YEAR_IDX] ?: 0,
            subjectIndex = prefs[Keys.ALOC_SYNC_SUBJECT_IDX] ?: 0,
            yearIndex = prefs[Keys.ALOC_SYNC_YEAR_IDX] ?: 0,
            isPausedMidCycle = prefs[Keys.ALOC_SYNC_PAUSED_MID_CYCLE] ?: false,
            pausedReason = prefs[Keys.ALOC_SYNC_PAUSED_REASON].orEmpty(),
            pausedTokenFingerprint = prefs[Keys.ALOC_SYNC_PAUSED_TOKEN_FP].orEmpty(),
            keySwapped = prefs[Keys.ALOC_SYNC_KEY_SWAPPED] ?: false,
            resumedFromLabel = prefs[Keys.ALOC_SYNC_RESUMED_FROM_LABEL].orEmpty(),
            successfullyFetchedCount = prefs[Keys.ALOC_SYNC_SUCCESSFULLY_FETCHED] ?: 0,
            totalExpectedCount = prefs[Keys.ALOC_SYNC_TOTAL_EXPECTED] ?: 0
        )
    }

    val bundledAlocImportVersion: Flow<String> = preferencesFlow.map { prefs ->
        prefs[Keys.BUNDLED_ALOC_IMPORT_VERSION].orEmpty()
    }

    suspend fun saveBundledAlocImportVersion(version: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.BUNDLED_ALOC_IMPORT_VERSION] = version
        }
    }

    suspend fun saveSelectedSubjects(subjects: List<String>) {
        val sanitized = JambSubject.ensureEnglishCompulsory(subjects)
        if (sanitized.size != 4) return
        context.dataStore.edit { prefs ->
            prefs[Keys.SELECTED_SUBJECTS] = sanitized.joinToString(",")
        }
    }

    suspend fun saveAlocToken(token: String) {
        val clean = token.trim()
        val newFp = AlocSyncCheckpoint.tokenFingerprint(clean)
        context.dataStore.edit { prefs ->
            prefs[Keys.ALOC_TOKEN] = clean
            val pausedFp = prefs[Keys.ALOC_SYNC_PAUSED_TOKEN_FP].orEmpty()
            val hasCursor = (prefs[Keys.ALOC_SYNC_PAUSED_MID_CYCLE] ?: false) ||
                (prefs[Keys.ALOC_SYNC_ROUND_START_YEAR_IDX] ?: 0) > 0 ||
                (prefs[Keys.ALOC_SYNC_SUBJECT_IDX] ?: 0) > 0 ||
                (prefs[Keys.ALOC_SYNC_YEAR_IDX] ?: 0) > 0
            if (hasCursor && clean.isNotEmpty() && pausedFp.isNotEmpty() && newFp != pausedFp) {
                prefs[Keys.ALOC_SYNC_KEY_SWAPPED] = true
            }
        }
    }

    suspend fun savePreferredExamMode(mode: ExamMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PREFERRED_EXAM_MODE] = mode.name
        }
    }

    suspend fun recordAlocSyncTimestamp(timestamp: Long = System.currentTimeMillis()) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_ALOC_SYNC_AT] = timestamp
        }
    }

    suspend fun recordCompletedPracticeSession(nowMillis: Long = System.currentTimeMillis()): Int {
        val today = currentLocalEpochDay(nowMillis)
        var updatedStreak = 1
        context.dataStore.edit { prefs ->
            val prevStreak = prefs[Keys.STREAK_CURRENT] ?: 0
            val prevLongest = prefs[Keys.STREAK_LONGEST] ?: 0
            val lastDay = prefs[Keys.STREAK_LAST_EPOCH_DAY] ?: -1L

            updatedStreak = when {
                lastDay == today -> maxOf(prevStreak, 1)
                lastDay == today - 1L -> prevStreak + 1
                else -> 1
            }

            prefs[Keys.STREAK_CURRENT] = updatedStreak
            prefs[Keys.STREAK_LONGEST] = maxOf(prevLongest, updatedStreak)
            prefs[Keys.STREAK_LAST_EPOCH_DAY] = today
        }
        return updatedStreak
    }

    suspend fun saveUseCustomAiKeys(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.USE_CUSTOM_AI_KEYS] = enabled
        }
    }

    suspend fun saveAiProviderConfig(config: AiProviderConfig) {
        context.dataStore.edit { prefs ->
            prefs[Keys.AI_PROVIDER] = config.provider.name
            prefs[Keys.AI_API_KEY] = config.apiKey.trim()
            prefs[Keys.AI_MODEL_NAME] = config.effectiveModel
            prefs[Keys.AI_CUSTOM_BASE_URL] = config.customBaseUrl.trim()
                .ifEmpty { AiProvider.CUSTOM_OPENAI.defaultBaseUrl }
            prefs[Keys.GEMINI_VISION_API_KEY] = config.geminiVisionApiKey.trim()
            prefs[Keys.GEMINI_VISION_MODEL] = config.geminiVisionModel.trim().ifEmpty { "gemini-3.5-flash-lite" }
            prefs[Keys.OPENROUTER_API_KEY] = config.openrouterApiKey.trim()
            prefs[Keys.OPENROUTER_VISION_MODEL] = config.openrouterVisionModel.trim()
                .ifEmpty { "google/gemma-4-31b-it:free" }
        }
    }

    suspend fun savePomodoroFocusEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.POMODORO_FOCUS_ENABLED] = enabled
        }
    }

    /** Records a finished daily sprint and returns the new consecutive-day count. */
    suspend fun recordSprintCompleted(nowMillis: Long = System.currentTimeMillis()): Int {
        val today = currentLocalEpochDay(nowMillis)
        var newStreak = 1
        context.dataStore.edit { prefs ->
            val previousDay = prefs[Keys.LAST_SPRINT_EPOCH_DAY] ?: -1L
            val previousStreak = prefs[Keys.STREAK_CURRENT] ?: 0
            val longest = prefs[Keys.STREAK_LONGEST] ?: 0
            newStreak = when {
                previousDay == today -> maxOf(previousStreak, 1)
                previousDay == today - 1L -> previousStreak + 1
                else -> 1
            }
            prefs[Keys.LAST_SPRINT_EPOCH_DAY] = today
            prefs[Keys.STREAK_CURRENT] = newStreak
            prefs[Keys.STREAK_LONGEST] = maxOf(longest, newStreak)
            val history = prefs[Keys.SPRINT_HISTORY].orEmpty()
                .split(",")
                .mapNotNull { it.trim().toLongOrNull() }
                .toSet() + today
            prefs[Keys.SPRINT_HISTORY] = history.sorted().take(60).joinToString(",")
        }
        return newStreak
    }

    suspend fun saveThemeMode(mode: ThemeMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun saveAlocSyncCheckpoint(checkpoint: AlocSyncCheckpoint) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ALOC_SYNC_MIN_YEAR] = checkpoint.windowMinYear
            prefs[Keys.ALOC_SYNC_ROUND_START_YEAR_IDX] = checkpoint.roundStartYearIndex
            prefs[Keys.ALOC_SYNC_SUBJECT_IDX] = checkpoint.subjectIndex
            prefs[Keys.ALOC_SYNC_YEAR_IDX] = checkpoint.yearIndex
            prefs[Keys.ALOC_SYNC_PAUSED_MID_CYCLE] = checkpoint.isPausedMidCycle
            prefs[Keys.ALOC_SYNC_PAUSED_REASON] = checkpoint.pausedReason
            prefs[Keys.ALOC_SYNC_PAUSED_TOKEN_FP] = checkpoint.pausedTokenFingerprint
            prefs[Keys.ALOC_SYNC_KEY_SWAPPED] = checkpoint.keySwapped
            prefs[Keys.ALOC_SYNC_RESUMED_FROM_LABEL] = checkpoint.resumedFromLabel
            prefs[Keys.ALOC_SYNC_SUCCESSFULLY_FETCHED] = checkpoint.successfullyFetchedCount
            prefs[Keys.ALOC_SYNC_TOTAL_EXPECTED] = checkpoint.totalExpectedCount
        }
    }

    suspend fun clearAlocSyncCheckpoint() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.ALOC_SYNC_MIN_YEAR)
            prefs.remove(Keys.ALOC_SYNC_ROUND_START_YEAR_IDX)
            prefs.remove(Keys.ALOC_SYNC_SUBJECT_IDX)
            prefs.remove(Keys.ALOC_SYNC_YEAR_IDX)
            prefs.remove(Keys.ALOC_SYNC_PAUSED_MID_CYCLE)
            prefs.remove(Keys.ALOC_SYNC_PAUSED_REASON)
            prefs.remove(Keys.ALOC_SYNC_PAUSED_TOKEN_FP)
            prefs.remove(Keys.ALOC_SYNC_KEY_SWAPPED)
            prefs.remove(Keys.ALOC_SYNC_RESUMED_FROM_LABEL)
            prefs.remove(Keys.ALOC_SYNC_SUCCESSFULLY_FETCHED)
            prefs.remove(Keys.ALOC_SYNC_TOTAL_EXPECTED)
        }
    }

    private fun currentLocalEpochDay(nowMillis: Long = System.currentTimeMillis()): Long {
        val localCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val utcMidnight = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(
                localCal.get(Calendar.YEAR),
                localCal.get(Calendar.MONTH),
                localCal.get(Calendar.DAY_OF_MONTH),
                0,
                0,
                0
            )
        }
        return utcMidnight.timeInMillis / 86_400_000L
    }
}
