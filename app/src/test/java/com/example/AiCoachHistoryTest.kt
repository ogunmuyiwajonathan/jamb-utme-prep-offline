package com.example

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AiStreamChunk
import com.example.data.ai.AiTutorRepository
import com.example.data.ai.CoachChatStore
import com.example.data.ai.CoachTurn
import com.example.data.ai.StoredCoachTurn
import com.example.data.ai.TopicDrillResult
import com.example.data.ai.UnifiedAiTutorRepository
import com.example.data.ai.buildBoundedCoachHistory
import com.example.data.ai.withOfflineFallbackPrefix
import com.example.data.local.NaijaPrepDatabase
import com.example.data.local.QuestionEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.AiProviderConfig
import com.example.data.remote.MultiProviderAiService
import com.example.data.repository.StudyRepository
import com.example.ui.viewmodel.AiCoachViewModel
import com.example.ui.viewmodel.COACH_PERSISTENCE_FAILED_NOTICE
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiCoachHistoryTest {

    @Test
    fun `coach chat store round trips turns and ids`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = CoachChatStore(context)
        store.clear()
        val turns = listOf(
            StoredCoachTurn(fromStudent = true, text = "What should I study next?", id = 1L),
            StoredCoachTurn(fromStudent = false, text = "Start with Physics: 25 minutes of Projectile Motion.", id = 2L),
            StoredCoachTurn(fromStudent = true, text = "   ", id = 3L),
            StoredCoachTurn(fromStudent = false, text = "Then check your mistakes.", id = null)
        )
        assertTrue(store.save(turns))

        val loaded = store.load()
        assertEquals(3, loaded.size)
        assertTrue(loaded[0].fromStudent)
        assertEquals("What should I study next?", loaded[0].text)
        assertEquals(1L, loaded[0].id)
        assertFalse(loaded[1].fromStudent)
        assertEquals("Start with Physics: 25 minutes of Projectile Motion.", loaded[1].text)
        assertEquals(2L, loaded[1].id)
        assertEquals("Then check your mistakes.", loaded[2].text)
        assertNull(loaded[2].id)

        assertTrue(store.clear())
        assertTrue(store.load().isEmpty())
    }

    @Test
    fun `coach chat store keeps newest 60 turns and tolerates corrupt json`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = CoachChatStore(context)
        val turns = (1..80).map { i ->
            StoredCoachTurn(fromStudent = i % 2 == 1, text = "turn $i", id = i.toLong())
        }
        assertTrue(store.save(turns))

        val loaded = store.load()
        assertEquals(60, loaded.size)
        assertEquals("turn 21", loaded.first().text)
        assertEquals("turn 80", loaded.last().text)

        context.getSharedPreferences(CoachChatStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(CoachChatStore.KEY_CONVERSATIONS, "{not a json array")
            .commit()
        assertTrue(store.load().isEmpty())
        assertTrue(store.clear())
    }

    @Test
    fun `bounded coach history keeps newest 12 turns within 3500 chars oldest first`() {
        val many = (1..20).map { CoachTurn(fromStudent = it % 2 == 1, text = "turn-$it") }
        val bounded = buildBoundedCoachHistory(many)
        assertEquals(12, bounded.size)
        assertEquals("turn-9", bounded.first().text)
        assertEquals("turn-20", bounded.last().text)

        val long = listOf(
            CoachTurn(true, "old ".repeat(100)),
            CoachTurn(false, "x".repeat(1000)),
            CoachTurn(true, "y".repeat(1000)),
            CoachTurn(false, "z".repeat(1000)),
            CoachTurn(true, "n".repeat(1000))
        )
        val clipped = buildBoundedCoachHistory(long)
        assertTrue(clipped.sumOf { it.text.length } <= 3500)
        assertEquals(long.last().text, clipped.last().text)
        assertFalse(clipped.any { it.text.startsWith("old") })
        assertTrue(clipped.size in 1..12)
    }

    @Test
    fun `offline fallback prefix is applied to every streamed chunk`() = runBlocking {
        val chunks = flowOf(
            AiStreamChunk.Partial("partial"),
            AiStreamChunk.Complete("full answer")
        ).withOfflineFallbackPrefix("[Offline fallback]").toList()
        assertEquals(2, chunks.size)
        assertEquals("[Offline fallback]\n\npartial", (chunks[0] as AiStreamChunk.Partial).text)
        assertEquals("[Offline fallback]\n\nfull answer", (chunks[1] as AiStreamChunk.Complete).fullText)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `view model restores saved history on init and clears store on clear chat`() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val vmStore = ViewModelStore()
        var db: NaijaPrepDatabase? = null
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val inMemoryDb = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
                .allowMainThreadQueries()
                .build()
            db = inMemoryDb
            val prefs = UserPreferencesRepository(context)
            val repo = StudyRepository(
                questionDao = inMemoryDb.questionDao(),
                mistakeDao = inMemoryDb.mistakeDao(),
                activeExamDao = inMemoryDb.activeExamDao(),
                examHistoryDao = inMemoryDb.examHistoryDao(),
                bookmarkDao = inMemoryDb.bookmarkDao(),
                aiCacheDao = inMemoryDb.aiCacheDao(),
                topicLessonDao = inMemoryDb.topicLessonDao(),
                prefsRepo = prefs,
                aiTutorRepository = UnifiedAiTutorRepository(prefs, MultiProviderAiService())
            )
            val store = CoachChatStore(context, UnconfinedTestDispatcher())
            store.clear()
            store.save(
                listOf(
                    StoredCoachTurn(fromStudent = true, text = "Old question", id = 1L),
                    StoredCoachTurn(fromStudent = false, text = "Old answer", id = 2L)
                )
            )

            val factory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    AiCoachViewModel(repo, store) as T
            }
            val vm = ViewModelProvider(vmStore, factory)[AiCoachViewModel::class.java]
            val restored = vm.uiState.value.messages
            assertEquals(listOf("Old question", "Old answer"), restored.map { it.text })
            assertEquals(listOf(true, false), restored.map { it.fromStudent })
            assertEquals(listOf(1L, 2L), restored.map { it.id })

            // Let the snapshot IO read settle so no coroutine outlives the test.
            val deadline = System.currentTimeMillis() + 5_000L
            while (vm.uiState.value.snapshotSummary.isBlank() && System.currentTimeMillis() < deadline) {
                Thread.sleep(10)
            }
            assertTrue(vm.uiState.value.snapshotSummary.isNotBlank())

            vm.clearChat()
            assertTrue(vm.uiState.value.messages.isEmpty())
            assertTrue(store.load().isEmpty())
        } finally {
            vmStore.clear()
            db?.close()
            Dispatchers.resetMain()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `sending before history restore finishes never overwrites stored turns`() = runBlocking {
        val scheduler = TestCoroutineScheduler()
        val mainDispatcher = StandardTestDispatcher(scheduler)
        val ioDispatcher = StandardTestDispatcher(scheduler)
        Dispatchers.setMain(mainDispatcher)
        val vmStore = ViewModelStore()
        var db: NaijaPrepDatabase? = null
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val inMemoryDb = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
                .allowMainThreadQueries()
                .build()
            db = inMemoryDb
            val repo = buildStudyRepository(context, inMemoryDb)
            val store = CoachChatStore(context, ioDispatcher)

            // Seed saved history with the test scheduler so nothing runs until we advance it.
            CoroutineScope(ioDispatcher).launch {
                store.clear()
                store.save(
                    listOf(
                        StoredCoachTurn(fromStudent = true, text = "Old question", id = 1L),
                        StoredCoachTurn(fromStudent = false, text = "Old answer", id = 2L)
                    )
                )
            }
            scheduler.advanceUntilIdle()

            val factory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    AiCoachViewModel(repo, store) as T
            }
            val vm = ViewModelProvider(vmStore, factory)[AiCoachViewModel::class.java]

            // The restore coroutine has not run yet: lazy test dispatcher.
            assertTrue(vm.uiState.value.messages.isEmpty())

            // Student sends immediately, before loadPersistedHistory completes.
            vm.updateInput("First question")
            vm.send()
            assertTrue(vm.uiState.value.messages.any { it.fromStudent && it.text == "First question" })
            assertTrue(vm.uiState.value.messages.none { it.text == "Old question" })

            // Let restore, the save that waits on it, and the sample reply settle.
            scheduler.advanceUntilIdle()
            val deadline = System.currentTimeMillis() + 5_000L
            while (vm.uiState.value.isReplying && System.currentTimeMillis() < deadline) {
                Thread.sleep(10)
                scheduler.advanceUntilIdle()
            }

            // Restored turns appear before the new question...
            val texts = vm.uiState.value.messages.map { it.text }
            assertTrue(texts.size >= 3)
            assertEquals("Old question", texts[0])
            assertEquals("Old answer", texts[1])
            assertTrue(texts.contains("First question"))

            // ...and the saved file keeps the old turns plus the new question.
            val raw = context.getSharedPreferences(CoachChatStore.PREFS_NAME, Context.MODE_PRIVATE)
                .getString(CoachChatStore.KEY_TURNS, null)
                .orEmpty()
            assertTrue(raw.contains("Old question"))
            assertTrue(raw.contains("Old answer"))
            assertTrue(raw.contains("First question"))
            assertNull(vm.uiState.value.persistenceNotice)
        } finally {
            vmStore.clear()
            db?.close()
            Dispatchers.resetMain()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `save failure surfaces a plain non-blocking persistence notice`() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val vmStore = ViewModelStore()
        var db: NaijaPrepDatabase? = null
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val inMemoryDb = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
                .allowMainThreadQueries()
                .build()
            db = inMemoryDb
            val repo = buildStudyRepository(context, inMemoryDb)
            val failingStore = CoachChatStore(FailingPrefsContext(context), UnconfinedTestDispatcher())
            assertFalse(failingStore.save(listOf(StoredCoachTurn(true, "cannot persist"))))

            val factory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    AiCoachViewModel(repo, failingStore) as T
            }
            val vm = ViewModelProvider(vmStore, factory)[AiCoachViewModel::class.java]
            vm.updateInput("Will this save?")
            vm.send()

            // The student's message still works in this session, and the failure is visible.
            assertTrue(
                vm.uiState.value.messages.any { it.fromStudent && it.text == "Will this save?" }
            )
            assertEquals(COACH_PERSISTENCE_FAILED_NOTICE, vm.uiState.value.persistenceNotice)
            assertTrue(vm.uiState.value.persistenceNotice!!.contains("could not be saved"))
        } finally {
            vmStore.clear()
            db?.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `chat store keeps multiple conversations newest first and supports switch rename delete`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = CoachChatStore(context)
        store.clear()
        assertTrue(
            store.save(
                listOf(
                    StoredCoachTurn(fromStudent = true, text = "First chat question", id = 1L),
                    StoredCoachTurn(fromStudent = false, text = "First answer", id = 2L)
                )
            )
        )
        val firstId = store.activeConversationId()
        assertNotNull(firstId)
        assertEquals("First chat question", store.activeConversationTitle())

        val longQuestion = "Second chat question that keeps going on and on past the auto title limit"
        val secondId = store.startNewConversation()
        assertNotEquals(firstId, secondId)
        assertTrue(store.save(listOf(StoredCoachTurn(fromStudent = true, text = longQuestion, id = 1L))))

        val listed = store.listConversations()
        assertEquals(listOf(secondId, firstId), listed.map { it.id })
        assertEquals(2, listed[1].turnCount)
        assertEquals("First chat question", listed[1].title)
        assertEquals("First chat question", listed[1].preview)
        val autoTitle = listed[0].title
        assertTrue(autoTitle.endsWith("…"))
        assertEquals(43, autoTitle.length)
        assertEquals("Second chat question", store.loadConversation(secondId).single().text.take(20))

        val switched = store.switchConversation(firstId!!)
        assertNotNull(switched)
        assertEquals(listOf("First chat question", "First answer"), switched!!.map { it.text })
        assertEquals(firstId, store.activeConversationId())
        assertEquals("First chat question", store.activeConversationTitle())

        assertTrue(store.renameConversation(firstId, "  My   Chemistry chat  "))
        assertEquals("My Chemistry chat", store.activeConversationTitle())
        // A manual rename is kept when the chat continues...
        assertTrue(store.save(switched + StoredCoachTurn(fromStudent = true, text = "New follow-up", id = 3L)))
        assertEquals("My Chemistry chat", store.activeConversationTitle())
        // ...and a blank rename goes back to the automatic title.
        assertTrue(store.renameConversation(firstId, "   "))
        assertEquals("First chat question", store.activeConversationTitle())

        // Non-active deletion leaves the active chat alone.
        assertTrue(store.deleteConversation(secondId))
        assertEquals(listOf(firstId), store.listConversations().map { it.id })
        assertEquals(firstId, store.activeConversationId())

        // Deleting the active chat clears the active id and its data.
        assertTrue(store.deleteConversation(firstId))
        assertNull(store.activeConversationId())
        assertTrue(store.load().isEmpty())
        assertFalse(store.deleteConversation("missing_id"))
        assertTrue(store.clear())
    }

    @Test
    fun `chat store migrates legacy single thread into its first conversation`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = CoachChatStore(context)
        store.clear()
        val prefs = context.getSharedPreferences(CoachChatStore.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(
            CoachChatStore.KEY_TURNS,
            """[{"fromStudent":true,"text":"Legacy question","id":1},{"fromStudent":false,"text":"Legacy answer","id":2}]"""
        ).commit()

        val conversations = store.listConversations()
        assertEquals(1, conversations.size)
        assertEquals("Legacy question", conversations[0].title)
        assertEquals(2, conversations[0].turnCount)
        val activeId = store.activeConversationId()
        assertNotNull(activeId)
        assertEquals(activeId, store.ensureActiveConversationId())
        assertEquals("Legacy question", store.activeConversationTitle())
        assertEquals(listOf("Legacy question", "Legacy answer"), store.load().map { it.text })

        // The migration is persisted: later saves extend the same conversation.
        val existing = store.load()
        assertTrue(store.save(existing + StoredCoachTurn(fromStudent = true, text = "Newer question", id = 3L)))
        assertEquals(1, store.listConversations().size)
        assertEquals(activeId, store.activeConversationId())
        assertEquals("Legacy question", store.activeConversationTitle())
        assertTrue(store.load().any { it.text == "Newer question" })
        assertTrue(store.clear())
    }

    @Test
    fun `chat store tolerates corrupt legacy turns and skips broken conversation entries`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = CoachChatStore(context)
        store.clear()
        val prefs = context.getSharedPreferences(CoachChatStore.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(CoachChatStore.KEY_TURNS, "{bad legacy json").commit()
        assertTrue(store.load().isEmpty())
        assertTrue(store.listConversations().isEmpty())
        assertNull(store.activeConversationId())

        prefs.edit()
            .remove(CoachChatStore.KEY_TURNS)
            .putString(
                CoachChatStore.KEY_CONVERSATIONS,
                """
                    [
                      {"id":"good","title":"Stored title","titleEdited":true,"updatedAt":100,
                       "turns":[{"fromStudent":true,"text":"Stored question","id":1}]},
                      {"title":"Missing id","updatedAt":200,"turns":[{"fromStudent":true,"text":"Dropped","id":1}]},
                      {"id":"blank","title":"Blank","updatedAt":300,"turns":[{"fromStudent":true,"text":"   "}]}
                    ]
                """.trimIndent()
            )
            .putString(CoachChatStore.KEY_ACTIVE_ID, "good")
            .commit()
        val listed = store.listConversations()
        assertEquals(listOf("good"), listed.map { it.id })
        assertEquals("Stored title", listed[0].title)
        assertEquals(1, listed[0].turnCount)
        assertEquals("good", store.activeConversationId())
        assertEquals(listOf("Stored question"), store.load().map { it.text })
        assertTrue(store.clear())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `view model manages local chat history conversations and quiz compose mode`() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val vmStore = ViewModelStore()
        var db: NaijaPrepDatabase? = null
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val inMemoryDb = Room.inMemoryDatabaseBuilder(context, NaijaPrepDatabase::class.java)
                .allowMainThreadQueries()
                .build()
            db = inMemoryDb
            val repo = buildStudyRepository(context, inMemoryDb, InstantCoachTutor())
            val store = CoachChatStore(context, UnconfinedTestDispatcher())
            store.clear()
            store.save(
                listOf(
                    StoredCoachTurn(fromStudent = true, text = "Old question", id = 1L),
                    StoredCoachTurn(fromStudent = false, text = "Old answer", id = 2L)
                )
            )

            val factory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    AiCoachViewModel(repo, store) as T
            }
            val vm = ViewModelProvider(vmStore, factory)[AiCoachViewModel::class.java]
            assertEquals(listOf("Old question", "Old answer"), vm.uiState.value.messages.map { it.text })
            val oldId = vm.uiState.value.activeConversationId
            assertNotNull(oldId)
            assertEquals("Old question", vm.uiState.value.activeConversationTitle)
            assertEquals(1, vm.uiState.value.conversations.size)

            // Start a fresh chat, then send a message into it.
            vm.newChat()
            assertTrue(vm.uiState.value.messages.isEmpty())
            waitUntil {
                val id = vm.uiState.value.activeConversationId
                id != null && id != oldId
            }
            vm.updateInput("Tell me what to study next")
            vm.send()
            waitUntil {
                !vm.uiState.value.isReplying &&
                    vm.uiState.value.messages.any { !it.fromStudent && it.text.isNotBlank() } &&
                    vm.uiState.value.conversations.size == 2
            }
            val newId = vm.uiState.value.activeConversationId
            assertNotNull(newId)
            assertNotEquals(oldId, newId)
            assertEquals(listOf(newId, oldId), vm.uiState.value.conversations.map { it.id })
            assertEquals("Tell me what to study next", vm.uiState.value.activeConversationTitle)

            // Rename the active conversation.
            vm.renameConversation(newId!!, "Study plan")
            waitUntil { vm.uiState.value.activeConversationTitle == "Study plan" }
            assertEquals("Study plan", vm.uiState.value.conversations.first { it.id == newId }.title)

            // Switch back to the old conversation.
            vm.openConversation(oldId!!)
            waitUntil {
                vm.uiState.value.activeConversationId == oldId &&
                    vm.uiState.value.messages.map { it.text } == listOf("Old question", "Old answer")
            }
            assertEquals("Old question", vm.uiState.value.activeConversationTitle)

            // Deleting the active conversation falls back to the newest remaining one.
            vm.deleteConversation(oldId)
            waitUntil {
                vm.uiState.value.activeConversationId == newId &&
                    vm.uiState.value.messages.any { it.text == "Tell me what to study next" }
            }
            assertEquals("Study plan", vm.uiState.value.activeConversationTitle)
            assertEquals(listOf(newId), vm.uiState.value.conversations.map { it.id })

            // Deleting the last conversation leaves a fresh blank chat.
            vm.deleteConversation(newId)
            waitUntil {
                vm.uiState.value.messages.isEmpty() && vm.uiState.value.conversations.isEmpty()
            }
            assertNotNull(vm.uiState.value.activeConversationId)

            // Quiz me opens compose mode without sending; cancel clears the draft.
            vm.updateInput("Draft text")
            vm.beginQuizMe()
            assertTrue(vm.uiState.value.quizMeMode)
            assertTrue(vm.uiState.value.messages.isEmpty())
            vm.cancelQuizMe()
            assertFalse(vm.uiState.value.quizMeMode)
            assertEquals("", vm.uiState.value.input)
            assertTrue(vm.uiState.value.messages.isEmpty())

            // Typing a generic "quiz me" in normal mode enters quiz mode instead of sending.
            vm.updateInput("quiz me")
            vm.send()
            assertTrue(vm.uiState.value.quizMeMode)
            assertTrue(vm.uiState.value.messages.isEmpty())
            assertEquals("", vm.uiState.value.input)
            vm.cancelQuizMe()
        } finally {
            vmStore.clear()
            db?.close()
            Dispatchers.resetMain()
        }
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition() && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        assertTrue("Condition not met within ${timeoutMs}ms", condition())
    }

    private class FailingPrefsContext(base: Context) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences {
            throw IllegalStateException("Local storage unavailable in test")
        }
    }

    /**
     * Answers the coach with an immediate stream (no delay). The real offline stream
     * uses delay(), which never resumes under the test's unconfined main dispatcher
     * unless virtual time is advanced.
     */
    private class InstantCoachTutor : AiTutorRepository {
        override val activeNoticeFlow: Flow<String> = flowOf("Live AI Active")
        override val isConfiguredFlow: Flow<Boolean> = flowOf(true)

        override suspend fun teachTopic(subjectSlug: String, topic: String): Result<String> =
            Result.success("Lesson")

        override fun explainQuestionStream(
            question: QuestionEntity,
            studentPicked: String?,
            focus: String
        ): Flow<AiStreamChunk> = flowOf(AiStreamChunk.Complete("Explanation"))

        override suspend fun generateTopicDrill(
            subjectSlug: String,
            topic: String,
            count: Int
        ): Result<TopicDrillResult> = Result.failure(IllegalStateException("Not used in this test"))

        override suspend fun testConnection(config: AiProviderConfig): Result<String> =
            Result.success("Connected")

        override fun askCoach(
            question: String,
            studentContext: String,
            history: List<CoachTurn>
        ): Flow<AiStreamChunk> = flowOf(
            AiStreamChunk.Partial("Revise "),
            AiStreamChunk.Complete("Revise your weakest topics first.")
        )
    }

    private fun buildStudyRepository(
        context: Context,
        db: NaijaPrepDatabase,
        tutor: AiTutorRepository? = null
    ): StudyRepository {
        val prefs = UserPreferencesRepository(context)
        return StudyRepository(
            questionDao = db.questionDao(),
            mistakeDao = db.mistakeDao(),
            activeExamDao = db.activeExamDao(),
            examHistoryDao = db.examHistoryDao(),
            bookmarkDao = db.bookmarkDao(),
            aiCacheDao = db.aiCacheDao(),
            topicLessonDao = db.topicLessonDao(),
            prefsRepo = prefs,
            aiTutorRepository = tutor ?: UnifiedAiTutorRepository(prefs, MultiProviderAiService())
        )
    }
}
