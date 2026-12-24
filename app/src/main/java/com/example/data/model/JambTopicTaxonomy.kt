package com.example.data.model

/**
 * Official JAMB UTME syllabus topics for the eight supported subjects.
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
        ),
        "crk" to listOf(
            "The Bible & Authorship",
            "Creation & The Fall",
            "The Patriarchs & Covenant",
            "Kingship & Prophets",
            "The Life & Teachings of Jesus",
            "Miracles & Parables",
            "The Passion & Resurrection",
            "The Early Church & Christian Living",
            "Christian Ethics & Contemporary Issues"
        ),
        "government" to listOf(
            "Basic Concepts of Government",
            "Constitution & Constitutionalism",
            "Federalism",
            "Arms of Government",
            "Public Administration",
            "Citizenship & Human Rights",
            "Electoral Systems & Political Parties",
            "Military Rule & Nigerian Democracy",
            "Nigerian Foreign Policy",
            "Local Government System"
        ),
        "literature" to listOf(
            "Drama & Dramatic Techniques",
            "Poetry & Poetic Devices",
            "Prose & Narrative Techniques",
            "Figures of Speech",
            "Characterisation & Themes",
            "Literary Appreciation & Criticism",
            "African Literature",
            "Non-African Literature",
            "Oral Literature"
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

    /** Explicit CRK keywords, scored before the generic topic-name heuristic. */
    private val CRK_KEYWORDS: Map<String, List<String>> = mapOf(
        "The Bible & Authorship" to listOf(
            "bible", "scripture", "authorship", "pentateuch", "canon", "inspiration",
            "old testament", "new testament", "gospel", "book of", "psalm", "genesis"
        ),
        "Creation & The Fall" to listOf(
            "creation", "adam", "eve", "the fall", "garden of eden", "serpent",
            "cain", "abel", "noah", "flood", "original sin", "tower of babel"
        ),
        "The Patriarchs & Covenant" to listOf(
            "abraham", "isaac", "jacob", "esau", "covenant", "patriarch", "circumcis",
            "joseph", "moses", "exodus", "sinai", "ten commandments", "passover"
        ),
        "Kingship & Prophets" to listOf(
            "kingship", "king saul", "saul", "david", "solomon", "monarchy",
            "prophet", "elijah", "elisha", "isaiah", "jeremiah", "amos", "hosea",
            "rehoboam", "jeroboam", "anointed"
        ),
        "The Life & Teachings of Jesus" to listOf(
            "jesus", "christ", "sermon on the mount", "beatitude", "disciple",
            "messiah", "lord's prayer", "teachings of jesus", "nicodemus",
            "love your neighbour", "love your neighbor", "kingdom of god"
        ),
        "Miracles & Parables" to listOf(
            "miracle", "parable", "heal", "feeding", "loaves", "fishes",
            "water into wine", "lazarus", "sower", "good samaritan", "prodigal",
            "mustard seed", "walking on water"
        ),
        "The Passion & Resurrection" to listOf(
            "crucifix", "resurrection", "passion", "gethsemane", "judas", "calvary",
            "trial of jesus", "empty tomb", "ascension", "last supper", "betrayal",
            "pontius pilate", "easter"
        ),
        "The Early Church & Christian Living" to listOf(
            "pentecost", "early church", "apostle", "peter", "paul", "stephen",
            "barnabas", "fellowship", "christian living", "justification",
            "salvation", "grace", "baptism", "persecution", "epistle"
        ),
        "Christian Ethics & Contemporary Issues" to listOf(
            "ethic", "moral", "marriage", "divorce", "abortion", "euthanasia",
            "corruption", "justice", "peace", "forgiveness", "stewardship",
            "human dignity", "racism", "poverty", "drug abuse"
        )
    )

    /** Explicit Government keywords, scored before the generic topic-name heuristic. */
    private val GOVERNMENT_KEYWORDS: Map<String, List<String>> = mapOf(
        "Basic Concepts of Government" to listOf(
            "sovereignty", "legitimacy", "social contract", "authority", "power",
            "anarch", "nation-state", "nation state", "politics", "political system",
            "max weber", "coercion"
        ),
        "Constitution & Constitutionalism" to listOf(
            "constitution", "constitutionalism", "rigid", "flexible", "bill of rights",
            "amendment", "fundamental human rights", "fundamental rights", "clause",
            "written constitution", "unwritten"
        ),
        "Federalism" to listOf(
            "federal", "federalism", "federation", "confederation", "unitary system",
            "division of powers", "exclusive list", "concurrent list", "residual",
            "state creation", "intergovernmental"
        ),
        "Arms of Government" to listOf(
            "legislature", "executive", "judiciary", "judicial", "legislative",
            "parliamentary", "separation of powers", "checks and balances",
            "parliament", "national assembly", "senate", "house of representatives",
            "impeach", "judicial review", "governor", "president", "cabinet"
        ),
        "Public Administration" to listOf(
            "public administration", "bureaucracy", "civil service", "public corporation",
            "parastatal", "permanent secretary", "public service", "policy implementation",
            "budget", "department", "ministry", "civil servant"
        ),
        "Citizenship & Human Rights" to listOf(
            "citizenship", "citizen", "naturalization", "naturalisation", "alien",
            "immigrant", "human rights", "fundamental rights", "freedom of",
            "duties", "obligation", "civic rights", "stateless"
        ),
        "Electoral Systems & Political Parties" to listOf(
            "election", "electoral", "franchise", "ballot", "suffrage", "political party",
            "political parties", "proportional representation", "constituency", "inec",
            "electoral commission", "vote", "voting", "single member", "rigging"
        ),
        "Military Rule & Nigerian Democracy" to listOf(
            "military", "coup", "martial law", "military rule", "dictatorship",
            "oligarchy", "democratization", "democratisation", "second republic",
            "babangida", "abacha", "transition programme", "khaki"
        ),
        "Nigerian Foreign Policy" to listOf(
            "foreign policy", "foreign relations", "foreign affairs", "diplomacy",
            "diplomat", "ecowas", "african union", "united nations", "non-aligned",
            "treaty", "international relations", "consular", "african unity"
        ),
        "Local Government System" to listOf(
            "local government", "grassroots", "local council", "decentrali",
            "devolution", "autonomy", "local administration", "ward", "councillor",
            "chairman of the council"
        )
    )

    /** Explicit Literature-in-English keywords, scored before the generic topic-name heuristic. */
    private val LITERATURE_KEYWORDS: Map<String, List<String>> = mapOf(
        "Drama & Dramatic Techniques" to listOf(
            "drama", "playwright", "play", "tragedy", "comedy", "dialogue", "stage",
            "scene", "soliloquy", "aside", "dramatic irony", "tragic hero",
            "chorus", "monologue", "farce", "stage direction", "one-act"
        ),
        "Poetry & Poetic Devices" to listOf(
            "poem", "poet", "poetry", "stanza", "metre", "meter", "rhyme",
            "sonnet", "verse", "couplet", "quatrain", "ballad", "elegy",
            "refrain", "enjambment", "lyric"
        ),
        "Prose & Narrative Techniques" to listOf(
            "novel", "prose", "narrator", "narrative", "characterisation",
            "characterization", "plot", "setting", "protagonist", "antagonist",
            "flashback", "first person", "third person", "omniscient", "short story",
            "fiction", "climax", "epilogue"
        ),
        "Figures of Speech" to listOf(
            "metaphor", "simile", "personification", "hyperbole", "irony",
            "alliteration", "onomatopoeia", "oxymoron", "euphemism", "pun",
            "synecdoche", "metonymy", "paradox", "litotes", "apostrophe",
            "imagery", "symbolism", "allegory"
        ),
        "Characterisation & Themes" to listOf(
            "character", "theme", "motif", "round character", "flat character",
            "foil", "hero", "heroine", "villain", "moral of", "trait", "central idea"
        ),
        "Literary Appreciation & Criticism" to listOf(
            "appreciat", "critic", "criticism", "literary", "analysis", "interpret",
            "evaluate", "diction", "tone", "mood", "point of view", "literary device",
            "style", "context"
        ),
        "African Literature" to listOf(
            "african", "africa", "nigerian", "nigeria", "yoruba", "igbo", "hausa",
            "achebe", "soyinka", "wole", "ngugi", "osundare", "clark", "bayo",
            "african writer", "colonial"
        ),
        "Non-African Literature" to listOf(
            "shakespeare", "british", "american", "european", "victorian",
            "dickens", "shelley", "hemingway", "orwell", "western", "english poet",
            "english novelist", "non-african"
        ),
        "Oral Literature" to listOf(
            "oral tradition", "oral literature", "folktale", "folklore", "myth",
            "legend", "proverb", "riddle", "folk song", "fable", "griot", "folktales"
        )
    )

    private fun bestKeywordTopic(keywordsByTopic: Map<String, List<String>>, combined: String): String? =
        keywordsByTopic.mapNotNull { (topic, keywords) ->
            val hits = keywords.count { keyword -> combined.contains(keyword.lowercase()) }
            if (hits > 0) topic to hits else null
        }.maxByOrNull { it.second }?.first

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

        // Some subjects use terms that never appear in the syllabus topic names
        // (mole, Avogadro, covenant, sovereignty, simile...). Score explicit keywords first.
        val explicitKeywords = when (normSubject) {
            "chemistry" -> CHEMISTRY_KEYWORDS
            "crk" -> CRK_KEYWORDS
            "government" -> GOVERNMENT_KEYWORDS
            "literature" -> LITERATURE_KEYWORDS
            else -> null
        }
        if (explicitKeywords != null) {
            bestKeywordTopic(explicitKeywords, combined)?.let { return it }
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
