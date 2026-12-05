package com.example.data.model

/**
 * Official JAMB UTME syllabus topics for the five supported subjects.
 * Topic Study Guides and past-question drills use these exact names so they
 * align one-to-one. Source: exammasterpro.com/syllabus (JAMB 2027 syllabus).
 */
object JambTopicTaxonomy {

    const val GENERAL_TOPIC = "General Review"

    val SYLLABUS: Map<String, List<String>> = mapOf(
        "english" to listOf(
            "Comprehension & Summary",
            "Main Idea Identification",
            "Inference & Implied Meaning",
            "Author's Tone & Purpose",
            "Summary in Own Words",
            "Synonyms & Antonyms",
            "Word Usage in Context",
            "Sentence Completion",
            "Concord, Tenses & Punctuation",
            "Vowel & Consonant Sounds",
            "Word Stress",
            "Intonation",
            "Rhymes",
            "Idioms & Figurative Usage",
            "Rephrasing",
            "Direct & Indirect Speech",
            "The Lekki Headmaster"
        ),
        "mathematics" to listOf(
            "Number Bases",
            "Fractions, Decimals & Percentages",
            "Indices, Logarithms & Surds",
            "Sets",
            "Sequences & Series",
            "Variation",
            "Polynomials",
            "Quadratic Equations",
            "Inequalities",
            "Matrices & Determinants",
            "Euclidean Geometry",
            "Mensuration",
            "Loci",
            "Coordinate Geometry",
            "Trigonometry",
            "Differentiation",
            "Application of Differentiation",
            "Integration",
            "Measures of Location",
            "Measures of Dispersion",
            "Permutation & Combination",
            "Probability"
        ),
        "physics" to listOf(
            "Measurement & Units",
            "Vectors & Scalars",
            "Motion",
            "Newton's Laws",
            "Work, Energy & Power",
            "Simple Machines",
            "Temperature & Heat",
            "Gas Laws",
            "Change of State",
            "Heat Transfer",
            "Wave Motion",
            "Sound",
            "Light Reflection & Refraction",
            "Lenses & Optical Instruments",
            "Electrostatics",
            "Current Electricity",
            "Magnetism & Electromagnetism",
            "Electromagnetic Induction",
            "Atomic Structure",
            "Radioactivity",
            "Electronics",
            "Photoelectric Effect"
        ),
        "chemistry" to listOf(
            "Atomic Structure & Bonding",
            "States of Matter",
            "Mole Concept & Stoichiometry",
            "Energetics",
            "Chemical Kinetics & Equilibrium",
            "Electrolysis",
            "Periodicity",
            "Metals & Non-metals",
            "Group I, II, IV, VII Elements",
            "Transition Metals",
            "Qualitative Analysis",
            "Hydrocarbons",
            "Alcohols, Aldehydes & Ketones",
            "Carboxylic Acids & Esters",
            "Amines",
            "Polymers",
            "Biomolecules",
            "Petroleum & Petrochemicals",
            "Manufacture of Ammonia, NaOH, H2SO4",
            "Pollution & Environment"
        ),
        "biology" to listOf(
            "Five Kingdoms",
            "Classification & Dichotomous Keys",
            "Structure of Representative Organisms",
            "Cell Structure & Organelles",
            "Cell Division",
            "Tissues & Organ Systems",
            "Diffusion, Osmosis & Active Transport",
            "Nutrition",
            "Transport",
            "Respiration",
            "Excretion",
            "Reproduction",
            "Nervous Coordination & Hormones",
            "Ecosystems",
            "Population & Community",
            "Adaptation",
            "Pollution & Conservation",
            "Mendelian Genetics",
            "Variation & Heredity",
            "Theories of Evolution"
        )
    )

    /** Quick labels shown as chips in the Topic AI screen. */
    fun topicsFor(subjectSlug: String): List<String> =
        SYLLABUS[subjectSlug.lowercase()].orEmpty() + GENERAL_TOPIC

    /**
     * Deterministic offline classifier. Matches the exact topic name or any
     * meaningful word inside it, so cached ALOC questions land on official
     * syllabus topics without spending an API call.
     */
    fun classify(subjectSlug: String, text: String): String {
        val haystack = text.lowercase()
        val topics = SYLLABUS[subjectSlug.lowercase()].orEmpty()
        // Prefer the longest matching topic name to avoid short-word collisions.
        topics.sortedByDescending { it.length }.firstOrNull { topic ->
            haystack.contains(topic.lowercase())
        }?.let { return it }
        topics.firstOrNull { topic ->
            topic.lowercase()
                .split(Regex("[^a-z0-9]+"))
                .filter { it.length >= 5 && it !in setOf("group", "from", "with", "summary") }
                .any { haystack.contains(it) }
        }?.let { return it }
        return GENERAL_TOPIC
    }
}
