package com.example.ui.components

fun resolveImageUrl(url: String?): String? {
    if (url.isNullOrBlank()) return null
    val trimmed = url.trim()
    return when {
        trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
        trimmed.startsWith("file://") -> trimmed
        trimmed.startsWith("images/") || trimmed.startsWith("alocpack/") -> "file:///android_asset/alocpack/$trimmed"
        else -> "file:///android_asset/alocpack/$trimmed"
    }
}

fun isVisualQuestion(questionHtml: String, section: String): Boolean {
    val visualRegex = Regex("""\b(diagram|chart|graph|figure|above|below|shown)\b""", RegexOption.IGNORE_CASE)
    return visualRegex.containsMatchIn(questionHtml) || visualRegex.containsMatchIn(section)
}
