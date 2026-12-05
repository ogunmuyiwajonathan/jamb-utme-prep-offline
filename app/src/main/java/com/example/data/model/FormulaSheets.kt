package com.example.data.model

/** Structured, offline JAMB reference sheets — no network or API key needed. */
data class FormulaSection(
    val title: String,
    val lines: List<String>
)

data class FormulaSheet(
    val subjectSlug: String,
    val title: String,
    val sections: List<FormulaSection>
)

object FormulaSheets {
    val ALL: List<FormulaSheet> = listOf(
        FormulaSheet(
            subjectSlug = "mathematics",
            title = "Mathematics",
            sections = listOf(
                FormulaSection(
                    "Indices & Logarithms",
                    listOf(
                        "aᵐ × aⁿ = aᵐ⁺ⁿ   |   aᵐ ÷ aⁿ = aᵐ⁻ⁿ",
                        "(aᵐ)ⁿ = aᵐⁿ   |   a⁰ = 1   |   a⁻ⁿ = 1/aⁿ",
                        "log(xy) = log x + log y",
                        "log(x/y) = log x − log y",
                        "log(xⁿ) = n log x   |   logₐ a = 1"
                    )
                ),
                FormulaSection(
                    "Trigonometric Identities",
                    listOf(
                        "sin²θ + cos²θ = 1",
                        "tanθ = sinθ / cosθ",
                        "1 + tan²θ = sec²θ   |   1 + cot²θ = cosec²θ",
                        "sin(A±B) = sinA cosB ± cosA sinB",
                        "cos(A±B) = cosA cosB ∓ sinA sinB"
                    )
                ),
                FormulaSection(
                    "Mensuration",
                    listOf(
                        "Circle: A = πr², C = 2πr",
                        "Cylinder: V = πr²h",
                        "Sphere: V = (4/3)πr³, A = 4πr²",
                        "Triangle: A = ½bh   |   Pythagoras: c² = a² + b²"
                    )
                ),
                FormulaSection(
                    "Calculus",
                    listOf(
                        "d/dx (xⁿ) = nxⁿ⁻¹",
                        "d/dx (sinx) = cosx   |   d/dx (cosx) = −sinx",
                        "∫xⁿ dx = xⁿ⁺¹/(n+1) + c  (n ≠ −1)",
                        "Stationary point: dy/dx = 0"
                    )
                )
            )
        ),
        FormulaSheet(
            subjectSlug = "physics",
            title = "Physics",
            sections = listOf(
                FormulaSection(
                    "Mechanics",
                    listOf(
                        "s = ut + ½at²   |   v² = u² + 2as",
                        "F = ma   |   p = mv   |   W = Fs cosθ",
                        "KE = ½mv²   |   PE = mgh",
                        "Momentum: m₁u₁ + m₂u₂ = m₁v₁ + m₂v₂"
                    )
                ),
                FormulaSection(
                    "Waves & Optics",
                    listOf(
                        "v = fλ   |   T = 1/f",
                        "1/f = 1/u + 1/v  (lens/mirror)",
                        "n = c/v = sin i / sin r",
                        "Period of pendulum: T = 2π√(L/g)"
                    )
                ),
                FormulaSection(
                    "Electricity",
                    listOf(
                        "V = IR   |   P = IV = I²R",
                        "Series: R = R₁ + R₂ + …",
                        "Parallel: 1/R = 1/R₁ + 1/R₂ + …",
                        "Q = It   |   E = QV"
                    )
                ),
                FormulaSection(
                    "Modern Physics Constants",
                    listOf(
                        "c = 3.0 × 10⁸ m/s",
                        "g ≈ 9.8 m/s² (JAMB often uses 10)",
                        "h = 6.63 × 10⁻³⁴ Js",
                        "e = 1.6 × 10⁻¹⁹ C",
                        "Half-life: N = N₀(½)^(t/T½)"
                    )
                )
            )
        ),
        FormulaSheet(
            subjectSlug = "chemistry",
            title = "Chemistry",
            sections = listOf(
                FormulaSection(
                    "Gas Laws",
                    listOf(
                        "Boyle: P₁V₁ = P₂V₂ (constant T)",
                        "Charles: V₁/T₁ = V₂/T₂ (constant P)",
                        "Ideal gas: PV = nRT",
                        "Molar volume at s.t.p. = 22.4 dm³"
                    )
                ),
                FormulaSection(
                    "Mole Concept",
                    listOf(
                        "n = mass / molar mass",
                        "n = volume / 22.4 dm³ (s.t.p.)",
                        "Concentration = moles / volume (dm³)",
                        "pH = −log₁₀[H⁺]"
                    )
                ),
                FormulaSection(
                    "Electrochemistry",
                    listOf(
                        "Anode = oxidation (loss of e⁻)",
                        "Cathode = reduction (gain of e⁻)",
                        "Electrochemical series determines displacement",
                        "Faraday: 1 F = 96,500 C mol⁻¹ e⁻"
                    )
                ),
                FormulaSection(
                    "Organic Functional Groups",
                    listOf(
                        "Alkane CₙH₂ₙ₊₂   |   Alkene CₙH₂ₙ",
                        "Alkyne CₙH₂ₙ₋₂",
                        "–OH alcohol   |   –COOH carboxylic acid",
                        "–CHO aldehyde   |   >C=O ketone",
                        "–NH₂ amine   |   –COO– ester"
                    )
                )
            )
        )
    )
}
