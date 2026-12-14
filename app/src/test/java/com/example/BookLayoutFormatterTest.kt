package com.example

import com.example.data.ocr.BookLayoutFormatter
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookLayoutFormatterTest {
    @Test
    fun cleansBengaliSpeckArtifactsWithoutCorruptingProse() {
        val rawOcr = """
            রণ .:.. সততার পুরস্কার
            মুহম্মদ শহীদুল্লাহ্‌
            সেকালে আরব দেশে তিনটি লোক' 'ছিল- একজনের সর্বাঙ্গে ধবল
            দিলেন । 'তাহার রোগ সারিয়া গেল৷ তাহার গায়ের চামড়া ভালো হইল!
            এখন তুমি কী চাও? ১১:০৫: ০ নও
            সে বলিল, আমি উট চাই!: 1:১০
            তাহার.মাথায় হাত বুলাইয়া' দিলেন ৷ তাহার. মাথায় চুল: গজাইল: দূত.
            আমি যেন লোকের মুখ দেখিতে পাই |
            ফর্মানং-১, চারুপাঠ-৬ষ্ঠ
        """.trimIndent()

        val cleaned = BookLayoutFormatter.postProcessOfflineText(rawOcr, isBengaliMode = true)

        assertTrue(cleaned.contains("সততার পুরস্কার"))
        assertTrue(cleaned.contains("মুহম্মদ শহীদুল্লাহ্\u200C"))
        assertTrue(cleaned.contains("তাহার মাথায় হাত বুলাইয়া দিলেন"))
        assertTrue(cleaned.contains("তাহার মাথায় চুল গজাইল দূত"))
        assertTrue(cleaned.contains("লোকের মুখ দেখিতে পাই\u0964"))
        assertTrue(cleaned.contains("ফর্মানং-১, চারুপাঠ-৬ষ্ঠ"))

        assertFalse(cleaned.contains(".:.."))
        assertFalse(cleaned.contains("'ছিল"))
        assertFalse(cleaned.contains("'তাহার"))
        assertFalse(cleaned.contains("১১:০৫:"))
        assertFalse(cleaned.contains("1:১০"))
        assertFalse(cleaned.contains("!:"))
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
