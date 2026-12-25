package com.example.data.model

import com.example.data.local.QuestionEntity

/**
 * Filter inputs for the offline question search / practice builder.
 *
 * Blank strings and `false` mean "filter off". [normalized] trims text fields and
 * lower-cases the subject slug so repeated UI calls compare consistently.
 */
data class QuestionSearchFilters(
    val query: String = "",
    val subjectSlug: String = "",
    val year: String = "",
    val topic: String = "",
    val hasDiagramOnly: Boolean = false
) {
    val hasActiveFilter: Boolean
        get() = query.isNotBlank() ||
            subjectSlug.isNotBlank() ||
            year.isNotBlank() ||
            topic.isNotBlank() ||
            hasDiagramOnly

    fun normalized(): QuestionSearchFilters = copy(
        query = query.trim(),
        subjectSlug = subjectSlug.trim().lowercase(),
        year = year.trim(),
        topic = topic.trim()
    )
}

/**
 * One page of search results plus the total matching count for the same filters.
 */
data class QuestionSearchPage(
    val items: List<QuestionEntity>,
    val total: Int,
    val offset: Int,
    val limit: Int
) {
    val hasMore: Boolean
        get() = offset + items.size < total

    val nextOffset: Int
        get() = offset + items.size
}
