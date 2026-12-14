package com.example

import com.example.data.ocr.BengaliOfflineDictionary
import com.example.data.ocr.BookLayoutFormatter
import com.example.data.ocr.OcrLineBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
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
}

