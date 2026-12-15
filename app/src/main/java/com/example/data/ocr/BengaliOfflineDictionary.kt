package com.example.data.ocr

/**
 * Deterministic, 100% offline Bengali OCR structural & non-word repair layer.
 * Only fixes broken Unicode sequences and unambiguous non-words so valid Bengali
 * prose, names, and classical/sadhu-bhasha forms remain untouched.
 */
object BengaliOfflineDictionary {

    // Decomposed or visually misordered Bengali sequences
    private val DECOMPOSED_AA_REGEX = Regex("\u0985\u09BE") // অ + া -> আ
    private val DECOMPOSED_O_REGEX = Regex("\u09C7\u09BE") // ে + া -> ো
    private val DECOMPOSED_AU_REGEX = Regex("\u09C7\u09D7") // ে + ৗ -> ৌ
    private val DECOMPOSED_RRA_REGEX = Regex("\u09A1\u09BC") // ড + nukta -> ড়
    private val DECOMPOSED_RHA_REGEX = Regex("\u09A2\u09BC") // ঢ + nukta -> ঢ়
    private val DECOMPOSED_YYA_REGEX = Regex("\u09AF\u09BC") // য + nukta -> য়

    // Repeated identical vowel signs or virama caused by noisy double-stroke detection
    private val DUPLICATE_VOWEL_SIGN_REGEX = Regex("([\u09BE-\u09C4\u09C7\u09C8\u09CB-\u09CD])\\1+")

    // Left-rendered vowel signs (ি, ে, ৈ) accidentally placed before the consonant at word start
    private val LEADING_LEFT_VOWEL_REGEX =
        Regex("(^|\\s)([\u09BF\u09C7\u09C8])([\u0995-\u09B9\u09DC-\u09DF])")

    // Stray leading virama or dependent vowel signs stranded at start of word
    private val LEADING_ORPHAN_VIRAMA_REGEX = Regex("(^|\\s)\u09CD+(?=[\u0980-\u09FF])")

    // Invalid আ + ্য (e.g. আ্যাসিড -> অ্যাসিড, আ্যালকোহল -> অ্যালকোহল)
    private val INVALID_AA_YAPHALA_REGEX = Regex("\u0986\u09CD\u09AF")

    // Visarga mistakenly scanned for colon at end of Bengali intro terms ("হলঃ" -> "হলো:")
    private val TRAILING_VISARGA_INTRO_REGEX = Regex("(হলো|হল|যথা|যেমন|নিম্নরূপ|কারণ)\u0983(?=\\s|$|[.,])")

    // Standalone "এঁ" misread from "ঐ" (e.g. "এঁ দ্রবণ" -> "ঐ দ্রবণ") without touching "এঁকে"/"এঁটো"
    private val STANDALONE_EN_TO_OI_REGEX = Regex("(?<![\u0980-\u09FF])\u098F\u0981(?![\u0980-\u09FF])")

    // Degree symbol misread as '০' and glued directly or spaced before temperature unit
    // Only targets [1-9][1-9]০ so boiling/round values like ১০০ or ২০০ remain untouched.
    private val JAMMED_DEGREE_TEMP_REGEX = Regex(
        "([0-9\u09E6-\u09EF]{0,2}[1-9\u09E7-\u09EF])\u09E6\\s*(সেলসিয়াস|সেলসিয়াস|ফারেনহাইট|কেলভিন)"
    )

    // Spaced ASCII degree + unit like "25 ° C" -> "25° C"
    private val SPACED_DEGREE_SYMBOL_REGEX = Regex("([0-9\u09E6-\u09EF])\\s+°\\s*([CFcf]|সে\\.?|ফা\\.?|সেলসিয়াস|সেলসিয়াস)")

    // English OCR unambiguous confusions (pronoun I as 1/l/], "twio", "mto", "Com/Callus")
    private val EN_PRONOUN_MISREAD_REGEX = Regex(
        "(?<=^|\\s)(?:l|1|\\])(?=\\s+(?:asked|said|replied|explained|urged|told|am|was|will|would|cannot|can|think|know|had|have|went|saw|looked|got|sat|could|should|must|stated)\\b)"
    )
    private val EN_I_WAS_APOS_REGEX = Regex("(?<![A-Za-z0-9])I['’]was(?![A-Za-z])")
    private val EN_TWO_MISREAD_REGEX = Regex("\\bt(?:wio|vio|vvio)\\b")
    private val EN_INTO_MISREAD_REGEX = Regex("(?<![A-Za-z])mto(?=\\s+(?:the|a|an|that|this|his|her|their|our|my|your)\\b)")
    private val EN_CORN_CALLUS_REGEX = Regex("\\bCom/Callus\\b")

    // Fill-in-the-blanks & flowchart arrow spacing normalization
    private val FILL_BLANK_UNDERSCORE_REGEX = Regex("(?<=^|\\s)_{3,}(?=\\s|[.,?!\u0964:;)]|$)")
    private val FILL_BLANK_DOTS_REGEX = Regex("(?<=\\s)\\.{4,}(?=\\s|[.,?!\u0964](?:\\s|$)|$)(?!\\s*[0-9\u09E6-\u09EF]{1,4}$)")
    private val FLOW_ARROW_SPACING_REGEX = Regex("\\s*(->|=>|→|⇒)\\s*")

    private val SCIENCE_CONTEXT_CUE_REGEX = Regex(
        "(?:দ্রবণ|দ্রব\\b|দ্রাবক|দ্রবণীয়তা|দ্রবণীয়তা|তাপমাত্রা|সেলসিয়াস|সেলসিয়াস|ফারেনহাইট|কেলভিন|অ্যাসিড|এসিড|ক্ষার|বিক্রিয়া|বিক্রিয়া|রাসায়নিক|রাসায়নিক|অণু|পরমাণু|সমীকরণ|সংজ্ঞা|সূত্র|উপপাদ্য|ঘনত্ব|ভোল্ট|ওহম|ত্বরণ|ভগ্নাংশ|pH|H2O|CO2|NaCl|HCl|H2SO4|cm2|cm3|solution|solute|solvent|temperature|celsius|equation|formula|theorem)",
        RegexOption.IGNORE_CASE
    )

    private val CHEMICAL_FORMULA_MAP = listOf(
        Regex("\\bH2SO4\\b") to "H₂SO₄",
        Regex("\\bH2CO3\\b") to "H₂CO₃",
        Regex("\\bCaCO3\\b") to "CaCO₃",
        Regex("\\bNa2CO3\\b") to "Na₂CO₃",
        Regex("\\bC6H12O6\\b") to "C₆H₁₂O₆",
        Regex("\\bHNO3\\b") to "HNO₃",
        Regex("\\bNH3\\b") to "NH₃",
        Regex("\\bCH4\\b") to "CH₄",
        Regex("\\bH2O\\b") to "H₂O",
        Regex("\\bCO2\\b") to "CO₂",
        Regex("\\bSO2\\b") to "SO₂",
        Regex("\\bNO2\\b") to "NO₂",
        Regex("\\bO2\\b") to "O₂",
        Regex("\\bN2\\b") to "N₂",
        Regex("\\bH2\\b") to "H₂"
    )

    private val ALGEBRA_POWER2_REGEX = Regex("(\\b[a-zA-Z]|\\))\\^?2(?=\\s*(?:[+\\-=<>*/),.\u0964;:]|$)|\\s+[\u0980-\u09FF])")
    private val ALGEBRA_POWER3_REGEX = Regex("(\\b[a-zA-Z]|\\))\\^?3(?=\\s*(?:[+\\-=<>*/),.\u0964;:]|$)|\\s+[\u0980-\u09FF])")
    private val UNIT_POWER2_REGEX = Regex("\\b(cm|mm|km|m|ft)\\^?2\\b")
    private val UNIT_POWER3_REGEX = Regex("\\b(cm|mm|km|m|ft)\\^?3\\b")

    // Word boundary safe token scanner (keeps surrounding punctuation intact)
    private val BENGALI_WORD_REGEX = Regex("[\u0980-\u09FF]+")

    // Strictly unambiguous non-words / broken OCR forms -> verified Bengali spellings
    private val NON_WORD_CORRECTIONS: Map<String, String> = mapOf(
        // Pronouns & common verbs (classic tessdata_best confusions)
        "ছুমি" to "তুমি",
        "তৃমি" to "তুমি",
        "তাহাব" to "তাহার",
        "তাগার" to "তাহার",
        "তাহাদেব" to "তাহাদের",
        "বলিলন" to "বলিলেন",
        "বালিলেন" to "বলিলেন",
        "আসিলন" to "আসিলেন",
        "দিলন" to "দিলেন",
        "গেলন" to "গেলেন",
        "করিলন" to "করিলেন",
        "করিয়া" to "করিয়া",
        "হইয়া" to "হইয়া",
        "বলিয়া" to "বলিয়া",
        "দিয়া" to "দিয়া",
        "গিয়া" to "গিয়া",

        // Common textbook/prose broken conjuncts
        "স্বগীয়" to "স্বর্গীয়",
        "খগীয়" to "স্বর্গীয়",
        "শ্বর্গীয়" to "স্বর্গীয়",
        "স্বর্গীয" to "স্বর্গীয়",
        "স্বগ" to "স্বর্গ",
        "আলাহ" to "আল্লাহ",
        "আললাহ" to "আল্লাহ",
        "আলাহর" to "আল্লাহর",
        "আললাহর" to "আল্লাহর",
        "ফেরেশত" to "ফেরেশতা",
        "ফেরেণতা" to "ফেরেশতা",
        "পুরষ্কার" to "পুরস্কার",
        "পুরুস্কার" to "পুরস্কার",
        "পুরস্তার" to "পুরস্কার",
        "ধবলরোগি" to "ধবলরোগী",
        "সবাঙ্গে" to "সর্বাঙ্গে",
        "সব্বাঙ্গে" to "সর্বাঙ্গে",
        "তৈযারী" to "তৈয়ারী",
        "গাডি" to "গাভী",
        "গাভী" to "গাভী",
        "পরিক্ষা" to "পরীক্ষা",
        "পরিক্ষার" to "পরীক্ষার",
        "নমষ্কার" to "নমস্কার",
        "আবিস্কার" to "আবিষ্কার",
        "শ্রেষ্ট" to "শ্রেষ্ঠ",
        "ষষ্ট" to "ষষ্ঠ",
        "অনুষ্টান" to "অনুষ্ঠান",
        "দৃষ্ঠান্ত" to "দৃষ্টান্ত",
        "বৃষ্ঠি" to "বৃষ্টি",
        "কষ্ঠ" to "কষ্ট",
        "নষ্ঠ" to "নষ্ট",
        "স্পষ্ঠ" to "স্পষ্ট",
        "পৃষ্টা" to "পৃষ্ঠা",
        "পৃষ্ট" to "পৃষ্ঠ",
        "বিজান" to "বিজ্ঞান",
        "বাংলদেশ" to "বাংলাদেশ",
        "স্কৃল" to "স্কুল",
        "অবশয" to "অবশ্য",
        "পৃথিবি" to "পৃথিবী",
        "পৃথবী" to "পৃথিবী",
        "মানুয" to "মানুষ",
        "মানুযের" to "মানুষের",
        "সম্পক" to "সম্পর্ক",
        "সম্পকে" to "সম্পর্কে",
        "সূয" to "সূর্য",
        "সুর্য" to "সূর্য",
        "সূয্য" to "সূর্য",
        "দশন" to "দর্শন",
        "বতমান" to "বর্তমান",
        "পবত" to "পর্বত",
        "বিদ্যলয়" to "বিদ্যালয়",

        // Exam, grammar & literary textbook broken conjuncts
        "উদ্দিপক" to "উদ্দীপক",
        "সৃজনশিল" to "সৃজনশীল",
        "বৈশিষ্ঠ্য" to "বৈশিষ্ট্য",
        "বৈশিস্ট্য" to "বৈশিষ্ট্য",
        "শব্দাথ" to "শব্দার্থ",
        "তাৎপয" to "তাৎপর্য",
        "অনুছ্ছেদ" to "অনুচ্ছেদ",
        "কাযক্রম" to "কার্যক্রম",
        "পযায়ে" to "পর্যায়ে",
        "পযায়" to "পর্যায়",
        "উলেখ্য" to "উল্লেখ্য",
        "উল্যেখ্য" to "উল্লেখ্য",
        "পাথক্য" to "পার্থক্য",
        "সংজা" to "সংজ্ঞা",
        "ব্যাখা" to "ব্যাখ্যা",
        "পরীক্ষন" to "পরীক্ষণ",
        "অধ্যায" to "অধ্যায়",
        "পরিছেদ" to "পরিচ্ছেদ",
        "প্রমান" to "প্রমাণ",

        // Science textbook broken terms (ত্র->এ, lost ূ/ণ/ক/র্)
        "দ্রবীভত" to "দ্রবীভূত",
        "দ্রবীভুত" to "দ্রবীভূত",
        "দ্রবীয়তা" to "দ্রবণীয়তা",
        "দ্রবীয়তা" to "দ্রবণীয়তা",
        "অসম্পৃত" to "অসম্পৃক্ত",
        "সম্পৃত" to "সম্পৃক্ত",
        "পদাথ" to "পদার্থ",
        "পদাথের" to "পদার্থের",
        "কায" to "কার্য",
        "সূএ" to "সূত্র",
        "মাএা" to "মাত্রা",
        "তাপমাএা" to "তাপমাত্রা",
        "তাপমাএ" to "তাপমাত্রা",
        "তাপমাএায়" to "তাপমাত্রায়",
        "তাপমাএায়" to "তাপমাত্রায়",
        "পাএ" to "পাত্র",
        "পাএে" to "পাত্রে",
        "ক্ষেএ" to "ক্ষেত্র",
        "ক্ষেএে" to "ক্ষেত্রে",
        "রাসায়নীক" to "রাসায়নিক",
        "রাসায়নীক" to "রাসায়নিক",
        "বৈজ্ঞানীক" to "বৈজ্ঞানিক",
        "উদাগরণ" to "উদাহরণ",
        "বিগ্ৰিয়া" to "বিক্রিয়া",

        // Medical, health & reading-passage OCR non-words
        "তুকের" to "ত্বকের",
        "দাত" to "দাঁত",
        "দাতের" to "দাঁতের",
        "দাতগুলো" to "দাঁতগুলো",
        "মাংশপেশী" to "মাংসপেশী",
        "মাংশপেশীতে" to "মাংসপেশীতে",
        "মাংশপেশি" to "মাংসপেশি",
        "মাংশপেশিতে" to "মাংসপেশিতে",
        "পেরিওডেন্টাল" to "পেরিওডন্টাল",
        "প্যাসেজ্টি" to "প্যাসেজটি",
        "প্যাসেজ্টির" to "প্যাসেজটির",
        "বপড়" to "কাপড়",
        "বপড়" to "কাপড়",

        // Academic & textbook frequent broken conjuncts
        "গুরুত্বপূন" to "গুরুত্বপূর্ণ",
        "গুরুত্বপুর্ণ" to "গুরুত্বপূর্ণ",
        "সর্ম্পক" to "সম্পর্ক",
        "সর্ম্পকে" to "সম্পর্কে",
        "আন্দালন" to "আন্দোলন",
        "সমম্বয়" to "সমন্বয়",
        "সমম্বয়" to "সমন্বয়",
        "উদাহরন" to "উদাহরণ",
        "সমীকরন" to "সমীকরণ",
        "বর্ননা" to "বর্ণনা",
        "বর্ননায়" to "বর্ণনায়",
        "বর্ননায়" to "বর্ণনায়",
        "পদ্ধতী" to "পদ্ধতি",
        "অন্তভুক্ত" to "অন্তর্ভুক্ত",
        "স্বরন" to "স্মরণ",

        // Common accidentally fused two-word pairs from tight book kerning
        "দেখিতেপায়" to "দেখিতে পায়",
        "তাহারটাক" to "তাহার টাক",
        "সঠিকউত্তর" to "সঠিক উত্তর"
    )

    // Additional context-sensitive corrections applied ONLY on science/math pages
    private val SCIENCE_CONTEXT_CORRECTIONS: Map<String, String> = mapOf(
        "লবন" to "লবণ",
        "নবণ" to "লবণ",
        "দ্রবীয়" to "দ্রবণীয়",
        "দ্রবীয়" to "দ্রবণীয়",
        "দ্রবনীয়" to "দ্রবণীয়",
        "দ্রবনীয়" to "দ্রবণীয়",
        "এসিটিক" to "অ্যাসিটিক",
        "গুকোজ" to "গ্লুকোজ",
        "পটাশিয়ম" to "পটাশিয়াম"
    )

    private val NORMALIZED_CORRECTIONS: Map<String, String> by lazy {
        NON_WORD_CORRECTIONS.entries.associate { (k, v) ->
            normalizeForm(k) to normalizeForm(v)
        }
    }

    private val NORMALIZED_SCIENCE_CORRECTIONS: Map<String, String> by lazy {
        SCIENCE_CONTEXT_CORRECTIONS.entries.associate { (k, v) ->
            normalizeForm(k) to normalizeForm(v)
        }
    }

    private fun normalizeForm(input: String): String {
        var text = input
            .replace('\u09F0', '\u09AC') // Assamese ৰ -> Bengali ব (tesseract ben artifact)
            .replace('\u09F1', '\u09AC') // Assamese ৱ -> Bengali ব
        text = DECOMPOSED_AA_REGEX.replace(text, "\u0986")
        text = DECOMPOSED_O_REGEX.replace(text, "\u09CB")
        text = DECOMPOSED_AU_REGEX.replace(text, "\u09CC")
        text = DECOMPOSED_RRA_REGEX.replace(text, "\u09DC")
        text = DECOMPOSED_RHA_REGEX.replace(text, "\u09DD")
        text = DECOMPOSED_YYA_REGEX.replace(text, "\u09DF")
        return text
    }

    fun detectScienceMathContext(fullText: String): Boolean {
        val matches = SCIENCE_CONTEXT_CUE_REGEX.findAll(fullText).take(3).count()
        return matches >= 2 ||
            (matches == 1 && fullText.any { it == '=' || it == '+' || it == '°' || it == '→' })
    }

    fun correctLine(line: String, isScienceMathContext: Boolean = detectScienceMathContext(line)): String {
        if (line.isBlank()) return line

        var text = normalizeForm(line)
        text = DUPLICATE_VOWEL_SIGN_REGEX.replace(text, "$1")
        text = LEADING_ORPHAN_VIRAMA_REGEX.replace(text, "$1")
        text = LEADING_LEFT_VOWEL_REGEX.replace(text, "$1$3$2")
        text = INVALID_AA_YAPHALA_REGEX.replace(text, "\u0985\u09CD\u09AF")
        text = TRAILING_VISARGA_INTRO_REGEX.replace(text) { m ->
            val word = if (m.groupValues[1] == "হল") "হলো" else m.groupValues[1]
            "$word:"
        }
        text = STANDALONE_EN_TO_OI_REGEX.replace(text, "\u0990")
        text = JAMMED_DEGREE_TEMP_REGEX.replace(text, "$1° $2")
        text = SPACED_DEGREE_SYMBOL_REGEX.replace(text, "$1°$2")
        text = correctEnglishOcrLine(text)

        if (isScienceMathContext) {
            for ((regex, replacement) in CHEMICAL_FORMULA_MAP) {
                text = regex.replace(text, replacement)
            }
            text = UNIT_POWER2_REGEX.replace(text, "$1²")
            text = UNIT_POWER3_REGEX.replace(text, "$1³")
            val hasMathOperatorOnLine = text.any { it == '=' || it == '+' || it == '−' || it == '×' || it == '÷' }
            if (hasMathOperatorOnLine) {
                text = ALGEBRA_POWER2_REGEX.replace(text, "$1²")
                text = ALGEBRA_POWER3_REGEX.replace(text, "$1³")
            }
        }

        return BENGALI_WORD_REGEX.replace(text) { match ->
            val word = match.value
            NORMALIZED_CORRECTIONS[word]
                ?: (if (isScienceMathContext) NORMALIZED_SCIENCE_CORRECTIONS[word] else null)
                ?: word
        }
    }

    fun correctEnglishOcrLine(line: String): String {
        if (line.isBlank()) return line
        var text = EN_I_WAS_APOS_REGEX.replace(line, "I was")
        text = EN_PRONOUN_MISREAD_REGEX.replace(text, "I")
        text = EN_TWO_MISREAD_REGEX.replace(text, "two")
        text = EN_INTO_MISREAD_REGEX.replace(text, "into")
        text = EN_CORN_CALLUS_REGEX.replace(text, "Corn/Callus")
        text = FILL_BLANK_UNDERSCORE_REGEX.replace(text, "______")
        text = FILL_BLANK_DOTS_REGEX.replace(text, "______")
        if (text.contains("→") || text.contains("⇒") || text.contains("->") || text.contains("=>")) {
            text = FLOW_ARROW_SPACING_REGEX.replace(text) { m ->
                when (m.groupValues[1]) {
                    "->", "→" -> " → "
                    else -> " ⇒ "
                }
            }
        }
        return text
    }
}
