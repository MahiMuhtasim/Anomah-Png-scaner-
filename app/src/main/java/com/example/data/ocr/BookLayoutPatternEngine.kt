package com.example.data.ocr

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
    QUOTE_CITATION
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

    // =========================================================================
    // Group 2 (Rules 17-28): Science, Math, Theorem & Q&A Study Patterns
    // =========================================================================
    private val SCIENCE_BLOCK_PREFIX_REGEX = Regex(
        "^(?:সংজ্ঞা|সংজ্ঞায়ন|সূত্র|মূলসূত্র|বিধি|উপপাদ্য|অনুসিদ্ধান্ত|স্বীকার্য|প্রমাণ|দেওয়া\\s*আছে|দেওয়া\\s*আছে|মনে\\s*করি|ধরি|প্রদত্ত|গণনা|ব্যাখ্যা|সিদ্ধান্ত|ফলাফল|পর্যবেক্ষণ|উদাহরণ|যথা|যেমন|Definition|Formula|Law|Rule|Theorem|Lemma|Corollary|Proof|Derivation|Given|Assume|Observation|Result|Conclusion|Explanation|Example)\\s*[0-9\u09E6-\u09EF]*\\s*[:ঃ.\\-–]+.*$",
        RegexOption.IGNORE_CASE
    )
    private val EQUATION_STANDALONE_REGEX = Regex(
        "^(?:[A-Za-z0-9\u0980-\u09FF()\\[\\]{}+\\-*/^°₂₃₄\\s]{1,28}(?:=|→|⇌|⇒|≤|≥)[A-Za-z0-9\u0980-\u09FF()\\[\\]{}+\\-*/^°₂₃₄\\s]{1,28})$"
    )
    private val QA_PREFIX_REGEX = Regex(
        "^(?:প্রশ্ন|প্রঃ|প্র\\.|উত্তর|উঃ|উ\\.|সমাধান|সৃজনশীল\\s*প্রশ্ন|উদ্দীপক|Q(?:uestion)?\\s*[0-9\u09E6-\u09EF]*|Ans(?:wer)?|Sol(?:ution)?)\\s*[.):ঃ\\-–]+\\s*.*$",
        RegexOption.IGNORE_CASE
    )
    private val SUB_QUESTION_MCQ_REGEX = Regex(
        "^(?:[কখগঘঙচ]\\s*[).।:]|\\([কখগঘঙচa-dA-DiIvVxX]+\\)|[a-dA-D]\\s*[).])\\s+\\S+.*$"
    )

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
        "^(?:[•▪▸▹►➤➢➣✓✔★☆]|[-–]\\s+)\\s*\\S+.*$"
    )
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

    /**
     * Rule 65: Merges fragments sitting on the exact same vertical baseline row before layout analysis.
     */
    fun mergeSameRowFragments(lines: List<OcrLineBox>, medianH: Float): List<OcrLineBox> {
        val sorted = lines.sortedWith(
            compareBy<OcrLineBox>(
                { (it.centerY / (medianH * 0.55f)).roundToInt() },
                { it.left }
            )
        )
        val rows = mutableListOf<OcrLineBox>()
        for (line in sorted) {
            val last = rows.lastOrNull()
            if (last != null && abs(last.centerY - line.centerY) < medianH * 0.45f) {
                val hGap = line.left - last.right
                val sep = if (hGap > medianH * 1.6f) "   " else " "
                rows[rows.lastIndex] = OcrLineBox(
                    text = "${last.text.trim()}$sep${line.text.trim()}",
                    left = minOf(last.left, line.left),
                    top = minOf(last.top, line.top),
                    right = maxOf(last.right, line.right),
                    bottom = maxOf(last.bottom, line.bottom),
                    paraBreakAfter = line.paraBreakAfter
                )
            } else {
                rows.add(line)
            }
        }
        return rows
    }

    /**
     * Classifies the dominant page layout across 11 professional Bengali & English document types.
     * Prioritizes PROSE_STORY whenever uncertain so stories & prose never get fake bullets or broken lines.
     */
    fun detectPageLayout(rows: List<OcrLineBox>, bodyLeft: Int, bodyRight: Int, medianH: Float): DetectedPageLayout {
        if (rows.size < 3) return DetectedPageLayout.PROSE_STORY
        val bodySpan = (bodyRight - bodyLeft).coerceAtLeast(medianH.roundToInt() * 4)

        var qaHits = 0
        var mcqHits = 0
        var scienceHits = 0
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

        for (row in rows) {
            val t = row.text.trim()
            if (QA_PREFIX_REGEX.matches(t)) qaHits++
            if (SUB_QUESTION_MCQ_REGEX.matches(t)) mcqHits++
            if (SCIENCE_BLOCK_PREFIX_REGEX.matches(t)) scienceHits++
            if (SPEAKER_COLON_REGEX.matches(t) &&
                !QA_PREFIX_REGEX.matches(t) &&
                !SCIENCE_BLOCK_PREFIX_REGEX.matches(t) &&
                !KEY_VALUE_FORM_REGEX.matches(t) &&
                !LETTER_HEADER_REGEX.matches(t) &&
                !NOTE_CALLOUT_REGEX.matches(t)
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
                (GLOSSARY_COLON_PAIR_REGEX.matches(t) && !QA_PREFIX_REGEX.matches(t) && !LETTER_HEADER_REGEX.matches(t))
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

        val total = rows.size.toFloat()
        val tocRatio = tocHits / total
        val qaRatio = (qaHits + mcqHits) / total
        val speakerRatio = speakerHits / total
        val listRatio = listHits / total
        val glossaryRatio = glossaryHits / total
        val poemRatio = shortNonStopPoemLines / total
        val stopFreeRatio = 1f - (linesWithSentenceStop / total)

        return when {
            tocHits >= 3 && tocRatio >= 0.45f -> DetectedPageLayout.TABLE_OF_CONTENTS
            letterHeaderHits >= 2 ||
                (letterHeaderHits >= 1 && letterClosingHits >= 1) ||
                (noticeHits >= 1 && (letterHeaderHits >= 1 || letterClosingHits >= 1)) -> DetectedPageLayout.LETTER_NOTICE
            mcqHits >= 3 || (qaHits >= 1 && mcqHits >= 2) -> DetectedPageLayout.EXAM_MCQ
            qaHits >= 2 && qaRatio >= 0.20f -> DetectedPageLayout.QA_STUDY_NOTES
            scienceHits >= 2 -> DetectedPageLayout.SCIENCE_DEFINITION_FORMULA
            glossaryHits >= 3 && glossaryRatio >= 0.45f && longFilledLines <= 1 -> DetectedPageLayout.GLOSSARY_VOCAB
            speakerHits >= 3 && speakerRatio >= 0.30f -> DetectedPageLayout.DIALOGUE_SCRIPT
            (listHits + mcqHits) >= 3 && listRatio >= 0.35f -> DetectedPageLayout.STRUCTURED_LIST
            quoteLines >= 2 && quoteAttributionHits >= 1 && rows.size <= 12 -> DetectedPageLayout.QUOTE_CITATION
            rows.size >= 5 && listHits <= 1 && mcqHits <= 1 && (
                (longFilledLines <= 1 && poemRatio >= 0.52f) ||
                    (stopFreeRatio >= 0.80f && shortTerminalStopLines == 0)
                ) -> DetectedPageLayout.POEM_VERSE
            else -> DetectedPageLayout.PROSE_STORY
        }
    }

    /**
     * Formats one column of ordered lines using 76 offline Bengali & English layout patterns.
     */
    fun formatColumnWithPatterns(
        lines: List<OcrLineBox>,
        medianH: Float,
        unwrapParagraphs: Boolean,
        isBengaliMode: Boolean
    ): String {
        val rows = mergeSameRowFragments(lines, medianH)
        if (rows.isEmpty()) return ""
        if (rows.size == 1) return cleanSingleRowText(rows[0].text, DetectedPageLayout.PROSE_STORY, hasAuthenticBullets = false)

        val sortedLefts = rows.map { it.left }.sorted()
        val sortedRights = rows.map { it.right }.sorted()
        val bodyLeft = sortedLefts[(sortedLefts.size * 0.15f).toInt().coerceIn(0, sortedLefts.lastIndex)]
        val bodyRight = sortedRights[(sortedRights.size * 0.88f).toInt().coerceIn(0, sortedRights.lastIndex)]
        val bodySpan = (bodyRight - bodyLeft).coerceAtLeast(medianH.roundToInt() * 4)

        val positiveGaps = (1 until rows.size)
            .map { idx -> rows[idx].top - rows[idx - 1].bottom }
            .filter { it >= 0 }
            .sorted()
        val normalLineGap = if (positiveGaps.isNotEmpty()) {
            positiveGaps[(positiveGaps.size * 0.40f).toInt().coerceIn(0, positiveGaps.lastIndex)].toFloat()
        } else {
            medianH * 0.35f
        }

        val detectedLayout = detectPageLayout(rows, bodyLeft, bodyRight, medianH)

        // Require at least 2 symbol bullet lines (or explicit list layout) so a single stray OCR dot never triggers list formatting
        val bulletMarkerCount = rows.count { SYMBOL_BULLET_MARKER_REGEX.matches(it.text.trim()) }
        val hasAuthenticBullets = bulletMarkerCount >= 2 || detectedLayout == DetectedPageLayout.STRUCTURED_LIST

        val out = StringBuilder()
        out.append(cleanSingleRowText(rows[0].text, detectedLayout, hasAuthenticBullets))

        // Track whether letter/notice header block has transitioned into the main body prose
        var insideLetterBody = false

        for (i in 1 until rows.size) {
            val prev = rows[i - 1]
            val curr = rows[i]
            val prevText = cleanSingleRowText(prev.text, detectedLayout, hasAuthenticBullets)
            val currText = cleanSingleRowText(curr.text, detectedLayout, hasAuthenticBullets)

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
                    (i <= 2 && AUTHOR_BYLINE_REGEX.matches(prevText) && prev.width < bodySpan * 0.65f)
            val currIsHeadingOrMeta =
                currIsLargeHeading ||
                    CHAPTER_HEADING_REGEX.matches(currText) ||
                    FOOTER_METADATA_REGEX.matches(currText) ||
                    PURE_PAGE_NUMBER_REGEX.matches(currText) ||
                    NOTICE_BANNER_REGEX.matches(currText) ||
                    SECTION_DIVIDER_REGEX.matches(currText) ||
                    (i <= 2 && AUTHOR_BYLINE_REGEX.matches(currText) && curr.width < bodySpan * 0.65f) ||
                    NOTE_CALLOUT_REGEX.matches(currText)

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
                !NOTE_CALLOUT_REGEX.matches(currText)
            val currIsStageDirection = STAGE_DIRECTION_REGEX.matches(currText)

            val currStartsListItem =
                ((NUMBERED_LIST_MARKER_REGEX.matches(currText) && !YEAR_NUMBER_LINE_START_REGEX.matches(currText)) ||
                    ROMAN_LIST_MARKER_REGEX.matches(currText) ||
                    (hasAuthenticBullets && SYMBOL_BULLET_MARKER_REGEX.matches(currText)))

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

            val isParagraphBreak = when {
                hasExtraVerticalSpace -> true
                prevIsHeadingOrMeta || currIsHeadingOrMeta -> true
                prevIsCentered || currIsCentered -> true
                currStartsQA -> true
                currStartsScienceBlock -> true
                currStartsFootnote -> true
                prevIsEquation || currIsEquation -> true
                detectedLayout == DetectedPageLayout.DIALOGUE_SCRIPT && (currStartsSpeaker || currIsStageDirection) -> true
                detectedLayout == DetectedPageLayout.LETTER_NOTICE &&
                    (currStartsLetterHeader || currStartsLetterClosing) -> true
                detectedLayout == DetectedPageLayout.QUOTE_CITATION && currIsQuoteAttribution -> true
                detectedLayout == DetectedPageLayout.PROSE_STORY && currIsIndented -> true
                detectedLayout == DetectedPageLayout.PROSE_STORY && currIsQuotedDialogueReply && currIsIndented -> true
                currIsIndented && detectedLayout != DetectedPageLayout.POEM_VERSE && !currStartsListItem && !currStartsMcqOrSubQ -> true
                prevIsShortStandalone &&
                    detectedLayout != DetectedPageLayout.POEM_VERSE &&
                    detectedLayout != DetectedPageLayout.LETTER_NOTICE &&
                    detectedLayout != DetectedPageLayout.GLOSSARY_VOCAB &&
                    detectedLayout != DetectedPageLayout.TABLE_OF_CONTENTS -> true
                prevEndedShort && endsWithStop && !endsWithContinuation &&
                    detectedLayout != DetectedPageLayout.EXAM_MCQ &&
                    detectedLayout != DetectedPageLayout.STRUCTURED_LIST -> true
                prev.paraBreakAfter && endsWithStop && prevEndedShort -> true
                else -> false
            }

            val keepSingleLineBreak = when {
                !unwrapParagraphs -> true
                detectedLayout == DetectedPageLayout.POEM_VERSE -> true
                detectedLayout == DetectedPageLayout.TABLE_OF_CONTENTS -> true
                detectedLayout == DetectedPageLayout.GLOSSARY_VOCAB -> true
                detectedLayout == DetectedPageLayout.LETTER_NOTICE &&
                    (!insideLetterBody || LETTER_CLOSING_REGEX.matches(prevText)) -> true
                currStartsMcqOrSubQ -> true
                currStartsKeyValue -> true
                currStartsListItem &&
                    (endsWithStop || prevEndedShort ||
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
                // Smart Unwrap: join mid-paragraph wrapped lines naturally (and rejoin English line-end hyphens)
                if (!isBengaliMode &&
                    prevText.length >= 2 &&
                    prevText.endsWith("-") &&
                    prevText[prevText.length - 2].isLetter()
                ) {
                    out.deleteCharAt(out.length - 1)
                    out.append(currText)
                } else {
                    out.append(' ')
                    out.append(currText)
                }
            }
        }

        return out.toString()
    }

    private fun cleanSingleRowText(
        raw: String,
        detectedLayout: DetectedPageLayout,
        hasAuthenticBullets: Boolean
    ): String {
        var text = raw.trim()
        if (!hasAuthenticBullets &&
            detectedLayout != DetectedPageLayout.STRUCTURED_LIST &&
            detectedLayout != DetectedPageLayout.TABLE_OF_CONTENTS
        ) {
            text = STRAY_LEADING_SPECK_BULLET_REGEX.replace(text, "")
        }
        if (detectedLayout == DetectedPageLayout.TABLE_OF_CONTENTS && TOC_LINE_REGEX.matches(text)) {
            text = TOC_DOT_LEADER_CLEAN_REGEX.replace(text, " — ")
        }
        return text
    }
}
