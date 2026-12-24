package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.DrillNoticeStore
import com.example.data.ai.OFFLINE_DRILL_FALLBACK_NOTICE
import com.example.data.ai.SAMPLE_DRILL_NOTICE
import com.example.data.ai.SampleAiTutorRepository
import com.example.data.ai.UnifiedAiTutorRepository
import com.example.data.ai.drillNoticeForQuestions
import com.example.data.local.QuestionEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.AiProvider
import com.example.data.model.AiProviderConfig
import com.example.data.model.QuestionSource
import com.example.data.remote.MultiProviderAiService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Checks that topic-drill offline fallbacks are honestly labelled and that the
 * notices never tell a student who already configured a key to add one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TopicDrillFallbackTest {

    @Test
    fun `offline failure sample drill carries offline notice and no add-key wording`() = runBlocking {
        val sample = SampleAiTutorRepository()
        val drill = sample.generateTopicDrill(
            subjectSlug = "chemistry",
            topic = "Electrolysis",
            count = 10,
            offlineAfterFailure = true
        ).getOrThrow()

        assertTrue(drill.isSampleMode)
        assertEquals(OFFLINE_DRILL_FALLBACK_NOTICE, drill.fallbackNotice)
        assertTrue(drill.questions.size == 10)
        assertTrue(
            drill.questions.all {
                it.section.contains("Offline sample drill", ignoreCase = true)
            }
        )
        assertTrue(
            drill.questions.none {
                it.section.contains("Add API key", ignoreCase = true) ||
                    it.section.contains("Add an API key", ignoreCase = true) ||
                    it.baseExplanation.contains("Add an API key", ignoreCase = true) ||
                    it.baseExplanation.contains("Add API key", ignoreCase = true)
            }
        )
        assertTrue(
            drill.questions.all {
                it.baseExplanation.contains("Live AI could not be reached", ignoreCase = true)
            }
        )
        assertEquals(OFFLINE_DRILL_FALLBACK_NOTICE, drillNoticeForQuestions(drill.questions))
    }

    @Test
    fun `offline failure lekki novel fallback is classified as offline fallback`() = runBlocking {
        val sample = SampleAiTutorRepository()
        val drill = sample.generateTopicDrill(
            subjectSlug = "english",
            topic = "The Lekki Headmaster (JAMB Novel)",
            count = 10,
            offlineAfterFailure = true
        ).getOrThrow()

        assertEquals(OFFLINE_DRILL_FALLBACK_NOTICE, drill.fallbackNotice)
        assertTrue(
            drill.questions.all {
                it.section.contains("Offline sample drill", ignoreCase = true)
            }
        )
        assertEquals(OFFLINE_DRILL_FALLBACK_NOTICE, drillNoticeForQuestions(drill.questions))
    }

    @Test
    fun `unconfigured sample drill is labelled as a sample and points to settings`() = runBlocking {
        val sample = SampleAiTutorRepository()
        val drill = sample.generateTopicDrill(
            subjectSlug = "chemistry",
            topic = "Electrolysis",
            count = 10
        ).getOrThrow()

        assertTrue(drill.isSampleMode)
        assertEquals(SAMPLE_DRILL_NOTICE, drill.fallbackNotice)
        assertTrue(drill.fallbackNotice!!.contains("Settings", ignoreCase = true))
        assertTrue(drill.fallbackNotice!!.contains("no AI key", ignoreCase = true))
        assertTrue(
            drill.questions.any {
                it.section.contains("Sample Drill", ignoreCase = true) &&
                    it.section.contains("Add API key in Settings", ignoreCase = true)
            }
        )
        assertEquals(SAMPLE_DRILL_NOTICE, drillNoticeForQuestions(drill.questions))
    }

    @Test
    fun `unconfigured repository returns sample drill with honest sample notice`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesRepository(context)
        prefs.saveUseCustomAiKeys(true)
        prefs.saveAiProviderConfig(AiProviderConfig())
        val repo = UnifiedAiTutorRepository(prefs, MultiProviderAiService())

        val drill = repo.generateTopicDrill("chemistry", "Electrolysis", 3).getOrThrow()
        assertTrue(drill.isSampleMode)
        assertEquals(SAMPLE_DRILL_NOTICE, drill.fallbackNotice)
    }

    @Test
    fun `live AI failure repository path returns offline fallback notice`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesRepository(context)
        // Custom key pointing at a closed local port: the live call fails fast with
        // no external network, exercising the real failure -> sample fallback path.
        prefs.saveUseCustomAiKeys(true)
        prefs.saveAiProviderConfig(
            AiProviderConfig(
                provider = AiProvider.CUSTOM_OPENAI,
                apiKey = "offline-test-key",
                modelName = "test-model",
                customBaseUrl = "http://127.0.0.1:1/v1"
            )
        )
        val repo = UnifiedAiTutorRepository(prefs, MultiProviderAiService())

        val drill = repo.generateTopicDrill("chemistry", "Electrolysis", 3).getOrThrow()
        assertTrue(drill.isSampleMode)
        assertEquals(OFFLINE_DRILL_FALLBACK_NOTICE, drill.fallbackNotice)
        assertTrue(
            drill.questions.none {
                it.section.contains("Add API key", ignoreCase = true) ||
                    it.section.contains("Add an API key", ignoreCase = true) ||
                    it.baseExplanation.contains("Add an API key", ignoreCase = true)
            }
        )
        assertEquals(OFFLINE_DRILL_FALLBACK_NOTICE, drillNoticeForQuestions(drill.questions))
    }

    @Test
    fun `live AI drill questions carry no fallback notice`() {
        val live = QuestionEntity(
            id = "ai_chemistry_electrolysis_1",
            subject = "chemistry",
            year = "AI Drill",
            source = QuestionSource.AI_DRILL.name,
            topic = "Electrolysis",
            section = "AI Weak-Topic Drill (Electrolysis)",
            questionHtml = "Q1. Which ion is discharged at the cathode?",
            optionA = "H+",
            optionB = "OH-",
            optionC = "Cl-",
            optionD = "Na+",
            correctOption = "a",
            baseExplanation = "Cations gain electrons at the cathode."
        )
        assertNull(drillNoticeForQuestions(listOf(live)))
        assertNull(drillNoticeForQuestions(emptyList()))

        // Non-AI questions never trigger a drill notice.
        val aloc = live.copy(source = "ALOC", section = "Offline sample drill")
        assertNull(drillNoticeForQuestions(listOf(aloc)))
    }

    @Test
    fun `drill notice wording says live AI unreachable and offers offline sample drill`() {
        val offline = OFFLINE_DRILL_FALLBACK_NOTICE
        assertTrue(offline.contains("live AI could not be reached", ignoreCase = true))
        assertTrue(offline.contains("offline sample drill", ignoreCase = true))
        assertFalse(offline.contains("Add API key", ignoreCase = true))
        assertFalse(offline.contains("Add an API key", ignoreCase = true))

        val sample = SAMPLE_DRILL_NOTICE
        assertTrue(sample.contains("Sample drill", ignoreCase = true))
        assertTrue(sample.contains("Settings", ignoreCase = true))
    }

    @Test
    fun `drill notice store round trips clears and tolerates corrupt json`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = DrillNoticeStore(context)
        val key = DrillNoticeStore.keyFor("chemistry", "Electrolysis")

        store.saveNotice("chemistry", "Electrolysis", OFFLINE_DRILL_FALLBACK_NOTICE)
        assertEquals(OFFLINE_DRILL_FALLBACK_NOTICE, store.loadAll()[key])

        // Live AI output (null notice) removes the stored entry.
        val updated = store.saveNotice("chemistry", "Electrolysis", null)
        assertNull(updated[key])
        assertTrue(store.loadAll().isEmpty())

        // Corrupt JSON is treated as an empty map, never a crash.
        context.getSharedPreferences(DrillNoticeStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(DrillNoticeStore.KEY_NOTICES, "{not json")
            .commit()
        assertTrue(store.loadAll().isEmpty())

        // Saving after corruption replaces the bad file with a clean map.
        store.saveNotice("chemistry", "Electrolysis", SAMPLE_DRILL_NOTICE)
        assertEquals(SAMPLE_DRILL_NOTICE, store.loadAll()[key])
    }
}
