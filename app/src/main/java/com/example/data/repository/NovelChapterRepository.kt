package com.example.data.repository

import android.content.Context
import com.example.data.model.NovelChapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Loads the offline clean-text novel once and keeps the parsed chapters in memory. */
object NovelChapterRepository {
    private const val ASSET = "novel/chapters.json"
    private var cached: List<NovelChapter>? = null

    suspend fun load(context: Context): List<NovelChapter> = withContext(Dispatchers.IO) {
        cached?.let { return@withContext it }
        val text = context.assets.open(ASSET).bufferedReader().use { it.readText() }
        val array: JSONArray = JSONObject(text).optJSONArray("chapters") ?: JSONArray()
        val chapters = buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val paragraphsObj = obj.optJSONArray("paragraphs") ?: JSONArray()
                val paragraphs = buildList {
                    for (p in 0 until paragraphsObj.length()) {
                        paragraphsObj.optString(p).takeIf { it.isNotBlank() }?.let(::add)
                    }
                }
                if (paragraphs.isNotEmpty()) {
                    add(
                        NovelChapter(
                            number = obj.optInt("number", i + 1),
                            title = obj.optString("title").ifBlank { "Chapter ${i + 1}" },
                            paragraphs = paragraphs
                        )
                    )
                }
            }
        }
        cached = chapters
        chapters
    }

    fun clearCache() {
        cached = null
    }
}
