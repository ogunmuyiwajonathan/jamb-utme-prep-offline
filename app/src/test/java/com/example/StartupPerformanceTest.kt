package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.UnifiedAiTutorRepository
import com.example.data.local.NaijaPrepDatabase
import com.example.data.local.QuestionEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.QuestionSource
import com.example.data.remote.AlocSyllabusPolicy
import com.example.data.remote.MultiProviderAiService
import com.example.data.repository.StudyRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Cold-start cleanup scan is signature-gated so it does not load every ALOC row each launch. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StartupPerformanceTest {

    @Test
    fun `starter seed cleanup is skipped until the cleanup signature changes`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = UserPreferencesRepository(context)
            val repo = StudyRepository(
                questionDao = db.questionDao(),
                mistakeDao = db.mistakeDao(),
                activeExamDao = db.activeExamDao(),
                examHistoryDao = db.examHistoryDao(),
                bookmarkDao = db.bookmarkDao(),
                aiCacheDao = db.aiCacheDao(),
                topicLessonDao = db.topicLessonDao(),
                prefsRepo = prefs,
                aiTutorRepository = UnifiedAiTutorRepository(prefs, MultiProviderAiService())
            )
            prefs.saveBundledAlocImportVersion("test-pack-v1")
            prefs.saveAlocCleanupSignature("")

            repo.ensureStarterQuestionsSeeded()
            assertEquals(
                "cleanup-v2|${AlocSyllabusPolicy.currentYear()}|test-pack-v1",
                prefs.alocCleanupSignature.first()
            )

            // An outdated ALOC row added after the marker was saved.
            val stale = QuestionEntity(
                id = "aloc_physics_stale_2005",
                subject = "physics",
                year = "2005",
                source = QuestionSource.ALOC.name,
                topic = "Past Question (2005)",
                section = "",
                questionHtml = "Old 2005 physics question",
                optionA = "1",
                optionB = "2",
                optionC = "3",
                optionD = "4",
                correctOption = "a",
                imageUrl = null,
                baseExplanation = "",
                createdAt = 100L
            )
            db.questionDao().upsertAll(listOf(stale))

            // Same signature: scan is skipped, so the outdated row survives.
            repo.ensureStarterQuestionsSeeded()
            assertNotNull(db.questionDao().getQuestionById(stale.id))

            // New import version: signature changes, scan runs and purges the row.
            prefs.saveBundledAlocImportVersion("test-pack-v2")
            repo.ensureStarterQuestionsSeeded()
            assertNull(db.questionDao().getQuestionById(stale.id))
            assertEquals(
                "cleanup-v2|${AlocSyllabusPolicy.currentYear()}|test-pack-v2",
                prefs.alocCleanupSignature.first()
            )
        } finally {
            db.close()
        }
    }
}
