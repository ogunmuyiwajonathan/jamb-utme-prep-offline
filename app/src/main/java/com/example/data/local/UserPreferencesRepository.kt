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
import com.example.data.model.ExamMode
import com.example.data.model.JambSubject
import com.example.data.model.StudyStreakInfo
import com.example.data.model.ThemeMode
import com.example.data.reminder.QuietHours
import com.example.data.reminder.ReminderMath
import com.example.data.reminder.ReminderTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "naijaprep_prefs")

class UserPreferencesRepository(private val context: Context) {

    /** Corrupt or unreadable prefs fall back to defaults instead of stalling every flow. */
    private val preferencesFlow: Flow<Preferences> = context.dataStore.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    private object Keys {
        val SELECTED_SUBJECTS = stringPreferencesKey("selected_subjects")
        val PREFERRED_EXAM_MODE = stringPreferencesKey("preferred_exam_mode")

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

        // One-time import marker for the bundled ALOC asset pack.
        val BUNDLED_ALOC_IMPORT_VERSION = stringPreferencesKey("bundled_aloc_import_version")
        // Signature of the last completed cleanup scan (policy | cycle year | import version).
        val ALOC_CLEANUP_SIGNATURE = stringPreferencesKey("aloc_cleanup_signature")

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
        // Legacy single-time keys kept for safe migration and backward compatibility.
        val REMINDER_HOUR = intPreferencesKey("reminder_hour")
        val REMINDER_MINUTE = intPreferencesKey("reminder_minute")
        val REMINDER_TIMES = stringPreferencesKey("reminder_times")
        val REMINDER_FOLLOW_UP_ENABLED = booleanPreferencesKey("reminder_follow_up_enabled")
        val REMINDER_FOLLOW_UP_INTERVAL_MINUTES = intPreferencesKey("reminder_follow_up_interval_minutes")
        val REMINDER_QUIET_HOURS_ENABLED = booleanPreferencesKey("reminder_quiet_hours_enabled")
        val REMINDER_QUIET_START_MINUTE = intPreferencesKey("reminder_quiet_start_minute")
        val REMINDER_QUIET_END_MINUTE = intPreferencesKey("reminder_quiet_end_minute")
        val REMINDER_INACTIVITY_ENABLED = booleanPreferencesKey("reminder_inactivity_enabled")
        val REMINDER_INACTIVITY_HOURS = intPreferencesKey("reminder_inactivity_hours")
        val REMINDER_DISMISSED_EPOCH_DAY = longPreferencesKey("reminder_dismissed_epoch_day")
        val REMINDER_INACTIVITY_NOTIFIED_EPOCH_DAY = longPreferencesKey("reminder_inactivity_notified_epoch_day")
        val LAST_ACTIVE_EPOCH_MILLIS = longPreferencesKey("last_active_epoch_millis")
        val PLAN_PROGRESS = stringPreferencesKey("plan_progress")
        // Local epoch day the 16-week study plan was started; -1 = not started yet.
        val PLAN_START_EPOCH_DAY = longPreferencesKey("plan_start_epoch_day")
        val FLASHCARD_INTERVALS = stringPreferencesKey("flashcard_intervals")

        // Local epoch day of the last one-day sprint streak repair; -1 = never repaired.
        val LAST_SPRINT_REPAIR_EPOCH_DAY = longPreferencesKey("last_sprint_repair_epoch_day")
    }

    data class ReminderSettings(
        val enabled: Boolean = true,
        val times: List<ReminderTime> = listOf(ReminderTime(18, 30)),
        val followUpEnabled: Boolean = true,
        val followUpIntervalMinutes: Int = 30,
        val quietHoursEnabled: Boolean = true,
        val quietStartMinute: Int = 21 * 60,
        val quietEndMinute: Int = 7 * 60,
        val inactivityNudgeEnabled: Boolean = true,
        val inactivityHours: Int = 24,
        val dismissedEpochDay: Long = -1L,
        val inactivityNotifiedEpochDay: Long = -1L,
        val lastActiveEpochMillis: Long = 0L
    ) {
        val quietHours: QuietHours
            get() = QuietHours(quietHoursEnabled, quietStartMinute, quietEndMinute)

        fun isDismissedOn(epochDay: Long): Boolean = dismissedEpochDay == epochDay

        fun wasInactivityNotifiedOn(epochDay: Long): Boolean =
            inactivityNotifiedEpochDay == epochDay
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

    val preferredExamMode: Flow<ExamMode> = preferencesFlow.map { prefs ->
        val raw = prefs[Keys.PREFERRED_EXAM_MODE]
        ExamMode.entries.firstOrNull { it.name == raw } ?: ExamMode.FULL_UTME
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

    val reminderSettings: Flow<ReminderSettings> = preferencesFlow.map { prefs ->
        val legacyHour = (prefs[Keys.REMINDER_HOUR] ?: 18).coerceIn(0, 23)
        val legacyMinute = (prefs[Keys.REMINDER_MINUTE] ?: 30).coerceIn(0, 59)
        val storedTimes = prefs[Keys.REMINDER_TIMES]
        val times = if (storedTimes == null) {
            // Migrate existing single-time prefs into a one-element list without losing data.
            listOf(ReminderTime(legacyHour, legacyMinute))
        } else {
            ReminderTime.parseList(storedTimes)
        }
        ReminderSettings(
            enabled = prefs[Keys.REMINDERS_ENABLED] ?: true,
            times = times,
            followUpEnabled = prefs[Keys.REMINDER_FOLLOW_UP_ENABLED] ?: true,
            followUpIntervalMinutes = (prefs[Keys.REMINDER_FOLLOW_UP_INTERVAL_MINUTES] ?: 30).coerceIn(5, 240),
            quietHoursEnabled = prefs[Keys.REMINDER_QUIET_HOURS_ENABLED] ?: true,
            quietStartMinute = (prefs[Keys.REMINDER_QUIET_START_MINUTE] ?: (21 * 60)).coerceIn(0, 1439),
            quietEndMinute = (prefs[Keys.REMINDER_QUIET_END_MINUTE] ?: (7 * 60)).coerceIn(0, 1439),
            inactivityNudgeEnabled = prefs[Keys.REMINDER_INACTIVITY_ENABLED] ?: true,
            inactivityHours = (prefs[Keys.REMINDER_INACTIVITY_HOURS] ?: 24)
                .coerceIn(ReminderMath.MIN_INACTIVITY_HOURS, ReminderMath.MAX_INACTIVITY_HOURS),
            dismissedEpochDay = prefs[Keys.REMINDER_DISMISSED_EPOCH_DAY] ?: -1L,
            inactivityNotifiedEpochDay = prefs[Keys.REMINDER_INACTIVITY_NOTIFIED_EPOCH_DAY] ?: -1L,
            lastActiveEpochMillis = prefs[Keys.LAST_ACTIVE_EPOCH_MILLIS] ?: 0L
        )
    }

    val planProgress: Flow<Set<Int>> = preferencesFlow.map { prefs ->
        prefs[Keys.PLAN_PROGRESS].orEmpty()
            .split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..16 }
            .toSet()
    }

    /** Local epoch day the 16-week study plan started, or -1 when not started. */
    val planStartEpochDay: Flow<Long> = preferencesFlow.map { prefs ->
        prefs[Keys.PLAN_START_EPOCH_DAY] ?: -1L
    }

    /**
     * Sets the plan start day to today only when it was never set (< 0).
     * Existing week progress is left untouched.
     */
    suspend fun startStudyPlan(nowMillis: Long = System.currentTimeMillis()) {
        val today = currentLocalEpochDay(nowMillis)
        context.dataStore.edit { prefs ->
            val existing = prefs[Keys.PLAN_START_EPOCH_DAY] ?: -1L
            if (existing < 0L) {
                prefs[Keys.PLAN_START_EPOCH_DAY] = today
            }
        }
    }

    /**
     * Restarts the 16-week plan: clears completed-week progress and sets the start
     * day to today in one atomic DataStore edit.
     */
    suspend fun restartStudyPlan(nowMillis: Long = System.currentTimeMillis()) {
        val today = currentLocalEpochDay(nowMillis)
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.PLAN_PROGRESS)
            prefs[Keys.PLAN_START_EPOCH_DAY] = today
        }
    }

    suspend fun saveReminderSettings(settings: ReminderSettings) {
        val times = settings.times
            .map { it.normalized() }
            .distinct()
            .sortedBy { it.minuteOfDay }
        context.dataStore.edit { prefs ->
            prefs[Keys.REMINDERS_ENABLED] = settings.enabled
            prefs[Keys.REMINDER_TIMES] = ReminderTime.encodeList(times)
            if (times.isNotEmpty()) {
                // Keep legacy keys coherent with the first selected time.
                prefs[Keys.REMINDER_HOUR] = times.first().hour
                prefs[Keys.REMINDER_MINUTE] = times.first().minute
            }
            prefs[Keys.REMINDER_FOLLOW_UP_ENABLED] = settings.followUpEnabled
            prefs[Keys.REMINDER_FOLLOW_UP_INTERVAL_MINUTES] =
                settings.followUpIntervalMinutes.coerceIn(5, 240)
            prefs[Keys.REMINDER_QUIET_HOURS_ENABLED] = settings.quietHoursEnabled
            prefs[Keys.REMINDER_QUIET_START_MINUTE] = settings.quietStartMinute.coerceIn(0, 1439)
            prefs[Keys.REMINDER_QUIET_END_MINUTE] = settings.quietEndMinute.coerceIn(0, 1439)
            prefs[Keys.REMINDER_INACTIVITY_ENABLED] = settings.inactivityNudgeEnabled
            prefs[Keys.REMINDER_INACTIVITY_HOURS] = settings.inactivityHours
                .coerceIn(ReminderMath.MIN_INACTIVITY_HOURS, ReminderMath.MAX_INACTIVITY_HOURS)
            if (settings.enabled) {
                // Changing reminder settings re-arms notifications even after "Done for Today".
                prefs.remove(Keys.REMINDER_DISMISSED_EPOCH_DAY)
            }
        }
    }

    suspend fun saveReminderSettings(enabled: Boolean, hour: Int, minute: Int) {
        val current = reminderSettings.first()
        saveReminderSettings(
            current.copy(
                enabled = enabled,
                times = listOf(ReminderTime(hour, minute).normalized())
            )
        )
    }

    /** Throttled activity timestamp used by the inactivity nudge. */
    suspend fun touchLastActive(nowMillis: Long = System.currentTimeMillis()) {
        context.dataStore.edit { prefs ->
            val previous = prefs[Keys.LAST_ACTIVE_EPOCH_MILLIS] ?: 0L
            if (nowMillis - previous >= 60_000L || nowMillis < previous) {
                prefs[Keys.LAST_ACTIVE_EPOCH_MILLIS] = nowMillis
            }
        }
    }

    /** "Done for Today": suppress reminders for the rest of this local calendar day. */
    suspend fun markRemindersDoneForToday(nowMillis: Long = System.currentTimeMillis()) {
        val today = ReminderMath.localEpochDay(nowMillis)
        context.dataStore.edit { prefs ->
            prefs[Keys.REMINDER_DISMISSED_EPOCH_DAY] = today
        }
    }

    suspend fun clearRemindersDoneForToday() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.REMINDER_DISMISSED_EPOCH_DAY)
        }
    }

    suspend fun markInactivityNotified(nowMillis: Long = System.currentTimeMillis()) {
        val today = ReminderMath.localEpochDay(nowMillis)
        context.dataStore.edit { prefs ->
            prefs[Keys.REMINDER_INACTIVITY_NOTIFIED_EPOCH_DAY] = today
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

    val bundledAlocImportVersion: Flow<String> = preferencesFlow.map { prefs ->
        prefs[Keys.BUNDLED_ALOC_IMPORT_VERSION].orEmpty()
    }

    suspend fun saveBundledAlocImportVersion(version: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.BUNDLED_ALOC_IMPORT_VERSION] = version
        }
    }

    val alocCleanupSignature: Flow<String> = preferencesFlow.map { prefs ->
        prefs[Keys.ALOC_CLEANUP_SIGNATURE].orEmpty()
    }

    suspend fun saveAlocCleanupSignature(signature: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ALOC_CLEANUP_SIGNATURE] = signature
        }
    }

    suspend fun saveSelectedSubjects(subjects: List<String>) {
        val sanitized = JambSubject.ensureEnglishCompulsory(subjects)
        if (sanitized.size != 4) return
        context.dataStore.edit { prefs ->
            prefs[Keys.SELECTED_SUBJECTS] = sanitized.joinToString(",")
        }
    }

    suspend fun savePreferredExamMode(mode: ExamMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PREFERRED_EXAM_MODE] = mode.name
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

    /**
     * Records a finished daily sprint and returns the new consecutive-day count.
     *
     * One missed day (previous sprint exactly two days ago) can be repaired once
     * every 7 days, keeping the streak alive as prev + 1. Larger gaps reset to 1,
     * and recording twice on the same day never double-increments.
     */
    suspend fun recordSprintCompleted(nowMillis: Long = System.currentTimeMillis()): Int {
        val today = currentLocalEpochDay(nowMillis)
        var newStreak = 1
        context.dataStore.edit { prefs ->
            val previousDay = prefs[Keys.LAST_SPRINT_EPOCH_DAY] ?: -1L
            val previousStreak = prefs[Keys.STREAK_CURRENT] ?: 0
            val longest = prefs[Keys.STREAK_LONGEST] ?: 0
            val lastRepairDay = prefs[Keys.LAST_SPRINT_REPAIR_EPOCH_DAY] ?: -1L
            val repairEligible = lastRepairDay < 0L || today - lastRepairDay >= 7L
            var didRepair = false
            newStreak = when {
                previousDay == today -> maxOf(previousStreak, 1)
                previousDay == today - 1L -> previousStreak + 1
                previousDay == today - 2L && previousStreak > 0 && repairEligible -> {
                    didRepair = true
                    previousStreak + 1
                }
                else -> 1
            }
            if (didRepair) {
                prefs[Keys.LAST_SPRINT_REPAIR_EPOCH_DAY] = today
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

    private fun currentLocalEpochDay(nowMillis: Long = System.currentTimeMillis()): Long =
        ReminderMath.localEpochDay(nowMillis)
}
