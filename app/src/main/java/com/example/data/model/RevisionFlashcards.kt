package com.example.data.model

/** Lightweight flip-card generated from the bundled offline study material. */
data class RevisionFlashcard(
    val id: String,
    val category: String,
    val front: String,
    val back: String
)

object RevisionFlashcards {
    val ALL: List<RevisionFlashcard> = buildList {
        fun add(card: String, front: String, back: String) =
            add(RevisionFlashcard("$card-${size}", card, front, back))

        listOf(
            "aᵐ × aⁿ" to "aᵐ⁺ⁿ",
            "aᵐ ÷ aⁿ" to "aᵐ⁻ⁿ",
            "log(xy)" to "log x + log y",
            "log(x/y)" to "log x − log y",
            "sin²θ + cos²θ" to "1",
            "tanθ" to "sinθ / cosθ",
            "d/dx (xⁿ)" to "nxⁿ⁻¹",
            "∫xⁿ dx" to "xⁿ⁺¹/(n+1) + c",
            "Molar volume at s.t.p." to "22.4 dm³",
            "pH" to "−log₁₀[H⁺]"
        ).forEach { (f, b) -> add("Mathematics", f, b) }

        listOf(
            "F = ma" to "Newton's second law — force equals mass times acceleration",
            "v = fλ" to "Wave equation — speed = frequency × wavelength",
            "V = IR" to "Ohm's law",
            "P = IV" to "Electrical power",
            "Q = It" to "Charge = current × time",
            "1/f = 1/u + 1/v" to "Lens/mirror formula",
            "E = mc²" to "Mass–energy equivalence",
            "Half-life" to "Time for half the radioactive nuclei to decay"
        ).forEach { (f, b) -> add("Physics", f, b) }

        listOf(
            "Bromine water" to "Decolourised by alkenes; alkanes do not react",
            "Litmus" to "Red in acid, blue in alkali",
            "Anode" to "Oxidation — loss of electrons",
            "Cathode" to "Reduction — gain of electrons",
            "Alkanes" to "CₙH₂ₙ₊₂ (saturated)",
            "Alkenes" to "CₙH₂ₙ (one C=C double bond)",
            "Bauxite" to "Ore of aluminium",
            "Haematite" to "Ore of iron"
        ).forEach { (f, b) -> add("Chemistry", f, b) }

        listOf(
            "face the music" to "Accept the unpleasant consequences",
            "frugal" to "Economical / thrifty (opposite: extravagant)",
            "lucid" to "Clear and easy to understand",
            "congratulate ___ winning" to "on",
            "Neither...nor → verb agrees with" to "the nearer subject",
            "synonym of 'accurate'" to "precise / correct"
        ).forEach { (f, b) -> add("English", f, b) }
    }

    fun categories(): List<String> = ALL.map { it.category }.distinct()
    fun forCategory(category: String): List<RevisionFlashcard> =
        ALL.filter { it.category == category }
}
