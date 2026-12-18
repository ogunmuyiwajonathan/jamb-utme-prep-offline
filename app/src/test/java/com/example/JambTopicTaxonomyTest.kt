package com.example

import com.example.data.model.JambTopicTaxonomy
import org.junit.Assert.assertEquals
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
}
