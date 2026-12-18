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
            "Lexis & Structure",
            "Oral Forms",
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

    /**
     * Explicit Chemistry keywords. The generic topic-name heuristic below cannot see
     * words like "mole" (too short) or "electronegativity" (absent from topic names),
     * which previously dumped most cached Chemistry questions into General Review.
     */
    private val CHEMISTRY_KEYWORDS: Map<String, List<String>> = mapOf(
        "Atomic Structure & Bonding" to listOf(
            "atom", "proton", "neutron", "electron", "orbital", "electron configuration",
            "covalent", "ionic bond", "hydrogen bond", "van der waals", " valency",
            "isotope", "atomic number", "mass number", "nucleus", "shell"
        ),
        "States of Matter" to listOf(
            "solid", "liquid", "gas", "state of matter", "kinetic theory", "melting point",
            "boiling point", "density", "viscosity", "surface tension", "brownian"
        ),
        "Mole Concept & Stoichiometry" to listOf(
            "mole", "molar", "avogadro", "stoichiometr", "empirical formula",
            "molecular formula", "molarity", "concentration", "gramme molecule",
            "amount of substance", "formula unit", "reacting mass"
        ),
        "Energetics" to listOf(
            "enthalpy", "exothermic", "endothermic", "heat of reaction",
            "heat of formation", "heat of combustion", "bond energy", "calorimet",
            "energy change", "activation energ", "spontaneous"
        ),
        "Chemical Kinetics & Equilibrium" to listOf(
            "rate of reaction", "equilibrium", "le chatelier", "reversible reaction",
            "catalyst", "collision theory", "reaction rate", "constant"
        ),
        "Electrolysis" to listOf(
            "electrolysis", "electrode", "anode", "cathode", "electrolyte",
            "faraday", "coulomb", "ionic migration", "electroplating"
        ),
        "Periodicity" to listOf(
            "periodic table", "periodicity", "atomic radius", "ionic radius",
            "electronegativity", "ionization energy", "ionisation energy",
            "electron affinity", "periodic trend"
        ),
        "Metals & Non-metals" to listOf(
            "metal", "non-metal", "nonmetal", "metallic bond", "alloy",
            "reactivity series", "oxidation", "reduction", "rusting", "corrosion"
        ),
        "Group I, II, IV, VII Elements" to listOf(
            "group i", "group ii", "group iv", "group vii", "alkali metal",
            "alkaline earth", "halogen", "noble gas", "group 1", "group 2", "group 7"
        ),
        "Transition Metals" to listOf(
            "transition element", "transition metal", "d-block", " oxidation state",
            "ligand", "coordination", "copper", "iron", "manganese", "chromite"
        ),
        "Qualitative Analysis" to listOf(
            "flame test", "precipitate", "qualitative analysis", "cation", "anion",
            "test for", "white precipitate", "blue precipitate", "silver nitrate",
            "barium chloride", "acidified", "limescale", "litmus"
        ),
        "Hydrocarbons" to listOf(
            "alkane", "alkene", "alkyne", "hydrocarbon", "methane", "ethane",
            "ethene", "propane", "butane", "unsaturated", "saturated", "homologous series"
        ),
        "Alcohols, Aldehydes & Ketones" to listOf(
            "alcohol", "ethanol", "aldehyde", "ketone", "methanol", "ethanol",
            "oxidation of alcohol", "dehydration", "fermentation", "carbonyl"
        ),
        "Carboxylic Acids & Esters" to listOf(
            "carboxylic acid", "ester", "ethanoic acid", "acetic acid",
            "esterification", "soap", "saponification", "fat", "oil"
        ),
        "Amines" to listOf(
            "amine", "amines", "amino", "ammonia", "amide", "nitrile",
            "primary amine", "secondary amine", "quaternary"
        ),
        "Polymers" to listOf(
            "polymer", "polymerization", "polymerisation", "monomer", "plastic",
            "polyethene", "polyvinyl", "rubber", "addition polymer", "condensation polymer"
        ),
        "Biomolecules" to listOf(
            "carbohydrate", "protein", "lipid", "glucose", "starch", "cellulose",
            "enzyme", "amino acid", "vitamin", "dna", "rna"
        ),
        "Petroleum & Petrochemicals" to listOf(
            "petroleum", "crude oil", "fractional distillation", "refining",
            "petrochemical", "octane", "fuel", "fractionating column"
        ),
        "Manufacture of Ammonia, NaOH, H2SO4" to listOf(
            "haber", "contact process", "ammonia", "sulfuric acid", "sulphuric acid",
            "sodium hydroxide", "caustic soda", "ammonium sulfate", "fertilizer"
        ),
        "Pollution & Environment" to listOf(
            "pollution", "pollutant", "greenhouse", "global warming", "ozone",
            "acid rain", "eutrophication", "carbon monoxide", "environment"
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
    fun classify(subjectSlug: String, text: String, section: String = ""): String {
        val normSubject = subjectSlug.lowercase().trim()
        val combined = "$text $section".lowercase()

        if (normSubject == "english" || normSubject == "use of english") {
            val sectionClean = section.trim()
            val textClean = text.trim()

            // 1. Long passage -> Comprehension & Summary
            if (sectionClean.length > 220 || textClean.length > 220 || sectionClean.contains("\n\n")) {
                return "Comprehension & Summary"
            }

            // 2. Oral Forms keywords
            val oralKeywords = listOf("vowel", "consonant", "stress", "rhyme", "phonetic", "same sound")
            if (oralKeywords.any { combined.contains(it) }) {
                return "Oral Forms"
            }

            // 3. Lexis & Structure keywords
            val lexisKeywords = listOf(
                "fill the gap",
                "nearest in meaning",
                "opposite in meaning",
                "interpretation",
                "idiom",
                "question tag",
                "register"
            )
            if (lexisKeywords.any { combined.contains(it) }) {
                return "Lexis & Structure"
            }

            // 4. Novel
            if (combined.contains("lekki") || combined.contains("headmaster")) {
                return "The Lekki Headmaster"
            }
        }

        // Chemistry questions use terms that never appear in the syllabus topic names
        // (mole, Avogadro, electronegativity, enthalpy...). Score explicit keywords first.
        if (normSubject == "chemistry") {
            val best = CHEMISTRY_KEYWORDS.mapNotNull { (topic, keywords) ->
                val hits = keywords.count { keyword -> combined.contains(keyword.lowercase()) }
                if (hits > 0) topic to hits else null
            }.maxByOrNull { it.second }
            if (best != null) return best.first
        }

        val haystack = combined
        val topics = SYLLABUS[normSubject].orEmpty()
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
