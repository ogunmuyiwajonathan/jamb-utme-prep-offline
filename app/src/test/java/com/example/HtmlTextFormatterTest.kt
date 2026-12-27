package com.example

import com.example.ui.components.normalizeAiMath
import com.example.ui.components.normalizeMathNotation
import org.junit.Assert.assertEquals
import org.junit.Test

class HtmlTextFormatterTest {

    @Test
    fun caretNumberBecomesSuperscript() {
        assertEquals("x<sup>2</sup> + 9x + 20", normalizeMathNotation("x^2 + 9x + 20"))
        assertEquals("10<sup>-3</sup>", normalizeMathNotation("10^-3"))
        assertEquals("243/32<sup>1</sup>", normalizeMathNotation("243/32^1"))
    }

    @Test
    fun caretParenthesisedOperandBecomesSuperscript() {
        assertEquals("8<sup>2/3</sup>", normalizeMathNotation("8^(2/3)"))
        assertEquals("3<sup>-1</sup>", normalizeMathNotation("3^(-1)"))
        assertEquals("3<sup>2x</sup>", normalizeMathNotation("3^(2x)"))
    }

    @Test
    fun caretLetterBecomesSuperscript() {
        assertEquals("10<sup>n</sup>", normalizeMathNotation("10^n"))
    }

    @Test
    fun caretOperatorWithSpacesIsLeftAlone() {
        val raw = "Let a ^ b = 2a + b. Find (-4 * 2) ^ (7 * -1)."
        assertEquals(raw, normalizeMathNotation(raw))
    }

    @Test
    fun ocrLenticularBracketsBecomeParentheses() {
        assertEquals("(27)<sup>(1/3)</sup>", normalizeMathNotation("〖27〗<sup>(1/3)</sup>"))
    }

    @Test
    fun existingSupTagsAreUntouched() {
        val raw = "Factorize x<sup>2</sup> + 9x + 20"
        assertEquals(raw, normalizeMathNotation(raw))
    }

    @Test
    fun emptyInputStaysEmpty() {
        assertEquals("", normalizeMathNotation(""))
    }

    @Test
    fun latexSymbolsBecomeUnicodeSymbols() {
        assertEquals("Δv = Δx/Δt", normalizeAiMath("\\Delta v = \\Delta x/\\Delta t"))
        assertEquals("θ = 30°", normalizeAiMath("\\theta = 30^\\circ"))
        assertEquals("sin θ ≈ 0.5", normalizeAiMath("\\sin \\theta \\approx 0.5"))
        assertEquals("2 × 3 ÷ 6 = 1", normalizeAiMath("2 \\times 3 \\div 6 = 1"))
        assertEquals("x ≥ 2 and y ≠ 0", normalizeAiMath("x \\geq 2 and y \\neq 0"))
    }

    @Test
    fun latexFractionsAndSqrtBecomeReadableMaths() {
        assertEquals("1/2 of 10 is 5", normalizeAiMath("\\frac{1}{2} of 10 is 5"))
        assertEquals("(x + 1)/2", normalizeAiMath("\\frac{x + 1}{2}"))
        assertEquals("√9 = 3", normalizeAiMath("\\sqrt{9} = 3"))
        assertEquals("√(x + 1)", normalizeAiMath("\\sqrt{x + 1}"))
    }

    @Test
    fun latexScriptsBecomeSupSubTags() {
        assertEquals("10<sup>-3</sup>", normalizeAiMath("10^{-3}"))
        assertEquals("H<sub>2</sub>O", normalizeAiMath("H_2O"))
        assertEquals("v<sub>0</sub>t + 1/2at<sup>2</sup>", normalizeAiMath("v_{0}t + \\frac{1}{2}at^{2}"))
    }

    @Test
    fun markdownAndMathDelimitersAreStripped() {
        assertEquals("<b>Answer</b>: yes", normalizeAiMath("**Answer**: yes"))
        assertEquals("The answer is Δv", normalizeAiMath("The answer is $\\Delta v$"))
        assertEquals("Energy", normalizeAiMath("## Energy"))
        assertEquals("• First step", normalizeAiMath("- First step"))
    }

    @Test
    fun currencyAndExistingTagsAreLeftAlone() {
        assertEquals("It costs $5 only", normalizeAiMath("It costs $5 only"))
        assertEquals("x<sup>2</sup> + 1", normalizeAiMath("x<sup>2</sup> + 1"))
    }
}
