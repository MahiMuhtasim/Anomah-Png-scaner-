package com.example.data.ocr

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Detected document structure inferred automatically from bounding-box geometry
 * and 35+ Bengali & English print layout patterns.
 */
enum class DetectedPageLayout {
    PROSE_STORY,
    POEM_VERSE,
    QA_STUDY_NOTES,
    DIALOGUE_SCRIPT,
    STRUCTURED_LIST
}

/**
 * Offline rule-based Bengali & English book/document layout pattern engine.
 *
 * Designed with strict anti-hallucination safeguards:
 * - NEVER fabricates bullet points or checkmarks onto normal prose or stories.
 * - Auto-detects page style (Story/Prose, Poem/Verse, Q&A Notes, Dialogue, Printed Lists)
 *   and also handles mixed pages (e.g. story text followed by numbered exercises at the bottom).
 */
object BookLayoutPatternEngine {

    // --- Title, Chapter & Metadata Patterns ---
    private val CHAPTER_HEADING_REGEX = Regex(
        "^(?:অধ্যায়|পরিচ্ছেদ|পাঠ|একক|অনুশীলনী|শব্দার্থ|সারমর্ম|মূলভাব|Chapter|Unit|Lesson|Section|Part|Exercise)\\s*[-–:.০-৯0-9]*.*$",
        RegexOption.IGNORE_CASE
    )
    private val FOOTER_METADATA_REGEX = Regex(
        "^(?:ফর্মানং|পৃষ্ঠা|চারুপাঠ|সাহিত্য|পাঠ্যবই|Page\\s*\\d+|Class\\s*\\d+).*$",
        RegexOption.IGNORE_CASE
    )
    private val PURE_PAGE_NUMBER_REGEX = Regex("^[\\[(]?[0-9\u09E6-\u09EF]{1,4}[\\])]?$")
    private val AUTHOR_BYLINE_REGEX = Regex(
        "^(?:[—–-]\\s*|লেখক\\s*[:ঃ]|কবি\\s*[:ঃ]|সংকলক\\s*[:ঃ]|By\\s+|মুহম্মদ\\s+|রবীন্দ্রনাথ\\s+|কাজী\\s+|ড\\.\\s+|অধ্যাপক\\s+).+$",
        RegexOption.IGNORE_CASE
    )
    private val NOTE_CALLOUT_REGEX = Regex(
        "^(?:বি\\.দ্র\\.|বিশেষ\\s*দ্রষ্টব্য|নোট|সংকেত|লক্ষণীয়|Note|Tip|Moral)\\s*[:ঃ-].+$",
        RegexOption.IGNORE_CASE
    )

    // --- Q&A & Study Guide Patterns ---
    private val QA_PREFIX_REGEX = Regex(
        "^(?:প্রশ্ন|প্রঃ|প্র\\.|উত্তর|উঃ|উ\\.|সমাধান|সৃজনশীল\\s*প্রশ্ন|Q(?:uestion)?\\s*[0-9০-৯]*|Ans(?:wer)?|Sol(?:ution)?)\\s*[.):ঃ\\-–]+\\s*.*$",
        RegexOption.IGNORE_CASE
    )
    private val SUB_QUESTION_REGEX = Regex(
        "^(?:[কখগঘঙচ]\\s*[).।:]|\\([কখগঘa-zA-Z0-9ivxIVX]+\\)|[a-dA-D]\\s*[).])\\s+\\S+.*$"
    )

    // --- Authentic Printed List Markers (Only matched if genuinely printed at line start) ---
    private val NUMBERED_LIST_MARKER_REGEX = Regex(
        "^(?:(?:[0-9\u09E6-\u09EF]{1,2})[.)]|\\([0-9\u09E6-\u09EF]{1,2}\\))\\s+\\S+.*$"
    )
    private val SYMBOL_BULLET_MARKER_REGEX = Regex(
        "^(?:[•▪▸▹►➤➢➣✓✔★☆]|[-–]\\s+)\\s*\\S+.*$"
    )

    // --- Dialogue & Story Speech Patterns ---
    private val SPEAKER_COLON_REGEX = Regex(
        "^[\\u0980-\\u09FFA-Za-z.\\s]{2,22}\\s*[:ঃ]\\s+\\S+.*$"
    )
    private val DIALOGUE_OPENING_REGEX = Regex(
        "^(?:[\"“‘'—–]|তখন\\s+সে|সে\\s+বলিল|তিনি\\s+বলিলেন|তাহারা\\s+বলিল).*$"
    )
    private val STORY_SPEECH_INTRO_END_REGEX = Regex(
        ".*(?:বলিলেন|বলিল|কহিলেন|কহিল|জিজ্ঞাসা\\s+করিলেন|জিজ্ঞাসা\\s+করিল|উত্তর\\s+দিল|said|asked|replied)\\s*[,:-]?$"
    )

    // --- Continuation & Sentence Boundary Patterns ---
    private val SENTENCE_STOP_END_REGEX = Regex(".*[\u0964?!.:”'\")\\]]$")
    private val CONTINUATION_END_REGEX = Regex(
        ".*(?:,|;|\\bএবং|\\bও|\\bকিন্তু|\\bতবে|\\bযদি|\\bকারণ|\\bযে|\\band|\\bor|\\bbut|\\bthe|\\bof|\\bto|\\bin|\\bfor|\\bwith)$",
        RegexOption.IGNORE_CASE
    )
    private val STRAY_LEADING_SPECK_BULLET_REGEX = Regex("^[•·.,'\"`]+\\s+(?=[\u0980-\u09FFA-Za-z0-9])")
    private val YEAR_NUMBER_LINE_START_REGEX = Regex("^(?:19|20|১৯|২০)[0-9\u09E6-\u09EF]{2}\\s+.*$")

    /**
     * Merges fragments sitting on the exact same vertical baseline row before paragraph analysis.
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
     * Automatically detects the dominant page layout across Bengali & English book/document types.
     * Prioritizes PROSE_STORY when uncertain so stories & paragraphs are never misclassified as lists/poems.
     */
    fun detectPageLayout(rows: List<OcrLineBox>, bodyLeft: Int, bodyRight: Int, medianH: Float): DetectedPageLayout {
        if (rows.size < 3) return DetectedPageLayout.PROSE_STORY
        val bodySpan = (bodyRight - bodyLeft).coerceAtLeast(medianH.roundToInt() * 4)

        var qaHits = 0
        var speakerHits = 0
        var listHits = 0
        var shortNonStopPoemLines = 0
        var longFilledLines = 0
        var linesWithSentenceStop = 0
        var shortTerminalStopLines = 0

        for (row in rows) {
            val t = row.text.trim()
            if (QA_PREFIX_REGEX.matches(t) || SUB_QUESTION_REGEX.matches(t)) {
                qaHits++
            }
            if (SPEAKER_COLON_REGEX.matches(t) && !QA_PREFIX_REGEX.matches(t)) {
                speakerHits++
            }
            if ((NUMBERED_LIST_MARKER_REGEX.matches(t) || SYMBOL_BULLET_MARKER_REGEX.matches(t)) &&
                !YEAR_NUMBER_LINE_START_REGEX.matches(t)
            ) {
                listHits++
            }
            val hasStopAnywhere = t.contains('\u0964') || t.contains('.') || t.contains('?') || t.contains('!')
            if (hasStopAnywhere) {
                linesWithSentenceStop++
            }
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

        val qaRatio = qaHits.toFloat() / rows.size
        val speakerRatio = speakerHits.toFloat() / rows.size
        val listRatio = listHits.toFloat() / rows.size
        val poemRatio = shortNonStopPoemLines.toFloat() / rows.size
        val stopFreeRatio = 1f - (linesWithSentenceStop.toFloat() / rows.size)

        return when {
            qaHits >= 2 && qaRatio >= 0.22f -> DetectedPageLayout.QA_STUDY_NOTES
            speakerHits >= 3 && speakerRatio >= 0.30f -> DetectedPageLayout.DIALOGUE_SCRIPT
            listHits >= 3 && listRatio >= 0.35f -> DetectedPageLayout.STRUCTURED_LIST
            rows.size >= 5 && listHits <= 1 && (
                (longFilledLines <= 1 && poemRatio >= 0.52f) ||
                    (stopFreeRatio >= 0.80f && shortTerminalStopLines == 0)
                ) -> DetectedPageLayout.POEM_VERSE
            else -> DetectedPageLayout.PROSE_STORY
        }
    }

    /**
     * Formats one column of ordered lines using auto-detected Bengali & English layout patterns.
     */
    fun formatColumnWithPatterns(
        lines: List<OcrLineBox>,
        medianH: Float,
        unwrapParagraphs: Boolean,
        isBengaliMode: Boolean
    ): String {
        val rows = mergeSameRowFragments(lines, medianH)
        if (rows.isEmpty()) return ""
        if (rows.size == 1) return rows[0].text.trim()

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

        // Require at least 2 symbol bullet lines (or explicit list layout) so a single OCR dot/bullet speck never counts as a bullet list
        val bulletMarkerCount = rows.count { SYMBOL_BULLET_MARKER_REGEX.matches(it.text.trim()) }
        val hasAuthenticBullets = bulletMarkerCount >= 2 || detectedLayout == DetectedPageLayout.STRUCTURED_LIST

        fun cleanRowText(raw: String): String {
            val trimmed = raw.trim()
            return if (!hasAuthenticBullets && detectedLayout == DetectedPageLayout.PROSE_STORY) {
                STRAY_LEADING_SPECK_BULLET_REGEX.replace(trimmed, "")
            } else {
                trimmed
            }
        }

        val out = StringBuilder()
        out.append(cleanRowText(rows[0].text))

        for (i in 1 until rows.size) {
            val prev = rows[i - 1]
            val curr = rows[i]
            val prevText = cleanRowText(prev.text)
            val currText = cleanRowText(curr.text)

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

            val prevIsHeadingOrMeta =
                CHAPTER_HEADING_REGEX.matches(prevText) ||
                    FOOTER_METADATA_REGEX.matches(prevText) ||
                    PURE_PAGE_NUMBER_REGEX.matches(prevText) ||
                    (i <= 2 && AUTHOR_BYLINE_REGEX.matches(prevText) && prev.width < bodySpan * 0.65f)
            val currIsHeadingOrMeta =
                CHAPTER_HEADING_REGEX.matches(currText) ||
                    FOOTER_METADATA_REGEX.matches(currText) ||
                    PURE_PAGE_NUMBER_REGEX.matches(currText) ||
                    (i <= 2 && AUTHOR_BYLINE_REGEX.matches(currText) && curr.width < bodySpan * 0.65f) ||
                    NOTE_CALLOUT_REGEX.matches(currText)

            val currStartsQA = QA_PREFIX_REGEX.matches(currText) || SUB_QUESTION_REGEX.matches(currText)
            val currStartsSpeaker = SPEAKER_COLON_REGEX.matches(currText) && !QA_PREFIX_REGEX.matches(currText)
            val currStartsListItem =
                ((NUMBERED_LIST_MARKER_REGEX.matches(currText) && !YEAR_NUMBER_LINE_START_REGEX.matches(currText)) ||
                    (hasAuthenticBullets && SYMBOL_BULLET_MARKER_REGEX.matches(currText)))

            val endsWithStop = SENTENCE_STOP_END_REGEX.matches(prevText)
            val endsWithContinuation = CONTINUATION_END_REGEX.matches(prevText)
            val prevEndedShort = (bodyRight - prev.right) > medianH * 2.0f
            val prevIsShortStandalone =
                prev.width < bodySpan * 0.52f && !endsWithContinuation

            val currIsQuotedDialogueReply =
                DIALOGUE_OPENING_REGEX.matches(currText) &&
                    (endsWithStop || prevEndedShort || STORY_SPEECH_INTRO_END_REGEX.matches(prevText))

            val isParagraphBreak =
                hasExtraVerticalSpace ||
                    currIsIndented ||
                    prevIsCentered ||
                    currIsCentered ||
                    prevIsHeadingOrMeta ||
                    currIsHeadingOrMeta ||
                    currStartsQA ||
                    (detectedLayout == DetectedPageLayout.DIALOGUE_SCRIPT && currStartsSpeaker) ||
                    (detectedLayout == DetectedPageLayout.PROSE_STORY && currIsQuotedDialogueReply && currIsIndented) ||
                    (prevIsShortStandalone && detectedLayout != DetectedPageLayout.POEM_VERSE) ||
                    (prevEndedShort && endsWithStop && !endsWithContinuation) ||
                    (prev.paraBreakAfter && endsWithStop && prevEndedShort)

            if (isParagraphBreak) {
                out.append("\n\n")
                out.append(currText)
            } else if (!unwrapParagraphs || detectedLayout == DetectedPageLayout.POEM_VERSE) {
                // Keep authentic line breaks in Poem mode or manual Book Lines mode
                out.append('\n')
                out.append(currText)
            } else if (currStartsListItem && (endsWithStop || prevEndedShort || detectedLayout == DetectedPageLayout.STRUCTURED_LIST || detectedLayout == DetectedPageLayout.QA_STUDY_NOTES)) {
                // Printed numbered/bulleted items stay cleanly on their own lines without ever inventing fake bullets
                out.append('\n')
                out.append(currText)
            } else {
                // Smart Unwrap: join mid-paragraph wrapped lines naturally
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
}
