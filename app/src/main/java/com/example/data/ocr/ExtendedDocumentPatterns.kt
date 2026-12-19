package com.example.data.ocr

import com.example.data.local.FigureDocumentParser
import kotlin.math.abs

/**
 * Extended offline Bengali & English document patterns, zone-aware formatting helpers,
 * and conservative paragraph/proofreading rules (Phase 3).
 *
 * Strictly zero-hallucination: never invents content or modifies prose meaning.
 */
object ExtendedDocumentPatterns {

    // 1. Essay / Article sections
    val ESSAY_SECTION_REGEX = Regex(
        "^(?:ভূমিকা|সূচনা|মূল\\s*বক্তব্য|মূল\\s*আলোচনা|কারণ|কারণসমূহ|প্রতিকার|সমাধানের\\s*উপায়|সমাধানের\\s*উপায়|উপকারিতা|অপকারিতা|প্রভাব|বৈশিষ্ট্য|গুরুত্ব|তাৎপর্য|প্রকারভেদ|ইতিহাস|পটভূমি|উপসংহার|পরিশেষে|মন্তব্য|Introduction|Background|Causes|Effects|Advantages|Disadvantages|Features|Importance|Types|Conclusion)\\s*[:ঃ.\\-–]?\\s*$",
        RegexOption.IGNORE_CASE
    )
    val ESSAY_INLINE_HEADER_REGEX = Regex(
        "^(?:ভূমিকা|মূল\\s*বক্তব্য|কারণ|প্রতিকার|উপকারিতা|অপকারিতা|উপসংহার|Introduction|Conclusion)\\s*[:ঃ]\\s+\\S+.*$",
        RegexOption.IGNORE_CASE
    )

    // 2. Song Lyrics / Rhymes / Stanzas
    val SONG_STANZA_LABEL_REGEX = Regex(
        "^(?:ধুয়া|ধুয়া|কোরাস|মুখড়া|মুখড়া|অন্তরা|সঞ্চারী|আভোগ|স্থায়ী|স্থায়ী|তান|পল্লব|কথা\\s*[:ঃ]|সুর\\s*[:ঃ]|শিল্পী\\s*[:ঃ]|গীতিকার\\s*[:ঃ]|সুরকার\\s*[:ঃ]|Chorus|Verse\\s*[0-9]*|Refrain|Bridge|Intro|Outro|Pre-Chorus|Stanza\\s*[0-9]*)\\s*[:ঃ.\\-–]?.*$",
        RegexOption.IGNORE_CASE
    )

    // 3. Religious Verse / Ayat / Hadith / Shloka + Translation
    val RELIGIOUS_VERSE_REGEX = Regex(
        "^(?:সূরা|সুরা|আয়াত|আয়াত|হাদিস|হাদীস|শ্লোক|মন্ত্র|স্তোত্র|বাইবেল|গীতা|কুরআন|অর্থ|তাৎপর্য|অনুবাদ|ভাবার্থ|ব্যাখ্যা\\s*[:ঃ]|সহীহ\\s*(?:বুখারী|মুসলিম)|তিরমিযী|আবু\\s*দাউদ|Surah|Ayah|Ayat|Hadith|Shloka|Meaning|Translation|Tafsir)\\s*[0-9\u09E6-\u09EF:\\-]*\\s*[:ঃ.\\-–]?.*$",
        RegexOption.IGNORE_CASE
    )
    val RELIGIOUS_MEANING_PREFIX_REGEX = Regex(
        "^(?:অর্থ|অনুবাদ|তাৎপর্য|ভাবার্থ|Meaning|Translation)\\s*[:ঃ\\-–]+\\s*\\S+.*$",
        RegexOption.IGNORE_CASE
    )

    // 4. English Email / Formal Letter headers & closings
    val EMAIL_HEADER_REGEX = Regex(
        "^(?:From|To|Cc|Bcc|Subject|Date|Sent|Reply-To|Attachment[s]?)\\s*:\\s*\\S+.*$",
        RegexOption.IGNORE_CASE
    )
    val EMAIL_SALUTATION_OR_CLOSING_REGEX = Regex(
        "^(?:Dear\\s+[^,]+,|Hi\\s+[A-Z][^,]*,|Hello\\s+[A-Z][^,]*,|Best\\s+regards,?|Kind\\s+regards,?|Warm\\s+regards,?|Sincerely,?|Yours\\s+(?:truly|sincerely|faithfully),?|With\\s+regards,?|Thanks\\s+and\\s+regards,?|Cheers,?)$",
        RegexOption.IGNORE_CASE
    )

    // 5. CV / Biodata & Form fields
    val CV_BIODATA_HEADER_REGEX = Regex(
        "^(?:জীবনবৃত্তান্ত|বায়োডাটা|বায়োডাটা|জন্ম\\s*তারিখ|জন্মতারিখ|জাতীয়তা|জাতীয়তা|ধর্ম|বৈবাহিক\\s*অবস্থা|রক্তের\\s*গ্রুপ|স্থায়ী\\s*ঠিকানা|স্থায়ী\\s*ঠিকানা|বর্তমান\\s*ঠিকানা|ঠিকানা|শিক্ষাগত\\s*যোগ্যতা|কর্ম\\s*অভিজ্ঞতা|অভিজ্ঞতা|দক্ষতা|ভাষাগত\\s*দক্ষতা|মোবাইল(?:\\s*নং)?|ফোন|ইমেইল|ই-মেইল|স্বাক্ষর|সাক্ষর|পেশা|Curriculum\\s+Vitae|Resume|Bio-?data|Date\\s+of\\s+Birth|DOB|Nationality|Religion|Marital\\s+Status|Blood\\s+Group|Present\\s+Address|Permanent\\s+Address|Address|Education|Qualifications|Experience|Skills|Languages|Mobile|Phone|Email|Signature|Career\\s+Objective)\\s*[:ঃ\\-–]?.*$",
        RegexOption.IGNORE_CASE
    )

    // 6. Admission / Application Form blank fill-in lines (preserves underscores/dots)
    val FORM_BLANK_FIELD_REGEX = Regex(
        "^[^\\n]{2,42}[:ঃ]\\s*(?:_{2,}|\\.{4,}|-{3,}|\\s*\\(\\s*\\)).*$"
    )
    val PURE_BLANK_UNDERSCORE_LINE_REGEX = Regex("^(?:[^\\n]{1,36}\\s+)?_{3,}.*$")

    // 7. Historical Timeline events ("১৯৫২ — ভাষা আন্দোলন", "1971 - Liberation War")
    val TIMELINE_EVENT_REGEX = Regex(
        "^(?:খ্রি\\.?\\s*পূ\\.?\\s*)?(?:[0-9\u09E6-\u09EF]{3,4})(?:\\s*[-–—]\\s*[0-9\u09E6-\u09EF]{2,4})?\\s*(?:সাল|খ্রি\\.?|খ্রিস্টাব্দ|ইং|AD|BC|CE)?\\s*(?:—|–|-|:|ঃ)\\s+\\S+.*$",
        RegexOption.IGNORE_CASE
    )

    // 8. Bibliography / References / Index / Appendix
    val BIBLIOGRAPHY_HEADER_REGEX = Regex(
        "^(?:গ্রন্থপঞ্জি|সহায়ক\\s*গ্রন্থপঞ্জি|সহায়ক\\s*গ্রন্থপঞ্জি|তথ্যসূত্র|নির্দেশিকা|পরিশিষ্ট|নির্ঘণ্ট|শব্দসূচি|Bibliography|References|Works\\s+Cited|Index|Appendix|Appendices)\\s*[:ঃ.\\-–]?.*$",
        RegexOption.IGNORE_CASE
    )
    val BIBLIOGRAPHY_ENTRY_REGEX = Regex(
        "^(?:\\[[0-9\u09E6-\u09EF]{1,3}]\\s+.+|[\\u0980-\\u09FFA-Za-z][^\\n]{2,45},\\s*[^\\n]{2,50}[,.]\\s*(?:[0-9\u09E6-\u09EF]{4}|pp?\\.|পৃ\\.)).*$"
    )

    // 9. Legal Contract / Agreement / Affidavit clauses
    val LEGAL_CLAUSE_REGEX = Regex(
        "^(?:ধারা|উপধারা|অনুচ্ছেদ|দফা|শর্তাবলি|শর্তাবলী|পক্ষদ্বয়|পক্ষদ্বয়|প্রথম\\s*পক্ষ|দ্বিতীয়\\s*পক্ষ|দ্বিতীয়\\s*পক্ষ|চুক্তিপত্র|হলফনামা|অঙ্গীকারনামা|সাক্ষী|সাক্ষীগণ|নোটারি|স্বাক্ষর\\s*[:ঃ]|Clause|Article|Section\\s+[0-9]+\\.[0-9]+|Terms\\s+and\\s+Conditions|Party\\s+[AB12]|Witness(?:es)?|Affidavit|Agreement|Whereas|Hereby)\\s*[0-9\u09E6-\u09EF.]*\\s*[:ঃ.\\-–]?.*$",
        RegexOption.IGNORE_CASE
    )

    // 10. Stricter Creative Question (উদ্দীপক + ক/খ/গ/ঘ + মান)
    val CQ_STIMULUS_REGEX = Regex(
        "^(?:উদ্দীপক|সৃজনশীল\\s*প্রশ্ন(?:\\s*[0-9\u09E6-\u09EF]+)?|নমুনা\\s*সৃজনশীল|Creative\\s+Question|Stem|Passage)\\s*[:ঃ.\\-–]*.*$",
        RegexOption.IGNORE_CASE
    )
    val CQ_SUB_QUESTION_REGEX = Regex(
        "^(?:[কখগঘ]|\\([কখগঘ]\\))\\s*[).।:]\\s+\\S+.*$"
    )
    val CQ_MARKS_TAG_REGEX = Regex(".*[\\[\\(]\\s*(?:মান\\s*[:ঃ-]?\\s*)?[১-৪1-4]\\s*[\\]\\)].*")

    // 11. Flowchart / Mindmap branch steps
    val FLOWCHART_LINE_REGEX = Regex("^.*(?:→|⇒|↓|↑|↘|↙|↔|├─|└─|▶|⟶|⟹).*$")

    // 12. Bilingual Dictionary / Vocabulary entries: "abandon (v.) — পরিত্যাগ করা"
    val BILINGUAL_DICT_ENTRY_REGEX = Regex(
        "^[A-Za-z][A-Za-z\\-'\\s]{1,26}\\s*\\((?:n|v|adj|adv|prep|pron|conj|int|interj|ph\\.v|idiom)\\.?\\)\\s*(?:[:ঃ—–=\\-]+)?\\s*\\S+.*$",
        RegexOption.IGNORE_CASE
    )

    // 13. Checklist / Slide bullet points
    val CHECKLIST_ITEM_REGEX = Regex(
        "^(?:\\[\\s*[xX✓✔]?\\s*]|☐|☑|☒|□|■|✓|✔|✗|✘)\\s+\\S+.*$"
    )

    // 14. Boxed Callout / Text-card header cues (shared with PageFigureExtractor so callouts stay editable text)
    val CALLOUT_PROTECTION_REGEX = Regex(
        "(?:জানা\\s*আছে\\s*কি|জেনে\\s*রাখো|জেনে\\s*রাখ|মনে\\s*রেখো|মনে\\s*রাখবে|বিশেষ\\s*দ্রষ্টব্য|বি\\.\\s*দ্র\\.|লক্ষণীয়|লক্ষণীয়|সতর্কতা|সংজ্ঞা|উদ্দীপক|একক\\s*কাজ|দলীয়\\s*কাজ|দলীয়\\s*কাজ|নিজে\\s*করো|Did\\s+You\\s+Know|Key\\s+Idea|Fact\\s+File|Quick\\s+Tip|Try\\s+It|Important|Note\\s*:)",
        RegexOption.IGNORE_CASE
    )

    private val FOOTNOTE_MARKER_START_REGEX = Regex(
        "^(?:\\[[0-9\u09E6-\u09EF]{1,2}]|[0-9\u09E6-\u09EF]{1,2}[.)]\\s*[*†]|\\*\\s+\\S|†\\s*\\S|টীকা\\s*[:ঃ]|পাদটীকা\\s*[:ঃ]|দ্রষ্টব্য\\s*[:ঃ]|Note\\s*:\\s*\\S|Footnote\\s*[:0-9]).*$",
        RegexOption.IGNORE_CASE
    )

    private val DROP_CAP_SINGLE_CHAR_REGEX = Regex("^[A-Z\u0985-\u09B9\u09DC-\u09DF]$")
    private val UNMATCHED_CLOSING_END_PUNCT = setOf('।', '.', '?', '!')

    fun isCalloutBoxTextLine(text: String): Boolean = CALLOUT_PROTECTION_REGEX.containsMatchIn(text.trim())

    fun startsExtendedStructuralBlock(t: String): Boolean {
        return ESSAY_SECTION_REGEX.matches(t) ||
            ESSAY_INLINE_HEADER_REGEX.matches(t) ||
            SONG_STANZA_LABEL_REGEX.matches(t) ||
            RELIGIOUS_VERSE_REGEX.matches(t) ||
            EMAIL_HEADER_REGEX.matches(t) ||
            EMAIL_SALUTATION_OR_CLOSING_REGEX.matches(t) ||
            CV_BIODATA_HEADER_REGEX.matches(t) ||
            FORM_BLANK_FIELD_REGEX.matches(t) ||
            TIMELINE_EVENT_REGEX.matches(t) ||
            BIBLIOGRAPHY_HEADER_REGEX.matches(t) ||
            LEGAL_CLAUSE_REGEX.matches(t) ||
            CQ_STIMULUS_REGEX.matches(t) ||
            BILINGUAL_DICT_ENTRY_REGEX.matches(t) ||
            CHECKLIST_ITEM_REGEX.matches(t) ||
            FLOWCHART_LINE_REGEX.matches(t)
    }

    /**
     * Classifies the 14 extended Phase 3 document layouts when present with strong signals.
     * Returns null when no extended format clearly dominates so base layouts / PROSE_STORY win.
     */
    fun detectExtendedLayout(
        texts: List<String>,
        longFilledLines: Int,
        shortNonStopPoemLines: Int,
        linesWithSentenceStop: Int
    ): DetectedPageLayout? {
        if (texts.size < 2) return null

        var essayHits = 0
        var songLabelHits = 0
        var religiousHits = 0
        var religiousMeaningHits = 0
        var emailHeaderHits = 0
        var emailCloseHits = 0
        var cvHits = 0
        var formBlankHits = 0
        var timelineHits = 0
        var bibHeaderHits = 0
        var bibEntryHits = 0
        var legalHits = 0
        var cqStimulusHits = 0
        var cqSubHits = 0
        var cqMarksHits = 0
        var flowHits = 0
        var dictHits = 0
        var checklistHits = 0

        for (raw in texts) {
            val t = raw.trim()
            if (t.isEmpty() || FigureDocumentParser.isStandaloneFigureToken(t)) continue
            if (ESSAY_SECTION_REGEX.matches(t) || ESSAY_INLINE_HEADER_REGEX.matches(t)) essayHits++
            if (SONG_STANZA_LABEL_REGEX.matches(t)) songLabelHits++
            if (RELIGIOUS_VERSE_REGEX.matches(t)) religiousHits++
            if (RELIGIOUS_MEANING_PREFIX_REGEX.matches(t)) religiousMeaningHits++
            if (EMAIL_HEADER_REGEX.matches(t)) emailHeaderHits++
            if (EMAIL_SALUTATION_OR_CLOSING_REGEX.matches(t)) emailCloseHits++
            if (CV_BIODATA_HEADER_REGEX.matches(t)) cvHits++
            if (FORM_BLANK_FIELD_REGEX.matches(t) || PURE_BLANK_UNDERSCORE_LINE_REGEX.matches(t)) formBlankHits++
            if (TIMELINE_EVENT_REGEX.matches(t)) timelineHits++
            if (BIBLIOGRAPHY_HEADER_REGEX.matches(t)) bibHeaderHits++
            if (BIBLIOGRAPHY_ENTRY_REGEX.matches(t)) bibEntryHits++
            if (LEGAL_CLAUSE_REGEX.matches(t)) legalHits++
            if (CQ_STIMULUS_REGEX.matches(t)) cqStimulusHits++
            if (CQ_SUB_QUESTION_REGEX.matches(t)) cqSubHits++
            if (CQ_MARKS_TAG_REGEX.matches(t)) cqMarksHits++
            if (FLOWCHART_LINE_REGEX.matches(t)) flowHits++
            if (BILINGUAL_DICT_ENTRY_REGEX.matches(t)) dictHits++
            if (CHECKLIST_ITEM_REGEX.matches(t)) checklistHits++
        }

        val total = texts.size.toFloat().coerceAtLeast(1f)
        return when {
            emailHeaderHits >= 2 || (emailHeaderHits >= 1 && emailCloseHits >= 1) -> DetectedPageLayout.EMAIL_FORMAL
            formBlankHits >= 2 -> DetectedPageLayout.FORM_BLANK_FIELDS
            cvHits >= 3 || (cvHits >= 2 && formBlankHits >= 1) -> DetectedPageLayout.CV_BIODATA_FORM
            cqStimulusHits >= 1 && (cqSubHits >= 2 || cqMarksHits >= 1) -> DetectedPageLayout.CREATIVE_QUESTION_CQ
            legalHits >= 2 && (legalHits / total) >= 0.25f -> DetectedPageLayout.LEGAL_CONTRACT_CLAUSE
            dictHits >= 2 && (dictHits / total) >= 0.35f -> DetectedPageLayout.BILINGUAL_DICTIONARY
            religiousHits >= 2 || (religiousHits >= 1 && religiousMeaningHits >= 1) -> DetectedPageLayout.RELIGIOUS_VERSE_HADITH
            timelineHits >= 3 && (timelineHits / total) >= 0.40f -> DetectedPageLayout.TIMELINE_EVENTS
            bibHeaderHits >= 1 && (bibEntryHits >= 2 || texts.size <= 10) -> DetectedPageLayout.BIBLIOGRAPHY_INDEX
            bibEntryHits >= 3 && (bibEntryHits / total) >= 0.45f -> DetectedPageLayout.BIBLIOGRAPHY_INDEX
            checklistHits >= 2 -> DetectedPageLayout.CHECKLIST_SLIDE
            flowHits >= 2 && (flowHits / total) >= 0.28f -> DetectedPageLayout.FLOWCHART_MINDMAP
            songLabelHits >= 1 && shortNonStopPoemLines >= 2 -> DetectedPageLayout.SONG_LYRIC_RHYME
            songLabelHits >= 2 -> DetectedPageLayout.SONG_LYRIC_RHYME
            essayHits >= 2 && (longFilledLines >= 1 || linesWithSentenceStop >= 2) -> DetectedPageLayout.ESSAY_ARTICLE
            else -> null
        }
    }

    /**
     * Checks whether a line should start a brand-new paragraph (\n\n) under the extended layouts.
     */
    fun isExtendedParagraphBreak(
        prevText: String,
        currText: String,
        layout: DetectedPageLayout
    ): Boolean {
        return when {
            ESSAY_SECTION_REGEX.matches(currText) || ESSAY_SECTION_REGEX.matches(prevText) -> true
            ESSAY_INLINE_HEADER_REGEX.matches(currText) -> true
            SONG_STANZA_LABEL_REGEX.matches(currText) -> true
            BIBLIOGRAPHY_HEADER_REGEX.matches(currText) || BIBLIOGRAPHY_HEADER_REGEX.matches(prevText) -> true
            CQ_STIMULUS_REGEX.matches(currText) -> true
            layout == DetectedPageLayout.CREATIVE_QUESTION_CQ &&
                CQ_SUB_QUESTION_REGEX.matches(currText) &&
                !CQ_SUB_QUESTION_REGEX.matches(prevText) -> true
            layout == DetectedPageLayout.LEGAL_CONTRACT_CLAUSE && LEGAL_CLAUSE_REGEX.matches(currText) -> true
            layout == DetectedPageLayout.EMAIL_FORMAL &&
                (EMAIL_SALUTATION_OR_CLOSING_REGEX.matches(currText) || EMAIL_SALUTATION_OR_CLOSING_REGEX.matches(prevText)) &&
                !EMAIL_HEADER_REGEX.matches(currText) -> true
            layout == DetectedPageLayout.RELIGIOUS_VERSE_HADITH &&
                RELIGIOUS_VERSE_REGEX.matches(currText) &&
                !RELIGIOUS_MEANING_PREFIX_REGEX.matches(currText) -> true
            layout == DetectedPageLayout.CV_BIODATA_FORM &&
                CV_BIODATA_HEADER_REGEX.matches(currText) &&
                currText.endsWith(':') -> true
            else -> false
        }
    }

    /**
     * Checks whether a line should preserve a single line break (\n) rather than unwrapping into prose.
     */
    fun isExtendedKeepSingleLine(
        prevText: String,
        currText: String,
        layout: DetectedPageLayout
    ): Boolean {
        return when {
            FORM_BLANK_FIELD_REGEX.matches(currText) || FORM_BLANK_FIELD_REGEX.matches(prevText) -> true
            CHECKLIST_ITEM_REGEX.matches(currText) || CHECKLIST_ITEM_REGEX.matches(prevText) -> true
            TIMELINE_EVENT_REGEX.matches(currText) -> true
            BILINGUAL_DICT_ENTRY_REGEX.matches(currText) -> true
            FLOWCHART_LINE_REGEX.matches(currText) || FLOWCHART_LINE_REGEX.matches(prevText) -> true
            EMAIL_HEADER_REGEX.matches(currText) || EMAIL_HEADER_REGEX.matches(prevText) -> true
            RELIGIOUS_MEANING_PREFIX_REGEX.matches(currText) -> true
            CV_BIODATA_HEADER_REGEX.matches(currText) && layout == DetectedPageLayout.CV_BIODATA_FORM -> true
            layout == DetectedPageLayout.SONG_LYRIC_RHYME -> true
            layout == DetectedPageLayout.FORM_BLANK_FIELDS -> true
            layout == DetectedPageLayout.TIMELINE_EVENTS -> true
            layout == DetectedPageLayout.BILINGUAL_DICTIONARY -> true
            layout == DetectedPageLayout.CHECKLIST_SLIDE -> true
            layout == DetectedPageLayout.FLOWCHART_MINDMAP -> true
            layout == DetectedPageLayout.BIBLIOGRAPHY_INDEX -> true
            layout == DetectedPageLayout.CREATIVE_QUESTION_CQ && CQ_SUB_QUESTION_REGEX.matches(currText) -> true
            layout == DetectedPageLayout.CV_BIODATA_FORM -> true
            else -> false
        }
    }

    /**
     * Detects and merges an oversized decorative drop-cap opening letter (e.g. "T" or "ব" taller
     * than 1.65× median height) sitting immediately to the left of the first prose line.
     */
    fun rejoinDropCapFirstLetter(lines: List<OcrLineBox>, medianH: Float): List<OcrLineBox> {
        if (lines.size < 2 || medianH <= 4f) return lines
        val result = lines.toMutableList()
        var i = 0
        while (i < result.size - 1) {
            val cand = result[i]
            val next = result[i + 1]
            val candText = cand.text.trim()
            val isSingleDropCap = DROP_CAP_SINGLE_CHAR_REGEX.matches(candText) &&
                cand.height >= medianH * 1.65f &&
                cand.width <= cand.height * 1.25f
            val vOverlap = (minOf(cand.bottom, next.bottom) - maxOf(cand.top, next.top)).coerceAtLeast(0)
            val horizontalGap = next.left - cand.right
            val isAdjacentLeft = horizontalGap in (-medianH * 0.4f).toInt()..(medianH * 2.2f).toInt() &&
                vOverlap >= (next.height * 0.45f).toInt() &&
                next.text.trim().isNotEmpty() &&
                !FigureDocumentParser.isStandaloneFigureToken(next.text)

            if (isSingleDropCap && isAdjacentLeft) {
                val nextText = next.text.trim()
                val joined = if (nextText.first().isLowerCase() || (candText[0] in '\u0985'..'\u09DF' && nextText[0] in '\u0980'..'\u09FF')) {
                    "$candText$nextText"
                } else {
                    "$candText $nextText"
                }
                result[i] = next.copy(
                    text = joined,
                    left = minOf(cand.left, next.left),
                    top = minOf(cand.top, next.top),
                    bottom = maxOf(cand.bottom, next.bottom)
                )
                result.removeAt(i + 1)
            } else {
                i++
            }
        }
        return result
    }

    /**
     * Separates tiny outer-margin side notes (short, narrow, clearly outside the main prose column)
     * so they never get glued into the middle of normal prose sentences.
     */
    fun partitionMarginSideNotes(
        lines: List<OcrLineBox>,
        medianH: Float
    ): Pair<List<OcrLineBox>, List<OcrLineBox>> {
        if (lines.size < 6 || medianH <= 4f) return lines to emptyList()
        val nonFig = lines.filterNot { FigureDocumentParser.isStandaloneFigureToken(it.text) }
        if (nonFig.size < 5) return lines to emptyList()

        val sortedLefts = nonFig.map { it.left }.sorted()
        val sortedRights = nonFig.map { it.right }.sorted()
        val bodyLeft = sortedLefts[(sortedLefts.size * 0.20f).toInt().coerceIn(0, sortedLefts.lastIndex)]
        val bodyRight = sortedRights[(sortedRights.size * 0.80f).toInt().coerceIn(0, sortedRights.lastIndex)]
        val bodySpan = (bodyRight - bodyLeft).coerceAtLeast(1)

        val bodyLines = mutableListOf<OcrLineBox>()
        val sideNotes = mutableListOf<OcrLineBox>()

        for (line in lines) {
            val t = line.text.trim()
            if (FigureDocumentParser.isStandaloneFigureToken(t) ||
                startsExtendedStructuralBlock(t) ||
                t.length > 28
            ) {
                bodyLines.add(line)
                continue
            }
            val isVeryNarrow = line.width < bodySpan * 0.22f
            val isShortFont = line.height < medianH * 0.86f
            val outsideLeftMargin = line.right < bodyLeft - medianH * 0.65f
            val outsideRightMargin = line.left > bodyRight + medianH * 0.65f
            val verticallyOverlapsBody = nonFig.any { b ->
                b !== line &&
                    b.width >= bodySpan * 0.45f &&
                    abs(b.centerY - line.centerY) <= medianH * 1.15f
            }

            if ((outsideLeftMargin || outsideRightMargin) && isVeryNarrow && (isShortFont || t.split(" ").size <= 4) && verticallyOverlapsBody) {
                sideNotes.add(line)
            } else {
                bodyLines.add(line)
            }
        }
        return bodyLines to sideNotes
    }

    /**
     * Separates bottom-of-page small-font footnotes (`[1] ...`, `* ...`, `টীকা: ...`)
     * so they stay cleanly partitioned in a footer section separated by `\n\n`.
     */
    fun partitionFootnotes(lines: List<OcrLineBox>, medianH: Float): Pair<List<OcrLineBox>, List<OcrLineBox>> {
        if (lines.size < 4 || medianH <= 4f) return lines to emptyList()
        val nonFig = lines.filterNot { FigureDocumentParser.isStandaloneFigureToken(it.text) }
        if (nonFig.size < 3) return lines to emptyList()
        val pageTop = nonFig.minOf { it.top }
        val pageBottom = nonFig.maxOf { it.bottom }
        val pageSpan = (pageBottom - pageTop).coerceAtLeast(1)

        val body = mutableListOf<OcrLineBox>()
        val footnotes = mutableListOf<OcrLineBox>()

        for (line in lines) {
            val t = line.text.trim()
            val nearBottom = (line.top - pageTop).toFloat() / pageSpan.toFloat() >= 0.72f
            val isFootnoteText = FOOTNOTE_MARKER_START_REGEX.matches(t)
            val isSmallerBottomText = nearBottom && line.height < medianH * 0.84f && isFootnoteText
            if (!FigureDocumentParser.isStandaloneFigureToken(t) && nearBottom && (isFootnoteText || isSmallerBottomText)) {
                footnotes.add(line)
            } else {
                body.add(line)
            }
        }
        return body to footnotes
    }

    /**
     * Conservative quote and bracket balance check:
     * - Never alters math expressions, code, or lines with ambiguous nested nesting.
     * - Closes a single unambiguous unclosed `(` or `“` at the end of a paragraph.
     */
    fun balanceQuotesAndBrackets(text: String): String {
        if (text.isBlank()) return text
        val paragraphs = text.split("\n\n")
        return paragraphs.joinToString("\n\n") { para ->
            val trimmed = para.trimEnd()
            if (trimmed.isEmpty() || FigureDocumentParser.isStandaloneFigureToken(trimmed)) return@joinToString para
            var fixed = trimmed

            // Balance unambiguous single missing closing parenthesis ')' (only when no nested/math operators)
            val openParen = fixed.count { it == '(' }
            val closeParen = fixed.count { it == ')' }
            if (openParen == closeParen + 1 && !fixed.contains('=') && !fixed.contains('+')) {
                val lastOpen = fixed.lastIndexOf('(')
                val tail = fixed.substring(lastOpen + 1)
                if (tail.length in 2..48 && !tail.contains('\n')) {
                    fixed = if (tail.last() in UNMATCHED_CLOSING_END_PUNCT) {
                        fixed.dropLast(1) + ")" + tail.last()
                    } else {
                        "$fixed)"
                    }
                }
            }

            // Balance unambiguous single missing closing curly quote '”'
            val openCurly = fixed.count { it == '“' }
            val closeCurly = fixed.count { it == '”' }
            if (openCurly == closeCurly + 1 && !fixed.contains('"')) {
                val lastOpenQ = fixed.lastIndexOf('“')
                val tailQ = fixed.substring(lastOpenQ + 1)
                if (tailQ.length in 2..160) {
                    fixed = "$fixed”"
                }
            }

            fixed
        }
    }
}
