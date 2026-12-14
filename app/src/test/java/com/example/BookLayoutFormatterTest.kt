package com.example

import com.example.data.ocr.BengaliOfflineDictionary
import com.example.data.ocr.BookLayoutFormatter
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
}
