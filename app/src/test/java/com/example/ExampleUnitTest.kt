package com.example

import com.example.data.model.JambTopicTaxonomy
import org.junit.Assert.assertEquals
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun englishClassificationMapsGrammarAndFillTheGapToLexisAndStructure() {
        val topic = JambTopicTaxonomy.classify(
            subjectSlug = "english",
            text = "Toyosi arrived late, ---------- the right route",
            section = "From the options, choose the word(s) that best fill the gap."
        )
        assertEquals("Lexis & Structure", topic)
    }

    @Test
    fun englishClassificationMapsOppositeInMeaningToLexisAndStructure() {
        val topic = JambTopicTaxonomy.classify(
            subjectSlug = "english",
            text = "The manager was meticulously cautious in his decision.",
            section = "Choose the word opposite in meaning to the highlighted word."
        )
        assertEquals("Lexis & Structure", topic)
    }

    @Test
    fun englishClassificationMapsSoundAndStressToOralForms() {
        val vowelTopic = JambTopicTaxonomy.classify(
            subjectSlug = "english",
            text = "Identify the word that has the same vowel sound as the underlined letter(s).",
            section = "Choose the option with the same vowel sound."
        )
        assertEquals("Oral Forms", vowelTopic)

        val stressTopic = JambTopicTaxonomy.classify(
            subjectSlug = "english",
            text = "PHOTOGRAPH",
            section = "Choose the option with the correct primary stress pattern."
        )
        assertEquals("Oral Forms", stressTopic)
    }

    @Test
    fun englishClassificationMapsLongPassageToComprehensionAndSummary() {
        val longPassage = "A".repeat(230)
        val topic = JambTopicTaxonomy.classify(
            subjectSlug = "english",
            text = "What is the main idea of the passage?",
            section = longPassage
        )
        assertEquals("Comprehension & Summary", topic)
    }
}
