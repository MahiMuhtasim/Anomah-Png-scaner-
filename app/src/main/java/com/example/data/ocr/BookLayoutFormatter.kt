package com.example.data.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.text.Text
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object BookLayoutFormatter {

    /**
     * Removes shadows, uneven desk lighting, and paper tint from photographed book pages
     * using Bradley-Roth local integral-image adaptive thresholding with soft edge anti-aliasing.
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

        // 2. Mild unsharp-mask / stroke sharpening on luminance so thin Bengali matra stay intact
        val sharp = IntArray(totalPixels)
        System.arraycopy(lum, 0, sharp, 0, totalPixels)
        for (y in 1 until height - 1) {
            val rowOffset = y * width
            for (x in 1 until width - 1) {
                val idx = rowOffset + x
                val center = lum[idx]
                val neighborsAvg = (lum[idx - 1] + lum[idx + 1] + lum[idx - width] + lum[idx + width]) shr 2
                val boosted = center + ((center - neighborsAvg) shr 1)
                sharp[idx] = boosted.coerceIn(0, 255)
            }
        }

        // 3. Build 2D Integral Image over sharpened luminance (LongArray avoids overflow)
        val integral = LongArray(totalPixels)
        for (y in 0 until height) {
            var rowSum = 0L
            val rowOffset = y * width
            for (x in 0 until width) {
                val idx = rowOffset + x
                rowSum += sharp[idx].toLong()
                integral[idx] = if (y == 0) rowSum else integral[idx - width] + rowSum
            }
        }

        // 4. Local Adaptive Soft-Thresholding (removes shadows while keeping smooth stroke edges)
        val windowRadius = (max(width, height) / 28).coerceIn(14, 64)
        val outPixels = IntArray(totalPixels)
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
                val valLum = sharp[rowOffset + x]

                // Soft ramp between 83% and 95% of local background brightness
                val lowThresh = (localMean * 83) / 100
                val highThresh = (localMean * 95) / 100

                val finalGray = when {
                    valLum <= lowThresh -> 0
                    valLum >= highThresh -> 255
                    else -> {
                        val span = (highThresh - lowThresh).coerceAtLeast(1)
                        (((valLum - lowThresh) * 255) / span).coerceIn(0, 255)
                    }
                }
                outPixels[rowOffset + x] = (0xFF shl 24) or (finalGray shl 16) or (finalGray shl 8) or finalGray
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
    private val NOISE_ONLY_LINE_REGEX = Regex("^[\\s|~`^_•·=*\\\\/]{1,4}$")
    private val MULTI_SPACE_REGEX = Regex(" {2,}")

    /**
     * Cleans common OCR artifacts, detached Bengali vowel signs, stray pipes, and shadow noise lines
     * while preserving genuine book line breaks and paragraphs.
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
                    // Fix stray '।' or punctuation spacing
                    current = BENGALI_SPACE_BEFORE_PUNCT_REGEX.replace(current, "$1")
                    // Clean isolated Latin 'l' or 'I' or '|' flanked by Bengali + space at sentence end
                    current = current.replace(Regex("([\u0980-\u09FF])\\s+[|lI](\\s|$)"), "$1\u0964$2")
                    // Fix Bengali Dari followed immediately by next word with missing space
                    current = current.replace(Regex("\u0964([\u0980-\u09FFa-zA-Z0-9])"), "\u0964 $1")
                } else {
                    // Clean common English spacing before punctuation
                    current = current.replace(Regex("\\s+([.,?!;:])"), "$1")
                }

                current.trim()
            }

        return cleanedLines
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }
}
