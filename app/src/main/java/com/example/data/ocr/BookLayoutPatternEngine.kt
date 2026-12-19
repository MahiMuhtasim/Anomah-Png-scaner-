package com.example.data.ocr

import com.example.data.local.FigureDocumentParser
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Detected document structure inferred automatically from bounding-box geometry
 * and 75+ Bengali & English print layout patterns.
 */
enum class DetectedPageLayout {
    PROSE_STORY,
    POEM_VERSE,
    QA_STUDY_NOTES,
    EXAM_MCQ,
    DIALOGUE_SCRIPT,
    STRUCTURED_LIST,
    SCIENCE_DEFINITION_FORMULA,
    GLOSSARY_VOCAB,
    LETTER_NOTICE,
    TABLE_OF_CONTENTS,
    QUOTE_CITATION,
    TABLE_CHART,
    CALLOUT_BOX,
    RECIPE_PROCEDURE,
    SYLLABUS_CURRICULUM,
    MATH_STEP_SOLUTION,
    GRAMMAR_RULE_EXAMPLE,
    NEWS_EDITORIAL_REPORT,
    TIMETABLE_BILL_RECEIPT,
    ESSAY_ARTICLE,
    SONG_LYRIC_RHYME,
    RELIGIOUS_VERSE_HADITH,
    EMAIL_FORMAL,
    CV_BIODATA_FORM,
    FORM_BLANK_FIELDS,
    TIMELINE_EVENTS,
    BIBLIOGRAPHY_INDEX,
    LEGAL_CONTRACT_CLAUSE,
    CREATIVE_QUESTION_CQ,
    FLOWCHART_MINDMAP,
    BILINGUAL_DICTIONARY,
    CHECKLIST_SLIDE
}

/**
 * Offline rule-based Bengali & English book/document layout pattern engine (76 rules across 11 layouts).
 *
 * Designed with strict anti-hallucination safeguards:
 * - NEVER fabricates bullet points or checkmarks onto normal prose or stories.
 * - Auto-detects page style (Story/Prose, Poem/Verse, Q&A Notes, Exam/MCQ, Science/Formula,
 *   Glossary/Word-Meaning, Letter/Notice, Table of Contents, Dialogue/Script, Quotes, Printed Lists)
 *   and gracefully handles mixed sections on the same page.
 */
object BookLayoutPatternEngine {

    // =========================================================================
    // Group 1 (Rules 1-16): Structural Headings, Metadata, Footnotes & Notices
    // =========================================================================
    private val CHAPTER_HEADING_REGEX = Regex(
        "^(?:অধ্যায়|অধ্যায়|পরিচ্ছেদ|পাঠ|একক|পর্ব|খণ্ড|অনুশীলনী|শব্দার্থ|টীকা|সারমর্ম|সারাংশ|মূলভাব|কবি\\s*পরিচিতি|লেখক\\s*পরিচিতি|পাঠ\\s*পরিচিতি|পরীক্ষণ|বাড়ির\\s*কাজ|বাড়ির\\s*কাজ|দলীয়\\s*কাজ|দলীয়\\s*কাজ|মূল্যায়ন|মূল্যায়ন|শিখনফল|উদ্দেশ্য|প্রয়োজনীয়\\s*উপকরণ|প্রয়োজনীয়\\s*উপকরণ|উপকরণ|Chapter|Unit|Lesson|Module|Section|Part|Topic|Exercise|Practice|Homework|Activity|Experiment|Glossary|Summary|Introduction|Conclusion|Objectives|Materials)\\s*[-–:.০-৯0-9]*.*$",
        RegexOption.IGNORE_CASE
    )
    private val FOOTER_METADATA_REGEX = Regex(
        "^(?:ফর্মানং|পৃষ্ঠা|চারুপাঠ|সাহিত্য|পাঠ্যবই|মাধ্যমিক|Page\\s*\\d+|Class\\s*\\d+).*$",
        RegexOption.IGNORE_CASE
    )
    private val PURE_PAGE_NUMBER_REGEX = Regex("^[\\[(]?[0-9\u09E6-\u09EF]{1,4}[\\])]?$")
    private val AUTHOR_BYLINE_REGEX = Regex(
        "^(?:[—–-]\\s*|লেখক\\s*[:ঃ]|কবি\\s*[:ঃ]|সংকলক\\s*[:ঃ]|সম্পাদক\\s*[:ঃ]|অনুবাদ\\s*[:ঃ]|By\\s+|মুহম্মদ\\s+|রবীন্দ্রনাথ\\s+|কাজী\\s+|শরৎচন্দ্র\\s+|বঙ্কিমচন্দ্র\\s+|ড\\.\\s+|অধ্যাপক\\s+).+$",
        RegexOption.IGNORE_CASE
    )
    private val NOTE_CALLOUT_REGEX = Regex(
        "^(?:বি\\.\\s*দ্র\\.|বিশেষ\\s*দ্রষ্টব্য|নোট|সংকেত|লক্ষণীয়|লক্ষণীয়|মনে\\s*রাখবে|জেনে\\s*রাখো|সতর্কতা|সাবধানতা|Note|Tip|Moral|Remember|Important|Warning|Precaution)\\s*[:ঃ\\-–].+$",
        RegexOption.IGNORE_CASE
    )
    private val FOOTNOTE_LINE_REGEX = Regex(
        "^(?:\\[[0-9\u09E6-\u09EF]{1,2}]|\\*[\\s\\u0980-\\u09FFA-Za-z]|†\\s*\\S|তথ্যসূত্র\\s*[:ঃ]|সূত্রঃ|References\\s*:|Bibliography\\s*:).*$",
        RegexOption.IGNORE_CASE
    )
    private val SECTION_DIVIDER_REGEX = Regex("^(?:\\*\\s*\\*\\s*\\*|-{3,}|—{2,})$")
    private val NOTICE_BANNER_REGEX = Regex(
        "^(?:বিজ্ঞপ্তি|জরুরি\\s*বিজ্ঞপ্তি|নোটিশ|প্রজ্ঞাপন|NOTICE|CIRCULAR|MEMO|OFFICE\\s*ORDER).*$",
        RegexOption.IGNORE_CASE
    )
    private val DATE_LINE_REGEX = Regex(
        "^(?:তারিখ\\s*[:ঃ-]|Date\\s*[:ঃ-]|(?:[0-9\u09E6-\u09EF]{1,2}[/.-][0-9\u09E6-\u09EF]{1,2}[/.-][0-9\u09E6-\u09EF]{2,4})).*$",
        RegexOption.IGNORE_CASE
    )

    private val CALLOUT_BOX_HEADER_REGEX = Regex(
        "^(?:জানা\\s*আছে\\s*কি|জেনে\\s*রাখো|জেনে\\s*রাখ|মনে\\s*রেখো|মনে\\s*রাখবে|তোমার\\s*কাজ|একক\\s*কাজ|দলীয়\\s*কাজ|দলীয়\\s*কাজ|নিজে\\s*করো|বিশেষ\\s*তথ্য|Did\\s+You\\s+Know|Think\\s+About\\s+It|Key\\s+Idea|Fact\\s+File|Quick\\s+Tip|Try\\s+It)\\s*[?:ঃ.\\-–]*.*$",
        RegexOption.IGNORE_CASE
    )
    private val TABLE_HEADING_CUE_REGEX = Regex(
        ".*(?:পার্থক্য|তুলনা|তালিকা|ছক|সময়সূচি|সময়সূচি|রুটিন|শব্দার্থ|প্রতিশব্দ|বিপরীত\\s*শব্দ|Comparison|Difference|Table|Schedule|Chart|Word\\s*meaning|Synonym|Antonym).*",
        RegexOption.IGNORE_CASE
    )
    private val BOARD_EXAM_TAG_REGEX = Regex(
        "^(?:[\\[\\(].*(?:বোর্ড|বো\\.|Board|D\\.B\\.|R\\.B\\.|C\\.B\\.|মান\\s*[:ঃ-]|Marks\\s*[:ঃ-]).*[\\]\\)])$",
        RegexOption.IGNORE_CASE
    )
    private val BOX_BORDER_EDGE_PIPE_REGEX = Regex("^[|│║]+\\s*|\\s*[|│║]+$")

    // =========================================================================
    // Group 2 (Rules 17-28): Science, Math, Theorem & Q&A Study Patterns
    // =========================================================================
    private val SCIENCE_BLOCK_PREFIX_REGEX = Regex(
        "^(?:সংজ্ঞা|সংজ্ঞায়ন|সূত্র|মূলসূত্র|বিধি|উপপাদ্য|অনুসিদ্ধান্ত|স্বীকার্য|প্রমাণ|দেওয়া\\s*আছে|দেওয়া\\s*আছে|মনে\\s*করি|ধরি|প্রদত্ত|গণনা|ব্যাখ্যা|সিদ্ধান্ত|ফলাফল|পর্যবেক্ষণ|উদাহরণ|যথা|যেমন|Definition|Formula|Law|Rule|Theorem|Lemma|Corollary|Proof|Derivation|Given|Assume|Observation|Result|Conclusion|Explanation|Example)\\s*[0-9\u09E6-\u09EF]*\\s*[:ঃ.\\-–]+.*$",
        RegexOption.IGNORE_CASE
    )
    private val EQUATION_STANDALONE_REGEX = Regex(
        "^(?:[A-Za-z0-9\u0980-\u09FF()\\[\\]{}+\\-*/^°₂₃₄²³\\s]{1,28}(?:=|→|⇌|⇒|≤|≥)[A-Za-z0-9\u0980-\u09FF()\\[\\]{}+\\-*/^°₂₃₄²³\\s]{1,28})$"
    )
    private val QA_PREFIX_REGEX = Regex(
        "^(?:প্রশ্ন|প্রঃ|প্র\\.|উত্তর|উঃ|উ\\.|সমাধান|সৃজনশীল\\s*প্রশ্ন|উদ্দীপক|Q(?:uestion)?\\s*[0-9\u09E6-\u09EF]*|Ans(?:wer)?|Sol(?:ution)?)\\s*[.):ঃ\\-–]*\\s*.*$",
        RegexOption.IGNORE_CASE
    )
    private val SUB_QUESTION_MCQ_REGEX = Regex(
        "^(?:[কখগঘঙচ]\\s*[).।:]|\\([কখগঘঙচa-dA-DiIvVxX]+\\)|[a-dA-D]\\s*[).])\\s+\\S+.*$"
    )
    private val INLINE_MULTI_MCQ_SPLIT_REGEX = Regex(
        "(?<=\\S)\\s{2,}(?=(?:[খগঘঙচ]\\s*[).।:]|\\([খগঘঙচb-dB-D]\\)|[b-dB-D]\\s*[).])\\s+\\S)"
    )
    private val TRAILING_MARKS_CELL_REGEX = Regex("^[0-9\u09E6-\u09EF]{1,2}$")

    // =========================================================================
    // Group 3 (Rules 29-40): Lists, Roman Outlines, TOC, Glossary & Key-Value
    // =========================================================================
    private val NUMBERED_LIST_MARKER_REGEX = Regex(
        "^(?:(?:[0-9\u09E6-\u09EF]{1,2})[.)]|\\([0-9\u09E6-\u09EF]{1,2}\\))\\s+\\S+.*$"
    )
    private val ROMAN_LIST_MARKER_REGEX = Regex(
        "^(?:(?:[ivxIVX]{1,4})[.)]|\\([ivxIVX]{1,4}\\))\\s+\\S+.*$"
    )
    private val SYMBOL_BULLET_MARKER_REGEX = Regex(
        "^(?:[•▪▸▹►➤➢➣✓✔★☆○◦●▫◆◇❖&]|[-–]\\s+)\\s*\\S+.*$|^(?:o\\s+[\u0980-\u09FF].*)$"
    )
    private val MISREAD_BULLET_PREFIX_BN_REGEX = Regex("^[&o○◦●▪▫◆◇❖]\\s+(?=[\u0980-\u09FF])")
    private val GLOSSARY_PAIR_REGEX = Regex(
        "^[\u0980-\u09FFA-Za-z(),'\\s]{2,26}\\s+(?:—|–|=)\\s+\\S+.*$"
    )
    private val GLOSSARY_COLON_PAIR_REGEX = Regex(
        "^[\u0980-\u09FFA-Za-z()\\s]{2,22}\\s*[:ঃ]\\s+\\S+.*$"
    )
    private val TOC_LINE_REGEX = Regex(
        "^.{3,68}?(?:\\.{3,}|…{2,}|·{3,}|\\s{3,})\\s*[0-9\u09E6-\u09EF]{1,4}$"
    )
    private val TOC_DOT_LEADER_CLEAN_REGEX = Regex("\\s*(?:\\.{3,}|…{2,}|·{3,}|\\s{3,})\\s*(?=[0-9\u09E6-\u09EF]{1,4}$)")
    private val KEY_VALUE_FORM_REGEX = Regex(
        "^(?:নাম|পিতার\\s*নাম|মাতার\\s*নাম|শ্রেণি|শ্রেণী|রোল|শাখা|বিভাগ|বিষয়|বিষয়|সময়|সময়|পূর্ণমান|মূল্য|মোট|Name|Class|Roll|Section|Subject|Time|Marks|Total)\\s*[:ঃ]\\s+.*$",
        RegexOption.IGNORE_CASE
    )

    // =========================================================================
    // Group 4 (Rules 41-52): Letters, Applications, Formal Closings & Abbrevs
    // =========================================================================
    private val LETTER_HEADER_REGEX = Regex(
        "^(?:বরাবর|প্রাপক|প্রেরক|স্মারক\\s*নং|বিষয়\\s*[:ঃ]|বিষয়\\s*[:ঃ]|জনাব|মহোদয়|মহোদয়|মহাশয়|মহাশয়|শ্রদ্ধেয়|শ্রদ্ধেয়|প্রিয়\\s+|প্রিয়\\s+|To,|From:|Ref:|Subject\\s*:|Sub\\s*:|Dear\\s+(?:Sir|Madam|Friend|[A-Z][a-z]+)|Respected\\s+).*$",
        RegexOption.IGNORE_CASE
    )
    private val LETTER_CLOSING_REGEX = Regex(
        "^(?:অতএব|বিনীত(?!\\s+নিবেদন)|নিবেদক|আপনার\\s*(?:একান্ত|অনুগত|স্নেহের)|ইতি|ধন্যবাদান্তে|শুভেচ্ছান্তে|প্রধান\\s*শিক্ষক|অধ্যক্ষ|আদেশক্রমে|সংযুক্তি\\s*[:ঃ]|অনুলিপি\\s*[:ঃ]|Therefore,|Yours\\s+(?:faithfully|sincerely|obediently|truly)|Sincerely|Regards|Thanking\\s+you|Headmaster|Principal|By\\s+order|Encl:|CC:).*$",
        RegexOption.IGNORE_CASE
    )
    private val NON_TERMINAL_ABBREV_END_REGEX = Regex(
        ".*(?:ড\\.|মো\\.|প্রফেসর|বি\\.দ্র\\.|Dr\\.|Mr\\.|Mrs\\.|Ms\\.|Prof\\.|St\\.|No\\.|e\\.g\\.|i\\.e\\.)$",
        RegexOption.IGNORE_CASE
    )

    // =========================================================================
    // Group 5 (Rules 53-64): Dialogue, Quotes, Poetry & Prose Continuity
    // =========================================================================
    private val SPEAKER_COLON_REGEX = Regex(
        "^[\\u0980-\\u09FFA-Za-z.\\s]{2,22}\\s*[:ঃ]\\s+\\S+.*$"
    )
    private val STAGE_DIRECTION_REGEX = Regex("^[\\[(][^\\])]{2,55}[\\])]$")
    private val DIALOGUE_OPENING_REGEX = Regex(
        "^(?:[\"“‘'—–]|তখন\\s+সে|সে\\s+বলিল|তিনি\\s+বলিলেন|তাহারা\\s+বলিল).*$"
    )
    private val STORY_SPEECH_INTRO_END_REGEX = Regex(
        ".*(?:বলিলেন|বলিল|কহিলেন|কহিল|জিজ্ঞাসা\\s+করিলেন|জিজ্ঞাসা\\s+করিল|উত্তর\\s+দিল|said|asked|replied)\\s*[,:-]?$"
    )
    private val QUOTE_ATTRIBUTION_REGEX = Regex(
        "^(?:—|–|-)\\s*[\u0980-\u09FFA-Za-z.\\s]{3,45}$"
    )
    private val QUOTED_LINE_REGEX = Regex("^[\"“‘'].+[\"”’']?[,।.?!]?$")

    private val SENTENCE_STOP_END_REGEX = Regex(".*[\u0964?!.:”'\")\\]]$")
    private val CONTINUATION_END_REGEX = Regex(
        ".*(?:,|;|\\bএবং|\\bও|\\bকিন্তু|\\bতবে|\\bযদি|\\bকারণ|\\bযে|\\bতাই|\\bসুতরাং|\\bঅর্থাৎ|\\bযেমন|\\band|\\bor|\\bbut|\\bbecause|\\btherefore|\\bthat|\\bwhich|\\bthe|\\bof|\\bto|\\bin|\\bfor|\\bwith|\\bfrom|\\bby|\\bas)$",
        RegexOption.IGNORE_CASE
    )
    private val STRAY_LEADING_SPECK_BULLET_REGEX = Regex("^[•·.,'\"`]+\\s+(?=[\u0980-\u09FFA-Za-z0-9])")
    private val YEAR_NUMBER_LINE_START_REGEX = Regex("^(?:19|20|১৯|২০)[0-9\u09E6-\u09EF]{2}\\s+.*$")

    private val FLOW_ARROW_LINE_REGEX = Regex("^.*(?:→|⇒|↓).*$")

    // =========================================================================
    // Group 6 (Phase 2 — Rules 86-125): Recipes, Syllabus, Math Steps, Grammar,
    // News Reports, Timetables/Bills & Auto-Caption Detection
    // =========================================================================
    private val RECIPE_HEADER_REGEX = Regex(
        "^(?:উপকরণ|প্রণালি|প্রণালী|প্রস্তুত\\s*প্রণালি|প্রস্তুত\\s*প্রণালী|তৈরির\\s*নিয়ম|তৈরির\\s*নিয়ম|কার্যপদ্ধতি|পদ্ধতি|পরিবেশন|Ingredients|Method|Procedure|Instructions|Directions|Steps|Preparation|Apparatus|Safety)\\s*[:ঃ\\-–.]?.*$",
        RegexOption.IGNORE_CASE
    )
    private val SYLLABUS_HEADER_REGEX = Regex(
        "^(?:সিলেবাস|পাঠ্যক্রম|নম্বর\\s*বণ্টন|মান\\s*বণ্টন|অধ্যায়\\s*ভিত্তিক|অধ্যায়\\s*ভিত্তিক|বিষয়ভিত্তিক\\s*মান|বিষয়ভিত্তিক\\s*মান|Syllabus|Curriculum|Marking\\s+Scheme|Course\\s+Outline|Weightage|Credits|Semester)\\s*[:ঃ\\-–.]?.*$",
        RegexOption.IGNORE_CASE
    )
    private val MATH_STEP_LINE_REGEX = Regex(
        "^(?:বা|অতএব|সুতরাং|∴|∵|L\\.?H\\.?S\\.?|R\\.?H\\.?S\\.?|প্রমাণিত|মান\\s*নির্ণয়|মান\\s*নির্ণয়|আমরা\\s*জানি|এখন|তাহলে|Hence\\s+proved|Proved|Therefore|We\\s+know|Now)\\s*(?:[,:=।\\-–]|\\s|$).*$",
        RegexOption.IGNORE_CASE
    )
    private val GRAMMAR_LABEL_REGEX = Regex(
        "^(?:গঠন|গঠন\\s*প্রণালি|গঠন\\s*প্রণালী|ব্যতিক্রম|সন্ধি|সমাস|কারক|বিভক্তি|বাগধারা|সমার্থক|বিপরীতার্থক|এক\\s*কথায়\\s*প্রকাশ|এক\\s*কথায়\\s*প্রকাশ|Structure|Rule|Exception|Active|Passive|Direct|Indirect|Affirmative|Negative|Interrogative|Exclamatory|Comparative|Superlative|Positive|Synonym|Antonym|Tense|Voice|Narration)\\s*[0-9\u09E6-\u09EF]*\\s*[:ঃ\\-–]+\\s*\\S+.*$",
        RegexOption.IGNORE_CASE
    )
    private val NEWS_DATELINE_BYLINE_REGEX = Regex(
        "^(?:নিজস্ব\\s*প্রতিবেদক|বিশেষ\\s*প্রতিনিধি|স্টাফ\\s*রিপোর্টার|প্রেস\\s*বিজ্ঞপ্তি|বার্তা\\s*পরিবেশক|অনলাইন\\s*ডেস্ক|Staff\\s+Correspondent|Special\\s+Correspondent|Press\\s+Release|Reported\\s+by|(?:ঢাকা|চট্টগ্রাম|রাজশাহী|খুলনা|সিলেট|বরিশাল|রংপুর|ময়মনসিংহ|ময়মনসিংহ|Dhaka|Chattogram|Rajshahi|Khulna|Sylhet),\\s*(?:[0-9\u09E6-\u09EF]+|\\S+)).*$",
        RegexOption.IGNORE_CASE
    )
    private val BILL_RECEIPT_HEADER_REGEX = Regex(
        "^(?:ক্যাশ\\s*মেমো|বিল\\s*নং|রসিদ|ভাউচার|ইনভয়েস|ইনভয়েস|চালান|ক্রেতা|বিক্রেতা|মোট\\s*টাকা|সর্বমোট|পরিশোধিত|বাকি|নগদ|Cash\\s+Memo|Invoice|Receipt|Voucher|Bill\\s+No|Customer|Subtotal|Grand\\s+Total|Total\\s+Amount|Paid|Due|VAT|Tax|Discount)\\s*[:ঃ\\-–#]?.*$",
        RegexOption.IGNORE_CASE
    )
    private val TIMETABLE_DAY_REGEX = Regex(
        "^(?:রবিবার|সোমবার|মঙ্গলবার|বুধবার|বৃহস্পতিবার|শুক্রবার|শনিবার|Sunday|Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|পিরিয়ড|পিরিয়ড|Period)\\s*(?:[:ঃ\\-–|]|\\s+[0-9\u09E6-\u09EF]).*$",
        RegexOption.IGNORE_CASE
    )
    private val FIGURE_CAPTION_REGEX = Regex(
        "^(?:চিত্র|নকশা|ছবি|সারণি|মানচিত্র|লেখচিত্র|Fig\\.?|Figure|Diagram|Graph|Chart|Map|Plate)\\s*[0-9\u09E6-\u09EF]+(?:[.\\-][0-9\u09E6-\u09EF]+)?\\s*(?:[:ঃ—–\\-]\\s*.+)?$|^(?:চিত্র|নকশা|ছবি|সারণি|মানচিত্র|লেখচিত্র|Fig\\.?|Figure|Diagram|Graph|Chart|Map|Plate)\\s*[:ঃ—–\\-]\\s*.+$",
        RegexOption.IGNORE_CASE
    )
    private val MIXED_EN_HYPHEN_END_REGEX = Regex(".*[A-Za-z]-$")
    private val MIXED_EN_LOWER_START_REGEX = Regex("^[a-z].*$")

    private data class RowGroup(
        val box: OcrLineBox,
        val cells: List<OcrLineBox>,
        val rawWords: List<OcrLineBox> = cells,
        val isTableRow: Boolean = false
    )

    /**
     * Checks whether a leading line of page N+1 starts a distinct new structural block
     * (heading, question, MCQ option, table row, science definition, letter header, list item)
     * rather than continuing an incomplete sentence from page N.
     */
    fun startsDistinctStructuralBlock(firstLine: String): Boolean {
        val t = firstLine.trim()
        if (t.isEmpty()) return false
        if (FigureDocumentParser.isStandaloneFigureToken(t)) return true
        return CHAPTER_HEADING_REGEX.matches(t) ||
            NOTICE_BANNER_REGEX.matches(t) ||
            RECIPE_HEADER_REGEX.matches(t) ||
            SYLLABUS_HEADER_REGEX.matches(t) ||
            BILL_RECEIPT_HEADER_REGEX.matches(t) ||
            TIMETABLE_DAY_REGEX.matches(t) ||
            GRAMMAR_LABEL_REGEX.matches(t) ||
            NEWS_DATELINE_BYLINE_REGEX.matches(t) ||
            QA_PREFIX_REGEX.matches(t) ||
            SUB_QUESTION_MCQ_REGEX.matches(t) ||
            SCIENCE_BLOCK_PREFIX_REGEX.matches(t) ||
            CALLOUT_BOX_HEADER_REGEX.matches(t) ||
            NOTE_CALLOUT_REGEX.matches(t) ||
            LETTER_HEADER_REGEX.matches(t) ||
            LETTER_CLOSING_REGEX.matches(t) ||
            FOOTNOTE_LINE_REGEX.matches(t) ||
            PURE_PAGE_NUMBER_REGEX.matches(t) ||
            BOARD_EXAM_TAG_REGEX.matches(t) ||
            ExtendedDocumentPatterns.startsExtendedStructuralBlock(t) ||
            (NUMBERED_LIST_MARKER_REGEX.matches(t) && !YEAR_NUMBER_LINE_START_REGEX.matches(t)) ||
            ROMAN_LIST_MARKER_REGEX.matches(t) ||
            SYMBOL_BULLET_MARKER_REGEX.matches(t) ||
            t.contains(" | ")
    }

    /**
     * Rule 65: Merges fragments sitting on the exact same vertical baseline row before layout analysis.
     */
    fun mergeSameRowFragments(
        lines: List<OcrLineBox>,
        medianH: Float,
        detectedTables: List<PageImagePreprocessor.TableGridRect> = emptyList()
    ): List<OcrLineBox> =
        buildRowGroups(lines, medianH, isBengaliMode = true, detectedTables = detectedTables).map { it.box }

    private fun buildRowGroups(
        lines: List<OcrLineBox>,
        medianH: Float,
        isBengaliMode: Boolean,
        detectedTables: List<PageImagePreprocessor.TableGridRect> = emptyList()
    ): List<RowGroup> {
        val sorted = lines.sortedWith(
            compareBy<OcrLineBox>(
                { (it.centerY / (medianH * 0.55f)).roundToInt() },
                { it.left }
            )
        )
        val rawClusters = mutableListOf<MutableList<OcrLineBox>>()
        for (line in sorted) {
            if (FigureDocumentParser.isStandaloneFigureToken(line.text)) {
                rawClusters.add(mutableListOf(line))
                continue
            }
            val lastCluster = rawClusters.lastOrNull()
            val last = lastCluster?.lastOrNull()
            if (last != null &&
                !FigureDocumentParser.isStandaloneFigureToken(last.text) &&
                abs(last.centerY - line.centerY) < medianH * 0.45f
            ) {
                lastCluster.add(line)
            } else {
                rawClusters.add(mutableListOf(line))
            }
        }

        val initialRows = mutableListOf<RowGroup>()
        for (cluster in rawClusters) {
            if (cluster.size == 1 && FigureDocumentParser.isStandaloneFigureToken(cluster[0].text)) {
                initialRows.add(RowGroup(box = cluster[0], cells = cluster))
                continue
            }
            cluster.sortBy { it.left }
            // Check 1: Creative sub-question with far-right marks digit cell ("ক. দ্রবণ কী?    ১")
            if (cluster.size == 2) {
                val leftCell = cluster[0]
                val rightCell = cluster[1]
                val hGap = rightCell.left - leftCell.right
                val rightText = rightCell.text.trim()
                val leftText = leftCell.text.trim()
                if (hGap > medianH * 1.8f &&
                    TRAILING_MARKS_CELL_REGEX.matches(rightText) &&
                    (SUB_QUESTION_MCQ_REGEX.matches(leftText) || QA_PREFIX_REGEX.matches(leftText))
                ) {
                    val markTag = if (isBengaliMode) "[মান: $rightText]" else "[Marks: $rightText]"
                    val mergedBox = OcrLineBox(
                        text = "$leftText $markTag",
                        left = leftCell.left,
                        top = minOf(leftCell.top, rightCell.top),
                        right = rightCell.right,
                        bottom = maxOf(leftCell.bottom, rightCell.bottom),
                        paraBreakAfter = rightCell.paraBreakAfter
                    )
                    initialRows.add(RowGroup(box = mergedBox, cells = listOf(mergedBox)))
                    continue
                }
            }

            // Identify if this horizontal cluster sits inside a detected bordered table grid
            val clusterTop = cluster.minOf { it.top }
            val clusterBot = cluster.maxOf { it.bottom }
            val clusterCenterY = (clusterTop + clusterBot) / 2
            val clusterLeft = cluster.minOf { it.left }
            val clusterRight = cluster.maxOf { it.right }
            val enclosingTable = detectedTables.firstOrNull { t ->
                clusterCenterY in t.top..t.bottom &&
                    clusterRight > t.left &&
                    clusterLeft < t.right
            }
            val innerDividers = enclosingTable?.colBoundaries?.drop(1)?.dropLast(1).orEmpty()

            // Build combined text preserving wide column gaps (or crossed table grid column boundaries)
            val sb = StringBuilder()
            val wideCells = mutableListOf<OcrLineBox>()
            var curCell = cluster[0]
            sb.append(cluster[0].text.trim())
            for (k in 1 until cluster.size) {
                val prev = cluster[k - 1]
                val curr = cluster[k]
                val gap = curr.left - prev.right
                val crossesGridDivider = innerDividers.any { divX ->
                    prev.centerX < divX && curr.centerX > divX
                }
                if (gap > medianH * 1.45f || crossesGridDivider) {
                    wideCells.add(curCell)
                    curCell = curr
                    sb.append("   ").append(curr.text.trim())
                } else {
                    curCell = OcrLineBox(
                        text = "${curCell.text.trim()} ${curr.text.trim()}",
                        left = minOf(curCell.left, curr.left),
                        top = minOf(curCell.top, curr.top),
                        right = maxOf(curCell.right, curr.right),
                        bottom = maxOf(curCell.bottom, curr.bottom),
                        paraBreakAfter = curr.paraBreakAfter
                    )
                    sb.append(' ').append(curr.text.trim())
                }
            }
            wideCells.add(curCell)

            val combinedText = sb.toString().trim()
            val fullBox = OcrLineBox(
                text = combinedText,
                left = cluster.minOf { it.left },
                top = cluster.minOf { it.top },
                right = cluster.maxOf { it.right },
                bottom = cluster.maxOf { it.bottom },
                paraBreakAfter = cluster.last().paraBreakAfter
            )

            // Check 2: 2-up inline MCQ row ("ক. পানি   খ. তেল" or "(a) Acid   (b) Base") -> split onto separate rows
            if (enclosingTable == null &&
                SUB_QUESTION_MCQ_REGEX.matches(combinedText) &&
                INLINE_MULTI_MCQ_SPLIT_REGEX.containsMatchIn(combinedText)
            ) {
                val parts = combinedText.split(INLINE_MULTI_MCQ_SPLIT_REGEX).map { it.trim() }.filter { it.isNotEmpty() }
                if (parts.size >= 2) {
                    val span = (fullBox.right - fullBox.left).coerceAtLeast(parts.size * 20)
                    val partW = span / parts.size
                    parts.forEachIndexed { idx, part ->
                        val pLeft = fullBox.left + idx * partW
                        val pRight = if (idx == parts.lastIndex) fullBox.right else pLeft + partW - 8
                        val splitBox = OcrLineBox(
                            text = part,
                            left = pLeft,
                            top = fullBox.top,
                            right = pRight,
                            bottom = fullBox.bottom,
                            paraBreakAfter = if (idx == parts.lastIndex) fullBox.paraBreakAfter else false
                        )
                        initialRows.add(RowGroup(box = splitBox, cells = listOf(splitBox)))
                    }
                    continue
                }
            }

            initialRows.add(RowGroup(box = fullBox, cells = wideCells, rawWords = cluster.toList()))
        }

        // Check 3: Aligned multi-column Comparison Tables / Data Grids (2, 3, 4+ columns)
        val aligned = markAlignedTableRows(initialRows, medianH, detectedTables)
        // Check 4: Auto-attach nearby printed captions ("চিত্র ১: ...", "Fig. 2: ...") to figure tokens
        val captioned = attachCaptionsToAdjacentFigures(aligned, medianH)
        // Check 5: Keep inline above/below figures in exact vertical spot; place side-by-side figures
        // neatly right after their adjacent paragraph instead of slicing mid-sentence.
        return repositionSideBySideFigures(captioned, medianH)
    }

    /**
     * Automatically embeds an immediately adjacent figure caption ("চিত্র ১: ...", "Fig. 2: ...")
     * into its matching `[[FIG:...]]` token and drops the duplicate standalone caption line so
     * Reader cards, PDF exports, and TXT outputs display each caption cleanly once.
     */
    private fun attachCaptionsToAdjacentFigures(
        rows: List<RowGroup>,
        medianH: Float
    ): List<RowGroup> {
        if (rows.size < 2 || rows.none { FigureDocumentParser.isStandaloneFigureToken(it.box.text) }) {
            return rows
        }
        val claimedCaptionIndices = HashSet<Int>()
        val updatedRows = rows.toMutableList()

        for (i in updatedRows.indices) {
            val rg = updatedRows[i]
            val fig = FigureDocumentParser.parseFigureToken(rg.box.text) ?: continue
            if (fig.caption.isNotBlank()) continue

            val fb = rg.box
            var bestCapIdx = -1
            var bestScore = Int.MAX_VALUE

            for (j in updatedRows.indices) {
                if (j == i || j in claimedCaptionIndices) continue
                val cand = updatedRows[j]
                if (cand.isTableRow) continue
                val ct = cand.box.text.trim()
                if (FigureDocumentParser.isStandaloneFigureToken(ct)) continue
                if (ct.length !in 3..120 || ct.count { it == '।' } > 1) continue
                if (!FIGURE_CAPTION_REGEX.matches(ct)) continue

                val cb = cand.box
                val hOverlap = (minOf(fb.right, cb.right) - maxOf(fb.left, cb.left)).coerceAtLeast(0)
                val centerDist = abs(fb.centerX - cb.centerX)
                val hAligned = hOverlap > 0 || centerDist < maxOf(fb.width, cb.width) * 0.85f
                if (!hAligned) continue

                val belowGap = cb.top - fb.bottom
                val aboveGap = fb.top - cb.bottom
                val score = when {
                    belowGap in (-medianH.roundToInt())..(medianH * 3.8f).roundToInt() -> belowGap.coerceAtLeast(0)
                    aboveGap in (-medianH.roundToInt())..(medianH * 2.5f).roundToInt() -> aboveGap.coerceAtLeast(0) + 120
                    else -> continue
                }
                if (score < bestScore) {
                    bestScore = score
                    bestCapIdx = j
                }
            }

            if (bestCapIdx >= 0) {
                val capText = updatedRows[bestCapIdx].box.text.trim()
                updatedRows[i] = rg.copy(
                    box = fb.copy(text = fig.copy(caption = capText).toMarkerToken())
                )
                claimedCaptionIndices.add(bestCapIdx)
            }
        }

        if (claimedCaptionIndices.isEmpty()) return updatedRows
        return updatedRows.filterIndexed { idx, _ -> idx !in claimedCaptionIndices }
    }

    private fun repositionSideBySideFigures(
        rows: List<RowGroup>,
        medianH: Float
    ): List<RowGroup> {
        if (rows.size < 2 || rows.none { FigureDocumentParser.isStandaloneFigureToken(it.box.text) }) {
            return rows
        }
        val textRows = mutableListOf<RowGroup>()
        val figRows = mutableListOf<RowGroup>()
        for (rg in rows) {
            if (FigureDocumentParser.isStandaloneFigureToken(rg.box.text)) {
                figRows.add(rg)
            } else {
                textRows.add(rg)
            }
        }
        if (textRows.isEmpty()) return rows

        val out = textRows.toMutableList()
        val sortedFigs = figRows.sortedWith(compareBy<RowGroup>({ it.box.top }, { it.box.left }))

        for (fig in sortedFigs) {
            val fb = fig.box
            // Collect non-figure text rows that sit horizontally beside this figure in the same vertical band
            val sideIndices = out.indices.filter { idx ->
                val tb = out[idx].box
                if (FigureDocumentParser.isStandaloneFigureToken(tb.text)) return@filter false
                val vOverlap = (minOf(fb.bottom, tb.bottom) - maxOf(fb.top, tb.top)).coerceAtLeast(0)
                val hOverlap = (minOf(fb.right, tb.right) - maxOf(fb.left, tb.left)).coerceAtLeast(0)
                vOverlap > minOf(fb.height, tb.height) * 0.25f &&
                    hOverlap < tb.width * 0.25f
            }

            if (sideIndices.isNotEmpty()) {
                // Place cleanly right after the contiguous paragraph block sitting beside the figure
                var anchorIdx = sideIndices.last()
                while (anchorIdx < out.lastIndex) {
                    val curBox = out[anchorIdx].box
                    val nextBox = out[anchorIdx + 1].box
                    if (FigureDocumentParser.isStandaloneFigureToken(nextBox.text)) break
                    val curText = curBox.text.trim()
                    val endsPara = SENTENCE_STOP_END_REGEX.matches(curText) || curBox.paraBreakAfter
                    val bigGap = (nextBox.top - curBox.bottom) > medianH * 0.9f
                    if (endsPara || bigGap || startsDistinctStructuralBlock(nextBox.text)) break
                    anchorIdx++
                }
                out.add(anchorIdx + 1, fig)
            } else {
                // Standard inline figure (above/below text): keep its exact vertical reading position
                val insertAt = out.indexOfFirst { tb -> tb.box.centerY > fb.centerY }
                if (insertAt >= 0) {
                    out.add(insertAt, fig)
                } else {
                    out.add(fig)
                }
            }
        }
        return out
    }

    private fun markAlignedTableRows(
        rows: List<RowGroup>,
        medianH: Float,
        detectedTables: List<PageImagePreprocessor.TableGridRect>
    ): List<RowGroup> {
        val resultRows = rows.toMutableList()
        val handledIndices = HashSet<Int>()

        // Pass A: Deterministic mapping for physically bordered tables detected from grid lines
        for (table in detectedTables) {
            val cols = table.columnCount
            if (cols < 2) continue
            val inTableIndices = resultRows.indices.filter { idx ->
                val b = resultRows[idx].box
                b.centerY.roundToInt() in table.top..table.bottom &&
                    b.right > table.left &&
                    b.left < table.right &&
                    !FigureDocumentParser.isStandaloneFigureToken(b.text)
            }
            val multiCellHits = inTableIndices.count { resultRows[it].cells.size >= 2 }
            if (inTableIndices.size >= 2 && multiCellHits >= 2) {
                for (idx in inTableIndices) {
                    val rg = resultRows[idx]
                    val buckets = Array(cols) { StringBuilder() }
                    for (cell in rg.cells) {
                        val cx = cell.centerX.roundToInt()
                        var colIdx = (0 until cols).firstOrNull { c ->
                            cx >= table.colBoundaries[c] && cx <= table.colBoundaries[c + 1]
                        }
                        if (colIdx == null) {
                            colIdx = if (cx < table.colBoundaries.first()) 0 else cols - 1
                        }
                        val cleanedCell = BOX_BORDER_EDGE_PIPE_REGEX.replace(cell.text.trim(), "").trim()
                        if (cleanedCell.isNotEmpty()) {
                            if (buckets[colIdx].isNotEmpty()) buckets[colIdx].append(' ')
                            buckets[colIdx].append(cleanedCell)
                        }
                    }
                    val nonBlankCols = buckets.count { it.isNotEmpty() }
                    if (nonBlankCols >= 2 || rg.cells.size >= 2) {
                        val pipeJoined = buckets.joinToString(" | ") { it.toString().trim() }
                        resultRows[idx] = rg.copy(
                            box = rg.box.copy(text = pipeJoined),
                            isTableRow = true
                        )
                        handledIndices.add(idx)
                    }
                }
            }
        }

        // Pass B: Geometry-based N-column alignment (2, 3, 4+ columns) for borderless or unboxed tables
        val tocDotLeaderRegex = Regex("(?:\\.{3,}|…{2,}|·{3,})")
        val hasMultiColGridCue = resultRows.count { row ->
            row.cells.size >= 3 && !tocDotLeaderRegex.containsMatchIn(row.box.text)
        } >= 2
        val candidateIndices = resultRows.indices.filter { idx ->
            if (idx in handledIndices) return@filter false
            val r = resultRows[idx]
            val isRealToc = tocDotLeaderRegex.containsMatchIn(r.box.text) ||
                (!hasMultiColGridCue && r.cells.size == 2 && TOC_LINE_REGEX.matches(r.box.text))
            r.cells.size >= 2 &&
                !isRealToc &&
                !SUB_QUESTION_MCQ_REGEX.matches(r.box.text)
        }
        val hasTableCue = resultRows.any { TABLE_HEADING_CUE_REGEX.matches(it.box.text.trim()) } ||
            candidateIndices.count { resultRows[it].cells.size >= 3 } >= 2
        val minRequiredRows = if (hasTableCue) 2 else 3
        if (candidateIndices.size < minRequiredRows) return resultRows

        // Pick dominant multi-column arity (preferring >= 3 columns when present at least twice)
        val colCountFreq = candidateIndices.groupingBy { resultRows[it].cells.size }.eachCount()
        val targetCols = colCountFreq.entries
            .filter { it.value >= 2 }
            .maxWithOrNull(compareBy<Map.Entry<Int, Int>>({ it.key >= 3 }, { it.value }, { it.key }))
            ?.key
            ?: colCountFreq.maxByOrNull { it.value }?.key
            ?: 2

        val fullArityRows = candidateIndices.filter { resultRows[it].cells.size == targetCols }
        val anchorSourceRows = if (fullArityRows.size >= 2) fullArityRows else candidateIndices

        val colAnchors = (0 until targetCols).mapNotNull { col ->
            val lefts = anchorSourceRows.mapNotNull { idx ->
                resultRows[idx].cells.getOrNull(col)?.left
            }.sorted()
            if (lefts.isEmpty()) null else lefts[lefts.size / 2]
        }
        if (colAnchors.size < 2) return resultRows

        // Ensure column anchors are genuinely separated left-to-right
        for (c in 1 until colAnchors.size) {
            if (colAnchors[c] - colAnchors[c - 1] < medianH * 1.15f) {
                return resultRows
            }
        }

        val alignedIndices = candidateIndices.filter { idx ->
            val rg = resultRows[idx]
            val cells = rg.cells
            when {
                cells.size == colAnchors.size -> {
                    val noRightBleed = (0 until colAnchors.lastIndex).all { c ->
                        cells[c].right <= colAnchors[c + 1] + medianH * 0.95f
                    }
                    val leftsAligned = (1 until colAnchors.size).all { c ->
                        abs(cells[c].left - colAnchors[c]) <= medianH * 4.8f
                    }
                    noRightBleed && leftsAligned
                }
                rg.rawWords.size >= colAnchors.size -> {
                    bucketRawWordsToAnchors(rg.rawWords, colAnchors, medianH) != null
                }
                cells.size in 2 until colAnchors.size -> {
                    val matchedAnchors = cells.map { cell ->
                        colAnchors.indices.minByOrNull { c -> abs(cell.left - colAnchors[c]) } ?: 0
                    }
                    matchedAnchors.distinct().size == cells.size &&
                        cells.indices.all { i ->
                            abs(cells[i].left - colAnchors[matchedAnchors[i]]) <= medianH * 4.2f
                        }
                }
                else -> false
            }
        }.toSet()

        if (alignedIndices.size < minRequiredRows) return resultRows

        val minAlignedIdx = alignedIndices.minOrNull() ?: 0
        val maxAlignedIdx = alignedIndices.maxOrNull() ?: resultRows.lastIndex
        val finalAligned = alignedIndices.toMutableSet()

        // Recover tight-gap header/adjacent rows whose raw boxes cleanly align onto colAnchors
        for (idx in resultRows.indices) {
            if (idx in handledIndices || idx in finalAligned) continue
            if (idx < minAlignedIdx - 2 || idx > maxAlignedIdx + 2) continue
            val rg = resultRows[idx]
            if (rg.rawWords.size < colAnchors.size || TOC_LINE_REGEX.matches(rg.box.text)) continue
            val nearestAligned = alignedIndices.minByOrNull { a -> abs(a - idx) } ?: continue
            val vDist = if (idx < nearestAligned) {
                resultRows[nearestAligned].box.top - rg.box.bottom
            } else {
                rg.box.top - resultRows[nearestAligned].box.bottom
            }
            if (vDist > medianH * 3.5f) continue

            val splitText = bucketRawWordsToAnchors(rg.rawWords, colAnchors, medianH)
            if (splitText != null) {
                resultRows[idx] = rg.copy(
                    box = rg.box.copy(text = splitText),
                    isTableRow = true
                )
                finalAligned.add(idx)
            }
        }

        for (idx in alignedIndices) {
            val rg = resultRows[idx]
            val cells = rg.cells
            val rawSplit = if (rg.rawWords.size >= colAnchors.size && cells.size < colAnchors.size) {
                bucketRawWordsToAnchors(rg.rawWords, colAnchors, medianH)
            } else {
                null
            }
            val normalizedRowText = when {
                rawSplit != null -> rawSplit
                cells.size == colAnchors.size -> cells.joinToString(" | ") {
                    BOX_BORDER_EDGE_PIPE_REGEX.replace(it.text.trim(), "").trim()
                }
                else -> {
                    val buckets = Array(colAnchors.size) { "" }
                    for (cell in cells) {
                        val bestCol = colAnchors.indices.minByOrNull { c -> abs(cell.left - colAnchors[c]) } ?: 0
                        val cleaned = BOX_BORDER_EDGE_PIPE_REGEX.replace(cell.text.trim(), "").trim()
                        buckets[bestCol] = if (buckets[bestCol].isEmpty()) cleaned else "${buckets[bestCol]} $cleaned"
                    }
                    buckets.joinToString(" | ")
                }
            }
            resultRows[idx] = rg.copy(
                box = rg.box.copy(text = normalizedRowText),
                isTableRow = true
            )
        }
        return resultRows
    }

    private fun bucketRawWordsToAnchors(
        rawWords: List<OcrLineBox>,
        colAnchors: List<Int>,
        medianH: Float
    ): String? {
        if (rawWords.size < colAnchors.size) return null
        val bucketHit = IntArray(colAnchors.size)
        val buckets = Array(colAnchors.size) { StringBuilder() }
        for (word in rawWords) {
            val c = colAnchors.indices.lastOrNull { idxC ->
                word.left >= colAnchors[idxC] - medianH * 1.2f
            } ?: 0
            if (c < colAnchors.lastIndex && word.right > colAnchors[c + 1] + medianH * 0.5f) {
                return null
            }
            val cleaned = BOX_BORDER_EDGE_PIPE_REGEX.replace(word.text.trim(), "").trim()
            if (cleaned.isNotEmpty()) {
                if (buckets[c].isNotEmpty()) buckets[c].append(' ')
                buckets[c].append(cleaned)
                bucketHit[c]++
            }
        }
        return if (bucketHit.count { it > 0 } == colAnchors.size) {
            buckets.joinToString(" | ") { it.toString().trim() }
        } else {
            null
        }
    }

    /**
     * Classifies the dominant page layout across 13 professional Bengali & English document types.
     * Prioritizes PROSE_STORY whenever uncertain so stories & prose never get fake bullets or broken lines.
     */
    fun detectPageLayout(rows: List<OcrLineBox>, bodyLeft: Int, bodyRight: Int, medianH: Float): DetectedPageLayout =
        detectPageLayoutInternal(rows.map { RowGroup(it, listOf(it)) }, bodyLeft, bodyRight, medianH)

    private fun detectPageLayoutInternal(
        groups: List<RowGroup>,
        bodyLeft: Int,
        bodyRight: Int,
        medianH: Float
    ): DetectedPageLayout {
        if (groups.size < 3) return DetectedPageLayout.PROSE_STORY
        val bodySpan = (bodyRight - bodyLeft).coerceAtLeast(medianH.roundToInt() * 4)

        var tableHits = 0
        var calloutHits = 0
        var insetBoxHits = 0
        var qaHits = 0
        var mcqHits = 0
        var scienceHits = 0
        var recipeHits = 0
        var syllabusHits = 0
        var mathStepHits = 0
        var grammarHits = 0
        var newsHits = 0
        var billHits = 0
        var timetableHits = 0
        var speakerHits = 0
        var listHits = 0
        var glossaryHits = 0
        var tocHits = 0
        var letterHeaderHits = 0
        var letterClosingHits = 0
        var noticeHits = 0
        var quoteLines = 0
        var quoteAttributionHits = 0
        var shortNonStopPoemLines = 0
        var longFilledLines = 0
        var linesWithSentenceStop = 0
        var shortTerminalStopLines = 0

        for (rg in groups) {
            val row = rg.box
            val t = row.text.trim()
            if (FigureDocumentParser.isStandaloneFigureToken(t)) continue
            if (rg.isTableRow) tableHits++
            if (CALLOUT_BOX_HEADER_REGEX.matches(t)) calloutHits++
            if (RECIPE_HEADER_REGEX.matches(t)) recipeHits++
            if (SYLLABUS_HEADER_REGEX.matches(t)) syllabusHits++
            if (MATH_STEP_LINE_REGEX.matches(t) || EQUATION_STANDALONE_REGEX.matches(t)) mathStepHits++
            if (GRAMMAR_LABEL_REGEX.matches(t)) grammarHits++
            if (NEWS_DATELINE_BYLINE_REGEX.matches(t)) newsHits++
            if (BILL_RECEIPT_HEADER_REGEX.matches(t)) billHits++
            if (TIMETABLE_DAY_REGEX.matches(t)) timetableHits++
            if ((row.left - bodyLeft) > medianH * 0.9f &&
                (bodyRight - row.right) > medianH * 0.9f &&
                row.width < bodySpan * 0.78f &&
                !SENTENCE_STOP_END_REGEX.matches(t)
            ) {
                insetBoxHits++
            }
            if (QA_PREFIX_REGEX.matches(t)) qaHits++
            if (SUB_QUESTION_MCQ_REGEX.matches(t)) mcqHits++
            if (SCIENCE_BLOCK_PREFIX_REGEX.matches(t)) scienceHits++
            if (SPEAKER_COLON_REGEX.matches(t) &&
                !QA_PREFIX_REGEX.matches(t) &&
                !SCIENCE_BLOCK_PREFIX_REGEX.matches(t) &&
                !GRAMMAR_LABEL_REGEX.matches(t) &&
                !KEY_VALUE_FORM_REGEX.matches(t) &&
                !BILL_RECEIPT_HEADER_REGEX.matches(t) &&
                !TIMETABLE_DAY_REGEX.matches(t) &&
                !LETTER_HEADER_REGEX.matches(t) &&
                !NOTE_CALLOUT_REGEX.matches(t) &&
                !CALLOUT_BOX_HEADER_REGEX.matches(t)
            ) {
                speakerHits++
            }
            if ((NUMBERED_LIST_MARKER_REGEX.matches(t) ||
                    ROMAN_LIST_MARKER_REGEX.matches(t) ||
                    SYMBOL_BULLET_MARKER_REGEX.matches(t)) &&
                !YEAR_NUMBER_LINE_START_REGEX.matches(t)
            ) {
                listHits++
            }
            if (GLOSSARY_PAIR_REGEX.matches(t) ||
                (GLOSSARY_COLON_PAIR_REGEX.matches(t) &&
                    !QA_PREFIX_REGEX.matches(t) &&
                    !GRAMMAR_LABEL_REGEX.matches(t) &&
                    !BILL_RECEIPT_HEADER_REGEX.matches(t) &&
                    !LETTER_HEADER_REGEX.matches(t))
            ) {
                glossaryHits++
            }
            if (TOC_LINE_REGEX.matches(t)) tocHits++
            if (LETTER_HEADER_REGEX.matches(t) || DATE_LINE_REGEX.matches(t)) letterHeaderHits++
            if (LETTER_CLOSING_REGEX.matches(t)) letterClosingHits++
            if (NOTICE_BANNER_REGEX.matches(t)) noticeHits++
            if (QUOTED_LINE_REGEX.matches(t)) quoteLines++
            if (QUOTE_ATTRIBUTION_REGEX.matches(t)) quoteAttributionHits++

            val hasStopAnywhere = t.contains('\u0964') || t.contains('.') || t.contains('?') || t.contains('!')
            if (hasStopAnywhere) linesWithSentenceStop++

            val fillRatio = row.width.toFloat() / bodySpan.toFloat()
            if (fillRatio < 0.60f && SENTENCE_STOP_END_REGEX.matches(t)) {
                shortTerminalStopLines++
            }
            if (fillRatio >= 0.80f) {
                longFilledLines++
            } else if (fillRatio in 0.25f..0.72f && !SENTENCE_STOP_END_REGEX.matches(t)) {
                shortNonStopPoemLines++
            }
        }

        val total = groups.size.toFloat()
        val tocRatio = tocHits / total
        val qaRatio = (qaHits + mcqHits) / total
        val speakerRatio = speakerHits / total
        val listRatio = listHits / total
        val glossaryRatio = glossaryHits / total
        val poemRatio = shortNonStopPoemLines / total
        val stopFreeRatio = 1f - (linesWithSentenceStop / total)

        val extendedLayout = ExtendedDocumentPatterns.detectExtendedLayout(
            texts = groups.map { it.box.text },
            longFilledLines = longFilledLines,
            shortNonStopPoemLines = shortNonStopPoemLines,
            linesWithSentenceStop = linesWithSentenceStop
        )

        return when {
            tableHits >= 3 && (tableHits / total) >= 0.45f -> DetectedPageLayout.TABLE_CHART
            tocHits >= 3 && tocRatio >= 0.45f -> DetectedPageLayout.TABLE_OF_CONTENTS
            extendedLayout == DetectedPageLayout.EMAIL_FORMAL -> DetectedPageLayout.EMAIL_FORMAL
            extendedLayout == DetectedPageLayout.FORM_BLANK_FIELDS -> DetectedPageLayout.FORM_BLANK_FIELDS
            extendedLayout == DetectedPageLayout.CV_BIODATA_FORM -> DetectedPageLayout.CV_BIODATA_FORM
            extendedLayout == DetectedPageLayout.CREATIVE_QUESTION_CQ -> DetectedPageLayout.CREATIVE_QUESTION_CQ
            extendedLayout == DetectedPageLayout.LEGAL_CONTRACT_CLAUSE -> DetectedPageLayout.LEGAL_CONTRACT_CLAUSE
            extendedLayout == DetectedPageLayout.BILINGUAL_DICTIONARY -> DetectedPageLayout.BILINGUAL_DICTIONARY
            extendedLayout == DetectedPageLayout.RELIGIOUS_VERSE_HADITH -> DetectedPageLayout.RELIGIOUS_VERSE_HADITH
            extendedLayout == DetectedPageLayout.TIMELINE_EVENTS -> DetectedPageLayout.TIMELINE_EVENTS
            extendedLayout == DetectedPageLayout.BIBLIOGRAPHY_INDEX -> DetectedPageLayout.BIBLIOGRAPHY_INDEX
            extendedLayout == DetectedPageLayout.CHECKLIST_SLIDE -> DetectedPageLayout.CHECKLIST_SLIDE
            extendedLayout == DetectedPageLayout.FLOWCHART_MINDMAP -> DetectedPageLayout.FLOWCHART_MINDMAP
            extendedLayout == DetectedPageLayout.SONG_LYRIC_RHYME -> DetectedPageLayout.SONG_LYRIC_RHYME
            letterHeaderHits >= 2 ||
                (letterHeaderHits >= 1 && letterClosingHits >= 1) ||
                (noticeHits >= 1 && (letterHeaderHits >= 1 || letterClosingHits >= 1)) -> DetectedPageLayout.LETTER_NOTICE
            billHits >= 2 || timetableHits >= 3 -> DetectedPageLayout.TIMETABLE_BILL_RECEIPT
            mcqHits >= 3 || (qaHits >= 1 && mcqHits >= 2) -> DetectedPageLayout.EXAM_MCQ
            mathStepHits >= 2 && (mathStepHits / total) >= 0.28f -> DetectedPageLayout.MATH_STEP_SOLUTION
            qaHits >= 2 && qaRatio >= 0.20f -> DetectedPageLayout.QA_STUDY_NOTES
            recipeHits >= 2 -> DetectedPageLayout.RECIPE_PROCEDURE
            syllabusHits >= 2 -> DetectedPageLayout.SYLLABUS_CURRICULUM
            grammarHits >= 2 -> DetectedPageLayout.GRAMMAR_RULE_EXAMPLE
            scienceHits >= 2 -> DetectedPageLayout.SCIENCE_DEFINITION_FORMULA
            newsHits >= 1 && groups.size >= 4 && longFilledLines >= 1 -> DetectedPageLayout.NEWS_EDITORIAL_REPORT
            calloutHits >= 1 && (insetBoxHits >= 2 || groups.size <= 8) -> DetectedPageLayout.CALLOUT_BOX
            glossaryHits >= 3 && glossaryRatio >= 0.45f && longFilledLines <= 1 -> DetectedPageLayout.GLOSSARY_VOCAB
            speakerHits >= 3 && speakerRatio >= 0.30f -> DetectedPageLayout.DIALOGUE_SCRIPT
            (listHits + mcqHits) >= 3 && listRatio >= 0.35f -> DetectedPageLayout.STRUCTURED_LIST
            quoteLines >= 2 && quoteAttributionHits >= 1 && groups.size <= 12 -> DetectedPageLayout.QUOTE_CITATION
            extendedLayout == DetectedPageLayout.ESSAY_ARTICLE -> DetectedPageLayout.ESSAY_ARTICLE
            groups.size >= 5 && listHits <= 1 && mcqHits <= 1 && (
                (longFilledLines <= 1 && poemRatio >= 0.52f) ||
                    (stopFreeRatio >= 0.80f && shortTerminalStopLines == 0)
                ) -> DetectedPageLayout.POEM_VERSE
            else -> DetectedPageLayout.PROSE_STORY
        }
    }

    /**
     * Formats one column of ordered lines using 85+ offline Bengali & English layout patterns,
     * with zone-aware transitions across mixed prose, tables, lists, and flowcharts.
     */
    fun formatColumnWithPatterns(
        lines: List<OcrLineBox>,
        medianH: Float,
        unwrapParagraphs: Boolean,
        isBengaliMode: Boolean,
        detectedTables: List<PageImagePreprocessor.TableGridRect> = emptyList()
    ): String {
        val dropCapFixed = ExtendedDocumentPatterns.rejoinDropCapFirstLetter(lines, medianH)
        val (withoutMarginNotes, marginSideNotes) = ExtendedDocumentPatterns.partitionMarginSideNotes(dropCapFixed, medianH)
        val (mainBodyLines, footnoteLines) = ExtendedDocumentPatterns.partitionFootnotes(withoutMarginNotes, medianH)
        val repairedLines = repairSequentialEnglishListMarkers(mainBodyLines)
        val groups = buildRowGroups(repairedLines, medianH, isBengaliMode, detectedTables)
        if (groups.isEmpty() && footnoteLines.isEmpty() && marginSideNotes.isEmpty()) return ""
        if (groups.size == 1 && footnoteLines.isEmpty() && marginSideNotes.isEmpty()) {
            return ExtendedDocumentPatterns.balanceQuotesAndBrackets(
                cleanSingleRowText(groups[0].box.text, DetectedPageLayout.PROSE_STORY, hasAuthenticBullets = false, isTableRow = groups[0].isTableRow)
            )
        }

        val sortedLefts = groups.map { it.box.left }.sorted()
        val sortedRights = groups.map { it.box.right }.sorted()
        val bodyLeft = sortedLefts[(sortedLefts.size * 0.15f).toInt().coerceIn(0, sortedLefts.lastIndex)]
        val bodyRight = sortedRights[(sortedRights.size * 0.88f).toInt().coerceIn(0, sortedRights.lastIndex)]
        val bodySpan = (bodyRight - bodyLeft).coerceAtLeast(medianH.roundToInt() * 4)

        val positiveGaps = (1 until groups.size)
            .map { idx -> groups[idx].box.top - groups[idx - 1].box.bottom }
            .filter { it >= 0 }
            .sorted()
        val normalLineGap = if (positiveGaps.isNotEmpty()) {
            positiveGaps[(positiveGaps.size * 0.40f).toInt().coerceIn(0, positiveGaps.lastIndex)].toFloat()
        } else {
            medianH * 0.35f
        }

        val detectedLayout = detectPageLayoutInternal(groups, bodyLeft, bodyRight, medianH)

        // Require at least 2 symbol bullet lines (or explicit list layout) so a single stray OCR dot never triggers list formatting
        val bulletMarkerCount = groups.count { SYMBOL_BULLET_MARKER_REGEX.matches(it.box.text.trim()) }
        val hasAuthenticBullets = bulletMarkerCount >= 2 || detectedLayout == DetectedPageLayout.STRUCTURED_LIST

        // Identify genuine multi-line inset callout boxes (requires >= 2 consecutive both-side inset lines or callout header)
        val rawInsetFlags = BooleanArray(groups.size) { idx ->
            val r = groups[idx].box
            !groups[idx].isTableRow &&
                (r.left - bodyLeft) > medianH * 0.90f &&
                (bodyRight - r.right) > medianH * 0.90f &&
                r.width < bodySpan * 0.78f &&
                (CALLOUT_BOX_HEADER_REGEX.matches(r.text.trim()) ||
                    r.text.trim().startsWith("│") ||
                    r.text.trim().startsWith("║"))
        }
        val inCalloutZone = BooleanArray(groups.size)
        for (idx in groups.indices) {
            if (CALLOUT_BOX_HEADER_REGEX.matches(groups[idx].box.text.trim())) {
                inCalloutZone[idx] = true
            } else if (rawInsetFlags[idx] &&
                ((idx > 0 && rawInsetFlags[idx - 1]) || (idx < groups.lastIndex && rawInsetFlags[idx + 1]))
            ) {
                inCalloutZone[idx] = true
            }
        }

        val out = StringBuilder()
        out.append(cleanSingleRowText(groups[0].box.text, detectedLayout, hasAuthenticBullets, groups[0].isTableRow))

        // Track whether letter/notice header block has transitioned into the main body prose
        var insideLetterBody = false

        for (i in 1 until groups.size) {
            val prevGroup = groups[i - 1]
            val currGroup = groups[i]
            val prev = prevGroup.box
            val curr = currGroup.box
            val prevText = cleanSingleRowText(prev.text, detectedLayout, hasAuthenticBullets, prevGroup.isTableRow)
            val currText = cleanSingleRowText(curr.text, detectedLayout, hasAuthenticBullets, currGroup.isTableRow)

            if (detectedLayout == DetectedPageLayout.LETTER_NOTICE && !insideLetterBody) {
                if (prev.width > bodySpan * 0.72f &&
                    !LETTER_HEADER_REGEX.matches(prevText) &&
                    !DATE_LINE_REGEX.matches(prevText) &&
                    !NOTICE_BANNER_REGEX.matches(prevText)
                ) {
                    insideLetterBody = true
                }
            }

            val vGap = (curr.top - prev.bottom).toFloat()
            val hasExtraVerticalSpace = vGap > maxOf(medianH * 0.56f, normalLineGap * 1.46f)
            val currIsIndented = (curr.left - bodyLeft) > medianH * 0.78f

            val prevIsCentered =
                (prev.left - bodyLeft) > medianH * 1.1f &&
                    (bodyRight - prev.right) > medianH * 1.1f &&
                    prev.width < bodySpan * 0.68f
            val currIsCentered =
                (curr.left - bodyLeft) > medianH * 1.1f &&
                    (bodyRight - curr.right) > medianH * 1.1f &&
                    curr.width < bodySpan * 0.68f

            val prevIsLargeHeading = prev.height > medianH * 1.24f && prev.width < bodySpan * 0.80f
            val currIsLargeHeading = curr.height > medianH * 1.24f && curr.width < bodySpan * 0.80f

            val prevIsHeadingOrMeta =
                prevIsLargeHeading ||
                    CHAPTER_HEADING_REGEX.matches(prevText) ||
                    FOOTER_METADATA_REGEX.matches(prevText) ||
                    PURE_PAGE_NUMBER_REGEX.matches(prevText) ||
                    NOTICE_BANNER_REGEX.matches(prevText) ||
                    SECTION_DIVIDER_REGEX.matches(prevText) ||
                    BOARD_EXAM_TAG_REGEX.matches(prevText) ||
                    (i <= 2 && AUTHOR_BYLINE_REGEX.matches(prevText) && prev.width < bodySpan * 0.65f)
            val currIsHeadingOrMeta =
                currIsLargeHeading ||
                    CHAPTER_HEADING_REGEX.matches(currText) ||
                    FOOTER_METADATA_REGEX.matches(currText) ||
                    PURE_PAGE_NUMBER_REGEX.matches(currText) ||
                    NOTICE_BANNER_REGEX.matches(currText) ||
                    SECTION_DIVIDER_REGEX.matches(currText) ||
                    BOARD_EXAM_TAG_REGEX.matches(currText) ||
                    (i <= 2 && AUTHOR_BYLINE_REGEX.matches(currText) && curr.width < bodySpan * 0.65f) ||
                    NOTE_CALLOUT_REGEX.matches(currText) ||
                    CALLOUT_BOX_HEADER_REGEX.matches(currText)

            val currStartsQA = QA_PREFIX_REGEX.matches(currText)
            val currStartsMcqOrSubQ = SUB_QUESTION_MCQ_REGEX.matches(currText)
            val currStartsScienceBlock = SCIENCE_BLOCK_PREFIX_REGEX.matches(currText)
            val currIsEquation = EQUATION_STANDALONE_REGEX.matches(currText) && curr.width < bodySpan * 0.78f
            val prevIsEquation = EQUATION_STANDALONE_REGEX.matches(prevText) && prev.width < bodySpan * 0.78f
            val currStartsFootnote = FOOTNOTE_LINE_REGEX.matches(currText)
            val currStartsKeyValue = KEY_VALUE_FORM_REGEX.matches(currText)
            val currStartsLetterHeader = LETTER_HEADER_REGEX.matches(currText) || DATE_LINE_REGEX.matches(currText)
            val currStartsLetterClosing = LETTER_CLOSING_REGEX.matches(currText)
            val currIsQuoteAttribution = QUOTE_ATTRIBUTION_REGEX.matches(currText)
            val currStartsSpeaker = SPEAKER_COLON_REGEX.matches(currText) &&
                !currStartsQA &&
                !currStartsScienceBlock &&
                !currStartsKeyValue &&
                !currStartsLetterHeader &&
                !NOTE_CALLOUT_REGEX.matches(currText) &&
                !CALLOUT_BOX_HEADER_REGEX.matches(currText)
            val currIsStageDirection = STAGE_DIRECTION_REGEX.matches(currText)

            val currStartsListItem =
                ((NUMBERED_LIST_MARKER_REGEX.matches(currText) && !YEAR_NUMBER_LINE_START_REGEX.matches(currText)) ||
                    ROMAN_LIST_MARKER_REGEX.matches(currText) ||
                    (hasAuthenticBullets && SYMBOL_BULLET_MARKER_REGEX.matches(currText)))

            val prevStartsListItem =
                ((NUMBERED_LIST_MARKER_REGEX.matches(prevText) && !YEAR_NUMBER_LINE_START_REGEX.matches(prevText)) ||
                    ROMAN_LIST_MARKER_REGEX.matches(prevText) ||
                    (hasAuthenticBullets && SYMBOL_BULLET_MARKER_REGEX.matches(prevText)))
            val currIsFlowArrow = FLOW_ARROW_LINE_REGEX.matches(currText)
            val prevIsFlowArrow = FLOW_ARROW_LINE_REGEX.matches(prevText)
            val currIsMathStep = MATH_STEP_LINE_REGEX.matches(currText)
            val prevIsMathStep = MATH_STEP_LINE_REGEX.matches(prevText)
            val currStartsGrammarLabel = GRAMMAR_LABEL_REGEX.matches(currText)
            val currStartsRecipeHeader = RECIPE_HEADER_REGEX.matches(currText)
            val currStartsSyllabusHeader = SYLLABUS_HEADER_REGEX.matches(currText)
            val currStartsBillOrDay = BILL_RECEIPT_HEADER_REGEX.matches(currText) || TIMETABLE_DAY_REGEX.matches(currText)
            val currIsNewsByline = NEWS_DATELINE_BYLINE_REGEX.matches(currText)
            val prevIsNewsByline = NEWS_DATELINE_BYLINE_REGEX.matches(prevText)

            val endsWithStop = SENTENCE_STOP_END_REGEX.matches(prevText) && !NON_TERMINAL_ABBREV_END_REGEX.matches(prevText)
            val endsWithContinuation = CONTINUATION_END_REGEX.matches(prevText) || NON_TERMINAL_ABBREV_END_REGEX.matches(prevText)
            val prevEndedShort = (bodyRight - prev.right) > medianH * 2.0f
            val prevIsShortStandalone =
                prev.width < bodySpan * 0.52f &&
                    !endsWithContinuation &&
                    !currStartsMcqOrSubQ &&
                    !currStartsListItem

            val currIsQuotedDialogueReply =
                DIALOGUE_OPENING_REGEX.matches(currText) &&
                    (endsWithStop || prevEndedShort || STORY_SPEECH_INTRO_END_REGEX.matches(prevText))

            val tableBoundary = prevGroup.isTableRow != currGroup.isTableRow
            val calloutBoundary = inCalloutZone[i - 1] != inCalloutZone[i]
            val bothTableRows = prevGroup.isTableRow && currGroup.isTableRow
            val figureBoundary = FigureDocumentParser.isStandaloneFigureToken(prevText) ||
                FigureDocumentParser.isStandaloneFigureToken(currText)

            val isParagraphBreak = when {
                figureBoundary -> true
                bothTableRows -> vGap > medianH * 1.8f
                tableBoundary || calloutBoundary -> true
                hasExtraVerticalSpace -> true
                ExtendedDocumentPatterns.isExtendedParagraphBreak(prevText, currText, detectedLayout) -> true
                prevIsHeadingOrMeta || currIsHeadingOrMeta -> true
                prevIsCentered || currIsCentered -> true
                currStartsQA -> true
                currStartsScienceBlock -> true
                currStartsRecipeHeader || currStartsSyllabusHeader -> true
                prevIsNewsByline || currIsNewsByline -> true
                currStartsFootnote -> true
                prevIsEquation || currIsEquation -> true
                !prevStartsListItem && currStartsListItem && endsWithStop -> true
                detectedLayout == DetectedPageLayout.DIALOGUE_SCRIPT && (currStartsSpeaker || currIsStageDirection) -> true
                detectedLayout == DetectedPageLayout.LETTER_NOTICE &&
                    (currStartsLetterHeader || currStartsLetterClosing) -> true
                detectedLayout == DetectedPageLayout.QUOTE_CITATION && currIsQuoteAttribution -> true
                detectedLayout == DetectedPageLayout.PROSE_STORY && currIsIndented -> true
                detectedLayout == DetectedPageLayout.PROSE_STORY && currIsQuotedDialogueReply && currIsIndented -> true
                currIsIndented &&
                    detectedLayout != DetectedPageLayout.POEM_VERSE &&
                    detectedLayout != DetectedPageLayout.SONG_LYRIC_RHYME &&
                    !currStartsListItem &&
                    !currStartsMcqOrSubQ -> true
                prevIsShortStandalone &&
                    detectedLayout != DetectedPageLayout.POEM_VERSE &&
                    detectedLayout != DetectedPageLayout.SONG_LYRIC_RHYME &&
                    detectedLayout != DetectedPageLayout.LETTER_NOTICE &&
                    detectedLayout != DetectedPageLayout.EMAIL_FORMAL &&
                    detectedLayout != DetectedPageLayout.GLOSSARY_VOCAB &&
                    detectedLayout != DetectedPageLayout.BILINGUAL_DICTIONARY &&
                    detectedLayout != DetectedPageLayout.TABLE_OF_CONTENTS &&
                    detectedLayout != DetectedPageLayout.TABLE_CHART &&
                    detectedLayout != DetectedPageLayout.MATH_STEP_SOLUTION &&
                    detectedLayout != DetectedPageLayout.TIMETABLE_BILL_RECEIPT &&
                    detectedLayout != DetectedPageLayout.RECIPE_PROCEDURE &&
                    detectedLayout != DetectedPageLayout.GRAMMAR_RULE_EXAMPLE &&
                    detectedLayout != DetectedPageLayout.FORM_BLANK_FIELDS &&
                    detectedLayout != DetectedPageLayout.CV_BIODATA_FORM &&
                    detectedLayout != DetectedPageLayout.TIMELINE_EVENTS &&
                    detectedLayout != DetectedPageLayout.CHECKLIST_SLIDE &&
                    detectedLayout != DetectedPageLayout.FLOWCHART_MINDMAP -> true
                prevEndedShort && endsWithStop && !endsWithContinuation &&
                    detectedLayout != DetectedPageLayout.EXAM_MCQ &&
                    detectedLayout != DetectedPageLayout.STRUCTURED_LIST &&
                    detectedLayout != DetectedPageLayout.TABLE_CHART &&
                    detectedLayout != DetectedPageLayout.MATH_STEP_SOLUTION &&
                    detectedLayout != DetectedPageLayout.TIMETABLE_BILL_RECEIPT &&
                    detectedLayout != DetectedPageLayout.RECIPE_PROCEDURE &&
                    detectedLayout != DetectedPageLayout.GRAMMAR_RULE_EXAMPLE &&
                    detectedLayout != DetectedPageLayout.CHECKLIST_SLIDE &&
                    detectedLayout != DetectedPageLayout.FORM_BLANK_FIELDS &&
                    detectedLayout != DetectedPageLayout.CV_BIODATA_FORM -> true
                prev.paraBreakAfter && endsWithStop && prevEndedShort -> true
                else -> false
            }

            val keepSingleLineBreak = when {
                bothTableRows -> true
                !unwrapParagraphs -> true
                prevIsFlowArrow || currIsFlowArrow -> true
                prevIsMathStep || currIsMathStep -> true
                currStartsGrammarLabel || currStartsBillOrDay -> true
                ExtendedDocumentPatterns.isExtendedKeepSingleLine(prevText, currText, detectedLayout) -> true
                detectedLayout == DetectedPageLayout.POEM_VERSE -> true
                detectedLayout == DetectedPageLayout.TABLE_OF_CONTENTS -> true
                detectedLayout == DetectedPageLayout.TABLE_CHART -> true
                detectedLayout == DetectedPageLayout.GLOSSARY_VOCAB -> true
                detectedLayout == DetectedPageLayout.MATH_STEP_SOLUTION -> true
                detectedLayout == DetectedPageLayout.TIMETABLE_BILL_RECEIPT -> true
                detectedLayout == DetectedPageLayout.SYLLABUS_CURRICULUM -> true
                detectedLayout == DetectedPageLayout.GRAMMAR_RULE_EXAMPLE -> true
                detectedLayout == DetectedPageLayout.RECIPE_PROCEDURE -> true
                detectedLayout == DetectedPageLayout.LETTER_NOTICE &&
                    (!insideLetterBody || LETTER_CLOSING_REGEX.matches(prevText)) -> true
                currStartsMcqOrSubQ -> true
                currStartsKeyValue -> true
                currStartsListItem &&
                    (endsWithStop || prevEndedShort || prevStartsListItem ||
                        detectedLayout == DetectedPageLayout.STRUCTURED_LIST ||
                        detectedLayout == DetectedPageLayout.QA_STUDY_NOTES ||
                        detectedLayout == DetectedPageLayout.EXAM_MCQ ||
                        detectedLayout == DetectedPageLayout.SCIENCE_DEFINITION_FORMULA) -> true
                else -> false
            }

            if (isParagraphBreak) {
                out.append("\n\n")
                out.append(currText)
            } else if (keepSingleLineBreak) {
                out.append('\n')
                out.append(currText)
            } else {
                // Smart Unwrap: join mid-paragraph wrapped lines naturally and rejoin split English hyphens
                // (even inside Bengali+English mixed textbooks) while preserving Bengali compound hyphens.
                val shouldRejoinEnglishHyphen =
                    MIXED_EN_HYPHEN_END_REGEX.matches(prevText) &&
                        MIXED_EN_LOWER_START_REGEX.matches(currText)
                if (shouldRejoinEnglishHyphen) {
                    out.deleteCharAt(out.length - 1)
                    out.append(currText)
                } else {
                    out.append(' ')
                    out.append(currText)
                }
            }
        }

        if (marginSideNotes.isNotEmpty()) {
            if (out.isNotEmpty()) out.append("\n\n")
            out.append(marginSideNotes.joinToString("\n") { it.text.trim() })
        }
        if (footnoteLines.isNotEmpty()) {
            if (out.isNotEmpty()) out.append("\n\n")
            out.append(footnoteLines.joinToString("\n") { it.text.trim() })
        }

        return ExtendedDocumentPatterns.balanceQuotesAndBrackets(out.toString())
    }

    private fun cleanSingleRowText(
        raw: String,
        detectedLayout: DetectedPageLayout,
        hasAuthenticBullets: Boolean,
        isTableRow: Boolean = false
    ): String {
        var text = raw.trim()
        if (FigureDocumentParser.isStandaloneFigureToken(text)) return text
        if (!isTableRow) {
            text = text.replace(Regex("^[│║]+\\s*|\\s*[│║]+$|^[|]\\s+(?=[\u0980-\u09FFA-Za-z])"), "").trim()
        }
        if (!hasAuthenticBullets &&
            detectedLayout != DetectedPageLayout.STRUCTURED_LIST &&
            detectedLayout != DetectedPageLayout.TABLE_OF_CONTENTS &&
            !isTableRow
        ) {
            text = STRAY_LEADING_SPECK_BULLET_REGEX.replace(text, "")
        }
        if (hasAuthenticBullets &&
            (detectedLayout == DetectedPageLayout.STRUCTURED_LIST || detectedLayout == DetectedPageLayout.QA_STUDY_NOTES) &&
            !isTableRow
        ) {
            text = MISREAD_BULLET_PREFIX_BN_REGEX.replace(text, "• ")
        }
        if (detectedLayout == DetectedPageLayout.TABLE_OF_CONTENTS && TOC_LINE_REGEX.matches(text)) {
            text = TOC_DOT_LEADER_CLEAN_REGEX.replace(text, " — ")
        }
        return text
    }

    /**
     * When a page contains an English sequential (a)-(j) list or rearrange exercise scanned
     * in mixed Bengali+English mode, repairs garbled list prefixes like (৮)/(০)/(৫)/(6)/(8)/0)
     * back to their exact alphabetical (a)-(j) markers using neighboring anchor items.
     */
    private fun repairSequentialEnglishListMarkers(lines: List<OcrLineBox>): List<OcrLineBox> {
        val cleanParenRegex = Regex("^\\(([a-j])\\)\\s+[A-Za-z\"'].*$")
        val garbledParenRegex = Regex("^[\\[(]?([a-j0-9\u09E6-\u09EFoOlI])[)\\]]\\s+([A-Za-z\"'].*)$")
        val anchorCount = lines.count { cleanParenRegex.matches(it.text.trim()) }
        if (anchorCount < 3) return lines

        val expectedMap = mapOf(
            "৮" to "b", "8" to "g", "০" to "c", "0" to "j", "o" to "c", "O" to "c",
            "৫" to "d", "5" to "d", "6" to "e", "৬" to "e", "9" to "g", "৪" to "g", "৭" to "d"
        )
        return lines.mapIndexed { idx, box ->
            val trimmed = box.text.trim()
            if (cleanParenRegex.matches(trimmed)) return@mapIndexed box
            val m = garbledParenRegex.matchEntire(trimmed) ?: return@mapIndexed box
            val rawCode = m.groupValues[1]
            val body = m.groupValues[2]
            val hasOpenParen = trimmed.startsWith("(")
            val prevTrimmed = lines.getOrNull(idx - 1)?.text?.trim().orEmpty()
            val nextTrimmed = lines.getOrNull(idx + 1)?.text?.trim().orEmpty()
            val candidateLetter = when {
                rawCode == "0" && !hasOpenParen -> "j"
                rawCode == "0" && idx >= 2 && prevTrimmed.startsWith("(b)") -> "c"
                rawCode == "8" && idx >= 2 && prevTrimmed.startsWith("(f)") -> "g"
                rawCode == "8" && nextTrimmed.startsWith("(h)") -> "g"
                rawCode in setOf("1", "l", "I") &&
                    (prevTrimmed.startsWith("(h)") || nextTrimmed.startsWith("(j)")) -> "i"
                else -> expectedMap[rawCode]
            } ?: return@mapIndexed box

            // Verify at least one genuine (a)-(j) anchor sits within 2 lines above or below
            val nearAnchor = ((idx - 2).coerceAtLeast(0)..(idx + 2).coerceAtMost(lines.lastIndex))
                .any { n -> n != idx && cleanParenRegex.matches(lines[n].text.trim()) }
            if (!nearAnchor) return@mapIndexed box
            box.copy(text = "($candidateLetter) $body")
        }
    }
}
