package com.example.data.model

/** One chapter of the bundled clean-text novel reader. */
data class NovelChapter(
    val number: Int,
    val title: String,
    val paragraphs: List<String>
)
