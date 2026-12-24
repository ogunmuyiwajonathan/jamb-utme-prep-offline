package com.example

import com.example.data.model.JambTopicTaxonomy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JambTopicTaxonomyTest {

    @Test
    fun chemistryKeywordsMapToSyllabusTopics() {
        val cases = listOf(
            "Calculate the number of moles and molar mass using Avogadro's constant" to
                "Mole Concept & Stoichiometry",
            "Determine the empirical formula from the mass composition" to
                "Mole Concept & Stoichiometry",
            "Electronegativity and ionization energy increase across a period in the periodic table" to
                "Periodicity",
            "The flame test and a white precipitate identify the cation in qualitative analysis" to
                "Qualitative Analysis",
            "The enthalpy change is negative because the reaction is exothermic" to
                "Energetics",
            "Polymerization of the monomer ethene forms a polymer called polyethene" to
                "Polymers",
            "An amine reacts to form an amide in this organic reaction" to
                "Amines",
            "The group VII halogen chlorine reacts with sodium hydroxide" to
                "Group I, II, IV, VII Elements"
        )
        cases.forEach { (question, expected) ->
            assertEquals(question, expected, JambTopicTaxonomy.classify("chemistry", question))
        }
    }

    @Test
    fun unrelatedChemistryStillFallsBackToGeneralReview() {
        assertEquals(
            JambTopicTaxonomy.GENERAL_TOPIC,
            JambTopicTaxonomy.classify("chemistry", "Which of the following is correct?")
        )
    }

    @Test
    fun newSubjectsExposeSyllabusTopics() {
        listOf("crk", "government", "literature").forEach { slug ->
            val topics = JambTopicTaxonomy.topicsFor(slug)
            assertTrue("$slug should have syllabus topics", topics.size > 1)
            assertTrue("$slug should include General Review", topics.contains(JambTopicTaxonomy.GENERAL_TOPIC))
        }
        assertTrue(JambTopicTaxonomy.topicsFor("crk").contains("The Patriarchs & Covenant"))
        assertTrue(JambTopicTaxonomy.topicsFor("government").contains("Federalism"))
        assertTrue(JambTopicTaxonomy.topicsFor("literature").contains("Drama & Dramatic Techniques"))
    }

    @Test
    fun crkAndGovernmentKeywordsMapToSyllabusTopics() {
        val cases = listOf(
            "crk" to ("During the confirmation of the covenant, Moses was invited by the LORD" to
                "The Patriarchs & Covenant"),
            "crk" to ("On the day of Pentecost the Holy Spirit descended on the apostles" to
                "The Early Church & Christian Living"),
            "government" to ("A constitution is a legal document that sets out the rules of government" to
                "Constitution & Constitutionalism"),
            "government" to ("Which arm of government is responsible for interpreting the law in the judiciary?" to
                "Arms of Government"),
            "literature" to ("Midsummer Night's Dream is what type of play in drama?" to
                "Drama & Dramatic Techniques"),
            "literature" to ("'The moon was a ghostly galleon' is an example of which metaphor?" to
                "Figures of Speech")
        )
        cases.forEach { (subject, pair) ->
            val (question, expected) = pair
            assertEquals(question, expected, JambTopicTaxonomy.classify(subject, question))
        }
    }

    @Test
    fun unrelatedNewSubjectQuestionsFallBackToGeneralReview() {
        assertEquals(
            JambTopicTaxonomy.GENERAL_TOPIC,
            JambTopicTaxonomy.classify("crk", "Which of the following is correct?")
        )
        assertEquals(
            JambTopicTaxonomy.GENERAL_TOPIC,
            JambTopicTaxonomy.classify("government", "Which of the following is correct?")
        )
        assertEquals(
            JambTopicTaxonomy.GENERAL_TOPIC,
            JambTopicTaxonomy.classify("literature", "Which of the following is correct?")
        )
    }
}
