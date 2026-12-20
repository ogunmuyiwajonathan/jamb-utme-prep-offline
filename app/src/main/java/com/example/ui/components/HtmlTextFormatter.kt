package com.example.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em

/**
 * Normalises the plain-text maths/chemistry notation that ALOC and OCR'd exams use into
 * either Unicode characters or the `<sup>` tags this formatter already understands:
 *
 *  - `x^2`, `8^(2/3)`, `3^-1`, `10^n`  →  `<sup>…</sup>`
 *  - OCR bracket artefacts `〖27〗`      →  `(27)`
 *
 * Caret operators that are NOT exponents (`a ^ b`, `^ (7 * -1)`) are left untouched
 * because their operand contains spaces or operators outside the allowed set.
 */
private val CARET_PAREN_EXPONENT = Regex("\\^\\(([0-9A-Za-z/.+\\-]{1,12})\\)")
private val CARET_NUMBER_EXPONENT = Regex("\\^(-?\\d+(?:/\\d+)?)")
private val CARET_LETTER_EXPONENT = Regex("\\^([A-Za-z])")

fun normalizeMathNotation(input: String): String {
    if (input.isEmpty()) return input
    var out = input
        .replace('〖', '(')
        .replace('〗', ')')
    // 8^(2/3) or x^(-1)
    out = CARET_PAREN_EXPONENT.replace(out, "<sup>$1</sup>")
    // x^2, 10^-3, 243/32^1 — digits, optional fraction
    out = CARET_NUMBER_EXPONENT.replace(out, "<sup>$1</sup>")
    // 10^n
    out = CARET_LETTER_EXPONENT.replace(out, "<sup>$1</sup>")
    return out
}

/**
 * Formats ALOC & UTME question HTML snippets (<sup>, <sub>, <b>, <i>, <u>, <br>, entities)
 * into a crisp Compose AnnotatedString without WebView overhead.
 */
fun formatQuestionHtml(raw: String): AnnotatedString {
    if (raw.isBlank()) return AnnotatedString("")

    val normalized = normalizeMathNotation(raw)
        .replace("<br\\s*/?>".toRegex(RegexOption.IGNORE_CASE), "\n")
        .replace("</p>\\s*<p[^>]*>".toRegex(RegexOption.IGNORE_CASE), "\n\n")
        .replace("</?p[^>]*>".toRegex(RegexOption.IGNORE_CASE), "")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&times;", "×")
        .replace("&divide;", "÷")
        .replace("&plusmn;", "±")
        .replace("&deg;", "°")
        .replace("&rarr;", "→")
        .replace("&sup2;", "²")
        .replace("&sup3;", "³")
        .replace("&minus;", "−")
        .trim()

    val tagRegex = Regex("</?(sup|sub|b|strong|i|em|u)\\b[^>]*>", RegexOption.IGNORE_CASE)

    return buildAnnotatedString {
        var cursor = 0
        var boldDepth = 0
        var italicDepth = 0
        var underlineDepth = 0
        var supDepth = 0
        var subDepth = 0

        fun appendStyled(segment: String) {
            if (segment.isEmpty()) return
            // Strip any unrecognized leftover HTML tags gracefully
            val clean = segment.replace(Regex("<[^>]+>"), "")
            if (clean.isEmpty()) return
            val start = length
            append(clean)
            val end = length
            if (boldDepth > 0 || italicDepth > 0 || underlineDepth > 0 || supDepth > 0 || subDepth > 0) {
                addStyle(
                    SpanStyle(
                        fontWeight = if (boldDepth > 0) FontWeight.Bold else null,
                        fontStyle = if (italicDepth > 0) FontStyle.Italic else null,
                        textDecoration = if (underlineDepth > 0) TextDecoration.Underline else null,
                        baselineShift = when {
                            supDepth > 0 -> BaselineShift.Superscript
                            subDepth > 0 -> BaselineShift.Subscript
                            else -> null
                        },
                        fontSize = if (supDepth > 0 || subDepth > 0) 0.78.em else androidx.compose.ui.unit.TextUnit.Unspecified
                    ),
                    start = start,
                    end = end
                )
            }
        }

        for (match in tagRegex.findAll(normalized)) {
            appendStyled(normalized.substring(cursor, match.range.first))
            val tagText = match.value.lowercase()
            val isClosing = tagText.startsWith("</")
            val tagName = match.groupValues[1].lowercase()
            val delta = if (isClosing) -1 else 1
            when (tagName) {
                "b", "strong" -> boldDepth = (boldDepth + delta).coerceAtLeast(0)
                "i", "em" -> italicDepth = (italicDepth + delta).coerceAtLeast(0)
                "u" -> underlineDepth = (underlineDepth + delta).coerceAtLeast(0)
                "sup" -> supDepth = (supDepth + delta).coerceAtLeast(0)
                "sub" -> subDepth = (subDepth + delta).coerceAtLeast(0)
            }
            cursor = match.range.last + 1
        }
        if (cursor < normalized.length) {
            appendStyled(normalized.substring(cursor))
        }
    }
}
