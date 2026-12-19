package com.example.data.ocr.lexicon

/**
 * Deterministic offline symbol, chemical formula, unit, currency, checkbox,
 * and math/geometry notation normalizer.
 *
 * Strictly context-guarded so valid prose, phone numbers, dates, URLs, and
 * non-science words remain untouched.
 */
internal object OfflineSymbolNormalizer {

    // --- Chemical formulas with proper Unicode subscripts (applied in science/math context) ---
    val CHEMICAL_FORMULA_RULES: List<Pair<Regex, String>> = listOf(
        Regex("\\bC12H22O11\\b") to "C₁₂H₂₂O₁₁",
        Regex("\\bC6H12O6\\b") to "C₆H₁₂O₆",
        Regex("\\bC2H5OH\\b") to "C₂H₅OH",
        Regex("\\bCH3COOH\\b") to "CH₃COOH",
        Regex("\\bCa\\(OH\\)2\\b") to "Ca(OH)₂",
        Regex("\\bMg\\(OH\\)2\\b") to "Mg(OH)₂",
        Regex("\\bAl\\(OH\\)3\\b") to "Al(OH)₃",
        Regex("\\bFe\\(OH\\)3\\b") to "Fe(OH)₃",
        Regex("\\b\\(NH4\\)2SO4\\b") to "(NH₄)₂SO₄",
        Regex("\\bNaHCO3\\b") to "NaHCO₃",
        Regex("\\bKHCO3\\b") to "KHCO₃",
        Regex("\\bNa2CO3\\b") to "Na₂CO₃",
        Regex("\\bNa2SO4\\b") to "Na₂SO₄",
        Regex("\\bK2CO3\\b") to "K₂CO₃",
        Regex("\\bK2SO4\\b") to "K₂SO₄",
        Regex("\\bCaCO3\\b") to "CaCO₃",
        Regex("\\bCaSO4\\b") to "CaSO₄",
        Regex("\\bCaCl2\\b") to "CaCl₂",
        Regex("\\bMgCO3\\b") to "MgCO₃",
        Regex("\\bMgSO4\\b") to "MgSO₄",
        Regex("\\bMgCl2\\b") to "MgCl₂",
        Regex("\\bCuSO4\\b") to "CuSO₄",
        Regex("\\bZnSO4\\b") to "ZnSO₄",
        Regex("\\bFeSO4\\b") to "FeSO₄",
        Regex("\\bFe2O3\\b") to "Fe₂O₃",
        Regex("\\bFe3O4\\b") to "Fe₃O₄",
        Regex("\\bFeCl3\\b") to "FeCl₃",
        Regex("\\bFeCl2\\b") to "FeCl₂",
        Regex("\\bAl2O3\\b") to "Al₂O₃",
        Regex("\\bAlCl3\\b") to "AlCl₃",
        Regex("\\bAgNO3\\b") to "AgNO₃",
        Regex("\\bKMnO4\\b") to "KMnO₄",
        Regex("\\bKClO3\\b") to "KClO₃",
        Regex("\\bBaSO4\\b") to "BaSO₄",
        Regex("\\bBaCl2\\b") to "BaCl₂",
        Regex("\\bNH4OH\\b") to "NH₄OH",
        Regex("\\bNH4Cl\\b") to "NH₄Cl",
        Regex("\\bH2SO4\\b") to "H₂SO₄",
        Regex("\\bH2CO3\\b") to "H₂CO₃",
        Regex("\\bH3PO4\\b") to "H₃PO₄",
        Regex("\\bH2SO3\\b") to "H₂SO₃",
        Regex("\\bH2O2\\b") to "H₂O₂",
        Regex("\\bHNO3\\b") to "HNO₃",
        Regex("\\bSiO2\\b") to "SiO₂",
        Regex("\\bP2O5\\b") to "P₂O₅",
        Regex("\\bMnO2\\b") to "MnO₂",
        Regex("\\bCuCl2\\b") to "CuCl₂",
        Regex("\\bZnCl2\\b") to "ZnCl₂",
        Regex("\\bC2H4\\b") to "C₂H₄",
        Regex("\\bC2H2\\b") to "C₂H₂",
        Regex("\\bC2H6\\b") to "C₂H₆",
        Regex("\\bCH4\\b") to "CH₄",
        Regex("\\bNH3\\b") to "NH₃",
        Regex("\\bH2S\\b") to "H₂S",
        Regex("\\bH2O\\b") to "H₂O",
        Regex("\\bCO2\\b") to "CO₂",
        Regex("\\bSO2\\b") to "SO₂",
        Regex("\\bSO3\\b") to "SO₃",
        Regex("\\bNO2\\b") to "NO₂",
        Regex("\\bN2O\\b") to "N₂O",
        Regex("\\bCl2\\b") to "Cl₂",
        Regex("\\bBr2\\b") to "Br₂",
        Regex("\\bO3\\b") to "O₃",
        Regex("\\bO2\\b") to "O₂",
        Regex("\\bN2\\b") to "N₂",
        Regex("\\bH2\\b") to "H₂",
        Regex("\\bF2\\b") to "F₂",
        Regex("\\bI2\\b") to "I₂"
    )

    // --- Math / Physics unit superscripts ---
    val UNIT_EXPONENT_RULES: List<Pair<Regex, String>> = listOf(
        Regex("\\b(m|cm|mm|km)/s\\^?2\\b") to "$1/s²",
        Regex("\\b(cm|mm|km|m|ft|in)\\^?2\\b") to "$1²",
        Regex("\\b(cm|mm|km|m|ft|in)\\^?3\\b") to "$1³"
    )

    // --- General safe Unicode & punctuation symbol normalization ---
    private val UNICODE_CANONICAL_MAP: List<Pair<String, String>> = listOf(
        "\u2126" to "Ω", // Ohm sign -> Greek Capital Omega
        "\u2206" to "Δ", // Increment -> Greek Capital Delta
        "\u2219" to "·", // Bullet operator -> middle dot
        "\u2215" to "/", // Division slash -> standard slash
        "\u2534" to "⊥", // Box-drawing up+horiz -> perpendicular
        "\u2044" to "/", // Fraction slash -> standard slash
        "\u0965" to "॥", // Double danda canonical
        "\u2010" to "-", // Hyphen -> ASCII hyphen
        "\u2011" to "-", // Non-breaking hyphen -> ASCII hyphen
        "\u2212" to "−"  // Minus sign canonical
    )

    private val PERCENT_SPACE_REGEX = Regex("([0-9\u09E6-\u09EF])\\s+([%‰])")
    private val TAKA_SPACE_REGEX = Regex("৳\\s+([0-9\u09E6-\u09EF])")
    private val DEGREE_WORD_REGEX = Regex("([0-9\u09E6-\u09EF])\\s*(?:deg\\.?|DEG\\.?)\\s*([CFK])\\b")
    private val DEGREE_UNIT_SPACE_REGEX = Regex("([0-9\u09E6-\u09EF])\\s*°\\s*([CFK])\\b")
    private val DOUBLE_DASH_REGEX = Regex("(?<=\\s)--(?=\\s)")
    private val LEADING_CHECKBOX_EMPTY_REGEX = Regex("^\\[\\s?]\\s+")
    private val LEADING_CHECKBOX_CHECKED_REGEX = Regex("^\\[[xX✓✔]]\\s+")
    private val ARROW_BIDIR_REGEX = Regex("\\s*(<->|↔)\\s*")
    private val ARROW_IFF_REGEX = Regex("\\s*(<=>|⇔)\\s*")
    private val ARROW_RIGHT_REGEX = Regex("\\s*(->|→)\\s*")
    private val ARROW_DOUBLE_RIGHT_REGEX = Regex("\\s*(=>|⇒)\\s*")
    private val ARROW_LEFT_REGEX = Regex("\\s*(<-|←)\\s*")
    private val ALGEBRA_SUPER_REGEX = Regex("(\\b[a-zA-Z]|\\))\\^([0-9])")
    private val SUPERSCRIPT_DIGITS = charArrayOf('⁰', '¹', '²', '³', '⁴', '⁵', '⁶', '⁷', '⁸', '⁹')
    private val GEOMETRY_ANGLE_SPACE_REGEX = Regex("(∠|△|⊥|∥)\\s{2,}")
    private val MATH_OP_SPACING_REGEX = Regex("(?<=[0-9\u09E6-\u09EFa-zA-Z)])\\s*([±≠≤≥≈×÷])\\s*(?=[0-9\u09E6-\u09EFa-zA-Z(])")

    // Total count of discrete symbol/formula/unit normalization rules tracked in registry audit
    val SYMBOL_RULE_COUNT: Int =
        CHEMICAL_FORMULA_RULES.size +
            UNIT_EXPONENT_RULES.size +
            UNICODE_CANONICAL_MAP.size +
            16 // general safe punctuation, arrow, currency, checkbox, degree, percent, geometry & math operator rules

    /**
     * Normalizes unambiguous Unicode symbols, currency/percent/degree spacing, checkboxes,
     * and directional arrows on every line.
     */
    fun normalizeGeneralSymbols(line: String): String {
        if (line.isBlank()) return line
        var text = line
        for ((from, to) in UNICODE_CANONICAL_MAP) {
            if (text.contains(from)) text = text.replace(from, to)
        }
        text = LEADING_CHECKBOX_EMPTY_REGEX.replace(text, "☐ ")
        text = LEADING_CHECKBOX_CHECKED_REGEX.replace(text, "☑ ")
        text = PERCENT_SPACE_REGEX.replace(text, "$1$2")
        text = TAKA_SPACE_REGEX.replace(text, "৳$1")
        text = DEGREE_WORD_REGEX.replace(text, "$1°$2")
        text = DEGREE_UNIT_SPACE_REGEX.replace(text, "$1°$2")
        text = DOUBLE_DASH_REGEX.replace(text, "—")
        text = GEOMETRY_ANGLE_SPACE_REGEX.replace(text, "$1 ")
        if (text.contains("->") || text.contains("<-") || text.contains("=>") ||
            text.contains("→") || text.contains("←") || text.contains("⇒") ||
            text.contains("↔") || text.contains("⇔")
        ) {
            text = ARROW_IFF_REGEX.replace(text, " ⇔ ")
            text = ARROW_BIDIR_REGEX.replace(text, " ↔ ")
            text = ARROW_DOUBLE_RIGHT_REGEX.replace(text, " ⇒ ")
            text = ARROW_RIGHT_REGEX.replace(text, " → ")
            text = ARROW_LEFT_REGEX.replace(text, " ← ")
        }
        return text
    }

    /**
     * Applies chemical formula subscripts, physical unit exponents, and math operator glyphs.
     * Call ONLY when the line or page is detected as science/math context.
     */
    fun normalizeScienceMathSymbols(line: String): String {
        if (line.isBlank()) return line
        var text = line
        for ((regex, replacement) in CHEMICAL_FORMULA_RULES) {
            text = regex.replace(text, replacement)
        }
        for ((regex, replacement) in UNIT_EXPONENT_RULES) {
            text = regex.replace(text, replacement)
        }
        val hasMathCue = text.any { it == '=' || it == '+' || it == '−' || it == '×' || it == '÷' || it == '^' || it == '!' || it == '<' || it == '>' || it == '~' }
        if (hasMathCue) {
            text = text
                .replace("+/-", "±")
                .replace("+-", "±")
                .replace("!=", "≠")
                .replace("<=", "≤")
                .replace(">=", "≥")
                .replace("~=", "≈")
            text = ALGEBRA_SUPER_REGEX.replace(text) { m ->
                val exp = m.groupValues[2].first().digitToIntOrNull()
                if (exp != null) "${m.groupValues[1]}${SUPERSCRIPT_DIGITS[exp]}" else m.value
            }
        }
        text = MATH_OP_SPACING_REGEX.replace(text, " $1 ")
        return text
    }
}
