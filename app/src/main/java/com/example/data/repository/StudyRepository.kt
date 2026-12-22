package com.example.data.repository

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
import com.example.data.local.MistakeDao
import com.example.data.local.MistakeEntryEntity
import com.example.data.local.MistakeWithQuestion
import com.example.data.local.QuestionDao
import com.example.data.local.QuestionEntity
import com.example.data.local.StarterQuestionSeeder
import com.example.data.local.SubjectCountTuple
import com.example.data.local.TopicLessonDao
import com.example.data.local.CachedTopicLessonEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.YearCountTuple
import com.example.data.model.AiProvider
import com.example.data.model.AiProviderConfig
import com.example.data.model.AlocSyncCheckpoint
import com.example.data.model.ExamMode
import com.example.data.model.JambSubject
import com.example.data.model.StudyStreakInfo
import com.example.data.model.SubjectAlocSyncState
import com.example.data.model.SubjectScoreSummary
import com.example.data.model.SubjectSyncStatus
import com.example.data.model.ThemeMode
import com.example.data.remote.AlocApiClient
import com.example.data.remote.AlocFetchException
import com.example.data.remote.AlocSyllabusPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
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

data class AlocSyncProgressSnapshot(
    val subjectSlug: String,
    val yearLabel: String,
    val step: Int,
    val totalSteps: Int,
    val successfullyFetched: Int,
    val totalExpected: Int,
    val isKeySwapResumed: Boolean,
    val resumedFromLabel: String,
    val savedQuestionsInSession: Int = 0,
    val subjectStates: Map<String, SubjectAlocSyncState> = emptyMap()
)

class AlocSyncFailureException(
    message: String,
    val subjectStates: Map<String, SubjectAlocSyncState>
) : IllegalStateException(message)

data class AlocSyncReport(
    val totalFetched: Int,
    val perSubjectCounts: Map<String, Int>,
    val failedSubjects: Map<String, String>,
    val filteredOutCount: Int = 0,
    val cleanedLegacyCount: Int = 0,
    val callsMade: Int = 0,
    val windowMinYear: Int = AlocSyllabusPolicy.minAllowedYear(),
    val windowMaxYear: Int = AlocSyllabusPolicy.currentYear(),
    val pausedCheckpoint: AlocSyncCheckpoint? = null,
    val completedFullWindowCycle: Boolean = false,
    val successfullyFetchedUnits: Int = 0,
    val totalExpectedUnits: Int = 0,
    val isKeySwapResumed: Boolean = false,
    val resumedFromLabel: String = "",
    val subjectStates: Map<String, SubjectAlocSyncState> = emptyMap()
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
    private val alocApiClient: AlocApiClient,
    val aiTutorRepository: AiTutorRepository,
    private val bundledImporter: BundledAlocImporter? = null
) {
    val selectedSubjects: Flow<List<String>> = prefsRepo.selectedSubjects
    val alocToken: Flow<String> = prefsRepo.alocToken
    val preferredExamMode: Flow<ExamMode> = prefsRepo.preferredExamMode
    val lastAlocSyncAt: Flow<Long> = prefsRepo.lastAlocSyncAt
    val studyStreakInfo: Flow<StudyStreakInfo> = prefsRepo.studyStreakInfo
    val studentProfile: Flow<UserPreferencesRepository.StudentProfile> = prefsRepo.studentProfile
    val masteredTopics: Flow<Set<String>> = prefsRepo.masteredTopics
    val reminderSettings: Flow<Triple<Boolean, Int, Int>> = prefsRepo.reminderSettings
    val planProgress: Flow<Set<Int>> = prefsRepo.planProgress
    val aiProviderConfig: Flow<AiProviderConfig> = prefsRepo.aiProviderConfig
    val useCustomAiKeys: Flow<Boolean> = prefsRepo.useCustomAiKeys
    val pomodoroFocusEnabled: Flow<Boolean> = prefsRepo.pomodoroFocusEnabled
    val themeMode: Flow<ThemeMode> = prefsRepo.themeMode
    val alocSyncCheckpoint: Flow<AlocSyncCheckpoint> = prefsRepo.alocSyncCheckpoint

    val subjectCounts: Flow<List<SubjectCountTuple>> = questionDao.observeSubjectCounts()

    /** ALOC years already cached on-device, scoped to the user's currently selected subjects. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val alocYearCounts: Flow<List<YearCountTuple>> = prefsRepo.selectedSubjects.flatMapLatest { subjects ->
        if (subjects.isEmpty()) {
            questionDao.observeAlocYearCounts()
        } else {
            questionDao.observeAlocYearCountsForSubjects(subjects)
        }
    }
    val unmasteredMistakes: Flow<List<MistakeWithQuestion>> = mistakeDao.observeUnmasteredMistakes()
    val activeExam: Flow<ActiveExamEntity?> = activeExamDao.observeActiveExam()
    val recentHistory: Flow<List<ExamHistoryEntity>> = examHistoryDao.observeRecentHistory()
    val allHistory: Flow<List<ExamHistoryEntity>> = examHistoryDao.observeAllHistory()
    val aiDrillPacks: Flow<List<AiDrillPackSummary>> = questionDao.observeAiDrillPacks()
    val bookmarks: Flow<List<BookmarkedQuestionEntity>> = bookmarkDao.observeBookmarks()
    val bookmarkCount: Flow<Int> = bookmarkDao.observeBookmarkCount()
    val sprintInfo: Flow<UserPreferencesRepository.SprintInfo> = prefsRepo.sprintInfo

    companion object {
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
        cleanupOutdatedAlocQuestions()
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
                AlocSyllabusPolicy.isOutdatedEnglishNovelQuestion(
                    subjectSlug = q.subject,
                    questionHtml = q.questionHtml,
                    section = q.section,
                    options = listOf(q.optionA, q.optionB, q.optionC, q.optionD),
                    explanation = q.baseExplanation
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

    suspend fun saveAlocToken(token: String) = prefsRepo.saveAlocToken(token)

    suspend fun clearAlocSyncCheckpoint() = prefsRepo.clearAlocSyncCheckpoint()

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

    suspend fun downloadAlocOfflinePack(
        token: String,
        subjects: List<String>,
        callsPerSubject: Int = AlocSyllabusPolicy.DEFAULT_CALLS_PER_SUBJECT,
        referenceYear: Int = AlocSyllabusPolicy.currentYear(),
        onProgress: (AlocSyncProgressSnapshot) -> Unit
    ): Result<AlocSyncReport> {
        val cleanToken = token.trim()
        if (cleanToken.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter your ALOC AccessToken from aloc.com.ng first."))
        }
        if (subjects.isEmpty()) {
            return Result.failure(IllegalArgumentException("Select 4 UTME subjects in Settings first."))
        }

        // Read checkpoint before saving new token so we accurately capture whether a key swap occurred
        val storedCheckpoint = prefsRepo.alocSyncCheckpoint.first()
        prefsRepo.saveAlocToken(cleanToken)

        val boundedCallsPerSubject = callsPerSubject.coerceIn(5, 8)
        val years = AlocSyllabusPolicy.rollingYearsDescending(referenceYear)
        val minYear = AlocSyllabusPolicy.minAllowedYear(referenceYear)
        val cleanedLegacy = cleanupOutdatedAlocQuestions(referenceYear)

        val sameWindow = storedCheckpoint.windowMinYear == minYear
        val roundStart = if (sameWindow && storedCheckpoint.roundStartYearIndex in years.indices) {
            storedCheckpoint.roundStartYearIndex
        } else {
            0
        }
        val roundEndExclusive = (roundStart + boundedCallsPerSubject).coerceAtMost(years.size)

        val startSubjectIdx = if (sameWindow && storedCheckpoint.subjectIndex in subjects.indices) {
            storedCheckpoint.subjectIndex
        } else {
            0
        }
        val firstSubjectYearStart = if (
            sameWindow && storedCheckpoint.yearIndex in roundStart until roundEndExclusive
        ) {
            storedCheckpoint.yearIndex
        } else {
            roundStart
        }

        val currentTokenFp = AlocSyncCheckpoint.tokenFingerprint(cleanToken)
        val didKeySwap = sameWindow && storedCheckpoint.hasActiveCursor && (
            storedCheckpoint.keySwapped ||
                (storedCheckpoint.pausedTokenFingerprint.isNotEmpty() &&
                    currentTokenFp != storedCheckpoint.pausedTokenFingerprint)
            )
        val resumedLabel = if (sameWindow && storedCheckpoint.hasActiveCursor) {
            storedCheckpoint.resumedFromLabel.ifBlank {
                val subName = JambSubject.fromSlug(subjects[startSubjectIdx]).displayName
                val yr = years[firstSubjectYearStart]
                "$subName ($yr)"
            }
        } else {
            ""
        }

        val totalExpectedUnits = (subjects.size * years.size).coerceAtLeast(1)
        val roundSpan = (roundEndExclusive - roundStart).coerceAtLeast(0)
        var cumulativeFetchedUnits = if (sameWindow) {
            (roundStart * subjects.size) +
                (startSubjectIdx * roundSpan) +
                (firstSubjectYearStart - roundStart).coerceAtLeast(0)
        } else {
            0
        }.coerceIn(0, totalExpectedUnits)

        // Calculate exact planned steps for this sync run
        var totalPlannedSteps = 0
        for (sIdx in startSubjectIdx until subjects.size) {
            val yStart = if (sIdx == startSubjectIdx) firstSubjectYearStart else roundStart
            totalPlannedSteps += (roundEndExclusive - yStart).coerceAtLeast(0)
        }
        totalPlannedSteps = totalPlannedSteps.coerceAtLeast(1)

        val fetchedCounts = linkedMapOf<String, Int>()
        val failures = linkedMapOf<String, String>()
        val totalYearsCount = years.size.coerceAtLeast(1)
        val subjectStatesMap = linkedMapOf<String, SubjectAlocSyncState>().apply {
            subjects.forEachIndexed { idx, sSlug ->
                val state = when {
                    idx < startSubjectIdx -> SubjectAlocSyncState(
                        subjectSlug = sSlug,
                        status = SubjectSyncStatus.SYNCED,
                        completedBatches = roundEndExclusive.coerceIn(0, totalYearsCount),
                        totalBatches = totalYearsCount
                    )
                    idx == startSubjectIdx -> SubjectAlocSyncState(
                        subjectSlug = sSlug,
                        status = SubjectSyncStatus.QUEUED,
                        completedBatches = firstSubjectYearStart.coerceIn(0, totalYearsCount),
                        totalBatches = totalYearsCount
                    )
                    else -> SubjectAlocSyncState(
                        subjectSlug = sSlug,
                        status = SubjectSyncStatus.QUEUED,
                        completedBatches = roundStart.coerceIn(0, totalYearsCount),
                        totalBatches = totalYearsCount
                    )
                }
                put(sSlug, state)
            }
        }
        var totalAdded = 0
        var totalFilteredOut = 0
        var callsMade = 0
        var currentStep = 0

        for (subIdx in startSubjectIdx until subjects.size) {
            val slug = subjects[subIdx]
            val yearStartForSub = if (subIdx == startSubjectIdx) firstSubjectYearStart else roundStart
            var subjectAdded = fetchedCounts[slug] ?: 0

            for (yrIdx in yearStartForSub until roundEndExclusive) {
                val targetYear = years[yrIdx]
                currentStep++
                subjectStatesMap[slug] = (subjectStatesMap[slug] ?: SubjectAlocSyncState(slug)).copy(
                    status = SubjectSyncStatus.DOWNLOADING,
                    completedBatches = yrIdx.coerceIn(0, totalYearsCount),
                    totalBatches = totalYearsCount,
                    savedQuestionsThisRun = subjectAdded,
                    currentYearLabel = targetYear.toString(),
                    errorMessage = ""
                )
                onProgress(
                    AlocSyncProgressSnapshot(
                        subjectSlug = slug,
                        yearLabel = targetYear.toString(),
                        step = currentStep,
                        totalSteps = totalPlannedSteps,
                        successfullyFetched = cumulativeFetchedUnits,
                        totalExpected = totalExpectedUnits,
                        isKeySwapResumed = didKeySwap,
                        resumedFromLabel = if (didKeySwap) resumedLabel else "",
                        savedQuestionsInSession = totalAdded,
                        subjectStates = subjectStatesMap.toMap()
                    )
                )

                callsMade++
                // Keep a gap between requests so a tight download loop cannot trip
                // ALOC's rate limiter (the first call runs immediately).
                if (callsMade > 1) delay(AlocSyllabusPolicy.REQUEST_THROTTLE_MS)
                val result = alocApiClient.fetchQuestionsForYear(
                    accessToken = cleanToken,
                    subjectSlug = slug,
                    year = targetYear,
                    minYear = minYear
                )

                val batch = result.getOrNull()
                if (batch != null) {
                    if (batch.questions.isNotEmpty()) {
                        questionDao.upsertAll(batch.questions)
                        subjectAdded += batch.questions.size
                        totalAdded += batch.questions.size
                    }
                    totalFilteredOut += batch.filteredOutCount
                    fetchedCounts[slug] = subjectAdded
                    cumulativeFetchedUnits = (cumulativeFetchedUnits + 1).coerceAtMost(totalExpectedUnits)
                    val completedForSub = (yrIdx + 1).coerceAtMost(totalYearsCount)
                    val finishedSubjectRound = completedForSub >= roundEndExclusive
                    subjectStatesMap[slug] = (subjectStatesMap[slug] ?: SubjectAlocSyncState(slug)).copy(
                        status = if (finishedSubjectRound) SubjectSyncStatus.SYNCED else SubjectSyncStatus.DOWNLOADING,
                        completedBatches = completedForSub,
                        totalBatches = totalYearsCount,
                        savedQuestionsThisRun = subjectAdded,
                        currentYearLabel = if (finishedSubjectRound) "" else targetYear.toString(),
                        errorMessage = ""
                    )
                    onProgress(
                        AlocSyncProgressSnapshot(
                            subjectSlug = slug,
                            yearLabel = targetYear.toString(),
                            step = currentStep,
                            totalSteps = totalPlannedSteps,
                            successfullyFetched = cumulativeFetchedUnits,
                            totalExpected = totalExpectedUnits,
                            isKeySwapResumed = didKeySwap,
                            resumedFromLabel = if (didKeySwap) resumedLabel else "",
                            savedQuestionsInSession = totalAdded,
                            subjectStates = subjectStatesMap.toMap()
                        )
                    )
                } else {
                    val err = result.exceptionOrNull()
                    val errMessage = err?.localizedMessage ?: "Download failed"
                    val isPauseTrigger = (err as? AlocFetchException)?.isLimitOrAuthError == true || callsMade > 1

                    if (isPauseTrigger) {
                        val pausedAtLabel = "${JambSubject.fromSlug(slug).displayName} ($targetYear)"
                        subjectStatesMap[slug] = (subjectStatesMap[slug] ?: SubjectAlocSyncState(slug)).copy(
                            status = SubjectSyncStatus.PAUSED,
                            completedBatches = yrIdx.coerceIn(0, totalYearsCount),
                            totalBatches = totalYearsCount,
                            savedQuestionsThisRun = subjectAdded,
                            currentYearLabel = targetYear.toString(),
                            errorMessage = errMessage
                        )
                        val pausedAt = AlocSyncCheckpoint(
                            windowMinYear = minYear,
                            roundStartYearIndex = roundStart,
                            subjectIndex = subIdx,
                            yearIndex = yrIdx,
                            isPausedMidCycle = true,
                            pausedReason = errMessage,
                            pausedTokenFingerprint = currentTokenFp,
                            keySwapped = false,
                            resumedFromLabel = pausedAtLabel,
                            successfullyFetchedCount = cumulativeFetchedUnits,
                            totalExpectedCount = totalExpectedUnits
                        )
                        prefsRepo.saveAlocSyncCheckpoint(pausedAt)
                        if (totalAdded > 0) {
                            prefsRepo.recordAlocSyncTimestamp()
                        }
                        failures[slug] = errMessage
                        return Result.success(
                            AlocSyncReport(
                                totalFetched = totalAdded,
                                perSubjectCounts = fetchedCounts,
                                failedSubjects = failures,
                                filteredOutCount = totalFilteredOut,
                                cleanedLegacyCount = cleanedLegacy,
                                callsMade = callsMade,
                                windowMinYear = minYear,
                                windowMaxYear = referenceYear,
                                pausedCheckpoint = pausedAt,
                                completedFullWindowCycle = false,
                                successfullyFetchedUnits = cumulativeFetchedUnits,
                                totalExpectedUnits = totalExpectedUnits,
                                isKeySwapResumed = didKeySwap,
                                resumedFromLabel = if (didKeySwap) resumedLabel else pausedAtLabel,
                                subjectStates = subjectStatesMap.toMap()
                            )
                        )
                    } else {
                        failures[slug] = errMessage
                        subjectStatesMap[slug] = (subjectStatesMap[slug] ?: SubjectAlocSyncState(slug)).copy(
                            status = SubjectSyncStatus.ERROR,
                            completedBatches = yrIdx.coerceIn(0, totalYearsCount),
                            totalBatches = totalYearsCount,
                            savedQuestionsThisRun = subjectAdded,
                            currentYearLabel = targetYear.toString(),
                            errorMessage = errMessage
                        )
                        return Result.failure(AlocSyncFailureException(errMessage, subjectStatesMap.toMap()))
                    }
                }
            }
        }

        // Round finished cleanly across all subjects
        val completedFullWindow = roundEndExclusive >= years.size
        val nextCheckpoint = if (completedFullWindow) {
            AlocSyncCheckpoint(
                windowMinYear = minYear,
                roundStartYearIndex = 0,
                subjectIndex = 0,
                yearIndex = 0,
                isPausedMidCycle = false,
                pausedReason = "",
                pausedTokenFingerprint = currentTokenFp,
                keySwapped = false,
                resumedFromLabel = "",
                successfullyFetchedCount = totalExpectedUnits,
                totalExpectedCount = totalExpectedUnits
            )
        } else {
            val nextStartSubName = JambSubject.fromSlug(subjects.first()).displayName
            val nextStartYear = years[roundEndExclusive]
            AlocSyncCheckpoint(
                windowMinYear = minYear,
                roundStartYearIndex = roundEndExclusive,
                subjectIndex = 0,
                yearIndex = roundEndExclusive,
                isPausedMidCycle = false,
                pausedReason = "",
                pausedTokenFingerprint = currentTokenFp,
                keySwapped = false,
                resumedFromLabel = "$nextStartSubName ($nextStartYear)",
                successfullyFetchedCount = cumulativeFetchedUnits,
                totalExpectedCount = totalExpectedUnits
            )
        }
        prefsRepo.saveAlocSyncCheckpoint(nextCheckpoint)
        prefsRepo.recordAlocSyncTimestamp()

        return Result.success(
            AlocSyncReport(
                totalFetched = totalAdded,
                perSubjectCounts = fetchedCounts,
                failedSubjects = failures,
                filteredOutCount = totalFilteredOut,
                cleanedLegacyCount = cleanedLegacy,
                callsMade = callsMade,
                windowMinYear = minYear,
                windowMaxYear = referenceYear,
                pausedCheckpoint = null,
                completedFullWindowCycle = completedFullWindow,
                successfullyFetchedUnits = cumulativeFetchedUnits,
                totalExpectedUnits = totalExpectedUnits,
                isKeySwapResumed = didKeySwap,
                resumedFromLabel = if (didKeySwap) resumedLabel else "",
                subjectStates = subjectStatesMap.toMap()
            )
        )
    }

    suspend fun ensureYearQuestionsAvailable(subjects: List<String>, examYear: String) {
        if (examYear == "AUTO") return
        val numericYear = examYear.toIntOrNull() ?: return
        val token = prefsRepo.alocToken.first()
        if (token.isBlank()) return

        for (slug in subjects) {
            val target = AlocSyllabusPolicy.targetCountFor(slug)
            val existingCount = questionDao.getQuestionsForSubjectYear(slug, examYear).size
            if (existingCount >= target) continue

            delay(AlocSyllabusPolicy.REQUEST_THROTTLE_MS)
            val result = alocApiClient.fetchQuestionsForYear(
                accessToken = token,
                subjectSlug = slug,
                year = numericYear
            )
            result.onSuccess { batch ->
                if (batch.questions.isNotEmpty()) {
                    questionDao.upsertAll(batch.questions)
                }
            }
        }
    }

    suspend fun startStandardExam(mode: ExamMode, isPracticeMode: Boolean = false, examYear: String = "AUTO"): Result<LoadedExamSession> {
        ensureStarterQuestionsSeeded()
        val subjects = prefsRepo.selectedSubjects.first()
        ensureYearQuestionsAvailable(subjects, examYear)
        val idsBySubject = linkedMapOf<String, List<String>>()

        for (slug in subjects) {
            val allForSubject = questionDao.getQuestionsForSubject(slug)
                .filterNot { q ->
                    AlocSyllabusPolicy.isOutdatedEnglishNovelQuestion(
                        subjectSlug = q.subject,
                        questionHtml = q.questionHtml,
                        section = q.section,
                        options = listOf(q.optionA, q.optionB, q.optionC, q.optionD),
                        explanation = q.baseExplanation
                    )
                }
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
                IllegalStateException("No offline questions cached for your selected subjects yet. Download an ALOC pack or switch to starter subjects.")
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

    suspend fun startCustomExam(questionCount: Int, timeMinutes: Int, isPracticeMode: Boolean = false, examYear: String = "AUTO"): Result<LoadedExamSession> {
        ensureStarterQuestionsSeeded()
        val subjects = prefsRepo.selectedSubjects.first()
        ensureYearQuestionsAvailable(subjects, examYear)
        val idsBySubject = linkedMapOf<String, List<String>>()
        val perSubjectCount = (questionCount / subjects.size).coerceAtLeast(5)

        for (slug in subjects) {
            val allForSubject = questionDao.getQuestionsForSubject(slug)
                .filterNot { q ->
                    AlocSyllabusPolicy.isOutdatedEnglishNovelQuestion(
                        subjectSlug = q.subject,
                        questionHtml = q.questionHtml,
                        section = q.section,
                        options = listOf(q.optionA, q.optionB, q.optionC, q.optionD),
                        explanation = q.baseExplanation
                    )
                }
            val available = if (examYear == "AUTO") {
                allForSubject
            } else {
                allForSubject.filter { it.year == examYear }.ifEmpty { allForSubject }
            }
            if (available.isNotEmpty()) {
                val picked = available.shuffled().take(perSubjectCount).map { it.id }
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
        val firstNonEmptySubject = subjects.firstOrNull { !idsBySubject[it].isNullOrEmpty() } ?: subjects.first()
        val entity = ActiveExamEntity(
            id = 1,
            mode = ExamMode.QUICK_20.name,
            title = titleText,
            subjectsCsv = subjects.joinToString(","),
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
            .filter { it.question != null }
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

    /** Cached ALOC question counts per topic for the Practice-by-Topic page. */
    suspend fun getPastTopicCounts(subjectSlug: String): Map<String, Int> =
        questionDao.getQuestionsForSubject(subjectSlug)
            .filter { it.source.equals("ALOC", ignoreCase = true) }
            .groupingBy { it.topic }
            .eachCount()

    /** Start a timed practice session from cached ALOC questions for one JAMB topic. */
    suspend fun startPastQuestionTopicDrill(
        subjectSlug: String,
        topic: String,
        questionCount: Int = 20
    ): Result<LoadedExamSession> {
        val questions = questionDao.getPastQuestionsForTopic(subjectSlug, topic)
            .shuffled()
            .take(questionCount.coerceAtLeast(1))
        if (questions.isEmpty()) {
            return Result.failure(
                IllegalStateException("No cached JAMB questions for '$topic' yet. Download the ALOC offline pack first.")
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

    suspend fun submitAndGradeExam(
        session: LoadedExamSession,
        answers: Map<String, String>,
        flaggedIds: Set<String>,
        remainingSeconds: Int,
        currentSubject: String,
        currentIndexInSubject: Int,
        elapsedSeconds: Int = 0
    ): List<SubjectScoreSummary> {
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
                        mistakeDao.markMastered(q.id)
                    }
                } else {
                    recordMistake(q, picked.orEmpty())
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

        examHistoryDao.insertHistory(
            ExamHistoryEntity(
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
        )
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
            .filter { it.question != null }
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
        return questionDao.getQuestionsByIds(ids)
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

    suspend fun saveReminderSettings(enabled: Boolean, hour: Int, minute: Int) =
        prefsRepo.saveReminderSettings(enabled, hour, minute)

    suspend fun togglePlanWeek(week: Int) = prefsRepo.toggleWeekDone(week)

    val flashcardIntervals: Flow<Map<String, Int>> = prefsRepo.flashcardIntervals

    suspend fun recordFlashcardReview(cardId: String, gotIt: Boolean) =
        prefsRepo.recordFlashcardReview(cardId, gotIt)

    suspend fun getStudySnapshot(): Triple<String, Int, Int> {
        val profile = prefsRepo.studentProfile.first()
        val streak = prefsRepo.studyStreakInfo.first()
        return Triple(profile.studentName, profile.targetJambScore, streak.currentStreak)
    }

    suspend fun getReminderSettings(): Triple<Boolean, Int, Int> = prefsRepo.reminderSettings.first()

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
        val escaped = clean
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        questionDao.searchQuestions(
            pattern = "%$escaped%",
            subject = subjectSlug.orEmpty(),
            limit = limit.coerceIn(1, 200)
        )
    }

    // ---- AI Study Coach (grounded in the student's own on-device data) ----

    /** Builds the compact snapshot the coach model receives with every question. */
    suspend fun buildStudentContext(): StudentContext = withContext(Dispatchers.IO) {
        val profile = prefsRepo.studentProfile.first()
        val subjects = prefsRepo.selectedSubjects.first()
        val mistakeTopics = mistakeDao.getUnmasteredTopicCounts(8)
        val mistakeSubjects = mistakeDao.getUnmasteredSubjectCounts()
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
                .filter { it.source.equals("ALOC", ignoreCase = true) }
                .shuffled()
            picked[slug] = pool.take(quotas.getOrElse(index) { 2 }).map { it.id }
        }
        if (picked.values.sumOf { it.size } < 10) {
            val extras = subjects.flatMap { slug ->
                questionDao.getQuestionsForSubject(slug)
                    .filter { it.source.equals("ALOC", ignoreCase = true) }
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
