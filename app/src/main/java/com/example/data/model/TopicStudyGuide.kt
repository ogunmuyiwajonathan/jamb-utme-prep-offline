package com.example.data.model

/**
 * Concise, offline study notes for JAMB syllabus topics. Specific notes cover
 * the highest-yield topics; every other topic gets a clean subject-level
 * study frame so no topic page is empty.
 */
data class TopicStudyGuide(
    val summary: String,
    val formulas: List<String>,
    val traps: List<String>
)

object TopicStudyGuides {

    private val SPECIFIC: Map<String, TopicStudyGuide> = mapOf(
        "Indices, Logarithms & Surds" to TopicStudyGuide(
            "An index tells you how many times a base is multiplied by itself. Logarithms reverse exponentiation: if aˣ = N, then logₐN = x. Surds are irrational roots left in root form.",
            listOf("aᵐ × aⁿ = aᵐ⁺ⁿ", "aᵐ ÷ aⁿ = aᵐ⁻ⁿ", "(aᵐ)ⁿ = aᵐⁿ", "log(xy) = logx + logy", "log(x/y) = logx − logy", "log(xⁿ) = n·logx"),
            listOf("a⁰ = 1, not 0", "a⁻ⁿ = 1/aⁿ — the negative sign does not make the answer negative", "log(x + y) is NOT logx + logy")
        ),
        "Quadratic Equations" to TopicStudyGuide(
            "A quadratic equation has degree 2. Solve by factorising, completing the square, or the formula. The discriminant tells you the nature of the roots.",
            listOf("x = [−b ± √(b² − 4ac)] / 2a", "Sum of roots = −b/a", "Product of roots = c/a", "Discriminant D = b² − 4ac"),
            listOf("D > 0 and a perfect square → two rational roots", "D < 0 → no real roots", "Always write the equation in ax² + bx + c = 0 form first")
        ),
        "Trigonometry" to TopicStudyGuide(
            "Trigonometry relates angles to side ratios in right triangles. JAMB tests identities, special angles and simple equation solving.",
            listOf("sin²θ + cos²θ = 1", "tanθ = sinθ/cosθ", "1 + tan²θ = sec²θ", "sin30° = ½, cos60° = ½, tan45° = 1"),
            listOf("SOH-CAH-TOA — hypotenuse is always opposite the right angle", "Check the angle unit: JAMB usually uses degrees", "tanθ is undefined at 90°")
        ),
        "Motion" to TopicStudyGuide(
            "Motion describes position, speed, velocity and acceleration. JAMB questions are usually uniform acceleration problems.",
            listOf("s = ut + ½at²", "v = u + at", "v² = u² + 2as", "average speed = total distance / total time"),
            listOf("Velocity is a vector; speed is not", "Use g = 10 m/s² unless told otherwise", "Direction matters — downward is often negative")
        ),
        "Current Electricity" to TopicStudyGuide(
            "Current is the rate of flow of charge. Circuit questions test Ohm's law, series/parallel resistance and power.",
            listOf("V = IR", "P = IV = I²R", "Series: R = R₁ + R₂ + …", "Parallel: 1/R = 1/R₁ + 1/R₂ + …", "Q = It"),
            listOf("In series, current is the same; in parallel, voltage is the same", "Ammeter in series, voltmeter in parallel", "Check units: mA must be converted to A")
        ),
        "Gas Laws" to TopicStudyGuide(
            "Gas laws relate pressure, volume and temperature of a fixed mass of gas. Always convert temperature to kelvin.",
            listOf("Boyle: P₁V₁ = P₂V₂ (constant T)", "Charles: V₁/T₁ = V₂/T₂ (constant P)", "PV/T = constant", "T(K) = T(°C) + 273"),
            listOf("Never use Celsius directly in gas-law ratios", "Pressure must be in the same unit on both sides")
        ),
        "Mole Concept & Stoichiometry" to TopicStudyGuide(
            "The mole is the counting unit for particles. Almost every quantitative chemistry question is a mole-ratio question.",
            listOf("n = mass / molar mass", "n = volume / 22.4 dm³ at s.t.p.", "concentration = moles / volume(dm³)", "number of particles = n × 6.02×10²³"),
            listOf("Balance the equation before using mole ratios", "22.4 dm³ applies at s.t.p. only", "Distinguish atoms, molecules and formula units")
        ),
        "Organic Chemistry" to TopicStudyGuide(
            "Organic chemistry is the study of carbon compounds. JAMB tests homologous series, functional groups and basic reactions.",
            listOf("Alkanes CₙH₂ₙ₊₂", "Alkenes CₙH₂ₙ", "Alkynes CₙH₂ₙ₋₂", "–OH alcohol, –CHO aldehyde, –COOH carboxylic acid"),
            listOf("Alkenes decolourise bromine water; alkanes do not", "Name from the longest carbon chain", "Watch the position number of the functional group")
        ),
        "Cell Structure & Organelles" to TopicStudyGuide(
            "The cell is the basic unit of life. Know the difference between plant and animal cells and the job of each organelle.",
            listOf("Mitochondria — ATP production", "Ribosomes — protein synthesis", "Nucleus — genetic control", "Chloroplast — photosynthesis (plants only)"),
            listOf("Plant cells have a cell wall and chloroplasts; animal cells do not", "Prokaryotes have no membrane-bound nucleus", "Do not confuse cell wall (cellulose) with cell membrane")
        ),
        "Genetics & Heredity" to TopicStudyGuide(
            "Genetics is the study of inheritance. JAMB tests monohybrid and dihybrid crosses and basic inheritance patterns.",
            listOf("TT × tt → all Tt (dominant phenotype)", "Tt × Tt → 1 TT : 2 Tt : 1 tt (genotype), 3:1 (phenotype)", "Probability = favourable outcomes / total outcomes"),
            listOf("Dominant does not mean more common", "Use a Punnett square neatly", "Read whether the question asks genotype or phenotype ratio")
        ),
        "Comprehension & Summary" to TopicStudyGuide(
            "Comprehension tests understanding of a passage, not memory. Answer from the passage, not from your own opinion.",
            listOf("Main idea = what the whole passage is about", "Inference = what the writer implies but does not state", "Summary = the passage's points in your own words"),
            listOf("Avoid options that are true in real life but not supported by the passage", "Watch words like 'mainly', 'most likely' and 'NOT'", "For 'infer', the answer is usually implied, not written word-for-word")
        ),
        "Concord, Tenses & Punctuation" to TopicStudyGuide(
            "Concord means agreement between subject and verb. English questions test subject-verb agreement, tense consistency and punctuation.",
            listOf("Each/Every + singular noun → singular verb", "Neither…nor → verb agrees with nearer subject", "Congratulate somebody ON something"),
            listOf("A phrase between subject and verb does not change agreement", "'Rarely' is negative → positive question tag", "Apostrophe shows possession or contraction — not plurals")
        ),
        "The Bible & Authorship" to TopicStudyGuide(
            "The Bible is a collection of books written by human authors inspired by God. JAMB tests the divisions, authorship and message of key books.",
            listOf("Old Testament: Law, History, Poetry, Prophets", "New Testament: Gospels, Acts, Epistles, Revelation"),
            listOf("Do not attribute a book to the wrong author (e.g. Genesis is traditionally Moses)", "Know the difference between inspiration and authorship")
        ),
        "The Patriarchs & Covenant" to TopicStudyGuide(
            "The patriarchs are Abraham, Isaac and Jacob, through whom God made a covenant with Israel. Know the promises, signs and key events.",
            listOf("Abrahamic covenant: land, nation, blessing (Genesis 12, 15, 17)", "Mosaic covenant: the Law given at Sinai"),
            listOf("Do not confuse the Abrahamic and Mosaic covenants", "Track the family line — Isaac is the promised son, not Ishmael")
        ),
        "Basic Concepts of Government" to TopicStudyGuide(
            "Government is the institution that makes and enforces laws for a society. Key concepts include sovereignty, legitimacy, power and authority.",
            listOf("State = population + territory + government + sovereignty", "Sovereignty = supreme authority within a territory", "Legitimacy = accepted right to rule"),
            listOf("Power is the ability to compel; authority is the accepted right to do so", "Do not confuse a nation with a state")
        ),
        "Constitution & Constitutionalism" to TopicStudyGuide(
            "A constitution sets the rules for governing a state. Constitutionalism means that rulers are limited by that constitution.",
            listOf("Written vs unwritten; rigid vs flexible constitution", "Key features: separation of powers, rule of law, fundamental rights"),
            listOf("A country can have a constitution without constitutionalism", "Watch which constitution (1979, 1989, 1999) the question names")
        ),
        "Drama & Dramatic Techniques" to TopicStudyGuide(
            "Drama is literature written to be performed on stage. JAMB tests genre features and dramatic devices such as irony, soliloquy and dialogue.",
            listOf("Tragedy: tragic hero, hamartia, catharsis", "Comedy: humour, misunderstanding, happy resolution"),
            listOf("Dramatic irony is when the audience knows more than a character", "A soliloquy is spoken alone on stage — not to another character")
        ),
        "Poetry & Poetic Devices" to TopicStudyGuide(
            "Poetry uses condensed, rhythmic language to express feeling and ideas. Identify the poem's form, metre and devices.",
            listOf("Sonnet = 14 lines", "Stanza = group of lines; couplet = two rhyming lines", "Metre = rhythm pattern; rhyme = end-sound pattern"),
            listOf("Do not confuse metre (rhythm) with rhyme (sound)", "Read the question's device name before choosing an example")
        ),
        "The Lekki Headmaster" to TopicStudyGuide(
            "JAMB's recommended Use of English text by Kabir Alabi Garba. Set at Stardom Schools in Lekki, it follows principal Mr Adewale Adebepo (Bepo) and the conflict between family pressure to Japa and duty to Nigerian education.",
            listOf("Author: Kabir Alabi Garba", "Protagonist: Mr Adewale Adebepo ('Bepo')", "Setting: Stardom Schools, Lekki, Lagos", "Major theme: Japa vs patriotism"),
            listOf("Seri is Bepo's wife, not a student", "Beesway Group of Schools is from Bepo's flashbacks", "Do not confuse this novel with The Life Changer")
        )
    )

    private val SUBJECT_FRAMES = mapOf(
        "english" to TopicStudyGuide(
            "Read the question carefully and answer from the passage or the rules of standard English. Eliminate options that change the meaning.",
            listOf("Read the whole stem before choosing", "Check concord and tense", "For lexis, use context clues"),
            listOf("Do not pick an option just because it sounds formal", "Watch negative words: NOT, EXCEPT, LEAST")
        ),
        "mathematics" to TopicStudyGuide(
            "Write down the given values, choose the correct formula, substitute carefully and check units.",
            listOf("Show working — it helps catch sign errors", "Check whether the answer must be in a specific unit"),
            listOf("Rounding too early changes the answer", "Read whether the question asks for n, n+1 or the sum")
        ),
        "physics" to TopicStudyGuide(
            "Identify the physical quantity being tested, write the formula, substitute SI units and check the direction of vectors.",
            listOf("Convert cm to m and mA to A before substituting", "State the formula before the numbers"),
            listOf("Mixing units is the most common error", "Check whether the question asks for magnitude or direction")
        ),
        "chemistry" to TopicStudyGuide(
            "Balance the equation first, identify the reaction type, then apply the mole or periodic rule.",
            listOf("Moles = mass / molar mass", "Use the periodic table for relative atomic mass"),
            listOf("Unbalanced equations give wrong ratios", "Check state symbols and conditions")
        ),
        "biology" to TopicStudyGuide(
            "Learn the structure first, then link it to its function. JAMB rewards precise biological terms.",
            listOf("Name the organ/system before explaining its job", "Use correct biological terms"),
            listOf("Do not confuse structure with function questions", "Watch 'which of the following is NOT…' questions")
        ),
        "crk" to TopicStudyGuide(
            "Read the Bible passage or story in context, then identify the person, book or lesson the question is testing. JAMB CRK rewards accurate biblical references.",
            listOf("Know the book, author and audience of key Bible books", "Link each character to the covenant or event they are known for"),
            listOf("Do not mix similar stories (e.g. Elijah and Elisha)", "Watch 'who said this?' questions — the speaker matters, not the quote alone")
        ),
        "government" to TopicStudyGuide(
            "Define the concept in the stem, recall the Nigerian constitutional rule or example, then eliminate options that describe a different system.",
            listOf("Separate concepts that look similar (e.g. federalism vs unitary system)", "Know the 1979, 1989 and 1999 Constitution landmarks"),
            listOf("Do not confuse arms of government with tiers of government", "Watch 'NOT' and 'EXCEPT' in institutional questions")
        ),
        "literature" to TopicStudyGuide(
            "Identify the genre (drama, poetry or prose), name the technique in the stem, then choose the option that matches the text or literary term.",
            listOf("Know one clear definition and example for each literary device", "Link characters, setting and theme to the set text or poem"),
            listOf("Do not pick a device just because it sounds advanced", "Match African vs non-African author/text accurately")
        )
    )

    fun guideFor(subjectSlug: String, topic: String): TopicStudyGuide =
        SPECIFIC[topic] ?: SUBJECT_FRAMES[subjectSlug.lowercase()] ?: TopicStudyGuide(
            "Work through the topic notes, then practise past questions until you can explain each answer.",
            emptyList(),
            listOf("Read the stem carefully", "Eliminate impossible options first")
        )
}
