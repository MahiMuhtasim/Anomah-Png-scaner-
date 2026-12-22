package com.example

import com.example.data.local.DocumentBlock
import com.example.data.local.FigureDocumentParser
import com.example.data.local.FigureRenderMode
import com.example.data.local.NoteOutputItem
import com.example.data.local.NoteOutputKind
import com.example.data.local.NoteWorkspaceCodec
import com.example.data.ocr.BengaliOfflineDictionary
import com.example.data.ocr.BookLayoutFormatter
import com.example.data.ocr.OcrLineBox
import com.example.data.ocr.OfflineTesseractOcr
import com.example.data.ocr.OfflineTesseractOcr.RawOcrLine
import com.example.data.ocr.OfflineTesseractOcr.RawOcrWord
import com.example.data.ocr.PageFigureExtractor
import com.example.data.ocr.PageImagePreprocessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tan

class BookLayoutFormatterTest {
    @Test
    fun cleansBengaliSpeckArtifactsWithoutCorruptingProse() {
        val rawOcr = """
            রণ .:.. সততার পুরস্কার
            মুহম্মদ শহীদুল্লাহ্‌
            সেকালে আরব দেশে তিনটি লোক' 'ছিল- একজনের সর্বাঙ্গে ধবল
            দিলেন । 'তাহার রোগ সারিয়া গেল৷ তাহার গায়ের চামড়া ভালো হইল!
            এখন ছুমি কী চাও? ১১:০৫: ০ নও
            সে বলিল, আমি উট চাই!: 1:১০
            তাহার.মাথায় হাত বুলাইয়া' দিলেন ৷ তাহার. মাথায় চুল: গজাইল: দূত.
            আমি যেন লোকের মুখ দেখিতে পাই |
            ফর্মানং-১, চারুপাঠ-৬ষ্ঠ
        """.trimIndent()

        val cleaned = BookLayoutFormatter.postProcessOfflineText(rawOcr, isBengaliMode = true)

        assertTrue("Cleaned was:\n$cleaned", cleaned.contains("সততার পুরস্কার"))
        assertTrue("Cleaned was:\n$cleaned", cleaned.contains("মুহম্মদ শহীদুল্লাহ্\u200C"))
        assertTrue("Cleaned was:\n$cleaned", cleaned.contains("এখন তুমি কী চাও?"))
        assertTrue(
            "Cleaned was:\n$cleaned",
            cleaned.contains("তাহার মাথা\u09DF হাত বুলাই\u09DFা দিলেন")
        )
        assertTrue(
            "Cleaned was:\n$cleaned",
            cleaned.contains("তাহার মাথা\u09DF চুল গজাইল দূত")
        )
        assertTrue("Cleaned was:\n$cleaned", cleaned.contains("লোকের মুখ দেখিতে পাই\u0964"))
        assertTrue("Cleaned was:\n$cleaned", cleaned.contains("ফর্মানং-১, চারুপাঠ-৬ষ্ঠ"))

        assertFalse("Cleaned was:\n$cleaned", cleaned.contains(".:.."))
        assertFalse("Cleaned was:\n$cleaned", cleaned.contains("'ছিল"))
        assertFalse("Cleaned was:\n$cleaned", cleaned.contains("'তাহার"))
        assertFalse("Cleaned was:\n$cleaned", cleaned.contains("১১:০৫:"))
        assertFalse("Cleaned was:\n$cleaned", cleaned.contains("১১ ০৫:"))
        assertFalse("Cleaned was:\n$cleaned", cleaned.contains("1:১০"))
        assertFalse("Cleaned was:\n$cleaned", cleaned.contains("!:"))
    }

    @Test
    fun repairsBrokenBengaliUnicodeAndNonWordsSafely() {
        val broken = "িতনি অালাহর স্বগীয় গাডি দেখিতেপায় এবং েস কম স্বীয় গাভিন রাখিল।"
        val fixed = BengaliOfflineDictionary.correctLine(broken)

        assertTrue("Fixed was: $fixed", fixed.contains("তিনি"))
        assertTrue("Fixed was: $fixed", fixed.contains("আল্লাহর"))
        assertTrue("Fixed was: $fixed", fixed.contains("স্বর্গী\u09DF"))
        assertTrue("Fixed was: $fixed", fixed.contains("গাভী"))
        assertTrue("Fixed was: $fixed", fixed.contains("দেখিতে পা\u09DF"))
        assertTrue("Fixed was: $fixed", fixed.contains("সে"))
        // Valid Bengali words must never be altered
        assertTrue("Fixed was: $fixed", fixed.contains("কম"))
        assertTrue("Fixed was: $fixed", fixed.contains("স্বী\u09DF"))
        assertTrue("Fixed was: $fixed", fixed.contains("গাভিন"))
    }

    @Test
    fun estimatesCorrectDeskewAngleOnTiltedLinesAndZeroOnStraightLines() {
        val w = 240
        val h = 240

        // 1. Straight horizontal lines -> should return 0f
        val straightGrid = BooleanArray(w * h)
        for (lineY in listOf(40, 80, 120, 160, 200)) {
            for (dy in 0..2) {
                for (x in 20 until 220) {
                    straightGrid[(lineY + dy) * w + x] = true
                }
            }
        }
        assertEquals(0f, BookLayoutFormatter.estimateSkewAngleFromGrid(straightGrid, w, h), 0.01f)

        // 2. Lines sloping downward by +4.0 deg -> needs approx -4.0 deg rotation to level
        val tiltedGrid = BooleanArray(w * h)
        val slope = tan(4.0 * PI / 180.0).toFloat()
        for (baseY in listOf(45, 85, 125, 165, 205)) {
            for (x in 25 until 215) {
                val cy = (baseY + (x - w / 2f) * slope).roundToInt()
                for (dy in 0..2) {
                    val y = cy + dy
                    if (y in 0 until h) {
                        tiltedGrid[y * w + x] = true
                    }
                }
            }
        }
        val estimated = BookLayoutFormatter.estimateSkewAngleFromGrid(tiltedGrid, w, h)
        assertTrue("Expected angle near -4.0 but got $estimated", estimated in -4.6f..-3.4f)
    }

    @Test
    fun preservesAbbreviationsAndValidBengaliPunctuation() {
        val input = "ড. মুহম্মদ শহীদুল্লাহ্\u200C লিখিয়াছেন, সততার পুরস্কার! তুমি কী চাও?"
        val cleaned = BookLayoutFormatter.postProcessOfflineText(input, isBengaliMode = true)
        assertTrue(cleaned.contains("ড. মুহম্মদ"))
        assertTrue(cleaned.contains("সততার পুরস্কার!"))
        assertTrue(cleaned.contains("তুমি কী চাও?"))
    }

    @Test
    fun unwrapsMidParagraphLinesWhilePreservingTrueParagraphBreaks() {
        val boxes = listOf(
            // Centered title & author
            OcrLineBox("সততার পুরস্কার", left = 420, top = 80, right = 680, bottom = 115),
            OcrLineBox("মুহম্মদ শহীদুল্লাহ্\u200C", left = 410, top = 135, right = 690, bottom = 165),
            // Paragraph 1: 3 wrapped lines ending short with Dari on line 3
            OcrLineBox("সেকালে আরব দেশে তিনটি লোক ছিল- একজনের সর্বাঙ্গে ধবল,", left = 100, top = 210, right = 980, bottom = 240),
            OcrLineBox("আরেকজনের মাথায় টাক এবং আরেকজনের দুই", left = 100, top = 250, right = 975, bottom = 280),
            OcrLineBox("চোখ অন্ধ।", left = 100, top = 290, right = 260, bottom = 320),
            // Paragraph 2 after paragraph end
            OcrLineBox("ফেরেশতা মানুষের রূপ ধরিয়া প্রথমে ধবলরোগীর নিকটে", left = 100, top = 345, right = 980, bottom = 375),
            OcrLineBox("আসিলেন।", left = 100, top = 385, right = 230, bottom = 415)
        )

        val unwrapped = BookLayoutFormatter.formatStructuredBookLines(
            lines = boxes,
            unwrapParagraphs = true,
            twoColumnMode = false,
            isBengaliMode = true
        )
        assertTrue(
            "Expected wrapped lines joined smoothly, got:\n$unwrapped",
            unwrapped.contains("আরেকজনের দুই চোখ অন্ধ\u0964")
        )
        assertTrue(
            "Expected paragraph break before Paragraph 2, got:\n$unwrapped",
            unwrapped.contains("চোখ অন্ধ\u0964\n\nফেরেশতা")
        )
        assertTrue(
            "Expected Paragraph 2 wrapped lines joined, got:\n$unwrapped",
            unwrapped.contains("নিকটে আসিলেন\u0964")
        )

        val exactLines = BookLayoutFormatter.formatStructuredBookLines(
            lines = boxes,
            unwrapParagraphs = false,
            twoColumnMode = false,
            isBengaliMode = true
        )
        assertTrue(
            "Exact mode should keep original line break, got:\n$exactLines",
            exactLines.contains("আরেকজনের দুই\nচোখ অন্ধ\u0964")
        )
    }

    @Test
    fun sortsTwoColumnLayoutLeftColumnThenRightColumnWithTopTitle() {
        val boxes = listOf(
            OcrLineBox("Page Heading", left = 360, top = 40, right = 660, bottom = 75),
            // Left column (x ~ 80..460)
            OcrLineBox("Left first line wraps", left = 80, top = 120, right = 450, bottom = 150),
            OcrLineBox("onto second line.", left = 80, top = 160, right = 290, bottom = 190),
            OcrLineBox("Left second para.", left = 80, top = 220, right = 310, bottom = 250),
            // Right column (x ~ 540..920)
            OcrLineBox("Right first line wraps", left = 540, top = 120, right = 920, bottom = 150),
            OcrLineBox("right here.", left = 540, top = 160, right = 700, bottom = 190),
            OcrLineBox("Right second para.", left = 540, top = 220, right = 780, bottom = 250)
        )

        val formatted = BookLayoutFormatter.formatStructuredBookLines(
            lines = boxes,
            unwrapParagraphs = true,
            twoColumnMode = true,
            isBengaliMode = false
        )

        val idxHeading = formatted.indexOf("Page Heading")
        val idxLeftEnd = formatted.indexOf("Left second para.")
        val idxRightStart = formatted.indexOf("Right first line wraps right here.")

        assertTrue("Missing heading in:\n$formatted", idxHeading >= 0)
        assertTrue("Missing left column end in:\n$formatted", idxLeftEnd > idxHeading)
        assertTrue("Right column should follow left column in:\n$formatted", idxRightStart > idxLeftEnd)
        assertTrue("Left para should unwrap cleanly in:\n$formatted", formatted.contains("Left first line wraps onto second line."))
    }

    @Test
    fun neverInventsBulletsOrCheckmarksInStoryProseAndStripsStrayLeadingDots() {
        val storyLines = listOf(
            OcrLineBox("সততার পুরস্কার", left = 400, top = 60, right = 680, bottom = 95),
            OcrLineBox("• সেকালে আরব দেশে তিনটি লোক ছিল- একজনের সর্বাঙ্গে ধবল,", left = 100, top = 140, right = 960, bottom = 170),
            OcrLineBox("আরেকজনের মাথায় টাক এবং আরেকজনের দুই চোখ অন্ধ।", left = 100, top = 180, right = 950, bottom = 210),
            OcrLineBox(". ১৯৭১ সালের কথা নয় এটি বহু প্রাচীন কালের", left = 100, top = 220, right = 940, bottom = 250),
            OcrLineBox("ঘটনা।", left = 100, top = 260, right = 210, bottom = 290)
        )

        val formatted = BookLayoutFormatter.formatStructuredBookLines(
            lines = storyLines,
            unwrapParagraphs = true,
            twoColumnMode = false,
            isBengaliMode = true
        )

        assertFalse("Should never output fake bullets in prose:\n$formatted", formatted.contains("•"))
        assertFalse("Should never output checkmarks in prose:\n$formatted", formatted.contains("✓"))
        assertTrue(
            "Year at line start should stay part of prose paragraph:\n$formatted",
            formatted.contains("১৯৭১ সালের কথা নয় এটি বহু প্রাচীন কালের ঘটনা\u0964")
        )
    }

    @Test
    fun autoDetectsPoemVerseWithoutMergingStanzaLines() {
        val poemLines = listOf(
            OcrLineBox("আবার আসিব ফিরে", left = 360, top = 60, right = 640, bottom = 95),
            OcrLineBox("আবার আসিব ফিরে ধানসিঁড়িটির তীরে- এই বাংলায়", left = 120, top = 140, right = 650, bottom = 170),
            OcrLineBox("হয়তো মানুষ নয়- হয়তো বা শঙ্খচিল শালিকের বেশে", left = 120, top = 180, right = 660, bottom = 210),
            OcrLineBox("হয়তো ভোরের কাক হয়ে এই কার্তিকের নবান্নের দেশে", left = 120, top = 220, right = 670, bottom = 250),
            OcrLineBox("কুয়াশার বুকে ভেসে একদিন আসিব এ কাঁঠাল-ছায়ায়", left = 120, top = 260, right = 680, bottom = 290),
            // Stanza 2 after extra gap
            OcrLineBox("হয়তো বা হাঁস হব- কিশোরীর ঘুঙুর রহিবে লাল পায়", left = 120, top = 335, right = 690, bottom = 365),
            OcrLineBox("সারা দিন কেটে যাবে কলমীর গন্ধ ভরা জলে ভেসে ভেসে", left = 120, top = 375, right = 695, bottom = 405)
        )

        val formatted = BookLayoutFormatter.formatStructuredBookLines(
            lines = poemLines,
            unwrapParagraphs = true,
            twoColumnMode = false,
            isBengaliMode = true
        )

        assertTrue(
            "Poem lines should preserve individual line breaks:\n$formatted",
            formatted.contains("এই বাংলা\u09DF\nহ\u09DFতো মানুষ ন\u09DF")
        )
        assertTrue(
            "Stanza break should become blank line:\n$formatted",
            formatted.contains("কাঁঠাল-ছা\u09DFা\u09DF\n\nহ\u09DFতো বা হাঁস")
        )
    }

    @Test
    fun autoDetectsQAAndDialogueFormatsCleanly() {
        val qaLines = listOf(
            OcrLineBox("প্রশ্ন: ফেরেশতা মানুষের রূপ ধরিয়া কোথায় আসিলেন?", left = 100, top = 100, right = 940, bottom = 130),
            OcrLineBox("উত্তর: ফেরেশতা মানুষের রূপ ধরিয়া প্রথমে ধবলরোগীর নিকটে", left = 100, top = 155, right = 950, bottom = 185),
            OcrLineBox("আসিলেন।", left = 100, top = 195, right = 230, bottom = 225),
            OcrLineBox("প্রশ্ন: প্রথম ব্যক্তি কী চাহিয়াছিল?", left = 100, top = 260, right = 720, bottom = 290),
            OcrLineBox("উত্তর: সে একটি গাভিন উট চাহিয়াছিল।", left = 100, top = 315, right = 680, bottom = 345)
        )

        val formattedQa = BookLayoutFormatter.formatStructuredBookLines(
            lines = qaLines,
            unwrapParagraphs = true,
            twoColumnMode = false,
            isBengaliMode = true
        )

        assertTrue("Should join wrapped answer lines:\n$formattedQa", formattedQa.contains("ধবলরোগীর নিকটে আসিলেন\u0964"))
        assertTrue("Should separate Q and A blocks:\n$formattedQa", formattedQa.contains("আসিলেন?\n\nউত্তর:"))
        assertTrue("Should separate next question:\n$formattedQa", formattedQa.contains("আসিলেন\u0964\n\nপ্রশ্ন:"))
    }

    @Test
    fun filtersScienceTextbookHallucinationsAndRepairsScienceSpellings() {
        val raw = """
            ’ তাহলে(নি এঁ দ্রবণ ও < হয় না ড্
            এসিটিক আ্যাসিড ও পানি দিয়ে দ্রবীভত হয় এবং ২৫০সেলসিয়াস তাপমাত্রায় দ্রবীয়তা বাড়ে।
            ১০০ গ্রাম —_ |
            ২১১ ৪ গ্রাম চিনি। 2° ¢ =
            প্রয়োজনীয় গণনা 2 + 3 = 5 ঠিক আছে।
        """.trimIndent()

        val cleaned = BookLayoutFormatter.postProcessOfflineText(raw, isBengaliMode = true)

        assertTrue("Expected glued paren fixed:\n$cleaned", cleaned.contains("তাহলেনি"))
        assertTrue("Expected standalone এঁ -> ঐ:\n$cleaned", cleaned.contains("ঐ দ্রবণ"))
        assertTrue("Expected আ্যাসিড -> অ্যাসিড:\n$cleaned", cleaned.contains("অ্যাসিড"))
        assertTrue("Expected দ্রবীভত -> দ্রবীভূত:\n$cleaned", cleaned.contains("দ্রবীভূত"))
        assertTrue("Expected দ্রবীয়তা -> দ্রবণীয়তা:\n$cleaned", cleaned.contains("দ্রবণীয়তা"))
        assertTrue("Expected jammed degree fixed:\n$cleaned", cleaned.contains("২৫° সেলসিয়াস"))
        assertTrue("Real math equation should remain intact:\n$cleaned", cleaned.contains("2 + 3 = 5"))

        assertFalse("Stray < should be stripped:\n$cleaned", cleaned.contains("<"))
        assertFalse("Stray halant fragment ড্ should be stripped:\n$cleaned", cleaned.contains("ড্"))
        assertFalse("Stray border —_ | should be stripped:\n$cleaned", cleaned.contains("—_"))
        assertFalse("Stray ¢ should be stripped:\n$cleaned", cleaned.contains("¢"))
    }

    @Test
    fun suppressesDiagramTailsAndMixedLatinHallucinationsWhileKeepingScienceTerms() {
        fun word(t: String, conf: Float, left: Int, right: Int) =
            RawOcrWord(text = t, conf = conf, left = left, top = 100, right = right, bottom = 130)

        val rawLines = listOf(
            // Line with right-side diagram garbage after wide horizontal jump ("= ore Ty ১.")
            RawOcrLine(
                words = listOf(
                    word("লবণ", 92f, 80, 140),
                    word("যোগ", 91f, 150, 210),
                    word("করলে", 90f, 220, 300),
                    word("=", 55f, 520, 540),
                    word("ore", 64f, 550, 600),
                    word("Ty", 60f, 610, 645),
                    word("১.", 72f, 655, 680)
                ),
                lineConf = 78f,
                left = 80, top = 100, right = 680, bottom = 130
            ),
            // Line with mid-sentence low-conf English hallucination "SEALS" and real Bengali
            RawOcrLine(
                words = listOf(
                    word("উপরের", 90f, 80, 160),
                    word("লবণ", 91f, 170, 225),
                    word("SEALS", 69f, 235, 320),
                    word("হওয়ার", 89f, 330, 410),
                    word("দ্রবণ", 92f, 420, 490)
                ),
                lineConf = 82f,
                left = 80, top = 140, right = 490, bottom = 170
            ),
            // Isolated diagram label line ("KE")
            RawOcrLine(
                words = listOf(word("KE", 74f, 700, 740)),
                lineConf = 74f,
                left = 700, top = 185, right = 740, bottom = 215
            ),
            // Line with legitimate science unit NaCl + pH + English phrase "Isaac Newton"
            RawOcrLine(
                words = listOf(
                    word("এতে", 90f, 80, 130),
                    word("NaCl", 82f, 140, 210),
                    word("এবং", 91f, 220, 275),
                    word("pH", 80f, 285, 325),
                    word("নিয়ে", 90f, 335, 390),
                    word("Isaac", 92f, 400, 470),
                    word("Newton", 93f, 480, 570),
                    word("লিখেছেন।", 91f, 580, 690)
                ),
                lineConf = 89f,
                left = 80, top = 230, right = 690, bottom = 260
            ),
            // Sub-question label with mixed English term
            RawOcrLine(
                words = listOf(
                    word("ক.", 70f, 80, 110),
                    word("বিশুদ্ধ", 90f, 120, 200),
                    word("পানি", 91f, 210, 265),
                    word("(Oxygen)", 84f, 275, 370),
                    word("থাকে।", 90f, 380, 450)
                ),
                lineConf = 85f,
                left = 80, top = 280, right = 450, bottom = 310
            )
        )

        val filtered = OfflineTesseractOcr.filterExtractedLines(
            rawLines = rawLines,
            isBengaliMode = true,
            twoColumnMode = false
        )
        val formatted = BookLayoutFormatter.formatStructuredBookLines(
            lines = filtered,
            unwrapParagraphs = true,
            twoColumnMode = false,
            isBengaliMode = true
        )

        assertTrue("Clean Bengali prose should remain:\n$formatted", formatted.contains("লবণ যোগ করলে"))
        assertTrue("Legitimate science token NaCl should remain:\n$formatted", formatted.contains("NaCl"))
        assertTrue("Legitimate science token pH should remain:\n$formatted", formatted.contains("pH"))
        assertTrue("Confident real English phrase should remain:\n$formatted", formatted.contains("Isaac Newton"))
        assertTrue("MCQ label ক. and (Oxygen) should remain:\n$formatted", formatted.contains("ক. বিশুদ্ধ পানি (Oxygen)"))

        assertFalse("Diagram tail '= ore Ty ১.' should be stripped:\n$formatted", formatted.contains("ore"))
        assertFalse("Stray trailing numeral '১.' next to garbage should be stripped:\n$formatted", formatted.contains("১."))
        assertFalse("Mid-line hallucination 'SEALS' should be stripped:\n$formatted", formatted.contains("SEALS"))
        assertFalse("Isolated diagram label 'KE' should be stripped:\n$formatted", formatted.contains("KE"))
    }

    @Test
    fun formatsScienceDefinitionsFormulasAndEquationsCleanly() {
        val scienceLines = listOf(
            OcrLineBox("সংজ্ঞা: কোনো নির্দিষ্ট তাপমাত্রায় ১০০ গ্রাম দ্রাবকে কোনো দ্রবের সম্পৃক্ত", left = 100, top = 80, right = 940, bottom = 110),
            OcrLineBox("দ্রবণ তৈরি করতে যত গ্রাম দ্রব প্রয়োজন হয় তাকে দ্রবণীয়তা বলে।", left = 100, top = 120, right = 820, bottom = 150),
            OcrLineBox("সূত্র: মোট দ্রবণের ভর নির্ণয়ের নিয়ম নিচে দেওয়া হলো:", left = 100, top = 180, right = 740, bottom = 210),
            OcrLineBox("দ্রবণ = দ্রব + দ্রাবক", left = 240, top = 230, right = 540, bottom = 260),
            OcrLineBox("উদাহরণ: ২৫° সেলসিয়াস তাপমাত্রায় ১০০ গ্রাম পানিতে ৩৬ গ্রাম লবণ দ্রবীভূত", left = 100, top = 290, right = 950, bottom = 320),
            OcrLineBox("হয়।", left = 100, top = 330, right = 180, bottom = 360)
        )

        val formatted = BookLayoutFormatter.formatStructuredBookLines(
            lines = scienceLines,
            unwrapParagraphs = true,
            twoColumnMode = false,
            isBengaliMode = true
        )

        assertTrue("Definition should unwrap cleanly:\n$formatted", formatted.contains("সম্পৃক্ত দ্রবণ তৈরি"))
        assertTrue("Formula should be separated from equation:\n$formatted", formatted.contains("দেওয়া হলো:\n\nদ্রবণ = দ্রব + দ্রাবক"))
        assertTrue("Example block should unwrap cleanly:\n$formatted", formatted.contains("লবণ দ্রবীভূত হয়\u0964"))
    }

    @Test
    fun formatsExamMcqAndLetterAndTocLayoutsProfessionally() {
        // 1. Exam MCQ
        val mcqLines = listOf(
            OcrLineBox("১। নিচের কোনটি তরল-তরল দ্রবণের উদাহরণ হিসেবে বিবেচিত", left = 100, top = 80, right = 940, bottom = 110),
            OcrLineBox("হয়?", left = 100, top = 120, right = 170, bottom = 150),
            OcrLineBox("ক. লবণ ও পানি", left = 100, top = 165, right = 340, bottom = 195),
            OcrLineBox("খ. ভিনেগার ও পানি", left = 100, top = 205, right = 360, bottom = 235),
            OcrLineBox("গ. চিনি ও পানি", left = 100, top = 245, right = 330, bottom = 275),
            OcrLineBox("ঘ. বালি ও পানি", left = 100, top = 285, right = 340, bottom = 315)
        )
        val mcqOut = BookLayoutFormatter.formatStructuredBookLines(mcqLines, unwrapParagraphs = true, isBengaliMode = true)
        assertTrue("MCQ question should unwrap:\n$mcqOut", mcqOut.contains("বিবেচিত হয়?"))
        assertTrue("MCQ options should stay on separate lines:\n$mcqOut", mcqOut.contains("খ. ভিনেগার ও পানি\nগ. চিনি ও পানি"))

        // 2. Formal Letter
        val letterLines = listOf(
            OcrLineBox("তারিখ: ১৪ ডিসেম্বর ২০২৬", left = 100, top = 60, right = 380, bottom = 90),
            OcrLineBox("বরাবর", left = 100, top = 105, right = 210, bottom = 135),
            OcrLineBox("প্রধান শিক্ষক", left = 100, top = 145, right = 300, bottom = 175),
            OcrLineBox("বিষয়: তিন দিনের ছুটির জন্য আবেদন।", left = 100, top = 195, right = 540, bottom = 225),
            OcrLineBox("জনাব,", left = 100, top = 245, right = 200, bottom = 275),
            OcrLineBox("বিনীত নিবেদন এই যে, আমি আপনার বিদ্যালয়ের অষ্টম শ্রেণির একজন", left = 100, top = 290, right = 940, bottom = 320),
            OcrLineBox("নিয়মিত শিক্ষার্থী।", left = 100, top = 330, right = 340, bottom = 360),
            OcrLineBox("বিনীত", left = 100, top = 390, right = 200, bottom = 420)
        )
        val letterOut = BookLayoutFormatter.formatStructuredBookLines(letterLines, unwrapParagraphs = true, isBengaliMode = true)
        assertTrue("Letter header lines should stay distinct:\n$letterOut", letterOut.contains("বরাবর") && letterOut.contains("প্রধান শিক্ষক"))
        assertTrue("Letter body should unwrap cleanly:\n$letterOut", letterOut.contains("একজন নিয়মিত শিক্ষার্থী\u0964"))

        // 3. Table of Contents
        val tocLines = listOf(
            OcrLineBox("সূচিপত্র", left = 400, top = 50, right = 560, bottom = 85),
            OcrLineBox("সততার পুরস্কার ........ ১২", left = 100, top = 110, right = 900, bottom = 140),
            OcrLineBox("মিনু ............ ২৪", left = 100, top = 150, right = 900, bottom = 180),
            OcrLineBox("নীল নদ আর পিরামিডের দেশ ..... ৩৮", left = 100, top = 190, right = 900, bottom = 220)
        )
        val tocOut = BookLayoutFormatter.formatStructuredBookLines(tocLines, unwrapParagraphs = true, isBengaliMode = true)
        assertTrue("TOC should clean dot leaders cleanly:\n$tocOut", tocOut.contains("সততার পুরস্কার — ১২"))
        assertTrue("TOC entries should stay 1 per line:\n$tocOut", tocOut.contains("মিনু — ২৪\nনীল নদ আর পিরামিডের দেশ — ৩৮"))
    }

    @Test
    fun masksDenseDiagramsWhileSparingNormalTextLines() {
        val w = 320
        val h = 360
        val gray = IntArray(w * h) { 255 }

        // Top region (y=20..120): crisp horizontal text bands separated by clear white line gaps
        for (lineY in listOf(30, 60, 90)) {
            for (y in lineY until lineY + 10) {
                for (x in 30 until 290 step 3) {
                    gray[y * w + x] = 20
                    gray[y * w + x + 1] = 20
                }
            }
        }

        // Bottom region (y=160..320, x=60..260): dense hatched/solid figure (>3x3 tiles, no horizontal white rows)
        for (y in 160 until 320) {
            for (x in 60 until 260) {
                if ((x + y) % 2 == 0 || y % 3 == 0) {
                    gray[y * w + x] = 25
                }
            }
        }

        PageImagePreprocessor.maskDenseDiagramsInPlace(gray, w, h)

        // Text pixel must survive unmasked
        assertEquals("Normal text line pixel should stay dark", 20, gray[35 * w + 33])
        // Center of dense diagram must be masked to pure white (255)
        assertEquals("Dense diagram core should be masked white", 255, gray[240 * w + 160])
    }

    @Test
    fun estimatesSpineCurveShiftsAndSparesFlatPages() {
        val gridW = 240
        val gridH = 180

        // 1. Flat straight horizontal lines -> all zero shifts
        val flatGrid = BooleanArray(gridW * gridH)
        for (baseY in listOf(30, 60, 90, 120, 150)) {
            for (dy in 0..2) {
                for (x in 15 until 225) {
                    flatGrid[(baseY + dy) * gridW + x] = true
                }
            }
        }
        val flatShifts = PageImagePreprocessor.estimateVerticalStripShifts(flatGrid, gridW, gridH)
        assertTrue("Flat page should keep zero shifts: ${flatShifts.toList()}", flatShifts.all { it == 0f })

        // 2. Curved spine dip near right side (shifts downward by ~6 rows on rightmost strip)
        val curvedGrid = BooleanArray(gridW * gridH)
        for (baseY in listOf(35, 65, 95, 125)) {
            for (x in 15 until 225) {
                val t = (x - 120).coerceAtLeast(0).toFloat() / 105f
                val offset = (t * t * 7f).roundToInt()
                for (dy in 0..2) {
                    val y = (baseY + offset + dy).coerceIn(0, gridH - 1)
                    curvedGrid[y * gridW + x] = true
                }
            }
        }
        val curvedShifts = PageImagePreprocessor.estimateVerticalStripShifts(curvedGrid, gridW, gridH)
        assertTrue(
            "Curved edge should detect positive downward shift relative to center: ${curvedShifts.toList()}",
            curvedShifts.last() >= 3f
        )
    }

    @Test
    fun autoDetectsTwoColumnProseWithoutScramblingComparisonTables() {
        // 1. Auto 2-column prose (twoColumnMode = false!)
        val twoColProse = listOf(
            OcrLineBox("বাংলা সাহিত্যের ইতিহাস", left = 300, top = 30, right = 700, bottom = 65),
            // Left col
            OcrLineBox("প্রাচীন যুগের একমাত্র নির্ভরযোগ্য", left = 60, top = 110, right = 450, bottom = 140),
            OcrLineBox("নিদর্শন চর্যাপদ বহু ভাষাবিদ", left = 60, top = 150, right = 445, bottom = 180),
            OcrLineBox("পণ্ডিতদের গবেষণায় এটি", left = 60, top = 190, right = 440, bottom = 220),
            OcrLineBox("প্রতিষ্ঠিত হয়েছে।", left = 60, top = 230, right = 260, bottom = 260),
            // Right col
            OcrLineBox("মধ্যযুগের সাহিত্যে মঙ্গলকাব্য", left = 540, top = 110, right = 940, bottom = 140),
            OcrLineBox("ও বৈষ্ণব পদাবলির ধারা বিশেষ", left = 540, top = 150, right = 935, bottom = 180),
            OcrLineBox("স্থান দখল করে আছে সময়ের", left = 540, top = 190, right = 930, bottom = 220),
            OcrLineBox("সাথে সাথে এটি বিকশিত হয়।", left = 540, top = 230, right = 820, bottom = 260)
        )
        val proseOut = BookLayoutFormatter.formatStructuredBookLines(
            lines = twoColProse,
            unwrapParagraphs = true,
            twoColumnMode = false,
            isBengaliMode = true
        )
        val leftPos = proseOut.indexOf("প্রতিষ্ঠিত হয়েছে।")
        val rightPos = proseOut.indexOf("মধ্যযুগের সাহিত্যে")
        assertTrue("Auto 2-column should finish left col before right col:\n$proseOut", leftPos in 0 until rightPos)

        // 2. Comparison Table (paired columns on same baseline) should format with " | " dividers
        val tableBoxes = listOf(
            OcrLineBox("উদ্ভিদ ও প্রাণী কোষের পার্থক্য", left = 260, top = 40, right = 740, bottom = 75),
            OcrLineBox("উদ্ভিদ কোষ", left = 100, top = 110, right = 300, bottom = 140),
            OcrLineBox("প্রাণী কোষ", left = 550, top = 110, right = 740, bottom = 140),
            OcrLineBox("কোষ প্রাচীর থাকে", left = 100, top = 155, right = 340, bottom = 185),
            OcrLineBox("কোষ প্রাচীর নেই", left = 550, top = 155, right = 780, bottom = 185),
            OcrLineBox("প্লাস্টিড আছে", left = 100, top = 200, right = 290, bottom = 230),
            OcrLineBox("প্লাস্টিড নেই", left = 550, top = 200, right = 740, bottom = 230),
            OcrLineBox("ক্লোরোপ্লাস্ট থাকে", left = 100, top = 245, right = 340, bottom = 275),
            OcrLineBox("সেন্ট্রোসোম থাকে", left = 550, top = 245, right = 790, bottom = 275)
        )
        val tableOut = BookLayoutFormatter.formatStructuredBookLines(
            lines = tableBoxes,
            unwrapParagraphs = true,
            twoColumnMode = false,
            isBengaliMode = true
        )
        assertTrue("Comparison table should keep pipe-aligned rows:\n$tableOut", tableOut.contains("উদ্ভিদ কোষ | প্রাণী কোষ"))
        assertTrue("Table cells should survive postProcessOfflineText:\n$tableOut", tableOut.contains("কোষ প্রাচীর থাকে | কোষ প্রাচীর নেই"))
    }

    @Test
    fun formatsCalloutBoxesBoardQuestionsMarksAndInlineMcqRows() {
        val boxes = listOf(
            // Inset callout box
            OcrLineBox("জানা আছে কি?", left = 220, top = 40, right = 450, bottom = 70),
            OcrLineBox("│ বিশুদ্ধ পানির pH ৭ হয়ে থাকে।", left = 220, top = 80, right = 680, bottom = 110),
            // Board exam creative question + sub-question with trailing mark cell + 2-up MCQ
            OcrLineBox("সৃজনশীল প্রশ্ন ১:", left = 80, top = 160, right = 320, bottom = 190),
            OcrLineBox("[ঢাকা বোর্ড ২০২৪]", left = 80, top = 200, right = 310, bottom = 230),
            OcrLineBox("ক. দ্রবণ কী?", left = 80, top = 245, right = 260, bottom = 275),
            OcrLineBox("১", left = 890, top = 245, right = 910, bottom = 275),
            OcrLineBox("ক. পানি", left = 80, top = 300, right = 220, bottom = 330),
            OcrLineBox("খ. তেল", left = 520, top = 300, right = 660, bottom = 330),
            OcrLineBox("গ. চিনি", left = 80, top = 340, right = 220, bottom = 370),
            OcrLineBox("ঘ. বালি", left = 520, top = 340, right = 660, bottom = 370)
        )

        val out = BookLayoutFormatter.formatStructuredBookLines(
            lines = boxes,
            unwrapParagraphs = true,
            twoColumnMode = false,
            isBengaliMode = true
        )

        assertTrue("Callout header should be preserved:\n$out", out.contains("জানা আছে কি?"))
        assertTrue("Box border pipe should be stripped cleanly:\n$out", out.contains("বিশুদ্ধ পানির pH ৭") && !out.contains("│"))
        assertTrue("Board exam tag should stay intact:\n$out", out.contains("[ঢাকা বোর্ড ২০২৪]"))
        assertTrue("Far-right mark cell should convert to [মান: ১]:\n$out", out.contains("ক. দ্রবণ কী? [মান: ১]"))
        assertTrue("2-up inline MCQ should split onto separate lines:\n$out", out.contains("ক. পানি\nখ. তেল\nগ. চিনি\nঘ. বালি"))
    }

    @Test
    fun appliesChemistryAndAlgebraSymbolsOnlyInScienceMathContext() {
        val scienceRaw = "সমীকরণ: H2O + CO2 ও H2SO4 বিক্রিয়ায় x2 + y2 = z2 এবং ২৫০সেলসিয়াস তাপমাত্রায় লবন দ্রবনীয় হয়। মোট ক্ষেত্রফল 25 cm2।"
        val scienceFixed = BookLayoutFormatter.postProcessOfflineText(scienceRaw, isBengaliMode = true)

        assertTrue("Expected H₂O:\n$scienceFixed", scienceFixed.contains("H₂O"))
        assertTrue("Expected CO₂:\n$scienceFixed", scienceFixed.contains("CO₂"))
        assertTrue("Expected H₂SO₄:\n$scienceFixed", scienceFixed.contains("H₂SO₄"))
        assertTrue("Expected x² + y² = z²:\n$scienceFixed", scienceFixed.contains("x² + y² = z²"))
        assertTrue("Expected 25 cm²:\n$scienceFixed", scienceFixed.contains("25 cm²"))
        assertTrue("Expected ২৫° সেলসিয়াস:\n$scienceFixed", scienceFixed.contains("২৫° সেলসিয়াস"))
        assertTrue("Expected লবণ:\n$scienceFixed", scienceFixed.contains("লবণ"))
        assertTrue("Expected দ্রবণীয়:\n$scienceFixed", scienceFixed.contains("দ্রবণীয়"))

        // Non-science prose with round numbers and room/label codes like B2 must stay untouched
        val literaryRaw = "ক্লাসের B2 কক্ষে ১০০ সেলসিয়াস নয়, সুন্দর গল্প পড়া হয়েছিল।"
        val literaryFixed = BookLayoutFormatter.postProcessOfflineText(literaryRaw, isBengaliMode = true)

        assertTrue("Room label B2 must not become B²:\n$literaryFixed", literaryFixed.contains("B2"))
        assertTrue("Round 100 must not become 10°:\n$literaryFixed", literaryFixed.contains("১০০ সেলসিয়াস"))
    }

    @Test
    fun stitchesMultiPageParagraphsSeamlesslyUnlessSentenceCompleteOrNewBlock() {
        // Case 1: Incomplete sentence at end of Page 1 + continuing prose on Page 2 -> smooth join without divider
        val stitched = BookLayoutFormatter.stitchMultiPageTexts(
            existingText = "সেকালে আরব দেশে তিনটি লোক ছিল এবং তাহাদের প্রত্যেকের",
            nextPageText = "একটি বিশেষ পরীক্ষা নেওয়া হইয়াছিল।",
            nextPageNumber = 2,
            isBengaliUi = true
        )
        assertTrue(
            "Incomplete sentence should join seamlessly:\n$stitched",
            stitched == "সেকালে আরব দেশে তিনটি লোক ছিল এবং তাহাদের প্রত্যেকের একটি বিশেষ পরীক্ষা নেওয়া হইয়াছিল।"
        )

        // Case 2: Complete sentence at end of Page 1 -> clean page divider inserted
        val divided = BookLayoutFormatter.stitchMultiPageTexts(
            existingText = "প্রথম পাতার গল্প এখানেই শেষ হলো।",
            nextPageText = "দ্বিতীয় পাতায় নতুন অংশ শুরু হলো।",
            nextPageNumber = 2,
            isBengaliUi = true
        )
        assertTrue(
            "Completed sentence should insert clean page divider:\n$divided",
            divided.contains("--- পাতা 2 ---")
        )

        // Case 3: Incomplete line followed by a new Chapter heading -> clean page divider inserted
        val headingDivided = BookLayoutFormatter.stitchMultiPageTexts(
            existingText = "শেষের টীকা অংশ",
            nextPageText = "অধ্যায় ২: পদার্থের অবস্থা",
            nextPageNumber = 2,
            isBengaliUi = true
        )
        assertTrue(
            "New structural block should insert page divider:\n$headingDivided",
            headingDivided.contains("--- পাতা 2 ---")
        )
    }

    @Test
    fun detectsSparseGeometricDiagramWhileRejectingConnectedTextBands() {
        val w = 360
        val h = 420
        val gray = IntArray(w * h) { 255 }

        // Top section (y=25..110): dense multi-line printed text blocks with >= 10 letter transitions per row
        for (lineTop in listOf(30, 56, 82)) {
            for (y in lineTop until lineTop + 11) {
                for (x in 30 until 320) {
                    if ((x % 12) < 6) {
                        gray[y * w + x] = 20
                    }
                }
            }
        }
        // Bridge text lines vertically with a faint smudge to test looksLikeTouchedTextParagraph guard
        for (y in 40 until 90) {
            gray[y * w + 32] = 20
        }

        // Bottom section (y=170..320, x=80..270): sparse crisp geometric triangle (2px edges)
        fun drawThickPixel(px: Int, py: Int) {
            for (dy in -1..1) {
                for (dx in -1..1) {
                    val nx = px + dx
                    val ny = py + dy
                    if (nx in 0 until w && ny in 0 until h) {
                        gray[ny * w + nx] = 22
                    }
                }
            }
        }
        for (x in 85..265) {
            drawThickPixel(x, 315)
        }
        for (y in 175..315) {
            val t = (y - 175f) / 140f
            val leftX = (175f - t * 90f).roundToInt()
            val rightX = (175f + t * 90f).roundToInt()
            drawThickPixel(leftX, y)
            drawThickPixel(rightX, y)
        }

        val detected = PageFigureExtractor.detectFigureBoxes(gray, w, h)
        assertEquals("Expected exactly 1 geometric figure box, got $detected", 1, detected.size)
        val fig = detected.first()
        assertTrue("Figure top should be in triangle region (>= 140), was ${fig.top}", fig.top >= 140)
        assertTrue("Figure bottom should cover triangle base (>= 305), was ${fig.bottom}", fig.bottom >= 305)
    }

    @Test
    fun classifiesLineDiagramsAsSketchAndHalftonePhotosAsPhoto() {
        val total = 120 * 120

        // 1. Clean white-paper line diagram -> SKETCH
        val sketchGray = IntArray(total) { idx ->
            val x = idx % 120
            val y = idx / 120
            if (x == 60 || y == 60 || abs(x - y) <= 1) 25 else 242
        }
        assertEquals(FigureRenderMode.SKETCH, PageFigureExtractor.classifyFigureStyle(sketchGray))

        // 2. Shaded halftone/continuous-tone photo -> PHOTO
        val photoGray = IntArray(total) { idx ->
            118 + (idx % 64)
        }
        assertEquals(FigureRenderMode.PHOTO, PageFigureExtractor.classifyFigureStyle(photoGray))
    }

    @Test
    fun sculptSketchPixelsCarvesShadowGrainAndBridgesMicroGaps() {
        val w = 48
        val h = 48
        // Uneven warm-shaded paper background (180..228)
        val gray = IntArray(w * h) { idx ->
            val x = idx % w
            185 + ((x * 40) / w)
        }
        // Single 1px isolated dust speck at (5, 5)
        gray[5 * w + 5] = 40

        // Crisp 1px horizontal ink line at y = 24, x = 10..36 with a 1px hairline break at x = 22
        for (x in 10..36) {
            if (x != 22) {
                gray[24 * w + x] = 24
            }
        }

        val argb = PageFigureExtractor.sculptSketchPixels(gray, w, h)

        val bgAlpha = (argb[40 * w + 40] ushr 24) and 0xFF
        val dustAlpha = (argb[5 * w + 5] ushr 24) and 0xFF
        val strokeAlpha = (argb[24 * w + 21] ushr 24) and 0xFF
        val bridgedAlpha = (argb[24 * w + 22] ushr 24) and 0xFF

        assertEquals("Shaded paper background should carve cleanly to transparent", 0, bgAlpha)
        assertEquals("Isolated 1px dust noise speck should be despeckled", 0, dustAlpha)
        assertTrue("Ink stroke pixel must keep strong alpha ($strokeAlpha)", strokeAlpha >= 140)
        assertTrue("1px hairline break along stroke should be micro-bridged ($bridgedAlpha)", bridgedAlpha >= 110)
    }

    @Test
    fun parsesUpdatesRemovesReattachesAndSanitizesInlineFigureMarkers() {
        val raw = "উপরের অনুচ্ছেদ।\n\n[[FIG:f1a2b3c4d5e6|sketch|320x240|ত্রিভুজ]]\n\nনিচের অনুচ্ছেদ।"
        val blocks = FigureDocumentParser.parseDocumentBlocks(raw)

        assertEquals(3, blocks.size)
        assertTrue(blocks[0] is DocumentBlock.TextBlock)
        assertTrue(blocks[1] is DocumentBlock.FigureBlock)
        assertTrue(blocks[2] is DocumentBlock.TextBlock)

        val fig = (blocks[1] as DocumentBlock.FigureBlock).figure
        assertEquals("f1a2b3c4d5e6", fig.id)
        assertEquals(FigureRenderMode.SKETCH, fig.mode)
        assertEquals("ত্রিভুজ", fig.caption)

        val plainBn = FigureDocumentParser.toPlainReadableText(raw, isBengaliUi = true)
        assertTrue("Plain BN text should show readable marker:\n$plainBn", plainBn.contains("[চিত্র: ত্রিভুজ]"))
        assertFalse("Plain text must not leak raw marker syntax", plainBn.contains("[[FIG:"))

        val toggled = FigureDocumentParser.updateFigureMode(raw, "f1a2b3c4d5e6", FigureRenderMode.PHOTO)
        assertTrue(toggled.contains("[[FIG:f1a2b3c4d5e6|photo|320x240|ত্রিভুজ]]"))

        val reattached = FigureDocumentParser.reattachFigures(raw, plainBn.replace("উপরের", "সংশোধিত"))
        assertTrue(reattached.contains("সংশোধিত অনুচ্ছেদ।"))
        assertTrue(reattached.contains("[[FIG:f1a2b3c4d5e6|sketch|320x240|ত্রিভুজ]]"))

        val removed = FigureDocumentParser.removeFigureFromText(raw, "f1a2b3c4d5e6")
        assertFalse(FigureDocumentParser.containsFigures(removed))
        assertTrue(removed.contains("উপরের অনুচ্ছেদ।") && removed.contains("নিচের অনুচ্ছেদ।"))
    }

    @Test
    fun preservesInlineFigureTokensAtExactVerticalPositionThroughBookLayoutFormatter() {
        val figToken = "[[FIG:geom99887766|sketch|400x260|]]"
        val boxes = listOf(
            OcrLineBox("চিত্রটি লক্ষ্য করে নিচের প্রশ্নগুলোর উত্তর দাও।", left = 80, top = 80, right = 880, bottom = 115),
            OcrLineBox(figToken, left = 180, top = 150, right = 580, bottom = 410, paraBreakAfter = true),
            OcrLineBox("ক. উদ্দীপকের ত্রিভুজটির ক্ষেত্রফল নির্ণয় করো।", left = 80, top = 445, right = 840, bottom = 480)
        )

        val formatted = BookLayoutFormatter.formatStructuredBookLines(
            lines = boxes,
            unwrapParagraphs = true,
            twoColumnMode = false,
            isBengaliMode = true
        )

        val topIdx = formatted.indexOf("উত্তর দাও")
        val figIdx = formatted.indexOf(figToken)
        val botIdx = formatted.indexOf("ক. উদ্দীপকের")

        assertTrue("Top paragraph missing:\n$formatted", topIdx >= 0)
        assertTrue("Figure token corrupted or missing:\n$formatted", figIdx > topIdx)
        assertTrue("Bottom question should follow figure:\n$formatted", botIdx > figIdx)
    }

    @Test
    fun stripsTopMarginNoiseOnEnglishPagesAndLeftSideLatinDiagramGibberish() {
        fun w(t: String, conf: Float, left: Int, top: Int, right: Int) =
            RawOcrWord(text = t, conf = conf, left = left, top = top, right = right, bottom = top + 28)

        val englishPageWithNoise = listOf(
            RawOcrLine(listOf(w("SF", 52f, 40, 20, 80)), lineConf = 52f, left = 40, top = 20, right = 80, bottom = 48),
            RawOcrLine(listOf(w("£", 45f, 40, 60, 65)), lineConf = 45f, left = 40, top = 60, right = 65, bottom = 88),
            RawOcrLine(listOf(w("#", 49f, 40, 100, 65)), lineConf = 49f, left = 40, top = 100, right = 65, bottom = 128),
            RawOcrLine(
                listOf(
                    w("Cristiano", 93f, 80, 160, 210),
                    w("Ronaldo", 94f, 220, 160, 330),
                    w("scored", 92f, 340, 160, 440),
                    w("twio", 82f, 450, 160, 510),
                    w("goals.", 93f, 520, 160, 610)
                ),
                lineConf = 90f, left = 80, top = 160, right = 610, bottom = 190
            ),
            RawOcrLine(
                listOf(
                    w("I'was", 81f, 80, 210, 150),
                    w("watching", 92f, 160, 210, 280),
                    w("mto", 78f, 290, 210, 340),
                    w("the", 94f, 350, 210, 400),
                    w("bridge.", 92f, 410, 210, 500)
                ),
                lineConf = 88f, left = 80, top = 210, right = 500, bottom = 240
            )
        )

        val filteredEn = OfflineTesseractOcr.filterExtractedLines(
            rawLines = englishPageWithNoise,
            isBengaliMode = true,
            twoColumnMode = false
        )
        val formattedEn = BookLayoutFormatter.formatStructuredBookLines(
            lines = filteredEn,
            unwrapParagraphs = true,
            twoColumnMode = false,
            isBengaliMode = true
        )

        assertFalse("Top symbol £ must be dropped:\n$formattedEn", formattedEn.contains("£"))
        assertFalse("Top symbol # must be dropped:\n$formattedEn", formattedEn.contains("#"))
        assertFalse("Low-conf orphan SF must be dropped:\n$formattedEn", formattedEn.contains("\nSF\n") || formattedEn.startsWith("SF"))
        assertTrue("twio -> two:\n$formattedEn", formattedEn.contains("two goals."))
        assertTrue("I'was -> I was and mto the -> into the:\n$formattedEn", formattedEn.contains("I was watching into the bridge."))

        // Bengali line with left-edge diagram gibberish prefix
        val bengaliWithLeftNoise = listOf(
            RawOcrLine(
                listOf(
                    w("৬", 68f, 40, 100, 60),
                    w("রও", 64f, 70, 100, 105),
                    w("BIC", 62f, 120, 100, 170),
                    w("La", 59f, 180, 100, 215),
                    w("ofl", 55f, 225, 100, 265),
                    w("gal", 60f, 275, 100, 315),
                    w("Sell", 61f, 325, 100, 380),
                    w("ডায়াবেটিস", 92f, 520, 100, 670),
                    w("নিয়ন্ত্রণ", 91f, 680, 100, 810),
                    w("করা", 93f, 820, 100, 880),
                    w("জরুরি।", 92f, 890, 100, 960)
                ),
                lineConf = 78f, left = 40, top = 100, right = 960, bottom = 130
            )
        )
        val filteredBn = OfflineTesseractOcr.filterExtractedLines(bengaliWithLeftNoise, isBengaliMode = true, twoColumnMode = false)
        val formattedBn = BookLayoutFormatter.formatStructuredBookLines(filteredBn, unwrapParagraphs = true, isBengaliMode = true)
        assertTrue("Genuine Bengali prose must survive:\n$formattedBn", formattedBn.contains("ডায়াবেটিস নিয়ন্ত্রণ করা জরুরি।"))
        assertFalse("Left-edge gibberish BIC/ofl/gal/Sell must be trimmed:\n$formattedBn", formattedBn.contains("BIC") || formattedBn.contains("ofl") || formattedBn.contains("Sell"))
    }

    @Test
    fun repairsSequentialEnglishListMarkersAndMisreadBengaliBullets() {
        val mixedRearrange = listOf(
            OcrLineBox("(a) They played together for a youth club.", left = 80, top = 80, right = 820, bottom = 110),
            OcrLineBox("(৮) Cristiano Ronaldo once shared his story.", left = 80, top = 120, right = 820, bottom = 150),
            OcrLineBox("(০) He revealed his gratitude.", left = 80, top = 160, right = 700, bottom = 190),
            OcrLineBox("(৫) Years later a journalist visited Albert.", left = 80, top = 200, right = 820, bottom = 230),
            OcrLineBox("(6) Cristiano was accepted into the Academy.", left = 80, top = 240, right = 840, bottom = 270),
            OcrLineBox("(f) Instead of scoring he passed the ball.", left = 80, top = 280, right = 820, bottom = 310),
            OcrLineBox("(8) In the game Cristiano scored the first goal.", left = 80, top = 320, right = 850, bottom = 350),
            OcrLineBox("(h) This act of selflessness inspired all.", left = 80, top = 360, right = 820, bottom = 390),
            OcrLineBox("(i) Albert smiled and replied kindly.", left = 80, top = 400, right = 780, bottom = 430),
            OcrLineBox("0) The journalist asked how he managed it all.", left = 80, top = 440, right = 850, bottom = 470)
        )

        val formattedList = BookLayoutFormatter.formatStructuredBookLines(
            lines = mixedRearrange,
            unwrapParagraphs = true,
            twoColumnMode = false,
            isBengaliMode = true
        )
        assertTrue("Expected (b) repaired:\n$formattedList", formattedList.contains("(b) Cristiano"))
        assertTrue("Expected (c) repaired:\n$formattedList", formattedList.contains("(c) He revealed"))
        assertTrue("Expected (d) repaired:\n$formattedList", formattedList.contains("(d) Years later"))
        assertTrue("Expected (e) repaired:\n$formattedList", formattedList.contains("(e) Cristiano"))
        assertTrue("Expected (g) repaired:\n$formattedList", formattedList.contains("(g) In the game"))
        assertTrue("Expected (j) repaired:\n$formattedList", formattedList.contains("(j) The journalist"))

        val healthList = listOf(
            OcrLineBox("পায়ের যত্নে করণীয়:", left = 80, top = 80, right = 420, bottom = 110),
            OcrLineBox("• নিয়মিত পা পরিষ্কার রাখা।", left = 80, top = 120, right = 540, bottom = 150),
            OcrLineBox("& নরম বপড় দিয়ে পা মুছে ফেলা।", left = 80, top = 160, right = 600, bottom = 190),
            OcrLineBox("o তুকের খসখসে ভাব ও Com/Callus এড়িয়ে চলা।", left = 80, top = 200, right = 780, bottom = 230)
        )
        val formattedHealth = BookLayoutFormatter.formatStructuredBookLines(
            lines = healthList,
            unwrapParagraphs = true,
            twoColumnMode = false,
            isBengaliMode = true
        )
        assertTrue("Expected & bullet normalized:\n$formattedHealth", formattedHealth.contains("• নরম কাপড়"))
        assertTrue("Expected o bullet and তুকের/Com/Callus normalized:\n$formattedHealth", formattedHealth.contains("• ত্বকের খসখসে ভাব ও Corn/Callus"))
    }

    @Test
    fun repairsAssameseCharactersMedicalNonWordsAndEnglishOcrTypos() {
        val sampleBn = "ৰাঙালি চিকিৎসায় দাতের মাংশপেশী, দাত, পেরিওডেন্টাল রোগ ও প্যাসেজ্টি হলঃ l asked them."
        val fixedBn = BookLayoutFormatter.postProcessOfflineText(sampleBn, isBengaliMode = true)

        assertTrue("Assamese ৰ -> ব:\n$fixedBn", fixedBn.contains("বাঙালি"))
        assertTrue("দাতের -> দাঁতের & দাত -> দাঁত:\n$fixedBn", fixedBn.contains("দাঁতের") && fixedBn.contains("দাঁত,"))
        assertTrue("মাংশপেশী -> মাংসপেশী:\n$fixedBn", fixedBn.contains("মাংসপেশী"))
        assertTrue("পেরিওডেন্টাল -> পেরিওডন্টাল:\n$fixedBn", fixedBn.contains("পেরিওডন্টাল"))
        assertTrue("প্যাসেজ্টি -> প্যাসেজটি:\n$fixedBn", fixedBn.contains("প্যাসেজটি"))
        assertTrue("হলঃ -> হলো:\n$fixedBn", fixedBn.contains("হলো:"))
        assertTrue("l asked -> I asked:\n$fixedBn", fixedBn.contains("I asked them."))
    }

    @Test
    fun roundTripsNumberedSourcesAndWorkspaceOutputsSafely() {
        val initialSources = NoteWorkspaceCodec.appendSourcePaths(
            existingData = "",
            fallbackImagePath = "/tmp/page1.jpg",
            newPaths = listOf("/tmp/page2.jpg", "/tmp/page1.jpg", "/tmp/page3.jpg")
        )
        val parsedSources = NoteWorkspaceCodec.parseSourcePaths(initialSources, null)
        assertEquals(listOf("/tmp/page1.jpg", "/tmp/page2.jpg", "/tmp/page3.jpg"), parsedSources)

        val item1 = NoteOutputItem(
            id = "out1",
            kind = NoteOutputKind.PDF_EXPORT,
            label = "Chapter | 1\nNotes %100.pdf",
            filePath = "/data/outputs/note_1.pdf",
            createdAt = 123456789L
        )
        val item2 = NoteOutputItem(
            id = "out2",
            kind = NoteOutputKind.AI_SUMMARY,
            label = "Study Summary (AI)",
            textContent = "Line 1 | Pipe\nLine 2 % Done",
            createdAt = 987654321L
        )
        val merged = NoteWorkspaceCodec.prependOutput(listOf(item1), item2)
        val encoded = NoteWorkspaceCodec.encodeOutputs(merged)
        val decoded = NoteWorkspaceCodec.parseOutputs(encoded)

        assertEquals(2, decoded.size)
        assertEquals(item2, decoded[0])
        assertEquals(item1, decoded[1])
    }

    @Test
    fun detectsBorderedTableGridsErasesRuleLinesAndSkipsFigureExtraction() {
        val w = 480
        val h = 320
        val gray = IntArray(w * h) { 255 }

        val colBounds = listOf(40, 140, 260, 360, 440) // 4 columns
        val rowBounds = listOf(40, 100, 160, 220, 280) // 4 rows

        // Draw 2px grid borders
        for (ry in rowBounds) {
            for (dy in 0..1) {
                for (x in colBounds.first()..colBounds.last()) {
                    gray[(ry + dy) * w + x] = 20
                }
            }
        }
        for (cx in colBounds) {
            for (dx in 0..1) {
                for (y in rowBounds.first()..rowBounds.last()) {
                    gray[y * w + cx + dx] = 20
                }
            }
        }

        // Draw readable letter-like ink strokes inside every cell (avoiding border lines)
        for (r in 0 until rowBounds.lastIndex) {
            val yTop = rowBounds[r] + 18
            val yBot = rowBounds[r + 1] - 18
            for (c in 0 until colBounds.lastIndex) {
                val xStart = colBounds[c] + 14
                val xEnd = colBounds[c + 1] - 14
                for (x in xStart..xEnd step 6) {
                    for (y in yTop..yBot) {
                        gray[y * w + x] = 18
                        gray[y * w + x + 1] = 18
                    }
                }
            }
        }

        val grids = PageImagePreprocessor.detectBorderedTableGrids(gray, w, h)
        assertEquals("Should detect exactly 1 bordered table", 1, grids.size)
        val grid = grids[0]
        assertEquals("Should detect 4 columns", 4, grid.columnCount)
        assertEquals("Should detect 4 rows", 4, grid.rowCount)

        // Ensure figure extractor skips bordered text table so it stays editable text+box table
        val figures = PageFigureExtractor.detectFigureBoxes(gray, w, h)
        assertTrue("Bordered table must NOT be converted into a non-editable FigureBox: $figures", figures.isEmpty())

        // Erase rule lines for clean OCR while preserving interior character strokes
        PageImagePreprocessor.eraseTableBorderLinesForOcr(gray, w, h, grids)
        val erasedBorderMid = gray[100 * w + 200]
        val erasedVertMid = gray[130 * w + 140]
        val preservedCellInk = gray[70 * w + (colBounds[0] + 14)]
        assertTrue("Horizontal border rule pixel should be erased ($erasedBorderMid)", erasedBorderMid >= 200)
        assertTrue("Vertical divider pixel should be erased ($erasedVertMid)", erasedVertMid >= 200)
        assertTrue("Interior cell text ink must remain intact ($preservedCellInk)", preservedCellInk < 50)
    }

    @Test
    fun alignsFourColumnTablesAndParsesDocumentTableBlock() {
        val rawBoxes = listOf(
            OcrLineBox("পার্থক্য ও তালিকা:", left = 80, top = 40, right = 340, bottom = 72),
            OcrLineBox("ক্রমিক", left = 80, top = 95, right = 135, bottom = 122),
            OcrLineBox("বিষয়", left = 165, top = 95, right = 250, bottom = 122),
            OcrLineBox("সময়", left = 290, top = 95, right = 365, bottom = 122),
            OcrLineBox("কক্ষ", left = 400, top = 95, right = 470, bottom = 122),

            OcrLineBox("১", left = 85, top = 140, right = 110, bottom = 166),
            OcrLineBox("বাংলা", left = 165, top = 140, right = 240, bottom = 166),
            OcrLineBox("৯:০০", left = 290, top = 140, right = 355, bottom = 166),
            OcrLineBox("১০১", left = 400, top = 140, right = 455, bottom = 166),

            OcrLineBox("২", left = 85, top = 185, right = 110, bottom = 211),
            OcrLineBox("গণিত", left = 165, top = 185, right = 240, bottom = 211),
            OcrLineBox("১০:৩০", left = 290, top = 185, right = 360, bottom = 211),
            OcrLineBox("২০২", left = 400, top = 185, right = 455, bottom = 211)
        )

        val formatted = BookLayoutFormatter.formatStructuredBookLines(
            lines = rawBoxes,
            unwrapParagraphs = true,
            twoColumnMode = false,
            isBengaliMode = true
        )
        assertTrue("Should align 4 columns:\n$formatted", formatted.contains("ক্রমিক | বিষয় | সময় | কক্ষ"))
        assertTrue("Row 1 should align 4 columns:\n$formatted", formatted.contains("১ | বাংলা | ৯:০০ | ১০১"))
        assertTrue("Row 2 should align 4 columns:\n$formatted", formatted.contains("২ | গণিত | ১০:৩০ | ২০২"))

        val blocks = FigureDocumentParser.parseDocumentBlocks(formatted)
        val tableBlock = blocks.filterIsInstance<DocumentBlock.TableBlock>().firstOrNull()
        assertTrue("Expected DocumentBlock.TableBlock in parsed blocks:\n$blocks", tableBlock != null)
        assertEquals(3, tableBlock!!.rows.size)
        assertEquals(4, tableBlock.rows[0].size)
        assertEquals("গণিত", tableBlock.rows[2][1])
    }

    @Test
    fun formatsMixedZonesFillInBlanksFlowArrowsAndRefinesLatinLines() {
        val mixedBoxes = listOf(
            OcrLineBox("নিচের অংশটুকু মনোযোগ দিয়ে পড়ো এবং শূন্যস্থান পূরণ করো।", left = 80, top = 50, right = 880, bottom = 82),
            OcrLineBox("১. মানুষের দেহে ____ টি হাড় থাকে।", left = 80, top = 115, right = 680, bottom = 145),
            OcrLineBox("২. পানি হলো হাইড্রোজেন ও অক্সিজেনের .... যৌগ।", left = 80, top = 158, right = 740, bottom = 188),
            OcrLineBox("তাপ->বাষ্প=>মেঘ", left = 80, top = 220, right = 480, bottom = 250)
        )

        val formatted = BookLayoutFormatter.formatStructuredBookLines(
            lines = mixedBoxes,
            unwrapParagraphs = true,
            twoColumnMode = false,
            isBengaliMode = true
        )
        assertTrue("Fill-in underscores must normalize to ______:\n$formatted", formatted.contains("দেহে ______ টি"))
        assertTrue("Fill-in dots must normalize to ______:\n$formatted", formatted.contains("অক্সিজেনের ______ যৌগ"))
        assertTrue("Flowchart arrows must stay separated neatly:\n$formatted", formatted.contains("তাপ → বাষ্প ⇒ মেঘ"))

        // Duplicate running header + page number should be stripped on stitch
        val page1 = "জীববিজ্ঞান\n\nকোষ হলো জীবদেহের গঠন ও কাজের একক।"
        val page2 = "জীববিজ্ঞান\nপৃষ্ঠা ১২\nনতুন অধ্যায়ে টিস্যু সম্পর্কে আলোচনা করা হয়েছে।"
        val stitched = BookLayoutFormatter.stitchMultiPageTexts(page1, page2, nextPageNumber = 2, isBengaliUi = true)
        assertFalse("Duplicate top header should be stripped on page 2:\n$stitched", stitched.contains("পৃষ্ঠা ১২"))
        assertTrue("Page 2 body content must remain:\n$stitched", stitched.contains("নতুন অধ্যায়ে টিস্যু"))

        // Dual-engine Latin refinement replaces pure-Latin Tesseract line while keeping Bengali intact
        val tessLines = listOf(
            OcrLineBox("১. নিচের ইংরেজি বাক্যটি পড়ো:", left = 80, top = 60, right = 540, bottom = 92),
            OcrLineBox("(b) Cristlano Ronaldu owcd his succcss to Albert.", left = 80, top = 110, right = 780, bottom = 140)
        )
        val mlKitLatin = listOf(
            OcrLineBox("Cristiano Ronaldo owed his success to Albert.", left = 82, top = 111, right = 775, bottom = 139)
        )
        val merged = OfflineTesseractOcr.mergeDualEngineLatinLines(tessLines, mlKitLatin)
        assertEquals("১. নিচের ইংরেজি বাক্যটি পড়ো:", merged[0].text)
        assertEquals("(b) Cristiano Ronaldo owed his success to Albert.", merged[1].text)
    }

    @Test
    fun shadedCameraTextPagesNeverConvertToBlackAndWhiteFigures() {
        val w = 480
        val h = 640
        // Simulate dim indoor/cream-paper shadow gradient (luminance 122..165, well below old 155/162 cutoff!)
        val gray = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            (122 + (x * 26) / w + (y * 16) / h).coerceIn(115, 175)
        }

        // Draw 12 crisp thin printed text lines across two paragraphs (low ~7% ink density + 2px shadow smudge)
        val lineYs = listOf(60, 92, 124, 156, 188, 220, 290, 322, 354, 386, 418, 450)
        for (ly in lineYs) {
            for (y in ly until ly + 10) {
                for (x in 36 until w - 36) {
                    // Alternating thin glyph strokes with word gaps
                    if ((x % 18) < 4 && (x / 72) % 2 == 0 || (x % 15) < 3 && (x / 72) % 2 == 1) {
                        gray[y * w + x] = 28
                    }
                }
            }
        }

        val figures = PageFigureExtractor.detectFigureBoxes(gray, w, h)
        assertTrue(
            "Shaded printed text page must NEVER be swallowed as FigureBox(es), got: $figures",
            figures.isEmpty()
        )

        val denseMask = PageImagePreprocessor.detectDenseDiagramTileMask(gray, w, h)
        val maskedTileCount = denseMask.maskedTiles.count { it }
        assertEquals(
            "Dim/shaded text page must NOT trigger dense diagram masking ($maskedTileCount tiles)",
            0,
            maskedTileCount
        )
    }

    @Test
    fun textFirstFigureDetectionProtectsOcrProseAndTrimsFigureEdges() {
        val w = 480
        val h = 520
        val gray = IntArray(w * h) { 255 }

        // Top region (y=40..160): a solid shaded block containing real OCR text lines (must NOT become a figure)
        for (y in 40..160) {
            for (x in 50..430) {
                gray[y * w + x] = 95
            }
        }
        val knownText = listOf(
            OcrLineBox("বাংলাদেশের প্রধান নদী পদ্মা, মেঘনা ও যমুনা।", left = 62, top = 58, right = 418, bottom = 84),
            OcrLineBox("এসব নদী দেশের কৃষি ও অর্থনীতিতে গুরুত্বপূর্ণ ভূমিকা রাখে।", left = 62, top = 102, right = 418, bottom = 128),
            // Edge-grazing caption right below the bottom real diagram
            OcrLineBox("চিত্র ১: জ্যামিতিক ত্রিভুজ", left = 110, top = 376, right = 340, bottom = 402),
            // Tiny vertex label strictly inside the real diagram
            OcrLineBox("A", left = 225, top = 265, right = 240, bottom = 282)
        )

        // Bottom region (y=220..380, x=140..320): genuine solid geometric diagram grazing the caption edge
        for (y in 220..380) {
            for (x in 140..320) {
                val border = x <= 143 || x >= 317 || y <= 223 || y >= 377 || abs((x - 140) - (y - 220)) <= 2
                if (border) gray[y * w + x] = 20
            }
        }

        val detected = PageFigureExtractor.detectFigureBoxes(gray, w, h, knownTextBoxes = knownText)
        assertEquals("Only the genuine bottom diagram should be detected, NOT the top text box: $detected", 1, detected.size)
        val fig = detected[0]
        assertTrue("Figure must be the bottom diagram (top >= 200), was ${fig.top}", fig.top >= 200)
        assertTrue("Figure bottom must trim cleanly above the caption (<= 373), was ${fig.bottom}", fig.bottom <= 373)

        val positioned = PageFigureExtractor.PositionedExtractedFigure(
            ref = com.example.data.local.InlineFigureRef("diag11223344", FigureRenderMode.SKETCH, fig.width, fig.height),
            left = fig.left,
            top = fig.top,
            right = fig.right,
            bottom = fig.bottom
        )
        val cleaned = PageFigureExtractor.filterStrayTextInsideFigures(knownText, listOf(positioned))
        assertTrue("Prose lines and caption must remain intact", cleaned.any { it.text.contains("পদ্মা") } && cleaned.any { it.text.contains("চিত্র ১") })
        assertFalse("Tiny stray vertex label 'A' strictly inside figure should not duplicate", cleaned.any { it.text == "A" })
    }

    @Test
    fun placesSideBySideFigureAfterAdjacentParagraphWithoutSplittingSentence() {
        val figToken = "[[FIG:side11223344|sketch|220x200|]]"
        val boxes = listOf(
            OcrLineBox("মানুষের হৃদপিণ্ড একটি অত্যন্ত গুরুত্বপূর্ণ অঙ্গ এবং এটি", left = 40, top = 60, right = 460, bottom = 88),
            OcrLineBox("সারাক্ষণ সারা দেহে রক্ত সঞ্চালন করে থাকে এবং", left = 40, top = 100, right = 460, bottom = 128),
            OcrLineBox("আমাদের শরীরকে সুস্থ ও সচল রাখে।", left = 40, top = 140, right = 410, bottom = 168),
            // Figure sits horizontally beside the first paragraph (overlapping vertically y=68..210)
            OcrLineBox(figToken, left = 490, top = 68, right = 710, bottom = 210, paraBreakAfter = true),
            OcrLineBox("পরবর্তী অনুচ্ছেদে আমরা এর গঠন সম্পর্কে বিস্তারিত জানব।", left = 40, top = 230, right = 680, bottom = 258)
        )

        val formatted = BookLayoutFormatter.formatStructuredBookLines(
            lines = boxes,
            unwrapParagraphs = true,
            twoColumnMode = false,
            isBengaliMode = true
        )

        val paraEndIdx = formatted.indexOf("সুস্থ ও সচল রাখে।")
        val figIdx = formatted.indexOf(figToken)
        val nextParaIdx = formatted.indexOf("পরবর্তী অনুচ্ছেদে")

        assertTrue("First paragraph should stay joined seamlessly without figure splitting it:\n$formatted",
            formatted.contains("অঙ্গ এবং এটি সারাক্ষণ সারা দেহে রক্ত সঞ্চালন করে থাকে এবং আমাদের শরীরকে সুস্থ ও সচল রাখে।"))
        assertTrue("Side-by-side figure must appear after the first paragraph and before the next paragraph:\n$formatted",
            paraEndIdx in 0 until figIdx && figIdx < nextParaIdx)
    }

    @Test
    fun detectsAndErasesLowContrastBorderedTableOnCreamPaper() {
        val w = 440
        val h = 280
        // Cream/dim paper background (210) with faint table borders (168) above old hardcoded threshold 160
        val gray = IntArray(w * h) { 210 }
        val colBounds = listOf(40, 180, 320, 400) // 3 columns
        val rowBounds = listOf(40, 100, 170, 240) // 3 rows

        for (ry in rowBounds) {
            for (dy in 0..1) {
                for (x in colBounds.first()..colBounds.last()) {
                    gray[(ry + dy) * w + x] = 168
                }
            }
        }
        for (cx in colBounds) {
            for (dx in 0..1) {
                for (y in rowBounds.first()..rowBounds.last()) {
                    gray[y * w + cx + dx] = 168
                }
            }
        }
        for (r in 0 until rowBounds.lastIndex) {
            val yTop = rowBounds[r] + 16
            val yBot = rowBounds[r + 1] - 16
            for (c in 0 until colBounds.lastIndex) {
                val xStart = colBounds[c] + 14
                val xEnd = colBounds[c + 1] - 14
                for (x in xStart..xEnd step 7) {
                    for (y in yTop..yBot) {
                        gray[y * w + x] = 152
                        gray[y * w + x + 1] = 152
                    }
                }
            }
        }

        val grids = PageImagePreprocessor.detectBorderedTableGrids(gray, w, h)
        assertEquals("Should detect low-contrast bordered table on cream paper", 1, grids.size)
        assertEquals(3, grids[0].columnCount)
        assertEquals(3, grids[0].rowCount)

        PageImagePreprocessor.eraseTableBorderLinesForOcr(gray, w, h, grids)
        val erasedH = gray[100 * w + 250]
        val erasedV = gray[135 * w + 180]
        val intactInk = gray[70 * w + (colBounds[0] + 14)]
        assertTrue("Faint horizontal border should erase cleanly ($erasedH)", erasedH >= 200)
        assertTrue("Faint vertical divider should erase cleanly ($erasedV)", erasedV >= 200)
        assertTrue("Faint interior glyph ink must remain intact ($intactInk)", intactInk <= 160)
    }

    @Test
    fun convertsSingleStrayMidSentencePipeToDariWhilePreservingAdjacentTables() {
        val raw = listOf(
            "সে বাড়ি গেল | তারপর খেলো।",
            "",
            "ক্রমিক | নাম",
            "১ | রহিম",
            "",
            "ক | খ | গ"
        ).joinToString("\n")

        val processed = BookLayoutFormatter.postProcessOfflineText(raw, isBengaliMode = true)
        assertTrue(
            "Single stray pipe should become dari:\n$processed",
            processed.contains("গেল। তারপর খেলো।") && !processed.contains("গেল |")
        )
        assertTrue("Adjacent 2-column table rows must stay intact:\n$processed", processed.contains("ক্রমিক | নাম\n১ | রহিম"))
        assertTrue("3-column table line must stay intact:\n$processed", processed.contains("ক | খ | গ"))
    }

    @Test
    fun repairsAnchoredITrioMarkersAndCapitalizedMtoInto() {
        val boxes = listOf(
            OcrLineBox("(g) He helped the poor villagers.", left = 80, top = 80, right = 680, bottom = 110),
            OcrLineBox("(h) Everyone admired his kindness.", left = 80, top = 120, right = 680, bottom = 150),
            OcrLineBox("(1) Mto the night they kept praying.", left = 80, top = 160, right = 680, bottom = 190),
            OcrLineBox("(j) Morning brought peace to all.", left = 80, top = 200, right = 680, bottom = 230)
        )
        val formatted1 = BookLayoutFormatter.formatStructuredBookLines(boxes, unwrapParagraphs = true, isBengaliMode = true)
        assertTrue("Anchored (1) between (h) and (j) should repair to (i):\n$formatted1", formatted1.contains("(i) Into the night"))

        val boxesL = boxes.toMutableList().apply {
            this[2] = OcrLineBox("(l) Slowly he walked mto the room.", left = 80, top = 160, right = 680, bottom = 190)
        }
        val formattedL = BookLayoutFormatter.formatStructuredBookLines(boxesL, unwrapParagraphs = true, isBengaliMode = true)
        assertTrue("Anchored (l) should repair to (i) and lowercase mto -> into:\n$formattedL", formattedL.contains("(i) Slowly he walked into the room."))

        val boxesI = boxes.toMutableList().apply {
            this[2] = OcrLineBox("(I) Quietly he left the hall.", left = 80, top = 160, right = 680, bottom = 190)
        }
        val formattedI = BookLayoutFormatter.formatStructuredBookLines(boxesI, unwrapParagraphs = true, isBengaliMode = true)
        assertTrue("Anchored (I) should repair to (i):\n$formattedI", formattedI.contains("(i) Quietly he left the hall."))
    }

    @Test
    fun deleteAllSourceFilesOnlyRemovesFilesInsideScansDirectory() {
        val tempRoot = File.createTempFile("anomah_test_", "").apply {
            delete()
            mkdirs()
        }
        try {
            val scansDir = File(tempRoot, "scans").apply { mkdirs() }
            val inside1 = File(scansDir, "page_1.jpg").apply { writeText("img1") }
            val inside2 = File(scansDir, "page_2.jpg").apply { writeText("img2") }
            val outside = File(tempRoot, "external_keep.jpg").apply { writeText("keep") }

            val encoded = NoteWorkspaceCodec.encodeSourcePaths(
                listOf(inside1.absolutePath, outside.absolutePath)
            )
            NoteWorkspaceCodec.deleteAllSourceFiles(
                filesDir = tempRoot,
                sourcePathsData = encoded,
                fallbackImagePath = inside2.absolutePath
            )
            // Even when sourcePathsData is non-empty, fallbackImagePath is ignored if distinct; delete it explicitly via direct check too
            assertFalse("Source file inside scans/ must be deleted", inside1.exists())
            assertTrue("External file outside scans/ must NEVER be deleted", outside.exists())

            NoteWorkspaceCodec.deleteAllSourceFiles(
                filesDir = tempRoot,
                sourcePathsData = "",
                fallbackImagePath = inside2.absolutePath
            )
            assertFalse("Fallback source file inside scans/ must be deleted", inside2.exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun detectsAndFormatsSixNewOfflineDocumentLayoutsCleanly() {
        // 1. Recipe / Lab Procedure
        val recipeBoxes = listOf(
            OcrLineBox("উপকরণ:", left = 80, top = 40, right = 220, bottom = 70),
            OcrLineBox("১. চা পাতা ২ চামচ", left = 80, top = 82, right = 340, bottom = 110),
            OcrLineBox("২. পানি ২ কাপ", left = 80, top = 122, right = 300, bottom = 150),
            OcrLineBox("প্রস্তুত প্রণালি:", left = 80, top = 175, right = 290, bottom = 205),
            OcrLineBox("প্রথমে পানি ফুটিয়ে নিন এবং চা পাতা দিন।", left = 80, top = 216, right = 540, bottom = 244)
        )
        assertEquals(
            com.example.data.ocr.DetectedPageLayout.RECIPE_PROCEDURE,
            com.example.data.ocr.BookLayoutPatternEngine.detectPageLayout(recipeBoxes, 80, 760, 28f)
        )
        val recipeOut = BookLayoutFormatter.formatStructuredBookLines(recipeBoxes, unwrapParagraphs = true, isBengaliMode = true)
        assertTrue("Recipe ingredients heading should keep colon and spacing:\n$recipeOut", recipeOut.contains("উপকরণ:\n\n১. চা পাতা"))
        assertTrue("Recipe method header should keep colon and stay separated:\n$recipeOut", recipeOut.contains("\n\nপ্রস্তুত প্রণালি:"))

        // 2. Math Step-by-Step Solution
        val mathBoxes = listOf(
            OcrLineBox("সমাধান: x + 3 = 7", left = 80, top = 40, right = 380, bottom = 70),
            OcrLineBox("বা, x = 7 - 3", left = 80, top = 84, right = 310, bottom = 114),
            OcrLineBox("অতএব, x = 4", left = 80, top = 128, right = 290, bottom = 158),
            OcrLineBox("প্রমাণিত", left = 80, top = 172, right = 210, bottom = 202)
        )
        assertEquals(
            com.example.data.ocr.DetectedPageLayout.MATH_STEP_SOLUTION,
            com.example.data.ocr.BookLayoutPatternEngine.detectPageLayout(mathBoxes, 80, 760, 30f)
        )
        val mathOut = BookLayoutFormatter.formatStructuredBookLines(mathBoxes, unwrapParagraphs = true, isBengaliMode = true)
        assertTrue("Math steps must stay on separate lines:\n$mathOut", mathOut.contains("বা, x = 7 - 3\nঅতএব, x = 4"))

        // 3. Grammar Rule & Transformation Example
        val grammarBoxes = listOf(
            OcrLineBox("গঠন: Subject + verb + object", left = 80, top = 40, right = 480, bottom = 70),
            OcrLineBox("Active: He writes a letter.", left = 80, top = 84, right = 460, bottom = 114),
            OcrLineBox("Passive: A letter is written by him.", left = 80, top = 128, right = 540, bottom = 158),
            OcrLineBox("উদাহরণ: I read a book.", left = 80, top = 172, right = 420, bottom = 202)
        )
        assertEquals(
            com.example.data.ocr.DetectedPageLayout.GRAMMAR_RULE_EXAMPLE,
            com.example.data.ocr.BookLayoutPatternEngine.detectPageLayout(grammarBoxes, 80, 760, 30f)
        )
        val grammarOut = BookLayoutFormatter.formatStructuredBookLines(grammarBoxes, unwrapParagraphs = true, isBengaliMode = true)
        assertTrue("Active/Passive pairs must stay line-by-line:\n$grammarOut", grammarOut.contains("Active: He writes a letter.\nPassive: A letter is written by him."))

        // 4. Syllabus / Curriculum
        val syllabusBoxes = listOf(
            OcrLineBox("সিলেবাস: প্রথম সাময়িক", left = 80, top = 40, right = 390, bottom = 70),
            OcrLineBox("অধ্যায় ১: কোষ ও এর গঠন", left = 80, top = 88, right = 420, bottom = 118),
            OcrLineBox("নম্বর বণ্টন: ১০০", left = 80, top = 134, right = 320, bottom = 164)
        )
        assertEquals(
            com.example.data.ocr.DetectedPageLayout.SYLLABUS_CURRICULUM,
            com.example.data.ocr.BookLayoutPatternEngine.detectPageLayout(syllabusBoxes, 80, 760, 30f)
        )

        // 5. News Editorial Report
        val newsBoxes = listOf(
            OcrLineBox("নতুন শিক্ষাক্রম নিয়ে আলোচনা", left = 80, top = 40, right = 480, bottom = 76),
            OcrLineBox("নিজস্ব প্রতিবেদক, ঢাকা", left = 80, top = 92, right = 360, bottom = 120),
            OcrLineBox("রাজধানীতে গতকাল শিক্ষাবিদদের এক গুরুত্বপূর্ণ বৈঠক অনুষ্ঠিত হয়েছে এবং সেখানে", left = 80, top = 140, right = 740, bottom = 168),
            OcrLineBox("পাঠ্যবইয়ের মানোন্নয়ন ও মূল্যায়ন পদ্ধতি নিয়ে বিস্তারিত মতবিনিময় করা হয়।", left = 80, top = 180, right = 735, bottom = 208)
        )
        assertEquals(
            com.example.data.ocr.DetectedPageLayout.NEWS_EDITORIAL_REPORT,
            com.example.data.ocr.BookLayoutPatternEngine.detectPageLayout(newsBoxes, 80, 760, 28f)
        )

        // 6. Cash Memo / Bill Receipt
        val billBoxes = listOf(
            OcrLineBox("ক্যাশ মেমো", left = 80, top = 40, right = 240, bottom = 70),
            OcrLineBox("বিল নং: ১০৪৫", left = 80, top = 84, right = 290, bottom = 112),
            OcrLineBox("মোট টাকা: ৫২০", left = 80, top = 126, right = 300, bottom = 154),
            OcrLineBox("পরিশোধিত: ৫০০", left = 80, top = 168, right = 310, bottom = 196),
            OcrLineBox("বাকি: ২০", left = 80, top = 210, right = 220, bottom = 238)
        )
        assertEquals(
            com.example.data.ocr.DetectedPageLayout.TIMETABLE_BILL_RECEIPT,
            com.example.data.ocr.BookLayoutPatternEngine.detectPageLayout(billBoxes, 80, 760, 28f)
        )
    }

    @Test
    fun autoAttachesAdjacentFigureCaptionWithoutDuplicatingLine() {
        val figToken = "[[FIG:tri001|sketch|320x220|]]"
        val boxes = listOf(
            OcrLineBox("নিচের জ্যামিতিক চিত্রটি লক্ষ্য করো।", left = 60, top = 40, right = 540, bottom = 70),
            OcrLineBox(figToken, left = 140, top = 95, right = 460, bottom = 315),
            OcrLineBox("চিত্র ১: সমকোণী ত্রিভুজ", left = 180, top = 330, right = 420, bottom = 358),
            OcrLineBox("ক. অতিভুজের দৈর্ঘ্য নির্ণয় করো।", left = 60, top = 390, right = 520, bottom = 420)
        )
        val formatted = BookLayoutFormatter.formatStructuredBookLines(boxes, unwrapParagraphs = true, isBengaliMode = true)
        assertTrue(
            "Caption must be embedded inside figure marker:\n$formatted",
            formatted.contains("[[FIG:tri001|sketch|320x220|চিত্র ১: সমকোণী ত্রিভুজ]]")
        )
        val occurrences = Regex("চিত্র ১: সমকোণী ত্রিভুজ").findAll(formatted).count()
        assertEquals("Caption must appear cleanly once inside the figure card, not duplicated below:\n$formatted", 1, occurrences)
    }

    @Test
    fun repairsVisargaLabelsMixedDigitsMathOpsHyphensAndFuzzyHeaders() {
        val sample = "সমাধানঃ তাপমাত্রা ১0 ও 2০ এবং H2O এর মান x +- y != 0, a <= b >= c।"
        val fixed = BengaliOfflineDictionary.correctLine(sample, isScienceMathContext = true)
        assertTrue("সমাধানঃ -> সমাধান:\n$fixed", fixed.contains("সমাধান:"))
        assertTrue("Mixed digits ১0 -> ১০ and 2০ -> ২০:\n$fixed", fixed.contains("১০") && fixed.contains("২০"))
        assertTrue("H2O chemical formula kept as H₂O:\n$fixed", fixed.contains("H₂O"))
        assertTrue("Math operators polished (+- -> ±, != -> ≠, <= -> ≤, >= -> ≥):\n$fixed",
            fixed.contains("±") && fixed.contains("≠") && fixed.contains("≤") && fixed.contains("≥"))

        // Internal visarga words must stay untouched
        val visargaWord = BengaliOfflineDictionary.correctLine("দুঃখ ও নিঃশব্দ পরিবেশ।")
        assertTrue("Internal visarga must be preserved:\n$visargaWord", visargaWord.contains("দুঃখ") && visargaWord.contains("নিঃশব্দ"))

        // Mixed-mode English line-end hyphen rejoining
        val mixedHyphenBoxes = listOf(
            OcrLineBox("উদ্ভিদের খাদ্য তৈরির প্রক্রিয়াকে ইংরেজিতে photo-", left = 60, top = 50, right = 680, bottom = 80),
            OcrLineBox("synthesis বলা হয়।", left = 60, top = 92, right = 340, bottom = 122)
        )
        val rejoined = BookLayoutFormatter.formatStructuredBookLines(mixedHyphenBoxes, unwrapParagraphs = true, isBengaliMode = true)
        assertTrue("Split English hyphen in mixed mode should rejoin cleanly:\n$rejoined", rejoined.contains("photosynthesis"))

        // Fuzzy near-duplicate running header & trailing footer stripping
        val p1 = "বাংলাদেশের ইতিহাস\n\nপ্রথম অধ্যায়ে প্রাচীন বাংলার পরিচয় দেওয়া হয়েছে।"
        val p2 = "বাংলাদেশের ইতহাস\nPage 12 of 40\nপরবর্তী অধ্যায়ে মধ্যযুগের ইতিহাস আলোচিত হয়েছে।\n- 12 -"
        val stitched = BookLayoutFormatter.stitchMultiPageTexts(p1, p2, nextPageNumber = 2, isBengaliUi = true)
        assertFalse("Fuzzy duplicate header should be removed:\n$stitched", stitched.contains("ইতহাস"))
        assertFalse("Page X of Y header should be removed:\n$stitched", stitched.contains("Page 12 of 40"))
        assertFalse("Trailing footer '- 12 -' should be removed:\n$stitched", stitched.contains("- 12 -"))
        assertTrue("Page 2 body content must survive:\n$stitched", stitched.contains("মধ্যযুগের ইতিহাস"))
    }

    @Test
    fun detectsAllPhase3ExtendedDocumentFormatsCleanly() {
        val detect = { lines: List<OcrLineBox> ->
            com.example.data.ocr.BookLayoutPatternEngine.detectPageLayout(lines, 60, 760, 28f)
        }
        fun l(t: String, y: Int, w: Int = 520, h: Int = 28) = OcrLineBox(t, 60, y, 60 + w, y + h)

        assertEquals(
            com.example.data.ocr.DetectedPageLayout.ESSAY_ARTICLE,
            detect(listOf(l("ভূমিকা:", 40, 200), l("শিক্ষা জাতির মেরুদণ্ড এবং এর গুরুত্ব অপরিসীম।", 82, 680), l("উপসংহার:", 130, 200), l("তাই সবার শিক্ষা নিশ্চিত করা উচিত।", 172, 640)))
        )
        assertEquals(
            com.example.data.ocr.DetectedPageLayout.SONG_LYRIC_RHYME,
            detect(listOf(l("ধুয়া:", 40, 120), l("আমার সোনার বাংলা", 80, 260), l("আমি তোমায় ভালোবাসি", 120, 280), l("অন্তরা:", 180, 140), l("চিরদিন তোমার আকাশ", 220, 270)))
        )
        assertEquals(
            com.example.data.ocr.DetectedPageLayout.RELIGIOUS_VERSE_HADITH,
            detect(listOf(l("সূরা আল-ফাতিহা", 40, 260), l("আয়াত: ১", 80, 180), l("অর্থ: সমস্ত প্রশংসা আল্লাহর জন্য।", 120, 500)))
        )
        assertEquals(
            com.example.data.ocr.DetectedPageLayout.EMAIL_FORMAL,
            detect(listOf(l("From: alice@example.com", 40), l("To: bob@example.com", 80), l("Subject: Meeting Notes", 120), l("Dear Bob,", 170, 220), l("Best regards,", 240, 240)))
        )
        assertEquals(
            com.example.data.ocr.DetectedPageLayout.CV_BIODATA_FORM,
            detect(listOf(l("জীবনবৃত্তান্ত", 40, 220), l("জন্ম তারিখ: ১২/০৫/১৯৯৮", 82, 340), l("শিক্ষাগত যোগ্যতা: স্নাতক", 124, 360), l("অভিজ্ঞতা: ৩ বছর", 166, 280), l("ইমেইল: test@mail.com", 208, 340)))
        )
        assertEquals(
            com.example.data.ocr.DetectedPageLayout.FORM_BLANK_FIELDS,
            detect(listOf(l("নাম: ________________", 40, 380), l("রোল: ________________", 84, 380), l("স্বাক্ষর: ________________", 128, 380)))
        )
        assertEquals(
            com.example.data.ocr.DetectedPageLayout.TIMELINE_EVENTS,
            detect(listOf(l("১৯৫২ — ভাষা আন্দোলন", 40, 340), l("১৯৬৬ — ছয় দফা দাবি", 82, 340), l("১৯৬৯ — গণঅভ্যুত্থান", 124, 340), l("১৯৭১ — মহান মুক্তিযুদ্ধ", 166, 360)))
        )
        assertEquals(
            com.example.data.ocr.DetectedPageLayout.BIBLIOGRAPHY_INDEX,
            detect(listOf(l("গ্রন্থপঞ্জি", 40, 200), l("[1] হূমায়ূন আহমেদ, নন্দিত নরকে, ১৯৭২", 82, 540), l("[2] রবীন্দ্রনাথ ঠাকুর, গীতাঞ্জলি, ১৯১০", 124, 540)))
        )
        assertEquals(
            com.example.data.ocr.DetectedPageLayout.LEGAL_CONTRACT_CLAUSE,
            detect(listOf(l("ধারা ১: চুক্তির মেয়াদ দুই বছর হবে।", 40, 480), l("ধারা ২: উভয় পক্ষ শর্তাবলি মানবে।", 84, 480), l("সাক্ষী: প্রথম সাক্ষী", 130, 300)))
        )
        assertEquals(
            com.example.data.ocr.DetectedPageLayout.CREATIVE_QUESTION_CQ,
            detect(listOf(l("উদ্দীপক: একটি বিদ্যালয়ে বিজ্ঞান মেলা হলো।", 40, 620), l("ক. ত্বরণ কাকে বলে? [মান: ১]", 84, 460), l("খ. বেগ ও দ্রুতির পার্থক্য লেখো। [মান: ২]", 126, 520)))
        )
        assertEquals(
            com.example.data.ocr.DetectedPageLayout.FLOWCHART_MINDMAP,
            detect(listOf(l("সূর্যালোক → ক্লোরোফিল", 40, 320), l("CO₂ + পানি → গ্লুকোজ + O₂", 82, 380), l("শক্তি সঞ্চয় ⇒ বৃদ্ধি", 124, 300)))
        )
        assertEquals(
            com.example.data.ocr.DetectedPageLayout.BILINGUAL_DICTIONARY,
            detect(listOf(l("abandon (v.) — পরিত্যাগ করা", 40, 400), l("brave (adj.) — সাহসী", 82, 360), l("calm (adj.) — শান্ত", 124, 340)))
        )
        assertEquals(
            com.example.data.ocr.DetectedPageLayout.CHECKLIST_SLIDE,
            detect(listOf(l("[ ] বইটি পড়ো", 40, 260), l("✓ নোট তৈরি করো", 82, 280), l("☑ রিভিশন দাও", 124, 260)))
        )
    }

    @Test
    fun rejoinsDropCapSeparatesFootnotesMarginNotesAndBalancesPunctuation() {
        val dropCapLines = listOf(
            OcrLineBox("T", left = 60, top = 40, right = 112, bottom = 104),
            OcrLineBox("he sun rises in the east every morning.", left = 118, top = 42, right = 680, bottom = 72)
        )
        val mergedDropCap = com.example.data.ocr.ExtendedDocumentPatterns.rejoinDropCapFirstLetter(dropCapLines, medianH = 28f)
        assertEquals(1, mergedDropCap.size)
        assertEquals("The sun rises in the east every morning.", mergedDropCap[0].text)

        val marginAndFoot = listOf(
            OcrLineBox("গুরুত্বপূর্ণ তথ্যটি হলো সূর্য পৃথিবীর সবচেয়ে কাছের নক্ষত্র এবং এটি তাপ দেয়।", left = 140, top = 40, right = 680, bottom = 68),
            OcrLineBox("দ্রঃ ১", left = 16, top = 48, right = 88, bottom = 68),
            OcrLineBox("পৃথিবী নিজ অক্ষে ঘোরে বলেই দিন ও রাত সংঘটিত হয়ে থাকে।", left = 140, top = 84, right = 680, bottom = 112),
            OcrLineBox("দিনের বেলায় সূর্যের আলোতে উদ্ভিদ খাদ্য তৈরি করে থাকে।", left = 140, top = 128, right = 680, bottom = 156),
            OcrLineBox("রাতে চাঁদের আলো দেখা যায় যা সূর্যের প্রতিফলিত আলো।", left = 140, top = 172, right = 680, bottom = 200),
            OcrLineBox("এই কারণে পৃথিবীতে প্রাণের বিকাশ সম্ভব হয়েছে।", left = 140, top = 216, right = 680, bottom = 244),
            OcrLineBox("[1] বাংলা বিজ্ঞান পাঠ্যবই।", left = 140, top = 420, right = 420, bottom = 440)
        )
        val formatted = BookLayoutFormatter.formatStructuredBookLines(marginAndFoot, unwrapParagraphs = true, isBengaliMode = true)
        assertTrue("Margin side-note must not be glued mid-sentence:\n$formatted", formatted.contains("তাপ দেয়। পৃথিবী"))
        assertTrue("Footnote must be separated in footer:\n$formatted", formatted.contains("\n\n[1] বাংলা বিজ্ঞান পাঠ্যবই।"))
        assertTrue("Margin side-note must still be preserved:\n$formatted", formatted.contains("দ্রঃ ১"))

        val unbalanced = "একটি উদাহরণ (যেমন সূর্য।"
        assertEquals(
            "একটি উদাহরণ (যেমন সূর্য)।",
            com.example.data.ocr.ExtendedDocumentPatterns.balanceQuotesAndBrackets(unbalanced)
        )
        val unclosedQuote = "তিনি বললেন, “সবাই মনোযোগ দিয়ে পড়ো।"
        assertEquals(
            "তিনি বললেন, “সবাই মনোযোগ দিয়ে পড়ো।”",
            com.example.data.ocr.ExtendedDocumentPatterns.balanceQuotesAndBrackets(unclosedQuote)
        )
        // Math expressions must never be altered
        assertEquals("x = (a + b", com.example.data.ocr.ExtendedDocumentPatterns.balanceQuotesAndBrackets("x = (a + b"))
    }

    @Test
    fun analyzesQualityStripsDarkBordersAndSpiralHolesComputesOtsuAndWarpsQuad() {
        val w = 120
        val h = 120

        // 1. Dark frame & spiral holes cleanup (sparing inner text)
        val pageGray = IntArray(w * h) { 245 }
        for (y in 0 until h) {
            for (x in 0..3) pageGray[y * w + x] = 20 // solid dark left border
        }
        // 3 spiral holes at x=5..6 inside outer margin (white gutter at x=9..12)
        for (cy in listOf(20, 55, 90)) {
            for (y in (cy - 2)..(cy + 2)) {
                for (x in 4..6) pageGray[y * w + x] = 30
            }
        }
        // Real dark text block inside page body (x=30..80)
        for (y in 40..46) {
            for (x in 30..80) pageGray[y * w + x] = 25
        }
        val cleaned = com.example.data.ocr.VisualQualityAnalyzer.stripDarkMarginsAndSpiralHolesInPlace(pageGray, w, h)
        assertTrue("Expected dark border & spiral holes cleaned", cleaned > 100)
        assertEquals("Left solid border should be white", 255, pageGray[60 * w + 1])
        assertEquals("Inner text pixel must be spared", 25, pageGray[42 * w + 50])

        // 2. Exposure & blur quality checks
        val darkGray = IntArray(w * h) { 30 }
        assertTrue(com.example.data.ocr.VisualQualityAnalyzer.analyzeGrayQuality(darkGray, w, h).isTooDark)
        val brightGray = IntArray(w * h) { 250 }
        assertTrue(com.example.data.ocr.VisualQualityAnalyzer.analyzeGrayQuality(brightGray, w, h).isOverexposed)

        // 3. Sideways 90° orientation hint (vertical text bars)
        val sidewaysGray = IntArray(w * h) { 245 }
        for (x in 20 until 100 step 12) {
            for (y in 18 until 102) {
                sidewaysGray[y * w + x] = 20
                sidewaysGray[y * w + x + 1] = 20
                sidewaysGray[y * w + x + 2] = 20
            }
        }
        assertEquals(90, com.example.data.ocr.VisualQualityAnalyzer.analyzeGrayQuality(sidewaysGray, w, h).suggestedRotationDeg)

        // 4. Otsu bimodal threshold falls neatly between 30 and 230
        val bimodal = IntArray(100) { if (it < 30) 30 else 230 }
        val otsu = com.example.data.ocr.VisualQualityAnalyzer.computeOtsuThreshold(bimodal, 10, 10)
        assertTrue("Otsu threshold ($otsu) should lie cleanly between 30 and 230", otsu in 35..220)

        // 5. 4-corner perspective homography maps corner colors accurately
        val srcW = 64
        val srcH = 64
        val srcPx = IntArray(srcW * srcH) { 0xFFFFFFFF.toInt() }
        // Paint black dot at tilted quad top-left (10,10) and red dot at bottom-right (54,50)
        for (y in 8..12) for (x in 8..12) srcPx[y * srcW + x] = 0xFF000000.toInt()
        for (y in 48..52) for (x in 52..56) srcPx[y * srcW + x] = 0xFFFF0000.toInt()
        val warped = com.example.data.ocr.VisualQualityAnalyzer.warpQuadPixels(
            srcPixels = srcPx,
            srcW = srcW,
            srcH = srcH,
            corners = com.example.data.ocr.QuadCorners(10f, 10f, 52f, 14f, 54f, 50f, 8f, 48f),
            dstW = 40,
            dstH = 40
        )
        assertEquals("Warped top-left should sample black marker", 0xFF000000.toInt(), warped[0])
        assertEquals("Warped bottom-right should sample red marker", 0xFFFF0000.toInt(), warped[39 * 40 + 39])
    }

    @Test
    fun computesRealSingleAndBatchOcrPercentagesMonotonically() {
        assertEquals(0, OfflineTesseractOcr.computeBatchPercent(0, 1, 0))
        assertEquals(48, OfflineTesseractOcr.computeBatchPercent(0, 1, 48))
        assertEquals(100, OfflineTesseractOcr.computeBatchPercent(0, 1, 120))

        // 2-page batch: page 0 maps 0..50, page 1 maps 50..100
        assertEquals(0, OfflineTesseractOcr.computeBatchPercent(0, 2, 0))
        assertEquals(25, OfflineTesseractOcr.computeBatchPercent(0, 2, 50))
        assertEquals(50, OfflineTesseractOcr.computeBatchPercent(0, 2, 100))
        assertEquals(50, OfflineTesseractOcr.computeBatchPercent(1, 2, 0))
        assertEquals(75, OfflineTesseractOcr.computeBatchPercent(1, 2, 50))
        assertEquals(100, OfflineTesseractOcr.computeBatchPercent(1, 2, 100))

        // 3-page batch monotonic check
        var prev = -1
        for (p in 0 until 3) {
            for (pct in listOf(0, 24, 50, 75, 100)) {
                val overall = OfflineTesseractOcr.computeBatchPercent(p, 3, pct)
                assertTrue("Overall percent ($overall) must never decrease below $prev", overall >= prev)
                prev = overall
            }
        }
        assertEquals(100, prev)
    }

    @Test
    fun stripsMapIconGarbageKeepsTightBoundsAndRepairsCivicsTextbookText() {
        fun w(t: String, conf: Float, left: Int, top: Int, right: Int) =
            RawOcrWord(text = t, conf = conf, left = left, top = top, right = right, bottom = top + 28)

        // 1. Raw OCR lines simulating left-column prose next to the Bangladesh population icon map
        val rawLines = listOf(
            RawOcrLine(
                listOf(
                    w("একটি", 93f, 80, 100, 140),
                    w("788888", 68f, 520, 100, 680),
                    w("রাষ্ট্র", 94f, 150, 100, 210),
                    w("হিসেবে", 92f, 220, 100, 310),
                    w("প্রতিষ্ঠিত", 91f, 320, 100, 420)
                ),
                lineConf = 86f, left = 80, top = 100, right = 680, bottom = 128
            ),
            RawOcrLine(
                listOf(
                    w("বাংলাদেশ", 94f, 80, 140, 190),
                    w("রাষ্ট্রের", 93f, 200, 140, 290),
                    w("উপাদানগুলো", 92f, 300, 140, 420),
                    w("Lpazan2et", 65f, 540, 140, 720)
                ),
                lineConf = 86f, left = 80, top = 140, right = 720, bottom = 168
            ),
            RawOcrLine(
                listOf(
                    w("সংক্ষেপে", 93f, 80, 180, 190),
                    w("আমরা", 94f, 200, 180, 270),
                    w("জেনে", 92f, 280, 180, 340),
                    w("নিই।", 92f, 350, 180, 410),
                    w("22907017100", 72f, 530, 180, 710),
                    w("0", 70f, 720, 180, 740)
                ),
                lineConf = 82f, left = 80, top = 180, right = 740, bottom = 208
            ),
            RawOcrLine(
                listOf(
                    w("দরকার", 92f, 80, 220, 160),
                    w("তার", 93f, 170, 220, 220),
                    w("সবগুলোই", 91f, 230, 220, 340),
                    w("৪০৮৮২.", 71f, 540, 220, 660)
                ),
                lineConf = 84f, left = 80, top = 220, right = 660, bottom = 248
            )
        )

        val filtered = OfflineTesseractOcr.filterExtractedLines(
            rawLines = rawLines,
            isBengaliMode = true,
            twoColumnMode = false
        )
        assertEquals("All 4 prose lines should survive with map-icon garbage stripped", 4, filtered.size)
        // Verify tight bounding boxes (must NOT extend into the right-side map at x>=520)
        assertTrue("Line 0 right bound must shrink to prose (<=420), got ${filtered[0].right}", filtered[0].right <= 420)
        assertTrue("Line 1 right bound must shrink to prose (<=420), got ${filtered[1].right}", filtered[1].right <= 420)
        assertTrue("Line 2 right bound must shrink to prose (<=410), got ${filtered[2].right}", filtered[2].right <= 410)
        assertTrue("Line 3 right bound must shrink to prose (<=340), got ${filtered[3].right}", filtered[3].right <= 340)

        val filteredText = filtered.joinToString("\n") { it.text }
        assertFalse("788888 must be stripped:\n$filteredText", filteredText.contains("788888"))
        assertFalse("Lpazan2et must be stripped:\n$filteredText", filteredText.contains("Lpazan2et"))
        assertFalse("22907017100 must be stripped:\n$filteredText", filteredText.contains("22907017100"))
        assertFalse("৪০৮৮২. must be stripped:\n$filteredText", filteredText.contains("৪০৮৮২"))

        // 2. Formatter post-processing scrub, spelling fixes, heading colons, and safe preservation
        val civicsPageLines = listOf(
            OcrLineBox("বাংলাদেশ ও বাংলাদেশের লাগরিক", left = 80, top = 40, right = 500, bottom = 70),
            OcrLineBox("২. ভূখণ্ড: নির্দিষ্ট ভূখণ্ড বলতে জল, ছল ও আকাশসীমাকে বোঝায়।", left = 80, top = 85, right = 720, bottom = 115),
            OcrLineBox("যেমন- টীনের আয়তন প্রায় ৯৫,৯৬,৯৬০ বর্গকিলোমিটার।", left = 80, top = 125, right = 720, bottom = 155),
            OcrLineBox("সিঙ্গাপুর ও ভ্যাটিকানের আয়তন যথাক্রমে ৭১৮ বর্গকিলোমিটার ও ০.৪৪ বর্গকিলোমিটার।", left = 80, top = 165, right = 760, bottom = 195),
            OcrLineBox("৩. সরকার: রাষ্ট্রের শাস্তি-শৃঙ্খলা রক্ষার জন্য সরকার আইন প্রণয়ন করে।", left = 80, top = 205, right = 740, bottom = 235),
            OcrLineBox("8. সার্বভৌমত্ব: রাষ্ট্র তার অভ্যস্তরে যে কাউকে নির্দেশ দিতে পারে।", left = 80, top = 245, right = 720, bottom = 275),
            OcrLineBox("কাজ: ঢাকা ও লন্ডনকে রাষ্ট্র বলা যাবে কি না আলোচনা করো।", left = 80, top = 285, right = 720, bottom = 315),
            OcrLineBox("একটি 788888 রাষ্ট্র হিসাবে তা ৪০৮৮২. দরকার।", left = 80, top = 325, right = 720, bottom = 355),
            OcrLineBox("Lpazan2et সংক্ষেপে 22907017100 0 আমরা জেনে নিই।", left = 80, top = 365, right = 720, bottom = 395),
            OcrLineBox("জনগোষ্ঠী: ১৯৭১ সালের পর ২০২৪ সালে মোট জনসংখ্যা ১৭ কোটি ১০ লক্ষ।", left = 80, top = 405, right = 760, bottom = 435),
            OcrLineBox("মোবাইল: 01712345678", left = 80, top = 445, right = 420, bottom = 475),
            OcrLineBox("রাসায়নিক সংকেত: H2O, CO2 এবং H2SO4।", left = 80, top = 485, right = 540, bottom = 515),
            OcrLineBox("অন্যায় করলে শাস্তি হয়, ছল ভালো নয়, টিনের চাল মজবুত।", left = 80, top = 525, right = 720, bottom = 555)
        )

        val formatted = BookLayoutFormatter.formatStructuredBookLines(
            lines = civicsPageLines,
            unwrapParagraphs = true,
            twoColumnMode = false,
            isBengaliMode = true
        )

        // Real misreads repaired
        assertTrue("লাগরিক -> নাগরিক:\n$formatted", formatted.contains("নাগরিক"))
        assertTrue("অভ্যস্তরে -> অভ্যন্তরে:\n$formatted", formatted.contains("অভ্যন্তরে"))
        assertTrue("শাস্তি-শৃঙ্খলা -> শান্তি-শৃঙ্খলা:\n$formatted", formatted.contains("শান্তি-শৃঙ্খলা"))
        assertTrue("জল, ছল ও -> জল, স্থল ও:\n$formatted", formatted.contains("জল, স্থল ও"))
        assertTrue("যেমন- টীনের আয়তন -> যেমন- চীনের আয়তন:\n$formatted", formatted.contains("যেমন- চীনের আয়তন"))
        assertTrue("8. সার্বভৌমত্ব -> ৪. সার্বভৌমত্ব:\n$formatted", formatted.contains("৪. সার্বভৌমত্ব:"))

        // Heading colons preserved
        for (heading in listOf("ভূখণ্ড:", "সরকার:", "সার্বভৌমত্ব:", "কাজ:", "জনগোষ্ঠী:")) {
            assertTrue("Heading colon must be preserved for $heading:\n$formatted", formatted.contains(heading))
        }

        // Map garbage scrubbed cleanly in post-processing too
        assertFalse("788888 leaked:\n$formatted", formatted.contains("788888"))
        assertFalse("৪০৮৮২ leaked:\n$formatted", formatted.contains("৪০৮৮২"))
        assertFalse("Lpazan2et leaked:\n$formatted", formatted.contains("Lpazan2et"))
        assertFalse("22907017100 leaked:\n$formatted", formatted.contains("22907017100"))
        assertFalse("Orphan 0 after digit burst leaked:\n$formatted", formatted.contains("সংক্ষেপে 0"))

        // Real numbers, phone number, science formulas preserved
        for (keep in listOf("৯৫,৯৬,৯৬০", "৭১৮", "০.৪৪", "১৯৭১", "২০২৪", "১৭", "01712345678")) {
            assertTrue("Genuine number/phone $keep must be preserved:\n$formatted", formatted.contains(keep))
        }
        assertTrue("Science formulas must survive:\n$formatted", formatted.contains("H₂O") || formatted.contains("H2O"))
        assertTrue("CO2 must survive:\n$formatted", formatted.contains("CO₂") || formatted.contains("CO2"))
        assertTrue("H2SO4 must survive:\n$formatted", formatted.contains("H₂SO₄") || formatted.contains("H2SO4"))

        // Valid standalone Bengali words untouched
        assertTrue("Standalone শাস্তি untouched:\n$formatted", formatted.contains("শাস্তি হয়"))
        assertTrue("Standalone ছল untouched:\n$formatted", formatted.contains("ছল ভালো নয়"))
        assertTrue("Standalone টিনের untouched:\n$formatted", formatted.contains("টিনের চাল"))
    }

    @Test
    fun auditsZeroDuplicateOfflineLexiconEntriesAndNormalizesSymbols() {
        val audit = com.example.data.ocr.BengaliOfflineDictionary.auditLexicon()

        assertTrue(
            "Expected ZERO duplicate Bengali keys (bn=${audit.uniqueBengaliCount}), found ${audit.duplicateBengaliKeys.size}: ${audit.duplicateBengaliKeys}",
            audit.duplicateBengaliKeys.isEmpty()
        )
        assertTrue(
            "Expected ZERO duplicate English keys, found ${audit.duplicateEnglishKeys.size}: ${audit.duplicateEnglishKeys}",
            audit.duplicateEnglishKeys.isEmpty()
        )
        assertTrue(
            "Expected ZERO identity Bengali keys, found ${audit.identityBengaliKeys.size}: ${audit.identityBengaliKeys}",
            audit.identityBengaliKeys.isEmpty()
        )
        assertTrue(
            "Expected ZERO identity English keys, found ${audit.identityEnglishKeys.size}: ${audit.identityEnglishKeys}",
            audit.identityEnglishKeys.isEmpty()
        )
        assertTrue(
            "Expected >= 1000 total unique entries + symbol rules, got ${audit.totalUniqueEntries} (bn=${audit.uniqueBengaliCount}, en=${audit.uniqueEnglishCount}, sym=${audit.symbolRuleCount})",
            audit.totalUniqueEntries >= 1000
        )

        // Spot-check Bengali textbook fixes across all categories
        val fixedBn = com.example.data.ocr.BengaliOfflineDictionary.correctLine(
            "রাষ্টের কতৃপক্ষ নিবাচন ও পদাথবিজ্ঞান, জীববিজান, বীজগনিত, এবং পযায়সারণি বিষয়ে নিদেশনা দিয়েছে।"
        )
        assertTrue("রাষ্টের -> রাষ্ট্রের:\n$fixedBn", fixedBn.contains("রাষ্ট্রের"))
        assertTrue("কতৃপক্ষ -> কর্তৃপক্ষ:\n$fixedBn", fixedBn.contains("কর্তৃপক্ষ"))
        assertTrue("নিবাচন -> নির্বাচন:\n$fixedBn", fixedBn.contains("নির্বাচন"))
        assertTrue("পদাথবিজ্ঞান -> পদার্থবিজ্ঞান:\n$fixedBn", fixedBn.contains("পদার্থবিজ্ঞান"))
        assertTrue("জীববিজান -> জীববিজ্ঞান:\n$fixedBn", fixedBn.contains("জীববিজ্ঞান"))
        assertTrue("বীজগনিত -> বীজগণিত:\n$fixedBn", fixedBn.contains("বীজগণিত"))
        assertTrue("পযায়সারণি -> পর্যায় সারণি:\n$fixedBn", fixedBn.contains("পর্যায় সারণি"))
        assertTrue("নিদেশনা -> নির্দেশনা:\n$fixedBn", fixedBn.contains("নির্দেশনা"))

        // Spot-check English OCR typos
        val fixedEn = com.example.data.ocr.BengaliOfflineDictionary.correctEnglishOcrLine(
            "Teh goverment improved educatlon and scientlfic knowlege."
        )
        assertEquals("The government improved education and scientific knowledge.", fixedEn)

        // Spot-check general & science symbol normalization
        val fixedSym = com.example.data.ocr.BengaliOfflineDictionary.correctLine(
            "[x] তাপমাত্রা 25 deg C, আর্দ্রতা 60 %, মূল্য ৳ 500, A <-> B, C => D, এবং রাসায়নিক বিক্রিয়া: Ca(OH)2 + H2SO4 -> CaSO4 + H2O, বেগ 9.8 m/s2, x^2 != y^2 ~= 0।",
            isScienceMathContext = true
        )
        assertTrue("Checkbox:\n$fixedSym", fixedSym.startsWith("☑ "))
        assertTrue("Degree:\n$fixedSym", fixedSym.contains("25°C"))
        assertTrue("Percent:\n$fixedSym", fixedSym.contains("60%"))
        assertTrue("Taka:\n$fixedSym", fixedSym.contains("৳500"))
        assertTrue("Arrows:\n$fixedSym", fixedSym.contains("A ↔ B") && fixedSym.contains("C ⇒ D"))
        assertTrue("Chemical formulas:\n$fixedSym", fixedSym.contains("Ca(OH)₂") && fixedSym.contains("H₂SO₄") && fixedSym.contains("CaSO₄") && fixedSym.contains("H₂O"))
        assertTrue("Units & algebra:\n$fixedSym", fixedSym.contains("m/s²") && fixedSym.contains("x²") && fixedSym.contains("≠") && fixedSym.contains("≈"))
    }

    @Test
    fun preventsFalseFiguresValidWordCutsAndScrambledSingleColumn() {
        // 1. Bordered single-row activity box ("কাজ : ...") + dark edge spine shadow strip must NOT become FigureBoxes
        val w = 520
        val h = 640
        val gray = IntArray(w * h) { 248 }

        // Dark vertical left-edge book-spine shadow strip (within outer 2% edge)
        for (y in 20 until h - 20) {
            for (x in 0..8) {
                gray[y * w + x] = 28
            }
        }
        // Dark horizontal bottom tabletop edge shadow strip (within outer 2% edge)
        for (y in h - 10 until h) {
            for (x in 15 until w - 15) {
                gray[y * w + x] = 25
            }
        }

        // Single-row bordered activity/callout box (e.g. "কাজ : ঢাকা ও লন্ডনকে রাষ্ট্র বলা যাবে কি না...")
        val boxL = 36
        val boxR = 484
        val boxT = 180
        val boxB = 248
        for (x in boxL..boxR) {
            gray[boxT * w + x] = 20
            gray[(boxT + 1) * w + x] = 20
            gray[boxB * w + x] = 20
            gray[(boxB - 1) * w + x] = 20
        }
        for (y in boxT..boxB) {
            gray[y * w + boxL] = 20
            gray[y * w + boxL + 1] = 20
            gray[y * w + boxR] = 20
            gray[y * w + boxR - 1] = 20
        }
        // Draw crisp single-row text strokes across the activity box
        for (y in 202..224) {
            for (x in 52 until 468) {
                if ((x % 11) < 4 && (x / 55) % 2 == 0 || (x % 9) < 3 && (x / 55) % 2 == 1) {
                    gray[y * w + x] = 24
                }
            }
        }

        val knownText = listOf(
            OcrLineBox("কাজ: ঢাকা ও লন্ডনকে রাষ্ট্র বলা যাবে কি না আলোচনা করো।", left = 48, top = 198, right = 472, bottom = 228)
        )
        val detectedNoFig = PageFigureExtractor.detectFigureBoxes(gray, w, h, knownTextBoxes = knownText)
        assertTrue(
            "Activity box and photo-edge spine/tabletop shadows must NOT become FigureBoxes, got: $detectedNoFig",
            detectedNoFig.isEmpty()
        )

        // Even with NO knownTextBoxes, bordered single-row text box and outer-edge shadow strips must be rejected
        val detectedBlind = PageFigureExtractor.detectFigureBoxes(gray, w, h, knownTextBoxes = emptyList())
        assertTrue(
            "Even without OCR hints, single-row bordered text box and spine shadows must NOT become FigureBoxes, got: $detectedBlind",
            detectedBlind.isEmpty()
        )

        // Single prose line overlapping a shaded block must also reject figure extraction
        val shaded = IntArray(w * h) { 250 }
        for (y in 300..440) {
            for (x in 60..420) {
                shaded[y * w + x] = 85
            }
        }
        val singleProse = listOf(
            OcrLineBox("রাষ্ট্র গঠনের সবচেয়ে গুরুত্বপূর্ণ উপাদান হলো সার্বভৌমত্ব।", left = 72, top = 345, right = 408, bottom = 378)
        )
        val detectedSingleProse = PageFigureExtractor.detectFigureBoxes(shaded, w, h, knownTextBoxes = singleProse)
        assertTrue(
            "A shaded block containing a prose line must NOT become a FigureBox, got: $detectedSingleProse",
            detectedSingleProse.isEmpty()
        )

        // 2. filterStrayTextInsideFigures spares 4-6 char Bengali words while removing <=3 char vertex labels
        val positionedFig = PageFigureExtractor.PositionedExtractedFigure(
            ref = com.example.data.local.InlineFigureRef("fig_keep_bn", FigureRenderMode.SKETCH, 260, 220),
            left = 100,
            top = 100,
            right = 360,
            bottom = 320
        )
        val insideCandidates = listOf(
            OcrLineBox("A", left = 180, top = 160, right = 198, bottom = 180),
            OcrLineBox("পদ্মা", left = 150, top = 210, right = 220, bottom = 240),
            OcrLineBox("সরকার", left = 240, top = 210, right = 320, bottom = 240)
        )
        val keptText = PageFigureExtractor.filterStrayTextInsideFigures(insideCandidates, listOf(positionedFig))
        assertFalse("Tiny vertex label 'A' inside figure should be dropped", keptText.any { it.text == "A" })
        assertTrue("4-char Bengali word 'পদ্মা' must be spared", keptText.any { it.text == "পদ্মা" })
        assertTrue("5-char Bengali word 'সরকার' must be spared", keptText.any { it.text == "সরকার" })

        // 3. Valid 5-7 digit numbers & BD mobile numbers without "মোবাইল:" prefix survive; garbage bursts stripped
        fun rw(t: String, conf: Float, left: Int, top: Int, right: Int) =
            RawOcrWord(text = t, conf = conf, left = left, top = top, right = right, bottom = top + 28)

        val numberRawLines = listOf(
            RawOcrLine(
                listOf(
                    rw("রোল", 92f, 60, 60, 110),
                    rw("৫০০০০", 86f, 120, 60, 200),
                    rw("এবং", 93f, 210, 60, 260),
                    rw("কোড", 91f, 270, 60, 325),
                    rw("12345", 85f, 335, 60, 415),
                    rw("যোগাযোগ", 90f, 425, 60, 520),
                    rw("01712345678", 85f, 530, 60, 690)
                ),
                lineConf = 88f, left = 60, top = 60, right = 690, bottom = 88
            ),
            RawOcrLine(
                listOf(
                    rw("নম্বর", 91f, 60, 105, 130),
                    rw("০১৭১২৩৪৫৬৭৮", 84f, 140, 105, 310),
                    rw("নয়", 68f, 320, 105, 360)
                ),
                lineConf = 82f, left = 60, top = 105, right = 360, bottom = 133
            ),
            RawOcrLine(
                listOf(
                    rw("ভূখণ্ড", 62f, 60, 150, 150)
                ),
                lineConf = 62f, left = 60, top = 150, right = 150, bottom = 178
            ),
            RawOcrLine(
                listOf(
                    rw("একটি", 92f, 60, 195, 120),
                    rw("788888", 68f, 130, 195, 230),
                    rw("Lpazan2et", 65f, 240, 195, 370),
                    rw("22907017100", 72f, 380, 195, 530),
                    rw("৪০৮৮২.", 71f, 540, 195, 630),
                    rw("বাক্য", 90f, 640, 195, 700)
                ),
                lineConf = 80f, left = 60, top = 195, right = 700, bottom = 223
            )
        )
        val filteredNums = OfflineTesseractOcr.filterExtractedLines(numberRawLines, isBengaliMode = true, twoColumnMode = false)
        val filteredNumsText = filteredNums.joinToString("\n") { it.text }
        for (keep in listOf("৫০০০০", "12345", "01712345678", "০১৭১২৩৪৫৬৭৮", "নয়", "ভূখণ্ড")) {
            assertTrue("Valid number/word/heading '$keep' must survive:\n$filteredNumsText", filteredNumsText.contains(keep))
        }
        for (drop in listOf("788888", "Lpazan2et", "22907017100", "৪০৮৮২")) {
            assertFalse("Icon garbage '$drop' must be stripped:\n$filteredNumsText", filteredNumsText.contains(drop))
        }

        // Formatter post-processing must also preserve 5-7 digit numbers & prefixless BD mobile numbers
        val postText = BookLayoutFormatter.postProcessOfflineText(
            "মোট ৫০০০০ টাকা, কোড 12345, নম্বর 01712345678 ও ০১৭১২৩৪৫৬৭৮। 788888 22907017100 ৪০৮৮২. Lpazan2et",
            isBengaliMode = true
        )
        for (keep in listOf("৫০০০০", "12345", "01712345678", "০১৭১২৩৪৫৬৭৮")) {
            assertTrue("Formatter must preserve '$keep':\n$postText", postText.contains(keep))
        }
        for (drop in listOf("788888", "22907017100", "৪০৮৮২", "Lpazan2et")) {
            assertFalse("Formatter must scrub '$drop':\n$postText", postText.contains(drop))
        }

        // 4. Single-column page with indented/off-center lines lacking a real white gutter must NOT split into 2 columns
        val singleColIndented = listOf(
            OcrLineBox("বাংলাদেশ একটি স্বাধীন ও সার্বভৌম রাষ্ট্র।", left = 60, top = 40, right = 420, bottom = 68),
            OcrLineBox("১৯৭১ সালে এটি স্বাধীনতা অর্জন করে।", left = 380, top = 42, right = 680, bottom = 70),
            OcrLineBox("নির্দিষ্ট ভূখণ্ড রাষ্ট্রের অন্যতম উপাদান।", left = 60, top = 86, right = 425, bottom = 114),
            OcrLineBox("জল, স্থল ও আকাশসীমা এর অন্তর্ভুক্ত।", left = 390, top = 88, right = 690, bottom = 116),
            OcrLineBox("সরকার রাষ্ট্রের সকল কাজ পরিচালনা করে।", left = 60, top = 132, right = 415, bottom = 160),
            OcrLineBox("জনগণ সরকারের বৈধ আদেশ মেনে চলে।", left = 395, top = 134, right = 700, bottom = 162),
            OcrLineBox("সার্বভৌমত্ব রাষ্ট্রের সর্বোচ্চ ক্ষমতা।", left = 60, top = 178, right = 422, bottom = 206),
            OcrLineBox("এটি রাষ্ট্রকে অন্য শক্তি থেকে মুক্ত রাখে।", left = 392, top = 180, right = 705, bottom = 208),
            OcrLineBox("বাংলাদেশের জনসংখ্যা প্রায় ১৭ কোটি।", left = 60, top = 224, right = 418, bottom = 252),
            OcrLineBox("এর অর্ধেক নারী এবং অর্ধেক পুরুষ।", left = 394, top = 226, right = 695, bottom = 254)
        )
        assertFalse(
            "Lines overlapping without a real white gutter must NOT be detected as 2-column layout",
            BookLayoutFormatter.detectAutoTwoColumnLayout(singleColIndented, medianH = 28f)
        )
    }
}
