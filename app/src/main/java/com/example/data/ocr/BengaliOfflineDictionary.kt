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

    // Standalone "এঁ" misread from "ঐ" (e.g. "এঁ দ্রবণ" -> "ঐ দ্রবণ") without touching "এঁকে"/"এঁটো"
    private val STANDALONE_EN_TO_OI_REGEX = Regex("(?<![\u0980-\u09FF])\u098F\u0981(?![\u0980-\u09FF])")

    // Degree symbol misread as '০' and glued directly to temperature unit (e.g. "২৫০সেলসিয়াস" -> "২৫° সেলসিয়াস")
    private val JAMMED_DEGREE_TEMP_REGEX = Regex(
        "([0-9\u09E6-\u09EF]{1,3})\u09E6(সেলসিয়াস|সেলসিয়াস|ফারেনহাইট|কেলভিন)"
    )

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

        // Science textbook broken terms (ত্র->এ, lost ূ/ণ/ক/র্)
        "দ্রবীভত" to "দ্রবীভূত",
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
        "তাপমাএায়" to "তাপমাত্রায়",
        "তাপমাএায়" to "তাপমাত্রায়",
        "পাএ" to "পাত্র",
        "পাএে" to "পাত্রে",
        "ক্ষেএ" to "ক্ষেত্র",
        "ক্ষেএে" to "ক্ষেত্রে",
        "রাসায়নীক" to "রাসায়নিক",
        "রাসায়নীক" to "রাসায়নিক",
        "বৈজ্ঞানীক" to "বৈজ্ঞানিক",

        // Common accidentally fused two-word pairs from tight book kerning
        "দেখিতেপায়" to "দেখিতে পায়",
        "তাহারটাক" to "তাহার টাক"
    )

    private val NORMALIZED_CORRECTIONS: Map<String, String> by lazy {
        NON_WORD_CORRECTIONS.entries.associate { (k, v) ->
            normalizeForm(k) to normalizeForm(v)
        }
    }

    private fun normalizeForm(input: String): String {
        var text = input
        text = DECOMPOSED_AA_REGEX.replace(text, "\u0986")
        text = DECOMPOSED_O_REGEX.replace(text, "\u09CB")
        text = DECOMPOSED_AU_REGEX.replace(text, "\u09CC")
        text = DECOMPOSED_RRA_REGEX.replace(text, "\u09DC")
        text = DECOMPOSED_RHA_REGEX.replace(text, "\u09DD")
        text = DECOMPOSED_YYA_REGEX.replace(text, "\u09DF")
        return text
    }

    fun correctLine(line: String): String {
        if (line.isBlank()) return line

        var text = normalizeForm(line)
        text = DUPLICATE_VOWEL_SIGN_REGEX.replace(text, "$1")
        text = LEADING_ORPHAN_VIRAMA_REGEX.replace(text, "$1")
        text = LEADING_LEFT_VOWEL_REGEX.replace(text, "$1$3$2")
        text = INVALID_AA_YAPHALA_REGEX.replace(text, "\u0985\u09CD\u09AF")
        text = STANDALONE_EN_TO_OI_REGEX.replace(text, "\u0990")
        text = JAMMED_DEGREE_TEMP_REGEX.replace(text, "$1° $2")

        return BENGALI_WORD_REGEX.replace(text) { match ->
            val word = match.value
            NORMALIZED_CORRECTIONS[word] ?: word
        }
    }
}
