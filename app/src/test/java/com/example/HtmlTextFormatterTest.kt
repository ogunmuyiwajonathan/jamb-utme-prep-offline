package com.example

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
}
