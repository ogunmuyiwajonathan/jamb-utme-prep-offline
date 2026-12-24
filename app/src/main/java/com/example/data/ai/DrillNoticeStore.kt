package com.example.data.ai

import android.content.Context
import org.json.JSONObject

/**
 * Remembers which saved topic-drill packs are offline samples (or live-AI fallbacks)
 * so the saved-pack list can show the same honest notice as the generated drill.
 * Keyed by `subjectSlug_topic`. Storage failures never throw to the caller.
 */
class DrillNoticeStore(context: Context) {

    private val appContext = context.applicationContext

    private val prefs
        get() = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Returns every stored `subject_topic -> notice` entry; corrupt JSON yields an empty map. */
    fun loadAll(): Map<String, String> {
        val raw = try {
            prefs.getString(KEY_NOTICES, null).orEmpty()
        } catch (_: Exception) {
            return emptyMap()
        }
        if (raw.isBlank()) return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val out = linkedMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val notice = obj.optString(key).trim()
                if (key.isNotBlank() && notice.isNotEmpty()) out[key] = notice
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /**
     * Stores [notice] for the pack, or removes the entry when [notice] is null/blank
     * (live AI output). Returns the updated map so callers can publish it directly.
     */
    fun saveNotice(subjectSlug: String, topic: String, notice: String?): Map<String, String> {
        val key = keyFor(subjectSlug, topic)
        val updated = loadAll().toMutableMap()
        if (notice.isNullOrBlank()) updated.remove(key) else updated[key] = notice.trim()
        try {
            val obj = JSONObject()
            updated.forEach { (k, v) -> obj.put(k, v) }
            prefs.edit().putString(KEY_NOTICES, obj.toString()).apply()
        } catch (_: Exception) {
            // Local storage unavailable: keep the in-memory result for this session.
        }
        return updated
    }

    companion object {
        internal const val PREFS_NAME = "naijaprep_topic_drill_notices"
        internal const val KEY_NOTICES = "drill_notices_json"

        internal fun keyFor(subjectSlug: String, topic: String): String =
            "${subjectSlug.trim()}_${topic.trim()}"
    }
}
