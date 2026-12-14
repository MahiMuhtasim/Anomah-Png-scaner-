package com.example.data.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import com.google.mlkit.vision.text.Text
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

object BookLayoutFormatter {

    /**
     * Upscales small images for Tesseract LSTM x-height requirements, removes shadows & reverse-page
     * bleed-through via gentle smoothing + contrast-tunable Bradley-Roth adaptive thresholding,
     * removes isolated 1px speckles, optionally auto-straightens tilted text lines, and pads a
     * crisp white margin for edge-line accuracy.
     */
    fun prepareBookPageForTesseract(
        source: Bitmap,
        contrastStrength: Float = 0.5f,
        autoDeskew: Boolean = true
    ): Bitmap {
        val scaled = upscaleForOcrIfSmall(source)
        val thresholded = enhanceBookPageAdaptive(scaled, contrastStrength = contrastStrength)
        if (scaled !== source && !scaled.isRecycled) {
            scaled.recycle()
        }
        val straightened = if (autoDeskew) {
            deskewBookPage(thresholded).also {
                if (it !== thresholded && !thresholded.isRecycled) {
                    thresholded.recycle()
                }
            }
        } else {
            thresholded
        }
        val padded = addWhiteMargin(straightened, marginPx = 24)
        if (straightened !== source && straightened !== padded && !straightened.isRecycled) {
            straightened.recycle()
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
     * Automatically straightens slightly tilted book page photos (within +/-7.5 degrees)
     * by maximizing Horizontal Projection Profile row-count variance.
     */
    fun deskewBookPage(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 64 || h < 64) return source

        val step = (max(w, h) / 320).coerceAtLeast(1)
        val startX = (w * 0.08f).toInt()
        val endX = (w * 0.92f).toInt()
        val startY = (h * 0.08f).toInt()
        val endY = (h * 0.92f).toInt()

        val gridW = ((endX - startX) / step).coerceAtLeast(1)
        val gridH = ((endY - startY) / step).coerceAtLeast(1)
        val darkGrid = BooleanArray(gridW * gridH)
        val rowPixels = IntArray(w)

        var darkCount = 0
        for (gy in 0 until gridH) {
            val sy = (startY + gy * step).coerceIn(0, h - 1)
            source.getPixels(rowPixels, 0, w, 0, sy, w, 1)
            val gridRowOffset = gy * gridW
            for (gx in 0 until gridW) {
                val sx = (startX + gx * step).coerceIn(0, w - 1)
                val c = rowPixels[sx]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val lum = (299 * r + 587 * g + 114 * b) / 1000
                if (lum < 145) {
                    darkGrid[gridRowOffset + gx] = true
                    darkCount++
                }
            }
        }

        if (darkCount < 80) return source

        val angle = estimateSkewAngleFromGrid(darkGrid, gridW, gridH)
        if (abs(angle) < 0.4f) return source

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        val matrix = Matrix().apply {
            postRotate(angle, w / 2f, h / 2f)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return out
    }

    /**
     * Pure-Kotlin skew angle estimator using coarse-to-fine Horizontal Projection Profile variance.
     * Positive return angle means rotating clockwise by that angle aligns text lines horizontally.
     */
    fun estimateSkewAngleFromGrid(darkGrid: BooleanArray, gridW: Int, gridH: Int): Float {
        if (gridW < 16 || gridH < 16) return 0f

        val cx = gridW / 2f
        val cy = gridH / 2f
        val maxProjectionH = gridH + gridW
        val halfProj = maxProjectionH / 2
        val rowCounts = IntArray(maxProjectionH)

        fun scoreAngle(deg: Float): Double {
            rowCounts.fill(0)
            val rad = deg * PI / 180.0
            val sinA = sin(rad).toFloat()
            val cosA = cos(rad).toFloat()

            for (y in 0 until gridH) {
                val dy = y - cy
                val rowOff = y * gridW
                for (x in 0 until gridW) {
                    if (darkGrid[rowOff + x]) {
                        val dx = x - cx
                        val yProj = (dx * sinA + dy * cosA + halfProj).roundToInt()
                        if (yProj in 0 until maxProjectionH) {
                            rowCounts[yProj]++
                        }
                    }
                }
            }

            var sumSq = 0.0
            for (c in rowCounts) {
                if (c > 0) {
                    val d = c.toDouble()
                    sumSq += d * d
                }
            }
            return sumSq
        }

        val zeroScore = scoreAngle(0f)
        if (zeroScore <= 0.0) return 0f

        var bestAngle = 0f
        var bestScore = zeroScore

        // Coarse search: -7 to +7 degrees in 1.0 deg steps
        var a = -7.0f
        while (a <= 7.01f) {
            if (abs(a) > 0.05f) {
                val s = scoreAngle(a)
                if (s > bestScore) {
                    bestScore = s
                    bestAngle = a
                }
            }
            a += 1.0f
        }

        // Fine search around best coarse angle: +/-0.75 deg in 0.25 deg steps
        val fineStart = (bestAngle - 0.75f).coerceAtLeast(-7.5f)
        val fineEnd = (bestAngle + 0.75f).coerceAtMost(7.5f)
        var fa = fineStart
        while (fa <= fineEnd + 0.01f) {
            val s = scoreAngle(fa)
            if (s > bestScore) {
                bestScore = s
                bestAngle = fa
            }
            fa += 0.25f
        }

        // Require meaningful projection sharpness improvement over unrotated 0 deg
        return if (abs(bestAngle) >= 0.4f && bestScore > zeroScore * 1.035) {
            bestAngle
        } else {
            0f
        }
    }

    /**
     * Removes shadows, uneven desk lighting, paper grain, and reverse-page ink bleed-through
     * from photographed book pages using gentle 3x3 smoothing, contrast-adjustable Bradley-Roth
     * adaptive thresholding, and isolated speckle removal.
     *
     * @param contrastStrength 0.0f = gentler (preserves faint print), 0.5f = balanced, 1.0f = aggressive shadow removal
     */
    fun enhanceBookPageAdaptive(
        source: Bitmap,
        contrastStrength: Float = 0.5f
    ): Bitmap {
        val width = source.width
        val height = source.height
        val totalPixels = width * height
        if (width < 4 || height < 4) return source

        val strength = contrastStrength.coerceIn(0f, 1f)
        val highOffset = (8f + strength * 10f).roundToInt() // 8..18
        val highPct = (93f - strength * 8f).roundToInt()    // 93%..85%
        val lowOffset = (20f + strength * 18f).roundToInt() // 20..38
        val lowPct = (80f - strength * 12f).roundToInt()    // 80%..68%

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

                val highThresh = min(localMean - highOffset, (localMean * highPct) / 100)
                val lowThresh = min(localMean - lowOffset, (localMean * lowPct) / 100)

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

    private val LEADING_SPECK_QUOTE_REGEX = Regex("(^|\\s)['`]+(?=[\u0980-\u09FF])")
    private val TRAILING_SPECK_QUOTE_REGEX = Regex("([\u0980-\u09FF\u0964?!,])['`]+(?=\\s|$)")
    private val INLINE_SPECK_DOT_COLON_BN_REGEX = Regex("([\u0980-\u09FF]{2,})[.:]+\\s*([\u0980-\u09FF])")
    private val TRAILING_STRAY_PUNCT_AFTER_STOP_REGEX = Regex("([\u0964?!])[.,:;]+")
    private val TRAILING_COLON_SEMI_BN_LINE_REGEX = Regex("([\u0980-\u09FF])[:;]+$")
    private val REPEATED_PUNCT_BURST_REGEX = Regex("[.:;]{2,}")
    private val NUMBER_COLON_NOISE_REGEX = Regex("(^|\\s)[0-9\u09E6-\u09EF]+:[0-9\u09E6-\u09EF:]+(?=\\s|$)")

    /**
     * Cleans common OCR artifacts, detached Bengali vowel signs, stray speck punctuation,
     * ghost number bursts, and non-word Bengali misspellings while preserving genuine book line breaks.
     */
    fun postProcessOfflineText(raw: String, isBengaliMode: Boolean): String {
        val cleanedLines = raw
            .replace("\r\n", "\n")
            .lines()
            .mapNotNull { line ->
                var current = line.trim()
                if (current.isEmpty()) return@mapNotNull ""
                if (NOISE_ONLY_LINE_REGEX.matches(current)) return@mapNotNull null

                current = MULTI_SPACE_REGEX.replace(current, " ")

                if (isBengaliMode || current.any { it in '\u0980'..'\u09FF' }) {
                    current = DETACHED_BENGALI_SIGNS_REGEX.replace(current, "$1")
                    current = BENGALI_PIPE_END_REGEX.replace(current, "$1\u0964")
                    current = current.replace(Regex("([\u0980-\u09FF])\\s+[|lI](\\s|$)"), "$1\u0964$2")
                    current = NUMBER_COLON_NOISE_REGEX.replace(current, " ")
                    current = REPEATED_PUNCT_BURST_REGEX.replace(current, " ")
                    current = LEADING_SPECK_QUOTE_REGEX.replace(current, "$1")
                    current = TRAILING_SPECK_QUOTE_REGEX.replace(current, "$1")
                    current = INLINE_SPECK_DOT_COLON_BN_REGEX.replace(current, "$1 $2")
                    current = TRAILING_STRAY_PUNCT_AFTER_STOP_REGEX.replace(current, "$1")
                    current = BENGALI_SPACE_BEFORE_PUNCT_REGEX.replace(current, "$1")
                    current = TRAILING_COLON_SEMI_BN_LINE_REGEX.replace(current, "$1")
                    if (isBengaliMode) {
                        current = current.replace(Regex("([\u0980-\u09FF]{2,})\\.$"), "$1")
                    }
                    current = current.replace(Regex("\u0964([\u0980-\u09FFa-zA-Z0-9])"), "\u0964 $1")
                    current = BengaliOfflineDictionary.correctLine(current)
                    current = MULTI_SPACE_REGEX.replace(current, " ").trim()
                    if (NOISE_ONLY_LINE_REGEX.matches(current)) return@mapNotNull null
                } else {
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
