package com.example.data.ai

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/**
 * One persisted coach/student turn. [id] is optional so older saved JSON still loads.
 * Quiz turns carry the question payload plus the chosen option and round id; plain chat
 * turns leave those null.
 */
data class StoredCoachTurn(
    val fromStudent: Boolean,
    val text: String,
    val id: Long? = null,
    val quiz: CoachQuizQuestion? = null,
    val selectedOption: String? = null,
    val roundId: String? = null
)

/** Compact description of one saved coach conversation for the history list. */
data class CoachConversationSummary(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val preview: String,
    val turnCount: Int
)

private data class StoredConversation(
    val id: String,
    val title: String,
    val titleEdited: Boolean,
    val updatedAt: Long,
    val turns: List<StoredCoachTurn>
)

internal const val COACH_NEW_CHAT_TITLE = "New chat"
internal const val COACH_AUTO_TITLE_CHARS = 42
internal const val COACH_TITLE_MAX_CHARS = 60
internal const val COACH_PREVIEW_MAX_CHARS = 60
private const val COACH_MAX_CONVERSATIONS = 40
private const val COACH_MAX_ID_CHARS = 64

/** Collapses whitespace and strips control characters so titles are single-line plain text. */
internal fun normalizeCoachTitleText(raw: String): String {
    val cleaned = buildString(raw.length) {
        for (ch in raw) append(if (ch.isISOControl()) ' ' else ch)
    }
    return cleaned.trim().replace(Regex("\\s+"), " ")
}

/** Auto title: first student turn's text, cut to 42 chars with an ellipsis, else "New chat". */
internal fun autoCoachChatTitle(turns: List<StoredCoachTurn>): String {
    val firstStudent = turns.firstOrNull { it.fromStudent && it.text.isNotBlank() }?.text
        ?: return COACH_NEW_CHAT_TITLE
    val clean = normalizeCoachTitleText(firstStudent)
    if (clean.isEmpty()) return COACH_NEW_CHAT_TITLE
    return if (clean.length > COACH_AUTO_TITLE_CHARS) {
        clean.take(COACH_AUTO_TITLE_CHARS).trimEnd() + "…"
    } else {
        clean
    }
}

/** Preview line for the history list: first student text, else first quiz topic. */
internal fun coachConversationPreview(turns: List<StoredCoachTurn>): String {
    val studentText = turns.firstOrNull { it.fromStudent && it.text.isNotBlank() }?.text
    val quizTopic = turns.firstNotNullOfOrNull { turn ->
        turn.quiz?.topic?.takeIf { it.isNotBlank() }
    }
    val fallbackText = turns.firstOrNull { it.text.isNotBlank() }?.text
    val clean = normalizeCoachTitleText(studentText ?: quizTopic ?: fallbackText.orEmpty())
    if (clean.isEmpty()) return ""
    return if (clean.length > COACH_PREVIEW_MAX_CHARS) {
        clean.take(COACH_PREVIEW_MAX_CHARS).trimEnd() + "…"
    } else {
        clean
    }
}

private fun StoredConversation.displayTitle(): String {
    if (!titleEdited) return autoCoachChatTitle(turns)
    val clean = normalizeCoachTitleText(title).take(COACH_TITLE_MAX_CHARS).trimEnd()
    return clean.ifEmpty { COACH_NEW_CHAT_TITLE }
}

/**
 * Persists AI Study Coach conversations locally as JSON in SharedPreferences so chats
 * survive leaving the screen and app restarts. Supports multiple conversations (new,
 * list, switch, rename, delete) while keeping the legacy single-thread key mirrored to
 * the active conversation for older readers. Corrupt or missing data degrades to empty;
 * nothing here throws to the caller.
 */
class CoachChatStore(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    private val appContext = context.applicationContext
    private val storageMutex = Mutex()

    private val prefs
        get() = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private class StoreState(
        val conversations: MutableList<StoredConversation>,
        val activeId: String?,
        val migratedLegacy: Boolean,
        val corrupt: Boolean
    )

    /**
     * Loads the active conversation's saved turns oldest-first. Plain turns need non-blank
     * text; quiz turns are kept even with empty assistant text, as long as the quiz payload
     * itself is valid. Bad JSON yields an empty list and an invalid quiz object is ignored
     * rather than crashing. A legacy single thread stored only under [KEY_TURNS] is migrated
     * into a conversation on first read.
     */
    suspend fun load(): List<StoredCoachTurn> = withContext(ioDispatcher) {
        storageMutex.withLock {
            try {
                val sharedPrefs = prefs
                val rawConversations = sharedPrefs.getString(KEY_CONVERSATIONS, null)
                if (rawConversations != null) {
                    val parsed = parseConversations(rawConversations)
                        ?: return@withLock emptyList()
                    if (parsed.isNotEmpty()) {
                        val activeId = sharedPrefs.getString(KEY_ACTIVE_ID, null)
                            ?.trim()?.takeIf { it.isNotEmpty() }
                        return@withLock parsed.firstOrNull { it.id == activeId }?.turns ?: emptyList()
                    }
                    // Empty conversation array: fall through to legacy migration below.
                }
                val legacy = parseLegacyTurns(sharedPrefs.getString(KEY_TURNS, null))
                if (legacy.isEmpty()) return@withLock emptyList()
                val now = System.currentTimeMillis()
                val conversation = StoredConversation(
                    id = newConversationId(),
                    title = autoCoachChatTitle(legacy),
                    titleEdited = false,
                    updatedAt = now,
                    turns = legacy
                )
                writeConversations(listOf(conversation), conversation.id)
                conversation.turns
            } catch (e: Exception) {
                // Corrupt JSON or storage failure must never crash the coach.
                emptyList()
            }
        }
    }

    /**
     * Saves [turns] into the active conversation (creating one when none is active),
     * sanitising turns and keeping only the newest [MAX_PERSISTED_TURNS]. Auto-titles are
     * refreshed unless the student renamed the chat manually. Returns false on failure.
     */
    suspend fun save(turns: List<StoredCoachTurn>): Boolean = withContext(ioDispatcher) {
        storageMutex.withLock {
            try {
                val state = readState()
                val conversations = state.conversations
                val sanitized = sanitizeTurns(turns)
                val updatedAt = nextUpdatedAt(conversations)
                val activeIndex = conversations.indexOfFirst { it.id == state.activeId }
                val activeConversation: StoredConversation
                if (activeIndex >= 0) {
                    val old = conversations[activeIndex]
                    val title = if (old.titleEdited) {
                        old.title
                    } else {
                        autoCoachChatTitle(sanitized)
                    }
                    activeConversation = old.copy(
                        title = title.ifEmpty { COACH_NEW_CHAT_TITLE },
                        updatedAt = updatedAt,
                        turns = sanitized
                    )
                    conversations[activeIndex] = activeConversation
                } else {
                    val id = state.activeId?.takeIf { it.isNotBlank() } ?: newConversationId()
                    activeConversation = StoredConversation(
                        id = id,
                        title = autoCoachChatTitle(sanitized),
                        titleEdited = false,
                        updatedAt = updatedAt,
                        turns = sanitized
                    )
                    conversations.add(activeConversation)
                }
                val trimmed = trimConversations(conversations, activeConversation.id)
                writeConversations(trimmed, activeConversation.id)
            } catch (e: Exception) {
                false
            }
        }
    }

    /** Removes every saved conversation and the legacy thread copy. Returns false on failure. */
    suspend fun clear(): Boolean = withContext(ioDispatcher) {
        storageMutex.withLock {
            try {
                prefs.edit()
                    .remove(KEY_TURNS)
                    .remove(KEY_CONVERSATIONS)
                    .remove(KEY_ACTIVE_ID)
                    .apply()
                true
            } catch (e: Exception) {
                false
            }
        }
    }

    /**
     * Returns the active conversation id, creating and persisting a blank conversation when
     * missing, and migrating a legacy [KEY_TURNS] thread into a conversation first.
     */
    suspend fun ensureActiveConversationId(): String = withContext(ioDispatcher) {
        storageMutex.withLock {
            try {
                val state = readState()
                val conversations = state.conversations
                val activeId = state.activeId
                if (activeId != null && conversations.any { it.id == activeId }) {
                    if (state.migratedLegacy) writeConversations(conversations, activeId)
                    return@withLock activeId
                }
                val fallback = conversations.filter { it.turns.isNotEmpty() }.maxByOrNull { it.updatedAt }
                    ?: conversations.maxByOrNull { it.updatedAt }
                if (fallback != null) {
                    writeConversations(conversations, fallback.id)
                    return@withLock fallback.id
                }
                val now = System.currentTimeMillis()
                val conversation = StoredConversation(
                    id = newConversationId(),
                    title = COACH_NEW_CHAT_TITLE,
                    titleEdited = false,
                    updatedAt = now,
                    turns = emptyList()
                )
                writeConversations(listOf(conversation), conversation.id)
                conversation.id
            } catch (e: Exception) {
                newConversationId()
            }
        }
    }

    suspend fun activeConversationId(): String? = withContext(ioDispatcher) {
        storageMutex.withLock {
            try {
                val state = readState()
                if (state.corrupt) null else state.activeId
            } catch (e: Exception) {
                null
            }
        }
    }

    suspend fun activeConversationTitle(): String? = withContext(ioDispatcher) {
        storageMutex.withLock {
            try {
                val state = readState()
                if (state.corrupt) return@withLock null
                val active = state.conversations.firstOrNull { it.id == state.activeId }
                    ?: return@withLock null
                active.displayTitle()
            } catch (e: Exception) {
                null
            }
        }
    }

    /** Lists saved conversations with at least one turn, newest first. */
    suspend fun listConversations(): List<CoachConversationSummary> = withContext(ioDispatcher) {
        storageMutex.withLock {
            try {
                val state = readState()
                if (state.corrupt) return@withLock emptyList()
                state.conversations
                    .filter { it.turns.isNotEmpty() }
                    .sortedWith(
                        compareByDescending<StoredConversation> { it.updatedAt }
                            .thenByDescending { it.id }
                    )
                    .map { conversation ->
                        CoachConversationSummary(
                            id = conversation.id,
                            title = conversation.displayTitle(),
                            updatedAt = conversation.updatedAt,
                            preview = coachConversationPreview(conversation.turns),
                            turnCount = conversation.turns.size
                        )
                    }
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    /** Loads one conversation's turns without changing which conversation is active. */
    suspend fun loadConversation(id: String): List<StoredCoachTurn> = withContext(ioDispatcher) {
        storageMutex.withLock {
            try {
                val state = readState()
                if (state.corrupt) return@withLock emptyList()
                state.conversations.firstOrNull { it.id == id }?.turns ?: emptyList()
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    /**
     * Makes [id] the active conversation and returns its turns, or null when the id is
     * unknown (leaving the active conversation unchanged).
     */
    suspend fun switchConversation(id: String): List<StoredCoachTurn>? = withContext(ioDispatcher) {
        storageMutex.withLock {
            try {
                val state = readState()
                if (state.corrupt) return@withLock null
                val target = state.conversations.firstOrNull { it.id == id } ?: return@withLock null
                val saved = writeConversations(state.conversations, target.id)
                if (saved) target.turns else null
            } catch (e: Exception) {
                null
            }
        }
    }

    /**
     * Starts a new blank active conversation and returns its id. Reuses the current active
     * conversation when it is already blank so empty chats never pile up.
     */
    suspend fun startNewConversation(): String = withContext(ioDispatcher) {
        storageMutex.withLock {
            try {
                val state = readState()
                val conversations = state.conversations
                val active = conversations.firstOrNull { it.id == state.activeId }
                if (active != null && active.turns.isEmpty()) {
                    if (state.migratedLegacy) writeConversations(conversations, active.id)
                    return@withLock active.id
                }
                val blank = conversations.firstOrNull { it.turns.isEmpty() }
                if (blank != null) {
                    writeConversations(conversations, blank.id)
                    return@withLock blank.id
                }
                val now = System.currentTimeMillis()
                val conversation = StoredConversation(
                    id = newConversationId(),
                    title = COACH_NEW_CHAT_TITLE,
                    titleEdited = false,
                    updatedAt = nextUpdatedAt(conversations),
                    turns = emptyList()
                )
                conversations.add(conversation)
                val trimmed = trimConversations(conversations, conversation.id)
                writeConversations(trimmed, conversation.id)
                conversation.id
            } catch (e: Exception) {
                newConversationId()
            }
        }
    }

    /**
     * Renames a conversation. Blank text resets it to the automatic title. Returns false
     * when the conversation does not exist or storage fails.
     */
    suspend fun renameConversation(id: String, newTitle: String): Boolean = withContext(ioDispatcher) {
        storageMutex.withLock {
            try {
                val state = readState()
                if (state.corrupt) return@withLock false
                val conversations = state.conversations
                val index = conversations.indexOfFirst { it.id == id }
                if (index < 0) return@withLock false
                val old = conversations[index]
                val cleaned = normalizeCoachTitleText(newTitle)
                    .take(COACH_TITLE_MAX_CHARS)
                    .trimEnd()
                val updated = if (cleaned.isEmpty()) {
                    old.copy(title = autoCoachChatTitle(old.turns), titleEdited = false)
                } else {
                    old.copy(title = cleaned, titleEdited = true)
                }
                conversations[index] = updated
                writeConversations(conversations, state.activeId)
            } catch (e: Exception) {
                false
            }
        }
    }

    /**
     * Deletes a conversation. When it was active the active id is cleared; the view model
     * decides which conversation (if any) becomes active next. Returns false when missing
     * or storage fails.
     */
    suspend fun deleteConversation(id: String): Boolean = withContext(ioDispatcher) {
        storageMutex.withLock {
            try {
                val state = readState()
                if (state.corrupt) return@withLock false
                val conversations = state.conversations
                if (conversations.none { it.id == id }) return@withLock false
                val wasActive = state.activeId == id
                conversations.removeAll { it.id == id }
                val nextActive = if (wasActive) {
                    null
                } else {
                    state.activeId?.takeIf { active -> conversations.any { it.id == active } }
                }
                writeConversations(conversations, nextActive)
            } catch (e: Exception) {
                false
            }
        }
    }

    // ---- Internal storage helpers (callers hold storageMutex) ------------------

    private fun readState(): StoreState {
        val sharedPrefs = prefs
        val rawConversations = sharedPrefs.getString(KEY_CONVERSATIONS, null)
        if (rawConversations != null) {
            val parsed = parseConversations(rawConversations)
                ?: return StoreState(mutableListOf(), null, migratedLegacy = false, corrupt = true)
            if (parsed.isNotEmpty()) {
                val storedActive = sharedPrefs.getString(KEY_ACTIVE_ID, null)
                    ?.trim()?.takeIf { it.isNotEmpty() }?.take(COACH_MAX_ID_CHARS)
                val validActive = storedActive?.takeIf { id -> parsed.any { it.id == id } }
                return StoreState(
                    conversations = parsed.toMutableList(),
                    activeId = validActive,
                    migratedLegacy = false,
                    corrupt = false
                )
            }
            // Empty stored array: fall through to legacy KEY_TURNS migration.
        }
        val legacy = parseLegacyTurns(sharedPrefs.getString(KEY_TURNS, null))
        if (legacy.isEmpty()) {
            return StoreState(mutableListOf(), null, migratedLegacy = false, corrupt = false)
        }
        val now = System.currentTimeMillis()
        val conversation = StoredConversation(
            id = newConversationId(),
            title = autoCoachChatTitle(legacy),
            titleEdited = false,
            updatedAt = now,
            turns = legacy
        )
        // Persist the migrated conversation right away so every reader sees the same id.
        writeConversations(listOf(conversation), conversation.id)
        return StoreState(
            conversations = mutableListOf(conversation),
            activeId = conversation.id,
            migratedLegacy = false,
            corrupt = false
        )
    }

    private fun writeConversations(conversations: List<StoredConversation>, activeId: String?): Boolean {
        return try {
            val editor = prefs.edit()
            val array = JSONArray()
            conversations.forEach { array.put(conversationToJson(it)) }
            editor.putString(KEY_CONVERSATIONS, array.toString())
            if (activeId != null) {
                editor.putString(KEY_ACTIVE_ID, activeId)
            } else {
                editor.remove(KEY_ACTIVE_ID)
            }
            val active = conversations.firstOrNull { it.id == activeId }
            if (active != null) {
                editor.putString(KEY_TURNS, turnsToJsonArray(active.turns).toString())
            } else {
                editor.remove(KEY_TURNS)
            }
            editor.apply()
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun sanitizeTurns(turns: List<StoredCoachTurn>): List<StoredCoachTurn> =
        turns
            .filter { it.text.isNotBlank() || it.quiz != null }
            .takeLast(MAX_PERSISTED_TURNS)
            .map { turn ->
                val quiz = turn.quiz
                val selected = if (quiz == null) {
                    null
                } else {
                    turn.selectedOption?.trim()?.lowercase(Locale.US)
                        ?.takeIf { it in QUIZ_OPTION_LETTERS }
                }
                turn.copy(
                    text = turn.text.trim().take(MAX_TURN_CHARS),
                    selectedOption = selected,
                    roundId = turn.roundId?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_ROUND_ID_CHARS)
                )
            }

    private fun trimConversations(
        conversations: MutableList<StoredConversation>,
        activeId: String?
    ): MutableList<StoredConversation> {
        while (conversations.size > COACH_MAX_CONVERSATIONS) {
            val victim = conversations
                .filter { it.id != activeId }
                .minWithOrNull(compareBy<StoredConversation> { it.updatedAt }.thenBy { it.id })
                ?: break
            conversations.remove(victim)
        }
        return conversations
    }

    private fun nextUpdatedAt(conversations: List<StoredConversation>): Long {
        val now = System.currentTimeMillis()
        val newest = conversations.maxOfOrNull { it.updatedAt } ?: 0L
        return if (now > newest) now else newest + 1L
    }

    private fun parseConversations(raw: String): List<StoredConversation>? {
        if (raw.isBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            val out = ArrayList<StoredConversation>(minOf(array.length(), COACH_MAX_CONVERSATIONS))
            val seenIds = HashSet<String>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim().take(COACH_MAX_ID_CHARS)
                if (id.isEmpty() || !seenIds.add(id)) continue
                val turns = parseTurnsArray(obj.optJSONArray("turns"))
                val storedUpdatedAt = obj.optLong("updatedAt", 0L).coerceAtLeast(0L)
                val storedTitle = normalizeCoachTitleText(obj.optString("title"))
                    .take(COACH_TITLE_MAX_CHARS)
                    .trimEnd()
                val titleEdited = obj.optBoolean("titleEdited", false) && storedTitle.isNotEmpty()
                val title = if (titleEdited) storedTitle else autoCoachChatTitle(turns)
                out.add(
                    StoredConversation(
                        id = id,
                        title = title.ifEmpty { COACH_NEW_CHAT_TITLE },
                        titleEdited = titleEdited,
                        updatedAt = storedUpdatedAt,
                        turns = turns
                    )
                )
            }
            out.take(COACH_MAX_CONVERSATIONS)
        } catch (e: Exception) {
            null
        }
    }

    private fun conversationToJson(conversation: StoredConversation): JSONObject =
        JSONObject().apply {
            put("id", conversation.id)
            put("title", conversation.title)
            put("titleEdited", conversation.titleEdited)
            put("updatedAt", conversation.updatedAt)
            put("turns", turnsToJsonArray(conversation.turns))
        }

    private fun turnsToJsonArray(turns: List<StoredCoachTurn>): JSONArray {
        val array = JSONArray()
        turns
            .filter { it.text.isNotBlank() || it.quiz != null }
            .takeLast(MAX_PERSISTED_TURNS)
            .forEach { turn ->
                val obj = JSONObject()
                obj.put("fromStudent", turn.fromStudent)
                obj.put("text", turn.text.trim().take(MAX_TURN_CHARS))
                turn.id?.takeIf { it > 0L }?.let { obj.put("id", it) }
                turn.quiz?.let { obj.put("quiz", it.toJson()) }
                val picked = turn.selectedOption?.trim()?.lowercase(Locale.US)
                    ?.takeIf { it in QUIZ_OPTION_LETTERS }
                if (picked != null) obj.put("selectedOption", picked)
                val roundId = turn.roundId?.trim()?.takeIf { it.isNotEmpty() }
                if (roundId != null) obj.put("roundId", roundId.take(MAX_ROUND_ID_CHARS))
                array.put(obj)
            }
        return array
    }

    private fun parseTurnsArray(array: JSONArray?): List<StoredCoachTurn> {
        if (array == null) return emptyList()
        val out = ArrayList<StoredCoachTurn>(minOf(array.length(), MAX_PERSISTED_TURNS))
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            parseTurn(item)?.let { out.add(it) }
        }
        return out.takeLast(MAX_PERSISTED_TURNS)
    }

    private fun parseTurn(item: JSONObject): StoredCoachTurn? {
        val text = item.optString("text").trim().take(MAX_TURN_CHARS)
        val quiz = CoachQuizQuestion.fromJson(item.optJSONObject("quiz"))
        if (text.isEmpty() && quiz == null) return null
        val id = item.optLong("id", -1L).takeIf { it > 0L }
        val selected = if (quiz == null) {
            null
        } else {
            item.optString("selectedOption").trim().lowercase(Locale.US)
                .takeIf { it in QUIZ_OPTION_LETTERS }
        }
        val roundId = item.optString("roundId").trim()
            .takeIf { it.isNotEmpty() }?.take(MAX_ROUND_ID_CHARS)
        return StoredCoachTurn(
            fromStudent = item.optBoolean("fromStudent", false),
            text = text,
            id = id,
            quiz = quiz,
            selectedOption = selected,
            roundId = roundId
        )
    }

    private fun parseLegacyTurns(raw: String?): List<StoredCoachTurn> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            parseTurnsArray(JSONArray(raw))
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun newConversationId(): String =
        "chat_" + UUID.randomUUID().toString().replace("-", "").take(16)

    companion object {
        internal const val PREFS_NAME = "naijaprep_coach_chat"
        internal const val KEY_TURNS = "coach_turns_json"
        internal const val KEY_CONVERSATIONS = "coach_conversations_json"
        internal const val KEY_ACTIVE_ID = "coach_active_id"
        internal const val MAX_PERSISTED_TURNS = 60
        internal const val MAX_TURN_CHARS = 4000
        internal const val MAX_ROUND_ID_CHARS = 64
    }
}
