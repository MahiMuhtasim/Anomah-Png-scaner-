package com.example.data.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import com.google.mlkit.vision.text.Text
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object BookLayoutFormatter {

    /**
     * Upscales small images for Tesseract LSTM x-height requirements, removes shadows & reverse-page
     * bleed-through via gentle smoothing + offset-guarded Bradley-Roth adaptive thresholding,
     * removes isolated 1px speckles, and pads a crisp white margin for edge-line accuracy.
     */
    fun prepareBookPageForTesseract(source: Bitmap): Bitmap {
        val scaled = upscaleForOcrIfSmall(source)
        val thresholded = enhanceBookPageAdaptive(scaled)
        if (scaled !== source && !scaled.isRecycled) {
            scaled.recycle()
        }
        val padded = addWhiteMargin(thresholded, marginPx = 24)
        if (thresholded !== source && thresholded !== padded && !thresholded.isRecycled) {
            thresholded.recycle()
        }
        return padded
    }

    private fun upscaleForOcrIfSmall(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val maxSide = max(w, h)
        if (maxSide >= 1800) return source

        val targetMax = 2000f
        val scale = (targetMax / maxSide.toFloat()).coerceAtMost(2.5f)
        val targetW = (w * scale).toInt().coerceAtLeast(1)
        val targetH = (h * scale).toInt().coerceAtLeast(1)
        if (targetW.toLong() * targetH.toLong() > 6_200_000L) return source
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }

    private fun addWhiteMargin(source: Bitmap, marginPx: Int): Bitmap {
        val outW = source.width + marginPx * 2
        val outH = source.height + marginPx * 2
        val padded = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(padded)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(source, marginPx.toFloat(), marginPx.toFloat(), null)
        return padded
    }

    /**
     * Removes shadows, uneven desk lighting, paper grain, and reverse-page ink bleed-through
     * from photographed book pages using gentle 3x3 smoothing, offset-guarded Bradley-Roth
     * adaptive thresholding, and isolated speckle removal.
     */
    fun enhanceBookPageAdaptive(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        val totalPixels = width * height
        if (width < 4 || height < 4) return source

        val pixels = IntArray(totalPixels)
        val working = if (source.config == Bitmap.Config.ARGB_8888) {
            source
        } else {
            source.copy(Bitmap.Config.ARGB_8888, false)
        }
        working.getPixels(pixels, 0, width, 0, 0, width, height)
        if (working !== source && !working.isRecycled) {
            working.recycle()
        }

        // 1. Convert to luminance [0..255]
        val lum = IntArray(totalPixels)
        for (i in 0 until totalPixels) {
            val c = pixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            lum[i] = (299 * r + 587 * g + 114 * b) / 1000
        }

        // 2. Gentle 3x3 noise-taming smoothing (tames paper grain & JPEG speckles without blurring matra)
        val smooth = IntArray(totalPixels)
        System.arraycopy(lum, 0, smooth, 0, totalPixels)
        for (y in 1 until height - 1) {
            val rowOffset = y * width
            for (x in 1 until width - 1) {
                val idx = rowOffset + x
                smooth[idx] = (
                    (lum[idx] shl 2) +
                        lum[idx - 1] +
                        lum[idx + 1] +
                        lum[idx - width] +
                        lum[idx + width]
                    ) shr 3
            }
        }

        // 3. Build 2D Integral Image over smoothed luminance
        val integral = LongArray(totalPixels)
        for (y in 0 until height) {
            var rowSum = 0L
            val rowOffset = y * width
            for (x in 0 until width) {
                val idx = rowOffset + x
                rowSum += smooth[idx].toLong()
                integral[idx] = if (y == 0) rowSum else integral[idx - width] + rowSum
            }
        }

        // 4. Bleed-through resistant Adaptive Soft-Thresholding
        val windowRadius = (max(width, height) / 34).coerceIn(16, 56)
        val grayOut = IntArray(totalPixels)
        for (y in 0 until height) {
            val y1 = max(0, y - windowRadius)
            val y2 = min(height - 1, y + windowRadius)
            val rowOffset = y * width
            for (x in 0 until width) {
                val x1 = max(0, x - windowRadius)
                val x2 = min(width - 1, x + windowRadius)
                val count = (x2 - x1 + 1) * (y2 - y1 + 1)

                var sum = integral[y2 * width + x2]
                if (x1 > 0) sum -= integral[y2 * width + (x1 - 1)]
                if (y1 > 0) sum -= integral[(y1 - 1) * width + x2]
                if (x1 > 0 && y1 > 0) sum += integral[(y1 - 1) * width + (x1 - 1)]

                val localMean = (sum / count).toInt()
                val valLum = smooth[rowOffset + x]

                // Offset guard prevents faint reverse-side bleed-through or paper grain from turning black
                val highThresh = min(localMean - 12, (localMean * 90) / 100)
                val lowThresh = min(localMean - 28, (localMean * 75) / 100)

                val finalGray = when {
                    valLum <= lowThresh -> 0
                    valLum >= highThresh -> 255
                    else -> {
                        val span = (highThresh - lowThresh).coerceAtLeast(1)
                        (((valLum - lowThresh) * 255) / span).coerceIn(0, 255)
                    }
                }
                grayOut[rowOffset + x] = finalGray
            }
        }

        // 5. Despeckle pass: remove isolated 1px/2px dark specks surrounded by white paper
        val outPixels = IntArray(totalPixels)
        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                val idx = rowOffset + x
                var g = grayOut[idx]
                if (g < 140 && x in 1 until (width - 1) && y in 1 until (height - 1)) {
                    var darkNeighbors = 0
                    if (grayOut[idx - width - 1] < 180) darkNeighbors++
                    if (grayOut[idx - width] < 180) darkNeighbors++
                    if (grayOut[idx - width + 1] < 180) darkNeighbors++
                    if (grayOut[idx - 1] < 180) darkNeighbors++
                    if (grayOut[idx + 1] < 180) darkNeighbors++
                    if (grayOut[idx + width - 1] < 180) darkNeighbors++
                    if (grayOut[idx + width] < 180) darkNeighbors++
                    if (grayOut[idx + width + 1] < 180) darkNeighbors++
                    if (darkNeighbors <= 1) {
                        g = 255
                    }
                }
                outPixels[idx] = (0xFF shl 24) or (g shl 16) or (g shl 8) or g
            }
        }

        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(outPixels, 0, width, 0, 0, width, height)
        }
    }

    /**
     * Formats ML Kit VisionText into book-faithful lines, paragraphs, indentation, and column order.
     */
    fun formatMlKitBookLayout(visionText: Text): String {
        val blocks = visionText.textBlocks.filter { it.text.isNotBlank() }
        if (blocks.isEmpty()) return ""

        val allLines = blocks.flatMap { it.lines }.filter { it.text.isNotBlank() }
        if (allLines.isEmpty()) return ""

        val heights = allLines.mapNotNull { it.boundingBox?.height()?.takeIf { h -> h > 0 } }.sorted()
        val medianLineHeight = if (heights.isNotEmpty()) {
            heights[heights.size / 2].toFloat()
        } else {
            28f
        }

        val orderedBlocks = sortBlocksInReadingOrder(blocks)

        val output = StringBuilder()
        orderedBlocks.forEachIndexed { blockIdx, block ->
            val lines = block.lines
                .filter { it.text.isNotBlank() }
                .sortedWith(
                    compareBy<Text.Line>(
                        { (it.boundingBox?.centerY() ?: 0) / (medianLineHeight * 0.6f).toInt().coerceAtLeast(1) },
                        { it.boundingBox?.left ?: 0 }
                    )
                )
            if (lines.isEmpty()) return@forEachIndexed

            val blockLeft = lines.minOfOrNull { it.boundingBox?.left ?: Int.MAX_VALUE } ?: 0

            if (blockIdx > 0 && output.isNotEmpty()) {
                val prevBlock = orderedBlocks[blockIdx - 1]
                val prevBottom = prevBlock.boundingBox?.bottom ?: 0
                val currTop = block.boundingBox?.top ?: 0
                val verticalJump = currTop - prevBottom
                if (verticalJump > medianLineHeight * 0.45f ||
                    prevBlock.boundingBox?.right?.let { it < (block.boundingBox?.left ?: 0) } == true
                ) {
                    output.append("\n\n")
                } else {
                    output.append("\n")
                }
            }

            var prevBox: Rect? = null
            lines.forEachIndexed { lineIdx, line ->
                val box = line.boundingBox
                val text = line.text.trim()
                if (lineIdx == 0) {
                    output.append(text)
                } else {
                    val sameRow = if (prevBox != null && box != null) {
                        abs(prevBox!!.centerY() - box.centerY()) < medianLineHeight * 0.45f
                    } else {
                        false
                    }

                    if (sameRow && prevBox != null && box != null) {
                        val hGap = box.left - prevBox!!.right
                        if (hGap > medianLineHeight * 1.8f) {
                            output.append("   ")
                        } else {
                            output.append(' ')
                        }
                        output.append(text)
                    } else {
                        val vGap = if (prevBox != null && box != null) {
                            (box.top - prevBox!!.bottom).toFloat()
                        } else {
                            0f
                        }
                        val isIndented = box != null && (box.left - blockLeft) > medianLineHeight * 1.15f
                        if (vGap > medianLineHeight * 0.72f || isIndented) {
                            output.append("\n\n")
                        } else {
                            output.append('\n')
                        }
                        output.append(text)
                    }
                }
                prevBox = box
            }
        }

        return postProcessOfflineText(output.toString(), isBengaliMode = false)
    }

    private fun sortBlocksInReadingOrder(blocks: List<Text.TextBlock>): List<Text.TextBlock> {
        return blocks.sortedWith { a, b ->
            val ra = a.boundingBox ?: return@sortedWith 0
            val rb = b.boundingBox ?: return@sortedWith 0

            val overlapTop = maxOf(ra.top, rb.top)
            val overlapBottom = minOf(ra.bottom, rb.bottom)
            val overlapHeight = (overlapBottom - overlapTop).coerceAtLeast(0)
            val minHeight = minOf(ra.height(), rb.height()).coerceAtLeast(1)

            if (overlapHeight > minHeight * 0.5f) {
                ra.left.compareTo(rb.left)
            } else {
                ra.top.compareTo(rb.top)
            }
        }
    }

    private val DETACHED_BENGALI_SIGNS_REGEX = Regex("\\s+([\u0981-\u0983\u09BC\u09BE-\u09CD\u09D7]+)")
    private val BENGALI_PIPE_END_REGEX = Regex("([\u0980-\u09FF])\\s*\\|+")
    private val BENGALI_SPACE_BEFORE_PUNCT_REGEX = Regex("\\s+([\u0964,?!;:])")
    private val NOISE_ONLY_LINE_REGEX = Regex("^[\\s.,:;\"'`~|\\-_=+•·*\\\\/]{1,10}$")
    private val MULTI_SPACE_REGEX = Regex(" {2,}")

    // Stray speck quotes & spurious punctuation around Bengali letters
    private val LEADING_SPECK_QUOTE_REGEX = Regex("(^|\\s)['`]+(?=[\u0980-\u09FF])")
    private val TRAILING_SPECK_QUOTE_REGEX = Regex("([\u0980-\u09FF\u0964?!,])['`]+(?=\\s|$)")
    private val INLINE_SPECK_DOT_COLON_BN_REGEX = Regex("([\u0980-\u09FF]{2,})[.:]+\\s*([\u0980-\u09FF])")
    private val TRAILING_STRAY_PUNCT_AFTER_STOP_REGEX = Regex("([\u0964?!])[.,:;]+")
    private val TRAILING_COLON_SEMI_BN_LINE_REGEX = Regex("([\u0980-\u09FF])[:;]+$")
    private val REPEATED_PUNCT_BURST_REGEX = Regex("[.:;]{2,}")
    private val NUMBER_COLON_NOISE_REGEX = Regex("(^|\\s)[0-9\u09E6-\u09EF]+:[0-9\u09E6-\u09EF:]+(?=\\s|$)")

    /**
     * Cleans common OCR artifacts, detached Bengali vowel signs, stray speck punctuation,
     * ghost number bursts, and shadow noise lines while preserving genuine book line breaks.
     */
    fun postProcessOfflineText(raw: String, isBengaliMode: Boolean): String {
        val cleanedLines = raw
            .replace("\r\n", "\n")
            .lines()
            .mapNotNull { line ->
                var current = line.trim()
                if (current.isEmpty()) return@mapNotNull ""
                if (NOISE_ONLY_LINE_REGEX.matches(current)) return@mapNotNull null

                // Collapse accidental multi-spaces inside a line (keep single space)
                current = MULTI_SPACE_REGEX.replace(current, " ")

                if (isBengaliMode || current.any { it in '\u0980'..'\u09FF' }) {
                    // Re-attach separated Bengali dependent vowel signs / virama / anusvara
                    current = DETACHED_BENGALI_SIGNS_REGEX.replace(current, "$1")
                    // Replace stray ASCII pipe after Bengali letters with Bengali Dari (।)
                    current = BENGALI_PIPE_END_REGEX.replace(current, "$1\u0964")
                    // Clean isolated Latin 'l' or 'I' or '|' flanked by Bengali + space at sentence end
                    current = current.replace(Regex("([\u0980-\u09FF])\\s+[|lI](\\s|$)"), "$1\u0964$2")
                    // Remove speck apostrophes glued before/after Bengali words (e.g. 'ছিল, তাহার')
                    current = LEADING_SPECK_QUOTE_REGEX.replace(current, "$1")
                    current = TRAILING_SPECK_QUOTE_REGEX.replace(current, "$1")
                    // Fix stray speck dots/colons injected between Bengali words (e.g. তাহার.মাথায়)
                    current = INLINE_SPECK_DOT_COLON_BN_REGEX.replace(current, "$1 $2")
                    // Remove punctuation bursts like .:.. or :;
                    current = REPEATED_PUNCT_BURST_REGEX.replace(current, " ")
                    // Remove ghost timestamp-like digit bursts on Bengali lines (e.g. ১১:০৫: or 1:১০)
                    current = NUMBER_COLON_NOISE_REGEX.replace(current, " ")
                    // Clean punctuation spacing and stray marks after Dari / ? / !
                    current = TRAILING_STRAY_PUNCT_AFTER_STOP_REGEX.replace(current, "$1")
                    current = BENGALI_SPACE_BEFORE_PUNCT_REGEX.replace(current, "$1")
                    current = TRAILING_COLON_SEMI_BN_LINE_REGEX.replace(current, "$1")
                    // Fix Bengali Dari followed immediately by next word with missing space
                    current = current.replace(Regex("\u0964([\u0980-\u09FFa-zA-Z0-9])"), "\u0964 $1")
                    current = MULTI_SPACE_REGEX.replace(current, " ").trim()
                    if (NOISE_ONLY_LINE_REGEX.matches(current)) return@mapNotNull null
                } else {
                    // Clean common English spacing before punctuation
                    current = current.replace(Regex("\\s+([.,?!;:])"), "$1")
                }

                current.trim().takeIf { it.isNotEmpty() }
            }

        return cleanedLines
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }
}
