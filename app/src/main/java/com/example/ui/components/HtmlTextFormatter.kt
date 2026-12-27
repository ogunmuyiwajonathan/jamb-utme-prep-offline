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
 * LaTeX command → plain Unicode/plain word table used by [normalizeAiMath]. AI tutors
 * often answer in LaTeX; students should see real symbols (Δ, θ, ×, √) instead of code.
 */
private val LATEX_SYMBOLS: Map<String, String> = mapOf(
    // Greek
    "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε",
    "varepsilon" to "ε", "zeta" to "ζ", "eta" to "η", "theta" to "θ", "vartheta" to "θ",
    "iota" to "ι", "kappa" to "κ", "lambda" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ",
    "pi" to "π", "rho" to "ρ", "sigma" to "σ", "tau" to "τ", "upsilon" to "υ",
    "phi" to "φ", "varphi" to "φ", "chi" to "χ", "psi" to "ψ", "omega" to "ω",
    "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ", "Xi" to "Ξ",
    "Pi" to "Π", "Sigma" to "Σ", "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω",
    // Operators & relations
    "times" to "×", "div" to "÷", "pm" to "±", "mp" to "∓", "cdot" to "·",
    "cdots" to "…", "ldots" to "…", "dots" to "…", "vdots" to "⋮",
    "approx" to "≈", "neq" to "≠", "ne" to "≠", "leq" to "≤", "le" to "≤",
    "geq" to "≥", "ge" to "≥", "ll" to "≪", "gg" to "≫", "equiv" to "≡",
    "sim" to "∼", "propto" to "∝", "to" to "→", "rightarrow" to "→",
    "Rightarrow" to "⇒", "leftarrow" to "←", "leftrightarrow" to "↔",
    "implies" to "⇒", "therefore" to "∴", "because" to "∵",
    "angle" to "∠", "perp" to "⊥", "parallel" to "∥", "in" to "∈", "notin" to "∉",
    "subset" to "⊆", "cup" to "∪", "cap" to "∩", "infty" to "∞",
    "partial" to "∂", "nabla" to "∇", "int" to "∫", "sum" to "Σ", "prod" to "∏",
    "degree" to "°", "circ" to "°", "prime" to "′", "lt" to "<", "gt" to ">",
    // Layout commands that add no symbol to a student reading plain text
    "left" to "", "right" to "", "displaystyle" to "", "limits" to "",
    "text" to "", "mathrm" to "", "mathbf" to "", "operatorname" to "",
    "vec" to "", "hat" to "", "bar" to "", "overline" to "", "underline" to "",
    "quad" to " ", "qquad" to "  ", "," to " ", ";" to " ", "!" to ""
)
private val LATEX_COMMAND_REGEX = Regex("\\\\([A-Za-z]+)([ \\t]?)")
private val LATEX_FRAC_REGEX = Regex("\\\\[dt]?frac\\s*\\{([^{}]*)\\}\\s*\\{([^{}]*)\\}")
private val LATEX_SQRT_REGEX = Regex("\\\\sqrt\\s*\\{([^{}]*)\\}")
private val LATEX_SUP_BRACES = Regex("\\^\\s*\\{([^{}]+)\\}")
private val LATEX_SUB_BRACES = Regex("_\\s*\\{([^{}]+)\\}")
private val LATEX_DEGREE_CARET = Regex("\\^\\s*(?:\\{\\s*\\\\circ\\s*\\}|\\\\circ)")
private val LATEX_SIMPLE_TOKEN = Regex("[0-9A-Za-z.]+")

private fun isSimpleLatexToken(value: String): Boolean =
    value.length <= 3 && LATEX_SIMPLE_TOKEN.matches(value)

/**
 * Rewrites LaTeX / Markdown that AI models emit into the same plain Unicode + `<sup>`,
 * `<sub>`, `<b>` markup [formatQuestionHtml] understands:
 *
 *  - `\Delta v = v_0 t + \frac{1}{2}at^2` → `Δv = v<sub>0</sub>t + 1/2at^2`
 *  - `\theta`, `\times`, `\approx`, `\sqrt{x}` → `θ`, `×`, `≈`, `√(x)`
 *  - `^\circ`, `^{2}`, `_{2}` → `°`, `<sup>2</sup>`, `<sub>2</sub>`
 *  - `$…$`, `**bold**`, `# heading`, `` `code` `` → plain / `<b>`
 *
 * Ordinary text, single `$5` amounts and existing `<sup>` tags are left alone.
 */
fun normalizeAiMath(input: String): String {
    if (input.isBlank()) return input
    var out = input.replace("\r\n", "\n")

    // Markdown the models add out of habit.
    out = Regex("\\*\\*([^*\\n]+)\\*\\*").replace(out, "<b>$1</b>")
    out = Regex("__([^_\\n]+)__").replace(out, "<b>$1</b>")
    out = Regex("(?m)^\\s{0,3}#{1,6}\\s+").replace(out, "")
    out = out.replace("`", "")
    out = Regex("(?m)^\\s{0,3}[-*]\\s+").replace(out, "• ")

    // LaTeX math delimiters.
    out = out.replace("\\(", "").replace("\\)", "")
    out = out.replace("\\[", "").replace("\\]", "")
    out = Regex("\\$\\$([^$\\n]+)\\$\\$").replace(out, "$1")
    out = Regex("\\$([^$\\n]+)\\$").replace(out, "$1")

    // Fractions (innermost-first loop handles simple nesting).
    var guard = 0
    while (LATEX_FRAC_REGEX.containsMatchIn(out) && guard < 10) {
        out = LATEX_FRAC_REGEX.replace(out) { match ->
            val num = match.groupValues[1].trim()
            val den = match.groupValues[2].trim()
            val numerator = if (isSimpleLatexToken(num)) num else "($num)"
            val denominator = if (isSimpleLatexToken(den)) den else "($den)"
            "$numerator/$denominator"
        }
        guard++
    }
    out = LATEX_SQRT_REGEX.replace(out) { match ->
        val body = match.groupValues[1].trim()
        if (body.length <= 1) "√$body" else "√($body)"
    }

    // Degrees, then braced super/subscripts, while the command words are still intact.
    out = LATEX_DEGREE_CARET.replace(out, "°")
    out = LATEX_SUP_BRACES.replace(out) { match ->
        "<sup>${convertLatexCommands(match.groupValues[1])}</sup>"
    }
    out = LATEX_SUB_BRACES.replace(out) { match ->
        "<sub>${convertLatexCommands(match.groupValues[1])}</sub>"
    }

    out = convertLatexCommands(out)

    // Remaining TeX grouping braces carry no meaning for the student.
    out = out.replace("{", "").replace("}", "")

    // Chemical/formula subscripts written as H_2O or x_1.
    out = Regex("([A-Za-z])\\_([0-9]+)").replace(out) { match ->
        "${match.groupValues[1]}<sub>${match.groupValues[2]}</sub>"
    }
    return out.trim()
}

private fun convertLatexCommands(text: String): String =
    LATEX_COMMAND_REGEX.replace(text) { match ->
        val command = match.groupValues[1]
        val trailing = match.groupValues[2]
        val nextChar = text.getOrNull(match.range.last + 1)
        val known = LATEX_SYMBOLS[command]
        if (known != null) {
            // LaTeX swallows the space after a symbol command: `\Delta v` means "Δv".
            // Keep the space when the next token is punctuation (`\theta = 30°`) or a
            // digit, so equations still breathe.
            val swallowSpace = known.isNotEmpty() && trailing.isNotEmpty() &&
                nextChar != null && nextChar.isLetter()
            if (swallowSpace) known else known + trailing
        } else {
            // Unknown commands (e.g. \sin, \cos, \log) drop their backslash and keep
            // following spacing so the word still reads naturally.
            command + trailing
        }
    }

/**
 * Formats AI-generated prose for display: converts any LaTeX/Markdown the model still
 * emits, then applies the shared question HTML formatter (bold, sup/sub, entities).
 */
fun formatAiText(raw: String): AnnotatedString = formatQuestionHtml(normalizeAiMath(raw))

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
