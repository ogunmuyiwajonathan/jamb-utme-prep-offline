package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.ai.AiStreamChunk
import com.example.data.ai.AiTutorRepository
import com.example.data.ai.CoachTurn
import com.example.data.ai.StudentContext
import com.example.data.ai.TopicDrillResult
import com.example.data.local.ActiveExamDao
import com.example.data.local.ActiveExamEntity
import com.example.data.local.BundledAlocImporter
import com.example.data.local.AiCacheDao
import com.example.data.local.AiDrillPackSummary
import com.example.data.local.BookmarkDao
import com.example.data.local.BookmarkedQuestionEntity
import com.example.data.local.CachedAiExplanationEntity
import com.example.data.local.ExamHistoryDao
import com.example.data.local.ExamHistoryEntity
import com.example.data.local.FlaggedQuestionDao
import com.example.data.local.FlaggedQuestionEntity
import com.example.data.local.MistakeDao
import com.example.data.local.MistakeEntryEntity
import com.example.data.local.MistakeSubjectTuple
import com.example.data.local.MistakeTopicTuple
import com.example.data.local.MistakeWithQuestion
import com.example.data.local.NaijaPrepDatabase
import com.example.data.local.QuestionDao
import com.example.data.local.QuestionEntity
import com.example.data.local.QuestionReportDao
import com.example.data.local.QuestionReportEntity
import com.example.data.local.StarterQuestionSeeder
import com.example.data.local.SubjectCountTuple
import com.example.data.local.TopicLessonDao
import com.example.data.local.CachedTopicLessonEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.YearCountTuple
import com.example.data.model.AiProvider
import com.example.data.model.AiProviderConfig
import com.example.data.model.ExamMode
import com.example.data.model.JambSubject
import com.example.data.model.QuestionSearchFilters
import com.example.data.model.QuestionSearchPage
import com.example.data.model.StudyStreakInfo
import com.example.data.model.SubjectScoreSummary
import com.example.data.model.ThemeMode
import com.example.data.remote.AlocSyllabusPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

data class LoadedExamSession(
    val entity: ActiveExamEntity,
    val subjects: List<String>,
    val questionsBySubject: Map<String, List<QuestionEntity>>,
    val answers: Map<String, String>,
    val flaggedIds: Set<String>
)

class StudyRepository(
    private val questionDao: QuestionDao,
    private val mistakeDao: MistakeDao,
    private val activeExamDao: ActiveExamDao,
    private val examHistoryDao: ExamHistoryDao,
    private val bookmarkDao: BookmarkDao,
    private val aiCacheDao: AiCacheDao,
    private val topicLessonDao: TopicLessonDao,
    private val prefsRepo: UserPreferencesRepository,
    val aiTutorRepository: AiTutorRepository,
    private val bundledImporter: BundledAlocImporter? = null,
    private val flagDao: FlaggedQuestionDao? = null,
    private val reportDao: QuestionReportDao? = null,
    /** When present, exam grading writes run in one Room transaction (one fsync). */
    private val database: NaijaPrepDatabase? = null
) {
    val selectedSubjects: Flow<List<String>> = prefsRepo.selectedSubjects
    val preferredExamMode: Flow<ExamMode> = prefsRepo.preferredExamMode
    val studyStreakInfo: Flow<StudyStreakInfo> = prefsRepo.studyStreakInfo
    val studentProfile: Flow<UserPreferencesRepository.StudentProfile> = prefsRepo.studentProfile
    val masteredTopics: Flow<Set<String>> = prefsRepo.masteredTopics
    val reminderSettings: Flow<UserPreferencesRepository.ReminderSettings> = prefsRepo.reminderSettings
    val planProgress: Flow<Set<Int>> = prefsRepo.planProgress
    val planStartEpochDay: Flow<Long> = prefsRepo.planStartEpochDay
    val aiProviderConfig: Flow<AiProviderConfig> = prefsRepo.aiProviderConfig
    val useCustomAiKeys: Flow<Boolean> = prefsRepo.useCustomAiKeys
    val pomodoroFocusEnabled: Flow<Boolean> = prefsRepo.pomodoroFocusEnabled
    val themeMode: Flow<ThemeMode> = prefsRepo.themeMode

    val subjectCounts: Flow<List<SubjectCountTuple>> = questionDao.observeSubjectCounts()

    /** Offline years already cached on-device, scoped to the user's currently selected subjects. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val offlineYearCounts: Flow<List<YearCountTuple>> = prefsRepo.selectedSubjects.flatMapLatest { subjects ->
        if (subjects.isEmpty()) {
            questionDao.observeAlocYearCounts()
        } else {
            questionDao.observeAlocYearCountsForSubjects(subjects)
        }
    }
    val unmasteredMistakes: Flow<List<MistakeWithQuestion>> =
        mistakeDao.observeUnmasteredMistakes().map { mistakes ->
            mistakes.filter { it.question?.isEligibleForStudents() == true }
        }
    val activeExam: Flow<ActiveExamEntity?> = activeExamDao.observeActiveExam()
    val recentHistory: Flow<List<ExamHistoryEntity>> = examHistoryDao.observeRecentHistory()
    val allHistory: Flow<List<ExamHistoryEntity>> = examHistoryDao.observeAllHistory()

    suspend fun clearExamHistory() = examHistoryDao.deleteAllHistory()
    val aiDrillPacks: Flow<List<AiDrillPackSummary>> = questionDao.observeAiDrillPacks()
    val bookmarks: Flow<List<BookmarkedQuestionEntity>> = bookmarkDao.observeBookmarks()
    val bookmarkCount: Flow<Int> = bookmarkDao.observeBookmarkCount()
    val sprintInfo: Flow<UserPreferencesRepository.SprintInfo> = prefsRepo.sprintInfo
    val flaggedIds: Flow<Set<String>> =
        (flagDao?.observeFlagged() ?: flowOf(emptyList<FlaggedQuestionEntity>()))
            .map { rows -> rows.map { it.questionId }.toSet() }
    val flaggedCount: Flow<Int> = flagDao?.observeFlaggedCount() ?: flowOf(0)
    val reports: Flow<List<QuestionReportEntity>> =
        reportDao?.observeReports() ?: flowOf(emptyList())

    companion object {
        /** Bump when the cleanup rules change so the scan re-runs once on next launch. */
        private const val ALOC_CLEANUP_POLICY_VERSION = "cleanup-v3"

        /** Parsed offline question lists, reused when switching subjects/topics. */
        private val parsedOfflineCache = ConcurrentHashMap<String, List<QuestionEntity>>()

        suspend fun cachedQuestions(
            key: String,
            loader: suspend () -> List<QuestionEntity>
        ): List<QuestionEntity> = withContext(Dispatchers.IO) {
            parsedOfflineCache.getOrPut(key) { loader() }
        }

        fun clearParsedOfflineCache() {
            parsedOfflineCache.clear()
        }
    }

    suspend fun ensureStarterQuestionsSeeded() = withContext(Dispatchers.IO) {
        if (questionDao.countTotal() == 0) {
            questionDao.upsertAll(StarterQuestionSeeder.buildStarterQuestions())
        }
        // Asset reads + JSON parsing happen off the main thread, exactly once per pack version.
        bundledImporter?.importIfNeeded()
        // The cleanup scan loads every ALOC question row, so only run it when the
        // import version, exam-cycle year or cleanup policy actually changed.
        val cleanupSignature = "$ALOC_CLEANUP_POLICY_VERSION|${AlocSyllabusPolicy.currentYear()}|" +
            prefsRepo.bundledAlocImportVersion.first()
        if (prefsRepo.alocCleanupSignature.first() != cleanupSignature) {
            cleanupOutdatedAlocQuestions()
            prefsRepo.saveAlocCleanupSignature(cleanupSignature)
        }
        clearParsedOfflineCache()
    }

    suspend fun cleanupOutdatedAlocQuestions(
        referenceYear: Int = AlocSyllabusPolicy.currentYear()
    ): Int {
        val minYear = AlocSyllabusPolicy.minAllowedYear(referenceYear)
        val allAloc = questionDao.getAllAlocQuestions()
        val outdatedIds = allAloc.filter { q ->
            // Bundled biology only exists in the legacy 2003–2012 range, so it
            // uses its own floor. Bundled English 2013/2014 cells also predate
            // the 2015 floor; anything else stays on the rolling-window floor.
            val floor = when {
                q.subject.equals("biology", ignoreCase = true) ->
                    minOf(minYear, AlocSyllabusPolicy.LEGACY_BIOLOGY_MIN_YEAR)
                q.subject.equals("english", ignoreCase = true) ->
                    minOf(minYear, AlocSyllabusPolicy.BUNDLED_ENGLISH_MIN_YEAR)
                else -> minYear
            }
            !AlocSyllabusPolicy.isWithinRollingWindow(q.year, floor) ||
                !q.isCompleteForStudents() ||
                AlocSyllabusPolicy.isOutdatedEnglishNovelQuestion(
                    subjectSlug = q.subject,
                    questionHtml = q.questionHtml,
                    section = q.section,
                    options = listOf(q.optionA, q.optionB, q.optionC, q.optionD),
                    explanation = q.baseExplanation,
                    examYear = AlocSyllabusPolicy.parseExamYear(q.year)
                )
        }.map { it.id }

        if (outdatedIds.isNotEmpty()) {
            outdatedIds.chunked(500).forEach { chunk ->
                questionDao.deleteQuestionsByIds(chunk)
                mistakeDao.deleteMistakesByQuestionIds(chunk)
            }
        }
        return outdatedIds.size
    }

    suspend fun saveSelectedSubjects(subjects: List<String>) = prefsRepo.saveSelectedSubjects(subjects)

    suspend fun savePreferredExamMode(mode: ExamMode) = prefsRepo.savePreferredExamMode(mode)

    suspend fun saveAiProviderConfig(config: AiProviderConfig) = prefsRepo.saveAiProviderConfig(config)

    suspend fun savePomodoroFocusEnabled(enabled: Boolean) = prefsRepo.savePomodoroFocusEnabled(enabled)

    suspend fun saveThemeMode(mode: ThemeMode) = prefsRepo.saveThemeMode(mode)

    suspend fun saveUseCustomAiKeys(enabled: Boolean) = prefsRepo.saveUseCustomAiKeys(enabled)

    suspend fun testAiProviderConnection(config: AiProviderConfig): Result<String> {
        return aiTutorRepository.testConnection(config)
    }

    /** Lightweight connectivity check for the keys compiled into this APK. */
    suspend fun testBuiltInAiKeys(): Result<String> = withContext(Dispatchers.IO) {
        val geminiKey = com.example.BuildConfig.BUILTIN_GEMINI_API_KEY.trim()
        val openRouterKey = com.example.BuildConfig.BUILTIN_OPENROUTER_API_KEY.trim()
        if (geminiKey.isEmpty() && openRouterKey.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("No built-in AI keys were compiled into this APK.")
            )
        }
        val parts = mutableListOf<String>()
        var failures = 0
        if (geminiKey.isNotEmpty()) {
            val config = AiProviderConfig(
                provider = AiProvider.GEMINI_1,
                apiKey = geminiKey,
                modelName = "gemini-3.5-flash-lite"
            )
            val result = runCatching { aiTutorRepository.testConnection(config).getOrThrow() }
            parts += if (result.isSuccess) "Gemini Text: Connected ✓" else "Gemini Text: Failed"
            if (result.isFailure) failures++
        }
        if (openRouterKey.isNotEmpty()) {
            val config = AiProviderConfig(
                provider = AiProvider.OPENROUTER,
                apiKey = openRouterKey,
                openrouterApiKey = openRouterKey,
                openrouterVisionModel = "google/gemma-4-31b-it:free"
            )
            val result = runCatching { aiTutorRepository.testConnection(config).getOrThrow() }
            parts += if (result.isSuccess) "OpenRouter Vision: Connected ✓" else "OpenRouter Vision: Failed"
            if (result.isFailure) failures++
        }
        val message = parts.joinToString(" | ")
        if (failures == parts.size) Result.failure(IllegalStateException(message)) else Result.success(message)
    }

    suspend fun startStandardExam(mode: ExamMode, isPracticeMode: Boolean = false, examYear: String = "AUTO"): Result<LoadedExamSession> {
        ensureStarterQuestionsSeeded()
        val subjects = prefsRepo.selectedSubjects.first()
        val idsBySubject = linkedMapOf<String, List<String>>()

        for (slug in subjects) {
            val allForSubject = questionDao.getQuestionsForSubject(slug)
                .filter { it.isEligibleForStudents() }
            val available = if (examYear == "AUTO") {
                allForSubject
            } else {
                allForSubject.filter { it.year == examYear }.ifEmpty { allForSubject }
            }
            if (available.isNotEmpty()) {
                val target = mode.targetCountFor(slug)
                val picked = available.shuffled().take(target).map { it.id }
                idsBySubject[slug] = picked
            } else {
                idsBySubject[slug] = emptyList()
            }
        }

        val totalSelected = idsBySubject.values.sumOf { it.size }
        if (totalSelected == 0) {
            return Result.failure(
                IllegalStateException("No offline questions cached for your selected subjects yet. Open Settings to check your subjects.")
            )
        }

        val titleText = if (isPracticeMode) "${mode.title} (Practice)" else mode.title
        val firstNonEmptySubject = subjects.firstOrNull { !idsBySubject[it].isNullOrEmpty() } ?: subjects.first()
        val entity = ActiveExamEntity(
            id = 1,
            mode = mode.name,
            title = titleText,
            subjectsCsv = subjects.joinToString(","),
            questionIdsBySubjectJson = encodeIdsBySubject(idsBySubject),
            answersJson = "{}",
            flaggedIdsJson = "[]",
            remainingSeconds = mode.durationMinutes * 60,
            currentSubject = firstNonEmptySubject,
            currentIndexInSubject = 0,
            isSubmitted = false,
            isPracticeMode = isPracticeMode,
            elapsedSeconds = 0
        )
        activeExamDao.saveActiveExam(entity)
        return loadActiveExamSession()
    }

    suspend fun startCustomExam(
        englishQuestionCount: Int,
        otherQuestionCount: Int,
        timeMinutes: Int,
        isPracticeMode: Boolean = false,
        examYear: String = "AUTO",
        subjects: List<String>? = null
    ): Result<LoadedExamSession> {
        ensureStarterQuestionsSeeded()
        // Practice may pass more than the saved 4-subject UTME combination
        // explicitly; custom exam falls back to the persisted combo when none is given.
        val subjectList = subjects
            ?.map { it.trim().lowercase() }
            ?.filter { slug -> JambSubject.entries.any { it.slug == slug } }
            ?.distinct()
            ?.takeIf { it.isNotEmpty() }
            ?: prefsRepo.selectedSubjects.first()
        val idsBySubject = linkedMapOf<String, List<String>>()

        for (slug in subjectList) {
            val allForSubject = questionDao.getQuestionsForSubject(slug)
                .filter { it.isEligibleForStudents() }
            val available = if (examYear == "AUTO") {
                allForSubject
            } else {
                allForSubject.filter { it.year == examYear }.ifEmpty { allForSubject }
            }
            if (available.isNotEmpty()) {
                // English uses its own count; every other subject uses the shared count.
                val target = (if (slug == JambSubject.ENGLISH.slug) englishQuestionCount else otherQuestionCount)
                    .coerceAtLeast(1)
                val picked = available.shuffled().take(target).map { it.id }
                idsBySubject[slug] = picked
            } else {
                idsBySubject[slug] = emptyList()
            }
        }

        val totalSelected = idsBySubject.values.sumOf { it.size }
        if (totalSelected == 0) {
            return Result.failure(
                IllegalStateException("No offline questions cached for your selected subjects yet.")
            )
        }

        val titleText = if (isPracticeMode) "Custom Practice ($totalSelected Qs)" else "Custom Exam ($totalSelected Qs)"
        val firstNonEmptySubject = subjectList.firstOrNull { !idsBySubject[it].isNullOrEmpty() } ?: subjectList.first()
        val entity = ActiveExamEntity(
            id = 1,
            mode = ExamMode.QUICK_20.name,
            title = titleText,
            subjectsCsv = subjectList.joinToString(","),
            questionIdsBySubjectJson = encodeIdsBySubject(idsBySubject),
            answersJson = "{}",
            flaggedIdsJson = "[]",
            remainingSeconds = timeMinutes * 60,
            currentSubject = firstNonEmptySubject,
            currentIndexInSubject = 0,
            isSubmitted = false,
            isPracticeMode = isPracticeMode,
            elapsedSeconds = 0
        )
        activeExamDao.saveActiveExam(entity)
        return loadActiveExamSession()
    }

    suspend fun startMistakeRetake(
        subjectFilter: String? = null,
        minWrongCount: Int = 1,
        drillTitle: String? = null
    ): Result<LoadedExamSession> {
        val mistakes = mistakeDao.getUnmasteredMistakesOnce()
            .filter { it.question?.isEligibleForStudents() == true }
            .filter { subjectFilter == null || it.entry.subject == subjectFilter }
            .filter { it.entry.wrongCount >= minWrongCount }

        if (mistakes.isEmpty()) {
            return Result.failure(
                IllegalStateException(
                    if (minWrongCount > 1) {
                        "No repeat offenders yet — questions missed twice or more will appear here."
                    } else {
                        "Your Mistake Bank is currently empty."
                    }
                )
            )
        }

        val grouped = mistakes.groupBy { it.entry.subject }
        val subjects = grouped.keys.toList()
        val idsBySubject = grouped.mapValues { (_, list) -> list.mapNotNull { it.question?.id } }
        val totalCount = idsBySubject.values.sumOf { it.size }

        val entity = ActiveExamEntity(
            id = 1,
            mode = ExamMode.MISTAKE_RETAKE.name,
            title = drillTitle ?: "Mistake Bank Retake ($totalCount Qs)",
            subjectsCsv = subjects.joinToString(","),
            questionIdsBySubjectJson = encodeIdsBySubject(idsBySubject),
            answersJson = "{}",
            flaggedIdsJson = "[]",
            remainingSeconds = (totalCount * 60).coerceIn(300, 3600),
            currentSubject = subjects.first(),
            currentIndexInSubject = 0,
            isSubmitted = false
        )
        activeExamDao.saveActiveExam(entity)
        return loadActiveExamSession()
    }

    suspend fun generateAndSaveTopicDrill(subjectSlug: String, topic: String): Result<TopicDrillResult> {
        val result = aiTutorRepository.generateTopicDrill(subjectSlug, topic, count = 10)
        result.onSuccess { drill ->
            questionDao.upsertAll(drill.questions)
        }
        return result
    }

    suspend fun startSavedTopicDrill(subjectSlug: String, topic: String): Result<LoadedExamSession> {
        val questions = questionDao.getAiDrillQuestions(subjectSlug, topic)
            .filter { it.isEligibleForStudents() }
        if (questions.isEmpty()) {
            return Result.failure(IllegalStateException("No saved drill questions found for $topic."))
        }
        val idsBySubject = mapOf(subjectSlug to questions.map { it.id })
        val entity = ActiveExamEntity(
            id = 1,
            mode = ExamMode.TOPIC_DRILL.name,
            title = "Topic Drill: $topic",
            subjectsCsv = subjectSlug,
            questionIdsBySubjectJson = encodeIdsBySubject(idsBySubject),
            answersJson = "{}",
            flaggedIdsJson = "[]",
            remainingSeconds = ExamMode.TOPIC_DRILL.durationMinutes * 60,
            currentSubject = subjectSlug,
            currentIndexInSubject = 0,
            isSubmitted = false
        )
        activeExamDao.saveActiveExam(entity)
        return loadActiveExamSession()
    }

    /** Cached past-question counts per topic for the Practice-by-Topic page. */
    suspend fun getPastTopicCounts(subjectSlug: String): Map<String, Int> =
        questionDao.getQuestionsForSubject(subjectSlug)
            .filter { it.source.equals("ALOC", ignoreCase = true) && it.isEligibleForStudents() }
            .groupingBy { it.topic }
            .eachCount()

    /** Start a timed practice session from cached past questions for one JAMB topic. */
    suspend fun startPastQuestionTopicDrill(
        subjectSlug: String,
        topic: String,
        questionCount: Int = 20
    ): Result<LoadedExamSession> {
        val questions = questionDao.getPastQuestionsForTopic(subjectSlug, topic)
            .filter { it.isEligibleForStudents() }
            .shuffled()
            .take(questionCount.coerceAtLeast(1))
        if (questions.isEmpty()) {
            return Result.failure(
                IllegalStateException("No cached JAMB questions for '$topic' yet.")
            )
        }
        val idsBySubject = mapOf(subjectSlug to questions.map { it.id })
        val entity = ActiveExamEntity(
            id = 1,
            mode = ExamMode.TOPIC_DRILL.name,
            title = "Past Questions: $topic",
            subjectsCsv = subjectSlug,
            questionIdsBySubjectJson = encodeIdsBySubject(idsBySubject),
            answersJson = "{}",
            flaggedIdsJson = "[]",
            remainingSeconds = ExamMode.TOPIC_DRILL.durationMinutes * 60,
            currentSubject = subjectSlug,
            currentIndexInSubject = 0,
            isSubmitted = false
        )
        activeExamDao.saveActiveExam(entity)
        return loadActiveExamSession()
    }

    suspend fun loadActiveExamSession(): Result<LoadedExamSession> {
        val entity = activeExamDao.getActiveExamOnce()
            ?: return Result.failure(IllegalStateException("No active exam session found."))
        val subjects = entity.subjectsCsv.split(",").filter { it.isNotBlank() }
        val idMap = decodeIdsBySubject(entity.questionIdsBySubjectJson)
        val allIds = idMap.values.flatten().distinct()
        val fetched = questionDao.getQuestionsByIds(allIds).associateBy { it.id }

        val questionsBySubject = linkedMapOf<String, List<QuestionEntity>>()
        subjects.forEach { slug ->
            val orderedIds = idMap[slug].orEmpty()
            questionsBySubject[slug] = orderedIds.mapNotNull { fetched[it] }
        }

        return Result.success(
            LoadedExamSession(
                entity = entity,
                subjects = subjects,
                questionsBySubject = questionsBySubject,
                answers = decodeAnswersMap(entity.answersJson),
                flaggedIds = decodeFlaggedSet(entity.flaggedIdsJson)
            )
        )
    }

    suspend fun persistExamProgress(
        answers: Map<String, String>,
        flaggedIds: Set<String>,
        remainingSeconds: Int,
        currentSubject: String,
        currentIndexInSubject: Int,
        isSubmitted: Boolean,
        isPracticeMode: Boolean = false,
        elapsedSeconds: Int = 0
    ) {
        val existing = activeExamDao.getActiveExamOnce() ?: return
        activeExamDao.saveActiveExam(
            existing.copy(
                answersJson = encodeAnswersMap(answers),
                flaggedIdsJson = encodeFlaggedSet(flaggedIds),
                remainingSeconds = remainingSeconds,
                currentSubject = currentSubject,
                currentIndexInSubject = currentIndexInSubject,
                isSubmitted = isSubmitted,
                isPracticeMode = isPracticeMode,
                elapsedSeconds = elapsedSeconds
            )
        )
    }

    private val gradingMutex = Mutex()

    suspend fun submitAndGradeExam(
        session: LoadedExamSession,
        answers: Map<String, String>,
        flaggedIds: Set<String>,
        remainingSeconds: Int,
        currentSubject: String,
        currentIndexInSubject: Int,
        elapsedSeconds: Int = 0
    ): List<SubjectScoreSummary> = gradingMutex.withLock {
        // Idempotent grading: a repeated submit (double tap / race) must not write
        // duplicate history entries or duplicate mistakes.
        val persistedActive = activeExamDao.getActiveExamOnce()
        if (persistedActive?.isSubmitted == true || session.entity.isSubmitted) {
            return@withLock computeScoreSummariesOnly(session, answers)
        }
        persistExamProgress(
            answers = answers,
            flaggedIds = flaggedIds,
            remainingSeconds = remainingSeconds,
            currentSubject = currentSubject,
            currentIndexInSubject = currentIndexInSubject,
            isSubmitted = true,
            isPracticeMode = session.entity.isPracticeMode,
            elapsedSeconds = elapsedSeconds
        )

        val isMistakeRetake = session.entity.mode == ExamMode.MISTAKE_RETAKE.name
        val summaries = mutableListOf<SubjectScoreSummary>()
        // Grading is computed in memory first; all database writes then happen in one batch
        // (one query + one upsert + one history insert) instead of ~2 round-trips per question.
        val missed = ArrayList<Pair<QuestionEntity, String>>()
        val masteredIds = ArrayList<String>()
        var totalCorrect = 0
        var totalQuestions = 0

        for (slug in session.subjects) {
            val list = session.questionsBySubject[slug].orEmpty()
            var subCorrect = 0
            for (q in list) {
                totalQuestions++
                val picked = answers[q.id]?.lowercase()
                val isCorrect = picked == q.correctOption.lowercase()
                if (isCorrect) {
                    subCorrect++
                    totalCorrect++
                    if (isMistakeRetake) {
                        masteredIds.add(q.id)
                    }
                } else {
                    missed.add(q to picked.orEmpty())
                }
            }
            val scaled100 = if (list.isNotEmpty()) ((subCorrect.toFloat() / list.size) * 100f).toInt() else 0
            summaries.add(
                SubjectScoreSummary(
                    subjectSlug = slug,
                    subjectName = JambSubject.fromSlug(slug).displayName,
                    correct = subCorrect,
                    total = list.size,
                    scaledOver100 = scaled100
                )
            )
        }

        val utmeScaled = if (!session.entity.isPracticeMode && totalQuestions > 0) {
            ((totalCorrect.toFloat() / totalQuestions) * 400f).toInt()
        } else 0

        val historyRecord = ExamHistoryEntity(
            mode = session.entity.mode,
            title = session.entity.title,
            totalCorrect = totalCorrect,
            totalQuestions = totalQuestions,
            utmeScaledScore = utmeScaled,
            breakdownJson = encodeBreakdown(summaries),
            timingJson = JSONObject().apply {
                put("elapsedSeconds", elapsedSeconds)
                put("questions", totalQuestions)
            }.toString(),
            isPracticeMode = session.entity.isPracticeMode
        )
        val db = database
        if (db != null) {
            db.withTransaction { persistGradingWrites(missed, masteredIds, historyRecord) }
        } else {
            persistGradingWrites(missed, masteredIds, historyRecord)
        }
        // Topic mastery: 80%+ on a past-question topic drill graduates the topic.
        if (session.entity.mode == ExamMode.TOPIC_DRILL.name &&
            session.entity.title.startsWith("Past Questions:")
        ) {
            val topic = session.entity.title.removePrefix("Past Questions:").trim()
            if (topic.isNotEmpty() && totalQuestions > 0 && totalCorrect * 100 >= totalQuestions * 80) {
                session.subjects.firstOrNull()?.let { prefsRepo.markTopicMastered(it, topic) }
            }
        }
        prefsRepo.recordCompletedPracticeSession()
        if (session.entity.mode == ExamMode.DAILY_SPRINT.name) {
            prefsRepo.recordSprintCompleted()
        }
        summaries
    }

    /**
     * Persists everything one exam submit produces: the missed questions become (or
     * increment) mistake entries, mistake-retake winners graduate, and one history row is
     * written. Runs in a single transaction when the caller passed the database.
     */
    private suspend fun persistGradingWrites(
        missed: List<Pair<QuestionEntity, String>>,
        masteredIds: List<String>,
        historyRecord: ExamHistoryEntity
    ) {
        if (missed.isNotEmpty()) {
            val previousById = mistakeDao
                .getMistakesByIds(missed.map { it.first.id })
                .associateBy { it.questionId }
            val now = System.currentTimeMillis()
            val entries = missed.map { (question, picked) ->
                val previous = previousById[question.id]
                MistakeEntryEntity(
                    questionId = question.id,
                    subject = question.subject,
                    lastPickedOption = picked,
                    wrongCount = (previous?.wrongCount ?: 0) + 1,
                    lastMissedAt = now,
                    mastered = false,
                    easeFactor = previous?.easeFactor ?: 2.5,
                    intervalDays = previous?.intervalDays ?: 0,
                    repetitions = previous?.repetitions ?: 0,
                    dueEpochDay = previous?.dueEpochDay ?: (now / 86_400_000L),
                    topic = question.topic
                )
            }
            mistakeDao.upsertMistakes(entries)
        }
        if (masteredIds.isNotEmpty()) {
            mistakeDao.markMasteredBatch(masteredIds)
        }
        examHistoryDao.insertHistory(historyRecord)
    }

    private fun computeScoreSummariesOnly(
        session: LoadedExamSession,
        answers: Map<String, String>
    ): List<SubjectScoreSummary> {
        val summaries = mutableListOf<SubjectScoreSummary>()
        for (slug in session.subjects) {
            val list = session.questionsBySubject[slug].orEmpty()
            var subCorrect = 0
            for (q in list) {
                val picked = answers[q.id]?.lowercase()
                if (picked == q.correctOption.lowercase()) subCorrect++
            }
            val scaled100 = if (list.isNotEmpty()) ((subCorrect.toFloat() / list.size) * 100f).toInt() else 0
            summaries.add(
                SubjectScoreSummary(
                    subjectSlug = slug,
                    subjectName = JambSubject.fromSlug(slug).displayName,
                    correct = subCorrect,
                    total = list.size,
                    scaledOver100 = scaled100
                )
            )
        }
        return summaries
    }

    suspend fun clearActiveExamSession() {
        activeExamDao.clearActiveExam()
    }

    fun streamAiExplanation(
        question: QuestionEntity,
        picked: String?,
        focus: String = "FULL"
    ): Flow<AiStreamChunk> {
        return aiTutorRepository.explainQuestionStream(question, picked, focus)
    }

    /**
     * Cache-first explanation stream. Replays a saved answer offline with a
     * CacheHit marker, and stores every fresh response for the next visit.
     */
    fun streamAiExplanationCached(
        question: QuestionEntity,
        picked: String?,
        variant: String = "FULL"
    ): Flow<AiStreamChunk> = flow {
        val key = aiCacheKey(question.id, variant)
        val cached = getCachedAiExplanation(key)
        if (cached != null) {
            emit(AiStreamChunk.Partial(cached.explanationText))
            emit(AiStreamChunk.Complete(cached.explanationText))
            return@flow
        }
        streamAiExplanation(question, picked, variant).collect { chunk ->
            if (chunk is AiStreamChunk.Complete) {
                saveCachedAiExplanation(key, question.id, chunk.fullText)
            }
            emit(chunk)
        }
    }

    /** Clears a saved explanation so the student can regenerate it. */
    suspend fun regenerateAiExplanation(questionId: String) {
        aiCacheDao.deleteForQuestion(questionId)
        questionDao.updateAiExplanation(questionId, "")
    }

    suspend fun cacheAiExplanation(questionId: String, explanation: String) {
        questionDao.updateAiExplanation(questionId, explanation)
    }

    suspend fun markMistakeMastered(questionId: String) {
        mistakeDao.markMastered(questionId)
    }

    suspend fun setMistakeMastered(questionId: String, mastered: Boolean) {
        mistakeDao.setMastered(questionId, mastered)
    }

    suspend fun getUnmasteredMistakesSnapshot(subjectFilter: String? = null): List<MistakeWithQuestion> {
        return mistakeDao.getUnmasteredMistakesOnce()
            .filter { it.question?.isEligibleForStudents() == true }
            .filter { subjectFilter.isNullOrBlank() || it.entry.subject.equals(subjectFilter, ignoreCase = true) }
    }

    suspend fun recordFlashcardPracticeCompleted() {
        prefsRepo.recordCompletedPracticeSession()
    }

    /** Records a wrong answer from Study Mode, Topic Drill or CBT Exam Mode. */
    suspend fun recordMistake(question: QuestionEntity, wrongOption: String) {
        val previous = mistakeDao.getMistakeById(question.id)
        mistakeDao.upsertMistake(
            MistakeEntryEntity(
                questionId = question.id,
                subject = question.subject,
                lastPickedOption = wrongOption,
                wrongCount = (previous?.wrongCount ?: 0) + 1,
                lastMissedAt = System.currentTimeMillis(),
                mastered = false,
                easeFactor = previous?.easeFactor ?: 2.5,
                intervalDays = previous?.intervalDays ?: 0,
                repetitions = previous?.repetitions ?: 0,
                dueEpochDay = previous?.dueEpochDay
                    ?: System.currentTimeMillis() / 86_400_000L,
                topic = question.topic
            )
        )
    }

    /** A correct answer in a Mistake Drill graduates the item out of the bank. */
    suspend fun recordCorrectAnswerForMistake(questionId: String) {
        mistakeDao.markMastered(questionId)
    }

    suspend fun toggleBookmark(question: QuestionEntity) {
        if (bookmarkDao.isBookmarked(question.id) != null) {
            bookmarkDao.remove(question.id)
        } else {
            bookmarkDao.upsert(
                BookmarkedQuestionEntity(
                    questionId = question.id,
                    subject = question.subject,
                    topic = question.topic
                )
            )
        }
    }

    suspend fun getBookmarkedQuestions(subjectFilter: String? = null): List<QuestionEntity> {
        val ids = if (subjectFilter.isNullOrBlank()) {
            bookmarkDao.getBookmarkedIds()
        } else {
            bookmarkDao.getBookmarksForSubject(subjectFilter).map { it.questionId }
        }
        return questionDao.getQuestionsByIds(ids).filter { it.isEligibleForStudents() }
    }

    // ---- Flagged questions ----

    /** Toggles the persistent flag for [question] and returns the new flagged state. */
    suspend fun toggleFlag(question: QuestionEntity): Boolean {
        val dao = flagDao ?: return false
        return if (dao.isFlagged(question.id)) {
            dao.remove(question.id)
            false
        } else {
            dao.upsert(
                FlaggedQuestionEntity(
                    questionId = question.id,
                    subject = question.subject,
                    topic = question.topic
                )
            )
            true
        }
    }

    suspend fun setQuestionFlagged(question: QuestionEntity, flagged: Boolean) {
        val dao = flagDao ?: return
        if (flagged) {
            dao.upsert(
                FlaggedQuestionEntity(
                    questionId = question.id,
                    subject = question.subject,
                    topic = question.topic
                )
            )
        } else {
            dao.remove(question.id)
        }
    }

    suspend fun isQuestionFlagged(questionId: String): Boolean =
        flagDao?.isFlagged(questionId) ?: false

    /** Usable flagged questions, newest flagged first, optionally scoped to one subject. */
    suspend fun getFlaggedQuestions(subjectFilter: String? = null): List<QuestionEntity> {
        val dao = flagDao ?: return emptyList()
        val subject = subjectFilter?.trim()?.lowercase().orEmpty()
        val rows = dao.getFlaggedOnce(subject)
        if (rows.isEmpty()) return emptyList()
        val byId = questionDao.getQuestionsByIds(rows.map { it.questionId }).associateBy { it.id }
        return rows.mapNotNull { byId[it.questionId] }.filter { it.isEligibleForStudents() }
    }

    // ---- Question reports ----

    suspend fun addQuestionReport(
        question: QuestionEntity,
        reason: String,
        note: String = ""
    ): Long? {
        val dao = reportDao ?: return null
        return dao.insert(
            QuestionReportEntity(
                questionId = question.id,
                subject = question.subject,
                topic = question.topic,
                reason = reason.trim(),
                note = note.trim(),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun getQuestionReportsSnapshot(): List<QuestionReportEntity> =
        reportDao?.getAllReportsOnce() ?: emptyList()

    /**
     * Human-readable JSON export of all flags and reports for the student.
     * Contains no account or device identifiers; question metadata falls back to
     * the stored snapshot when the question was deleted or is unusable.
     */
    suspend fun exportFlaggedAndReportsJson(
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val flags = flagDao?.getAllFlaggedOnce() ?: emptyList()
        val reportRows = reportDao?.getAllReportsOnce() ?: emptyList()
        val questionIds = (flags.map { it.questionId } + reportRows.map { it.questionId }).distinct()
        val byId = if (questionIds.isEmpty()) {
            emptyMap()
        } else {
            questionDao.getQuestionsByIds(questionIds).associateBy { it.id }
        }

        val flagsJson = JSONArray()
        flags.forEach { row ->
            val question = byId[row.questionId]
            flagsJson.put(
                JSONObject().apply {
                    put("questionId", row.questionId)
                    put("subject", question?.subject ?: row.subject)
                    put("topic", question?.topic ?: row.topic)
                    put("year", question?.year ?: "")
                    put("questionHtml", question?.questionHtml ?: "")
                    put("flaggedAt", row.flaggedAt)
                }
            )
        }

        val reportsJson = JSONArray()
        reportRows.forEach { row ->
            val question = byId[row.questionId]
            reportsJson.put(
                JSONObject().apply {
                    put("id", row.id)
                    put("questionId", row.questionId)
                    put("subject", row.subject)
                    put("topic", row.topic)
                    put("year", question?.year ?: "")
                    put("questionHtml", question?.questionHtml ?: "")
                    put("reason", row.reason)
                    put("note", row.note)
                    put("createdAt", row.createdAt)
                }
            )
        }

        return JSONObject().apply {
            put("app", "NaijaPrep")
            put("exportType", "flagged_and_reports")
            put("exportedAt", nowMillis)
            put("flags", flagsJson)
            put("reports", reportsJson)
        }.toString(2)
    }

    suspend fun getCachedAiExplanation(cacheKey: String): CachedAiExplanationEntity? =
        aiCacheDao.get(cacheKey)

    suspend fun saveCachedAiExplanation(
        cacheKey: String,
        questionId: String,
        explanationText: String
    ) {
        aiCacheDao.upsert(
            CachedAiExplanationEntity(cacheKey, questionId, explanationText)
        )
    }

    suspend fun aiCacheKey(questionId: String, variant: String): String =
        "${questionId}_${variant.uppercase()}"

    suspend fun completeDailySprint(): Int = prefsRepo.recordSprintCompleted()

    suspend fun getTopicQuestions(subjectSlug: String, topic: String): List<QuestionEntity> =
        cachedQuestions("topic|$subjectSlug|$topic") {
            questionDao.getPastQuestionsForTopic(subjectSlug, topic)
                .filter { it.isEligibleForStudents() }
        }

    suspend fun getCachedTopicLesson(subjectSlug: String, topic: String): CachedTopicLessonEntity? =
        topicLessonDao.get("$subjectSlug|$topic")

    suspend fun generateAndCacheTopicLesson(
        subjectSlug: String,
        topic: String,
        force: Boolean = false
    ): Result<String> {
        val key = "$subjectSlug|$topic"
        if (!force) {
            topicLessonDao.get(key)?.let { return Result.success(it.lessonText) }
        }
        return aiTutorRepository.teachTopic(subjectSlug, topic).onSuccess { text ->
            topicLessonDao.upsert(
                CachedTopicLessonEntity(
                    cacheKey = key,
                    subjectSlug = subjectSlug,
                    topic = topic,
                    lessonText = text
                )
            )
        }
    }

    suspend fun saveReminderSettings(settings: UserPreferencesRepository.ReminderSettings) =
        prefsRepo.saveReminderSettings(settings)

    suspend fun saveReminderSettings(enabled: Boolean, hour: Int, minute: Int) =
        prefsRepo.saveReminderSettings(enabled, hour, minute)

    suspend fun togglePlanWeek(week: Int) = prefsRepo.toggleWeekDone(week)

    suspend fun startStudyPlan(nowMillis: Long = System.currentTimeMillis()) =
        prefsRepo.startStudyPlan(nowMillis)

    suspend fun restartStudyPlan(nowMillis: Long = System.currentTimeMillis()) =
        prefsRepo.restartStudyPlan(nowMillis)

    val flashcardIntervals: Flow<Map<String, Int>> = prefsRepo.flashcardIntervals

    suspend fun recordFlashcardReview(cardId: String, gotIt: Boolean) =
        prefsRepo.recordFlashcardReview(cardId, gotIt)

    suspend fun getStudySnapshot(): Triple<String, Int, Int> {
        val profile = prefsRepo.studentProfile.first()
        val streak = prefsRepo.studyStreakInfo.first()
        return Triple(profile.studentName, profile.targetJambScore, streak.currentStreak)
    }

    suspend fun getReminderSettings(): UserPreferencesRepository.ReminderSettings =
        prefsRepo.reminderSettings.first()

    suspend fun getTargetScore(): Int = prefsRepo.studentProfile.first().targetJambScore

    // ---- Global offline question search ----

    /**
     * Searches the on-device question bank across the stem, all four options and the
     * syllabus topic. A blank query returns nothing. `%`, `_` and `\` typed by the
     * student are escaped so they match literally instead of acting as SQL wildcards.
     */
    suspend fun searchQuestions(
        query: String,
        subjectSlug: String? = null,
        limit: Int = 60
    ): List<QuestionEntity> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        questionDao.searchQuestionsMatching(
            pattern = "%${escapeLike(clean)}%",
            subject = subjectSlug.orEmpty()
        )
            .filter { it.isEligibleForStudents() }
            .take(limit.coerceIn(1, 200))
    }

    /**
     * Paginated filtered search. A blank query is allowed only when another filter
     * is active; with no text and no filters this returns an empty page. `%`, `_`
     * and `\` in the query are escaped to match literally. Eligibility (visible
     * stem, complete options/answer, no retired English novels) is applied before
     * pagination so items, total and page bounds always describe the same set.
     */
    suspend fun searchQuestionPage(
        filters: QuestionSearchFilters,
        limit: Int = 30,
        offset: Int = 0
    ): QuestionSearchPage = withContext(Dispatchers.IO) {
        val clean = filters.normalized()
        val safeLimit = limit.coerceIn(1, 100)
        val safeOffset = offset.coerceAtLeast(0)
        if (!clean.hasActiveFilter) {
            return@withContext QuestionSearchPage(
                items = emptyList(),
                total = 0,
                offset = safeOffset,
                limit = safeLimit
            )
        }
        val eligible = questionDao.searchQuestionsMatchingFilters(
            pattern = searchPatternFor(clean),
            subject = clean.subjectSlug,
            year = clean.year,
            topic = clean.topic,
            diagramOnly = clean.hasDiagramOnly
        ).filter { it.isEligibleForStudents() }
        val total = eligible.size
        val from = safeOffset.coerceAtMost(total)
        val until = (from + safeLimit).coerceAtMost(total)
        val items = if (from < until) eligible.subList(from, until) else emptyList()
        QuestionSearchPage(items = items, total = total, offset = safeOffset, limit = safeLimit)
    }

    /**
     * Distinct topics matching the query/subject/year/diagram filters for a topic
     * dropdown. The exact topic filter is ignored so other topics stay selectable.
     * Returns empty when every filter is blank.
     */
    suspend fun getSearchTopics(filters: QuestionSearchFilters): List<String> =
        withContext(Dispatchers.IO) {
            val clean = filters.normalized()
            if (!clean.hasActiveFilter) return@withContext emptyList()
            questionDao.searchQuestionsMatchingFilters(
                pattern = searchPatternFor(clean),
                subject = clean.subjectSlug,
                year = clean.year,
                topic = "",
                diagramOnly = clean.hasDiagramOnly
            )
                .asSequence()
                .filter { it.topic.isNotBlank() && it.isEligibleForStudents() }
                .map { it.topic }
                .distinct()
                .sortedWith(String.CASE_INSENSITIVE_ORDER)
                .toList()
        }

    private fun escapeLike(raw: String): String = raw
        .replace("\\", "\\\\")
        .replace("%", "\\%")
        .replace("_", "\\_")

    private fun searchPatternFor(filters: QuestionSearchFilters): String =
        if (filters.query.isBlank()) "" else "%${escapeLike(filters.query)}%"

    // ---- Practice builders (search / bookmarks + flags / diagrams / single subject) ----

    suspend fun startSearchPractice(
        filters: QuestionSearchFilters,
        limit: Int = 40
    ): Result<LoadedExamSession> = withContext(Dispatchers.IO) {
        val clean = filters.normalized()
        if (!clean.hasActiveFilter) {
            return@withContext Result.failure(
                IllegalStateException("Type a search term or choose a filter to start search practice.")
            )
        }
        val cap = limit.coerceIn(1, 40)
        val questions = searchQuestionPage(clean, limit = cap, offset = 0).items
        if (questions.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException(
                    "No questions match your search and filters yet. Try a different keyword or clear a filter."
                )
            )
        }
        persistPracticeSession(
            mode = ExamMode.QUICK_20,
            title = "Search Practice (${questions.size} Qs)",
            questions = questions,
            remainingSeconds = (questions.size * 60).coerceIn(300, 3600),
            isPracticeMode = true
        )
    }

    /** Practice from the union of bookmarked and flagged questions (distinct). */
    suspend fun startBookmarkFlagPractice(limit: Int = 20): Result<LoadedExamSession> =
        withContext(Dispatchers.IO) {
            val bookmarkIds = bookmarkDao.getBookmarkedIds()
            val flagIds = flagDao?.getFlaggedIds() ?: emptyList()
            val combined = (bookmarkIds + flagIds).distinct()
            val cap = limit.coerceIn(1, 100)
            val questions = if (combined.isEmpty()) {
                emptyList()
            } else {
                questionDao.getQuestionsByIds(combined)
                    .filter { it.isEligibleForStudents() }
                    .shuffled()
                    .take(cap)
            }
            if (questions.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException(
                        "No bookmarked or flagged questions yet. Star or flag a question to build your practice list."
                    )
                )
            }
            persistPracticeSession(
                mode = ExamMode.TOPIC_DRILL,
                title = "Bookmarks + Flagged Practice",
                questions = questions,
                remainingSeconds = (questions.size * 60).coerceIn(300, 3600),
                isPracticeMode = true
            )
        }

    /** Count eligible questions with a real diagram image in the resolved subjects. */
    suspend fun countDiagramQuestions(subjects: Collection<String> = emptyList()): Int =
        withContext(Dispatchers.IO) {
            val resolved = resolveSubjects(subjects)
            if (resolved.isEmpty()) return@withContext 0
            questionDao.getDiagramQuestionsAll(resolved).count { it.isEligibleForStudents() }
        }

    /** Diagram-only practice; empty [subjects] uses the student's selected subjects. */
    suspend fun startDiagramPractice(
        subjects: Collection<String> = emptyList(),
        limit: Int = 20
    ): Result<LoadedExamSession> = withContext(Dispatchers.IO) {
        val resolved = resolveSubjects(subjects)
        val cap = limit.coerceIn(1, 100)
        val questions = if (resolved.isEmpty()) {
            emptyList()
        } else {
            questionDao.getDiagramQuestionsAll(resolved)
                .filter { it.isEligibleForStudents() }
                .shuffled()
                .take(cap)
        }
        if (questions.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("No diagram questions are available for the selected subjects yet.")
            )
        }
        persistPracticeSession(
            mode = ExamMode.TOPIC_DRILL,
            title = "Diagram Practice (${questions.size} Qs)",
            questions = questions,
            remainingSeconds = (questions.size * 60).coerceIn(300, 3600),
            isPracticeMode = true
        )
    }

    /**
     * Timed mock exam for a single validated subject. Fails with a plain message
     * when fewer than [questionCount] usable questions exist for that subject.
     */
    suspend fun startSingleSubjectMock(
        subjectSlug: String,
        questionCount: Int = 40,
        durationMinutes: Int = 40
    ): Result<LoadedExamSession> = withContext(Dispatchers.IO) {
        val cleanSlug = subjectSlug.trim().lowercase()
        val subject = JambSubject.entries.firstOrNull { it.slug == cleanSlug }
            ?: return@withContext Result.failure(
                IllegalStateException("Choose a valid subject to start a mock exam.")
            )
        val requestedCount = questionCount.coerceIn(1, 200)
        val duration = durationMinutes.coerceIn(1, 240)
        ensureStarterQuestionsSeeded()
        val available = questionDao.getQuestionsForSubject(subject.slug)
            .filter { it.isEligibleForStudents() }
        if (available.size < requestedCount) {
            return@withContext Result.failure(
                IllegalStateException(
                    "Only ${available.size} ${subject.displayName} questions are available offline, " +
                        "but $requestedCount were requested for this mock."
                )
            )
        }
        val picked = available.shuffled().take(requestedCount)
        val idsBySubject = linkedMapOf(subject.slug to picked.map { it.id })
        val entity = ActiveExamEntity(
            id = 1,
            mode = ExamMode.STANDARD_40.name,
            title = "${subject.displayName} Mock ($requestedCount Qs • $duration min)",
            subjectsCsv = subject.slug,
            questionIdsBySubjectJson = encodeIdsBySubject(idsBySubject),
            answersJson = "{}",
            flaggedIdsJson = "[]",
            remainingSeconds = duration * 60,
            currentSubject = subject.slug,
            currentIndexInSubject = 0,
            isSubmitted = false,
            isPracticeMode = false,
            elapsedSeconds = 0
        )
        activeExamDao.saveActiveExam(entity)
        loadActiveExamSession()
    }

    private suspend fun resolveSubjects(subjects: Collection<String>): List<String> {
        val cleaned = subjects.map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (cleaned.isNotEmpty()) return cleaned
        return prefsRepo.selectedSubjects.first()
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    private suspend fun persistPracticeSession(
        mode: ExamMode,
        title: String,
        questions: List<QuestionEntity>,
        remainingSeconds: Int,
        isPracticeMode: Boolean
    ): Result<LoadedExamSession> {
        val idsBySubject = linkedMapOf<String, List<String>>()
        questions.groupBy { it.subject }.forEach { (slug, list) ->
            idsBySubject[slug] = list.map { it.id }
        }
        if (idsBySubject.isEmpty()) {
            return Result.failure(IllegalStateException("No matching questions available yet."))
        }
        val entity = ActiveExamEntity(
            id = 1,
            mode = mode.name,
            title = title,
            subjectsCsv = idsBySubject.keys.joinToString(","),
            questionIdsBySubjectJson = encodeIdsBySubject(idsBySubject),
            answersJson = "{}",
            flaggedIdsJson = "[]",
            remainingSeconds = remainingSeconds,
            currentSubject = idsBySubject.keys.first(),
            currentIndexInSubject = 0,
            isSubmitted = false,
            isPracticeMode = isPracticeMode,
            elapsedSeconds = 0
        )
        activeExamDao.saveActiveExam(entity)
        return loadActiveExamSession()
    }

    // ---- AI Study Coach (grounded in the student's own on-device data) ----

    /** Builds the compact snapshot the coach model receives with every question. */
    suspend fun buildStudentContext(): StudentContext = withContext(Dispatchers.IO) {
        val profile = prefsRepo.studentProfile.first()
        val subjects = prefsRepo.selectedSubjects.first()
        val eligibleMistakes = mistakeDao.getUnmasteredMistakesOnce()
            .filter { it.question?.isEligibleForStudents() == true }
        val mistakeTopics = eligibleMistakes
            .filter { it.entry.topic.isNotBlank() }
            .groupBy { it.entry.subject to it.entry.topic }
            .map { (key, rows) -> MistakeTopicTuple(key.first, key.second, rows.size) }
            .sortedByDescending { it.questionCount }
            .take(8)
        val mistakeSubjects = eligibleMistakes
            .groupBy { it.entry.subject }
            .map { (subject, rows) -> MistakeSubjectTuple(subject, rows.size) }
            .sortedByDescending { it.questionCount }
        val history = examHistoryDao.getRecentHistoryOnce(8)
        StudentContext.from(
            studentName = profile.studentName,
            targetScore = profile.targetJambScore,
            subjects = subjects,
            mistakeTopics = mistakeTopics,
            mistakeSubjects = mistakeSubjects,
            history = history
        )
    }

    /** Streams the coach's reply; the snapshot is rebuilt on every ask so it stays fresh. */
    fun askCoach(
        question: String,
        history: List<CoachTurn> = emptyList()
    ): Flow<AiStreamChunk> = flow {
        val contextBlock = buildStudentContext().toPromptBlock()
        aiTutorRepository.askCoach(question, contextBlock, history).collect { emit(it) }
    }

    fun askCoachWithImage(
        question: String,
        history: List<CoachTurn> = emptyList(),
        imageBase64: String? = null,
        imageMime: String = "image/jpeg"
    ): Flow<AiStreamChunk> = flow {
        val contextBlock = buildStudentContext().toPromptBlock()
        aiTutorRepository.askCoachWithImage(question, contextBlock, history, imageBase64, imageMime)
            .collect { emit(it) }
    }

    suspend fun saveStudentProfile(
        name: String,
        targetScore: Int,
        subjects: List<String>? = null
    ) = prefsRepo.saveStudentProfile(name, targetScore, subjects)

    /** Focused practice session built from saved bookmark questions. */
    suspend fun startBookmarkPractice(subjectFilter: String? = null): Result<LoadedExamSession> {
        val questions = getBookmarkedQuestions(subjectFilter).shuffled().take(20)
        if (questions.isEmpty()) {
            return Result.failure(IllegalStateException("No bookmarked questions yet. Tap the star on a question to save it."))
        }
        val idsBySubject = linkedMapOf<String, List<String>>()
        questions.groupBy { it.subject }.forEach { (slug, list) ->
            idsBySubject[slug] = list.map { it.id }
        }
        val entity = ActiveExamEntity(
            id = 1,
            mode = ExamMode.MISTAKE_RETAKE.name,
            title = "Bookmarked Questions Practice",
            subjectsCsv = idsBySubject.keys.joinToString(","),
            questionIdsBySubjectJson = encodeIdsBySubject(idsBySubject),
            answersJson = "{}",
            flaggedIdsJson = "[]",
            remainingSeconds = ExamMode.MISTAKE_RETAKE.durationMinutes * 60,
            currentSubject = idsBySubject.keys.first(),
            currentIndexInSubject = 0,
            isSubmitted = false
        )
        activeExamDao.saveActiveExam(entity)
        return loadActiveExamSession()
    }

    /** Ten offline questions mixed across the student's four chosen subjects. */
    suspend fun startDailySprint(): Result<LoadedExamSession> {
        val subjects = prefsRepo.selectedSubjects.first().take(4)
        val quotas = listOf(3, 3, 2, 2)
        val picked = linkedMapOf<String, List<String>>()
        subjects.forEachIndexed { index, slug ->
            val pool = questionDao.getQuestionsForSubject(slug)
                .filter { it.source.equals("ALOC", ignoreCase = true) && it.isEligibleForStudents() }
                .shuffled()
            picked[slug] = pool.take(quotas.getOrElse(index) { 2 }).map { it.id }
        }
        if (picked.values.sumOf { it.size } < 10) {
            val extras = subjects.flatMap { slug ->
                questionDao.getQuestionsForSubject(slug)
                    .filter { it.source.equals("ALOC", ignoreCase = true) && it.isEligibleForStudents() }
                    .map { it.id }
            }.distinct().shuffled()
            var needed = 10 - picked.values.sumOf { it.size }
            for (id in extras) {
                if (needed <= 0) break
                if (picked.values.any { it.contains(id) }) continue
                val target = picked.keys.firstOrNull { (picked[it]?.size ?: 0) < 3 } ?: break
                picked[target] = picked[target].orEmpty() + id
                needed--
            }
        }
        if (picked.values.sumOf { it.size } == 0) {
            return Result.failure(IllegalStateException("No offline questions available for your subjects."))
        }
        val entity = ActiveExamEntity(
            id = 1,
            mode = ExamMode.DAILY_SPRINT.name,
            title = "Daily JAMB Sprint (10 Questions)",
            subjectsCsv = subjects.joinToString(","),
            questionIdsBySubjectJson = encodeIdsBySubject(picked),
            answersJson = "{}",
            flaggedIdsJson = "[]",
            remainingSeconds = ExamMode.DAILY_SPRINT.durationMinutes * 60,
            currentSubject = subjects.firstOrNull { !picked[it].isNullOrEmpty() } ?: subjects.first(),
            currentIndexInSubject = 0,
            isSubmitted = false
        )
        activeExamDao.saveActiveExam(entity)
        return loadActiveExamSession()
    }

    suspend fun removeMistake(questionId: String) {
        mistakeDao.deleteMistake(questionId)
    }

    suspend fun clearAllMistakes() {
        mistakeDao.clearAll()
    }

    private fun encodeIdsBySubject(map: Map<String, List<String>>): String {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, JSONArray(v)) }
        return obj.toString()
    }

    private fun decodeIdsBySubject(json: String): Map<String, List<String>> {
        val obj = JSONObject(json)
        val out = linkedMapOf<String, List<String>>()
        obj.keys().forEach { key ->
            val arr = obj.optJSONArray(key) ?: JSONArray()
            val list = (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
            out[key] = list
        }
        return out
    }

    private fun encodeAnswersMap(map: Map<String, String>): String {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        return obj.toString()
    }

    private fun decodeAnswersMap(json: String): Map<String, String> {
        val obj = JSONObject(json)
        val out = linkedMapOf<String, String>()
        obj.keys().forEach { key -> out[key] = obj.optString(key) }
        return out
    }

    private fun encodeFlaggedSet(set: Set<String>): String = JSONArray(set.toList()).toString()

    private fun decodeFlaggedSet(json: String): Set<String> {
        val arr = JSONArray(json)
        return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }.toSet()
    }

    private fun encodeBreakdown(items: List<SubjectScoreSummary>): String {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("slug", item.subjectSlug)
                    put("name", item.subjectName)
                    put("correct", item.correct)
                    put("total", item.total)
                    put("scaled", item.scaledOver100)
                }
            )
        }
        return arr.toString()
    }
}
