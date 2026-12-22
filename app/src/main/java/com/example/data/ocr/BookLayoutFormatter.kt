package com.example.data.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import com.example.data.local.FigureDocumentParser
import com.google.mlkit.vision.text.Text
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class OcrLineBox(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val paraBreakAfter: Boolean = false
) {
    val width: Int get() = (right - left).coerceAtLeast(1)
    val height: Int get() = (bottom - top).coerceAtLeast(1)
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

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
        val aligned = prepareGeometryAlignedPageForTesseract(source, autoDeskew)
        val prepared = prepareThresholdedPageFromAligned(
            alignedBitmap = aligned,
            contrastStrength = contrastStrength
        )
        if (aligned !== source && !aligned.isRecycled) {
            aligned.recycle()
        }
        return prepared
    }

    fun prepareGeometryAlignedPageForTesseract(
        source: Bitmap,
        autoDeskew: Boolean = true
    ): Bitmap {
        val scaled = VisualQualityAnalyzer.upscaleAndSharpenIfSmallText(source)
        val deskewed = if (autoDeskew) {
            deskewBookPage(scaled).also {
                if (it !== scaled && scaled !== source && !scaled.isRecycled) {
                    scaled.recycle()
                }
            }
        } else {
            scaled
        }
        return if (autoDeskew) {
            PageImagePreprocessor.dewarpBookSpineCurves(deskewed).also {
                if (it !== deskewed && deskewed !== source && !deskewed.isRecycled) {
                    deskewed.recycle()
                }
            }
        } else {
            deskewed
        }
    }

    fun prepareThresholdedPageFromAligned(
        alignedBitmap: Bitmap,
        contrastStrength: Float = 0.5f,
        extraMaskFigures: List<PageFigureExtractor.PositionedExtractedFigure> = emptyList(),
        ocrMarginOffsetPx: Int = 24
    ): Bitmap {
        val maskedInput = PageFigureExtractor.createFigureMaskedCopy(
            source = alignedBitmap,
            figureBoxes = extraMaskFigures,
            marginOffsetPx = ocrMarginOffsetPx
        )
        val thresholded = enhanceBookPageAdaptive(
            source = maskedInput,
            contrastStrength = contrastStrength,
            applyDewarp = false
        )
        if (maskedInput !== alignedBitmap && !maskedInput.isRecycled) {
            maskedInput.recycle()
        }
        val padded = addWhiteMargin(thresholded, marginPx = ocrMarginOffsetPx)
        if (thresholded !== alignedBitmap && thresholded !== padded && !thresholded.isRecycled) {
            thresholded.recycle()
        }
        return padded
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
        contrastStrength: Float = 0.5f,
        applyDewarp: Boolean = true
    ): Bitmap {
        val dewarped = if (applyDewarp) PageImagePreprocessor.dewarpBookSpineCurves(source) else source
        val width = dewarped.width
        val height = dewarped.height
        val totalPixels = width * height
        if (width < 4 || height < 4) {
            if (dewarped !== source && !dewarped.isRecycled) dewarped.recycle()
            return source
        }

        val strength = contrastStrength.coerceIn(0f, 1f)
        val highOffset = (8f + strength * 10f).roundToInt() // 8..18
        val highPct = (93f - strength * 8f).roundToInt()    // 93%..85%
        val lowOffset = (20f + strength * 18f).roundToInt() // 20..38
        val lowPct = (80f - strength * 12f).roundToInt()    // 80%..68%

        val pixels = IntArray(totalPixels)
        val working = if (dewarped.config == Bitmap.Config.ARGB_8888) {
            dewarped
        } else {
            dewarped.copy(Bitmap.Config.ARGB_8888, false)
        }
        working.getPixels(pixels, 0, width, 0, 0, width, height)
        if (working !== dewarped && !working.isRecycled) {
            working.recycle()
        }
        if (dewarped !== source && !dewarped.isRecycled) {
            dewarped.recycle()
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

        // 1a. Remove solid dark scanner borders & spiral-binding punch holes strictly in outer 6% margins
        VisualQualityAnalyzer.stripDarkMarginsAndSpiralHolesInPlace(lum, width, height)

        // 1b. Detect physically bordered tables and erase ONLY thin grid rule lines safely before OCR.
        // Never erase dense/shaded regions prior to OCR (text-first architecture extracts all text first).
        val adaptiveInkMask = PageImagePreprocessor.computeAdaptiveInkMask(lum, width, height)
        val detectedTableGrids = PageImagePreprocessor.detectBorderedTableGrids(
            gray = lum,
            width = width,
            height = height,
            inkMaskOverride = adaptiveInkMask
        )
        PageImagePreprocessor.eraseTableBorderLinesForOcr(
            gray = lum,
            width = width,
            height = height,
            tables = detectedTableGrids,
            inkMaskOverride = adaptiveInkMask
        )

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
                        val mapped = (((valLum - lowThresh) * 255) / span).coerceIn(0, 255)
                        // Snap light paper grain & tinted box shading cleanly to pure white
                        if (mapped >= 196) 255 else mapped
                    }
                }
                grayOut[rowOffset + x] = finalGray
            }
        }

        // 5a. Despeckle pass 1: remove isolated 1px dark specks surrounded by white paper
        val stage1 = IntArray(totalPixels)
        System.arraycopy(grayOut, 0, stage1, 0, totalPixels)
        for (y in 1 until height - 1) {
            val rowOffset = y * width
            for (x in 1 until width - 1) {
                val idx = rowOffset + x
                if (grayOut[idx] < 185) {
                    var darkNeighbors = 0
                    if (grayOut[idx - width - 1] < 185) darkNeighbors++
                    if (grayOut[idx - width] < 185) darkNeighbors++
                    if (grayOut[idx - width + 1] < 185) darkNeighbors++
                    if (grayOut[idx - 1] < 185) darkNeighbors++
                    if (grayOut[idx + 1] < 185) darkNeighbors++
                    if (grayOut[idx + width - 1] < 185) darkNeighbors++
                    if (grayOut[idx + width] < 185) darkNeighbors++
                    if (grayOut[idx + width + 1] < 185) darkNeighbors++
                    if (darkNeighbors <= 1) {
                        stage1[idx] = 255
                    }
                }
            }
        }

        // 5b. Despeckle pass 2: remove isolated 2-3px bleed-through/halftone specks with empty 5x5 perimeter
        val outPixels = IntArray(totalPixels)
        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                val idx = rowOffset + x
                var g = stage1[idx]
                if (g < 170 && x in 2 until (width - 2) && y in 2 until (height - 2)) {
                    var dark3x3 = 0
                    for (dy in -1..1) {
                        val rOff = (y + dy) * width
                        for (dx in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            if (stage1[rOff + x + dx] < 165) dark3x3++
                        }
                    }
                    if (dark3x3 <= 2) {
                        var ringDark = 0
                        for (dx in -2..2) {
                            if (stage1[(y - 2) * width + x + dx] < 165) ringDark++
                            if (stage1[(y + 2) * width + x + dx] < 165) ringDark++
                        }
                        if (ringDark == 0) {
                            for (dy in -1..1) {
                                val rOff = (y + dy) * width
                                if (stage1[rOff + x - 2] < 165) ringDark++
                                if (stage1[rOff + x + 2] < 165) ringDark++
                            }
                        }
                        if (ringDark == 0) {
                            g = 255
                        }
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
     * Formats ML Kit VisionText into smart-unwrapped paragraphs or exact book lines,
     * optionally splitting 2-column layouts cleanly left-column-first then right-column.
     */
    fun formatMlKitBookLayout(
        visionText: Text,
        unwrapParagraphs: Boolean = true,
        twoColumnMode: Boolean = false,
        extraFigureBoxes: List<OcrLineBox> = emptyList(),
        detectedTables: List<PageImagePreprocessor.TableGridRect> = emptyList()
    ): String {
        val rawLines = visionText.textBlocks
            .flatMap { block ->
                val blockLines = block.lines.filter { it.text.isNotBlank() }
                blockLines.mapIndexedNotNull { idx, line ->
                    val box = line.boundingBox ?: return@mapIndexedNotNull null
                    OcrLineBox(
                        text = line.text.trim(),
                        left = box.left,
                        top = box.top,
                        right = box.right,
                        bottom = box.bottom,
                        paraBreakAfter = idx == blockLines.lastIndex
                    )
                }
            } + extraFigureBoxes
        if (rawLines.isEmpty()) return ""
        return formatStructuredBookLines(
            lines = rawLines,
            unwrapParagraphs = unwrapParagraphs,
            twoColumnMode = twoColumnMode,
            isBengaliMode = false,
            detectedTables = detectedTables
        )
    }

    /**
     * Pure-Kotlin geometry-aware book layout engine shared by both Tesseract (Bengali/Mixed)
     * and ML Kit (English). Handles:
     * - 2-column gutter detection (left column top-to-bottom, then right column, keeping top spanning titles)
     * - Smart paragraph unwrapping (joins margin-wrapped lines within a paragraph; breaks only on genuine
     *   paragraph endings, vertical paragraph spacing, indentation, or headings)
     * - Bordered & borderless N-column table reconstruction
     * - Optional exact book-line preservation when [unwrapParagraphs] is false
     */
    fun formatStructuredBookLines(
        lines: List<OcrLineBox>,
        unwrapParagraphs: Boolean = true,
        twoColumnMode: Boolean = false,
        isBengaliMode: Boolean = true,
        detectedTables: List<PageImagePreprocessor.TableGridRect> = emptyList()
    ): String {
        val valid = lines.filter { it.text.isNotBlank() }
        if (valid.isEmpty()) return ""

        val sortedHeights = valid.map { it.height }.sorted()
        val medianH = sortedHeights[sortedHeights.size / 2].toFloat().coerceAtLeast(14f)

        val shouldUseTwoColumns = (twoColumnMode && valid.size >= 4) ||
            (!twoColumnMode && detectAutoTwoColumnLayout(valid, medianH))

        val rawFormatted = if (shouldUseTwoColumns) {
            formatTwoColumnPage(valid, medianH, unwrapParagraphs, isBengaliMode, detectedTables)
        } else {
            formatSingleColumnLines(valid, medianH, unwrapParagraphs, isBengaliMode, detectedTables)
        }

        return postProcessOfflineText(rawFormatted, isBengaliMode = isBengaliMode)
    }

    /**
     * Automatically distinguishes true 2-column book/magazine prose (independent left/right columns)
     * from 2-column comparison tables, TOCs, or 2-up MCQ option sheets.
     */
    internal fun detectAutoTwoColumnLayout(allLines: List<OcrLineBox>, medianH: Float): Boolean {
        val lines = allLines.filterNot { FigureDocumentParser.isStandaloneFigureToken(it.text) }
        if (lines.size < 8) return false
        val minLeft = lines.minOf { it.left }
        val maxRight = lines.maxOf { it.right }
        val totalSpan = (maxRight - minLeft).coerceAtLeast(1)

        val searchStart = minLeft + (totalSpan * 0.38f).roundToInt()
        val searchEnd = minLeft + (totalSpan * 0.62f).roundToInt()
        val step = (totalSpan / 40).coerceAtLeast(4)
        val crossMargin = (medianH * 0.5f).roundToInt()

        var bestGutter = minLeft + totalSpan / 2
        var bestScore = Int.MAX_VALUE
        var x = searchStart
        while (x <= searchEnd) {
            var crossCount = 0
            var leftCount = 0
            var rightCount = 0
            for (line in lines) {
                if (line.left < x - crossMargin && line.right > x + crossMargin) {
                    crossCount++
                } else if (line.centerX <= x) {
                    leftCount++
                } else {
                    rightCount++
                }
            }
            val score = crossCount * 12 + abs(leftCount - rightCount)
            if (score < bestScore) {
                bestScore = score
                bestGutter = x
            }
            x += step
        }

        val spanThreshold = (medianH * 0.65f).roundToInt()
        val spanning = mutableListOf<OcrLineBox>()
        val leftCol = mutableListOf<OcrLineBox>()
        val rightCol = mutableListOf<OcrLineBox>()

        for (line in lines) {
            if (line.left < bestGutter - spanThreshold && line.right > bestGutter + spanThreshold) {
                spanning.add(line)
            } else if (line.centerX <= bestGutter) {
                leftCol.add(line)
            } else {
                rightCol.add(line)
            }
        }

        if (leftCol.size < 4 || rightCol.size < 4) return false
        if (spanning.size > 2 && spanning.size > (lines.size * 0.15f).roundToInt()) return false

        val leftTop = leftCol.minOf { it.top }
        val leftBottom = leftCol.maxOf { it.bottom }
        val rightTop = rightCol.minOf { it.top }
        val rightBottom = rightCol.maxOf { it.bottom }
        val overlap = (min(leftBottom, rightBottom) - max(leftTop, rightTop)).coerceAtLeast(0)
        val maxColHeight = max(leftBottom - leftTop, rightBottom - rightTop).coerceAtLeast(1)
        if (overlap.toFloat() / maxColHeight.toFloat() < 0.58f) return false

        val rawGutterGap = rightCol.minOf { it.left } - leftCol.maxOf { it.right }
        if (rawGutterGap < (medianH * 1.3f).roundToInt()) return false
        if ((leftCol.size < 5 || rightCol.size < 5) && rawGutterGap < (medianH * 2.0f).roundToInt()) return false

        // Reject 2-up MCQ or Comparison Tables: count horizontally paired rows with same baseline
        val mcqRightHits = rightCol.count {
            it.text.trim().matches(Regex("^(?:[কখগঘঙচ]\\s*[).।:]|\\([কখগঘঙচb-dB-D]\\)|[b-dB-D]\\s*[).])\\s+\\S+.*$"))
        }
        if (mcqRightHits >= 2) return false

        var pairedRows = 0
        for (l in leftCol) {
            if (rightCol.any { r -> abs(l.centerY - r.centerY) < medianH * 0.45f }) {
                pairedRows++
            }
        }
        val pairedRatio = pairedRows.toFloat() / min(leftCol.size, rightCol.size).toFloat()

        val stopRegex = Regex(".*[\u0964.?!:]$")
        val leftWrappedLines = leftCol.count { !stopRegex.matches(it.text.trim()) }
        val rightWrappedLines = rightCol.count { !stopRegex.matches(it.text.trim()) }
        val stopLinesCount = (leftCol + rightCol).count { stopRegex.matches(it.text.trim()) }
        val avgWordsPerBox = (leftCol + rightCol).map {
            it.text.trim().split(Regex("\\s+")).size
        }.average()
        val hasTableTitleCue = spanning.any {
            it.text.trim().matches(Regex(".*(?:পার্থক্য|তুলনা|তালিকা|ছক|সময়সূচি|সময়সূচি|Comparison|Difference|Table|Chart).*"))
        }
        val interColGap = (rightCol.minOf { it.left } - leftCol.maxOf { it.right }).coerceAtLeast(0)

        // Comparison tables align left/right cells on matching Y baselines with short cells,
        // table heading cues, zero prose stops, or wide column gutters
        if (hasTableTitleCue && pairedRatio >= 0.55f) {
            return false
        }
        if (pairedRatio >= 0.68f && avgWordsPerBox <= 4.5 && (stopLinesCount == 0 || interColGap >= medianH * 4.5f)) {
            return false
        }
        return leftWrappedLines >= 2 && rightWrappedLines >= 2
    }

    private fun formatTwoColumnPage(
        lines: List<OcrLineBox>,
        medianH: Float,
        unwrapParagraphs: Boolean,
        isBengaliMode: Boolean,
        detectedTables: List<PageImagePreprocessor.TableGridRect> = emptyList()
    ): String {
        val minLeft = lines.minOf { it.left }
        val maxRight = lines.maxOf { it.right }
        val totalSpan = (maxRight - minLeft).coerceAtLeast(1)

        // Find optimal vertical gutter split inside the middle 38%..62% band
        val searchStart = minLeft + (totalSpan * 0.38f).roundToInt()
        val searchEnd = minLeft + (totalSpan * 0.62f).roundToInt()
        val step = (totalSpan / 40).coerceAtLeast(4)
        val crossMargin = (medianH * 0.5f).roundToInt()

        var bestGutter = minLeft + totalSpan / 2
        var bestScore = Int.MAX_VALUE
        var x = searchStart
        while (x <= searchEnd) {
            var crossCount = 0
            var leftCount = 0
            var rightCount = 0
            for (line in lines) {
                if (line.left < x - crossMargin && line.right > x + crossMargin) {
                    crossCount++
                } else if (line.centerX <= x) {
                    leftCount++
                } else {
                    rightCount++
                }
            }
            val score = crossCount * 12 + abs(leftCount - rightCount)
            if (score < bestScore) {
                bestScore = score
                bestGutter = x
            }
            x += step
        }

        val spanThreshold = (medianH * 0.65f).roundToInt()
        val spanning = mutableListOf<OcrLineBox>()
        val leftCol = mutableListOf<OcrLineBox>()
        val rightCol = mutableListOf<OcrLineBox>()

        for (line in lines) {
            if (line.left < bestGutter - spanThreshold && line.right > bestGutter + spanThreshold) {
                spanning.add(line)
            } else if (line.centerX <= bestGutter) {
                leftCol.add(line)
            } else {
                rightCol.add(line)
            }
        }

        if (leftCol.size < 2 || rightCol.size < 2) {
            return formatSingleColumnLines(lines, medianH, unwrapParagraphs, isBengaliMode, detectedTables)
        }

        val firstColumnTop = minOf(leftCol.minOf { it.top }, rightCol.minOf { it.top })
        val topHeadings = spanning.filter { it.top < firstColumnTop + medianH }
        val bottomSpanning = spanning.filter { it.top >= firstColumnTop + medianH }

        val sections = mutableListOf<String>()
        if (topHeadings.isNotEmpty()) {
            sections += formatSingleColumnLines(topHeadings, medianH, unwrapParagraphs = false, isBengaliMode = isBengaliMode, detectedTables = detectedTables)
        }
        sections += formatSingleColumnLines(leftCol, medianH, unwrapParagraphs, isBengaliMode, detectedTables)
        sections += formatSingleColumnLines(rightCol, medianH, unwrapParagraphs, isBengaliMode, detectedTables)
        if (bottomSpanning.isNotEmpty()) {
            sections += formatSingleColumnLines(bottomSpanning, medianH, unwrapParagraphs, isBengaliMode, detectedTables)
        }
        return sections.filter { it.isNotBlank() }.joinToString("\n\n")
    }

    private fun formatSingleColumnLines(
        lines: List<OcrLineBox>,
        medianH: Float,
        unwrapParagraphs: Boolean,
        isBengaliMode: Boolean,
        detectedTables: List<PageImagePreprocessor.TableGridRect> = emptyList()
    ): String {
        return BookLayoutPatternEngine.formatColumnWithPatterns(
            lines = lines,
            medianH = medianH,
            unwrapParagraphs = unwrapParagraphs,
            isBengaliMode = isBengaliMode,
            detectedTables = detectedTables
        )
    }

    private val RUNNING_PAGE_HEADER_REGEX = Regex(
        "^(?:(?:পৃষ্ঠা|পৃ\\.|Page)\\s*[0-9\u09E6-\u09EF]{1,4}(?:\\s*(?:এর|of)\\s*[0-9\u09E6-\u09EF]{1,4})?|[-–—]\\s*[0-9\u09E6-\u09EF]{1,4}\\s*[-–—]|[0-9\u09E6-\u09EF]{1,4}|ফর্মানং\\s*[0-9\u09E6-\u09EF\\-–/]+)$",
        RegexOption.IGNORE_CASE
    )

    private fun isFuzzyDuplicateHeader(a: String, b: String): Boolean {
        val na = a.trim().lowercase().replace(Regex("\\s+"), " ")
        val nb = b.trim().lowercase().replace(Regex("\\s+"), " ")
        if (na.length !in 4..48 || nb.length !in 4..48) return false
        if (na == nb) return true
        val maxLen = maxOf(na.length, nb.length)
        if (kotlin.math.abs(na.length - nb.length) > (maxLen * 0.25f).toInt().coerceAtLeast(2)) return false
        val prev = IntArray(nb.length + 1) { it }
        val curr = IntArray(nb.length + 1)
        for (i in 1..na.length) {
            curr[0] = i
            for (j in 1..nb.length) {
                val cost = if (na[i - 1] == nb[j - 1]) 0 else 1
                curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            System.arraycopy(curr, 0, prev, 0, prev.size)
        }
        val dist = prev[nb.length]
        val similarity = 1f - (dist.toFloat() / maxLen.toFloat())
        return similarity >= 0.80f
    }

    /**
     * Stitches consecutive scanned book pages seamlessly:
     * - Strips redundant exact or fuzzy near-duplicate running headers & page numbers/footers.
     * - If the previous page ended mid-sentence (no terminal stop) and the next page does not
     *   open with a new heading/question/table/list/box, continues the exact same paragraph smoothly.
     * - Otherwise inserts a clean page divider.
     */
    fun stitchMultiPageTexts(
        existingText: String,
        nextPageText: String,
        nextPageNumber: Int,
        isBengaliUi: Boolean
    ): String {
        val prevTrimmed = existingText.trimEnd()
        var nextLines = nextPageText.trim().replace("\r\n", "\n").lines().toMutableList()
        if (prevTrimmed.isEmpty()) return nextPageText.trim()
        if (nextLines.isEmpty() || nextLines.all { it.isBlank() }) return prevTrimmed

        val prevFirstHeader = prevTrimmed.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() && !FigureDocumentParser.isStandaloneFigureToken(it) }
            .orEmpty()

        // Strip repeated exact/fuzzy short running book title or standalone top page number from top of next page
        while (nextLines.size > 1) {
            val top = nextLines.first().trim()
            if (top.isEmpty()) {
                nextLines.removeAt(0)
                continue
            }
            val matchesRunningPageNum = RUNNING_PAGE_HEADER_REGEX.matches(top)
            val matchesPrevRunningHeader = top.length in 3..48 &&
                !FigureDocumentParser.isStandaloneFigureToken(top) &&
                (prevFirstHeader.equals(top, ignoreCase = true) || isFuzzyDuplicateHeader(prevFirstHeader, top))
            if (matchesRunningPageNum || matchesPrevRunningHeader) {
                nextLines.removeAt(0)
            } else {
                break
            }
        }

        // Strip trailing standalone page number / metadata footer from bottom of next page
        while (nextLines.size > 1) {
            val bot = nextLines.last().trim()
            if (bot.isEmpty()) {
                nextLines.removeAt(nextLines.lastIndex)
                continue
            }
            if (RUNNING_PAGE_HEADER_REGEX.matches(bot)) {
                nextLines.removeAt(nextLines.lastIndex)
            } else {
                break
            }
        }

        val nextTrimmed = nextLines.joinToString("\n").trim()
        if (nextTrimmed.isEmpty()) return prevTrimmed

        val prevLastLine = prevTrimmed.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() }.orEmpty()
        val nextFirstLine = nextTrimmed.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()

        val prevEndsComplete = prevLastLine.matches(Regex(".*[\u0964.?!:ঃ”’\")\\]]$")) ||
            BookLayoutPatternEngine.startsDistinctStructuralBlock(prevLastLine)
        val nextStartsNewBlock = BookLayoutPatternEngine.startsDistinctStructuralBlock(nextFirstLine)

        if (!prevEndsComplete && !nextStartsNewBlock) {
            return if (prevTrimmed.length >= 2 &&
                prevTrimmed.endsWith("-") &&
                prevTrimmed[prevTrimmed.length - 2].isLetter()
            ) {
                prevTrimmed.dropLast(1) + nextTrimmed
            } else {
                "$prevTrimmed $nextTrimmed"
            }
        }

        val divider = if (isBengaliUi) {
            "\n\n--- পাতা $nextPageNumber ---\n\n"
        } else {
            "\n\n--- Page $nextPageNumber ---\n\n"
        }
        return prevTrimmed + divider + nextTrimmed
    }

    private val DETACHED_BENGALI_SIGNS_REGEX = Regex("\\s+([\u0981-\u0983\u09BC\u09BE-\u09CD\u09D7]+)")
    private val BENGALI_PIPE_END_REGEX = Regex("([\u0980-\u09FF])\\s*\\|+")
    private val BENGALI_SPACE_BEFORE_PUNCT_REGEX = Regex("\\s+([\u0964,?!;:])")
    private val NOISE_ONLY_LINE_REGEX = Regex("^[\\s.,:;\"'`‘’“”~|\\-_=+—–•·*\\\\/<>©®¢™°$]{1,12}$")
    private val DEGREE_FRAGMENT_ONLY_LINE_REGEX = Regex("^[0-9\u09E6-\u09EF]{1,2}°$")
    private val MULTI_SPACE_REGEX = Regex(" {2,}")

    private val CORRUPT_OCR_SYMBOLS_REGEX = Regex("(?:[©®™¢¤§¶†‡]+|(?<!_)_(?!_)|(?<!_)__(?!_))")
    private val BORDER_LINE_PIPE_NOISE_REGEX = Regex("(?:^|\\s)[—–-]*_{1,2}(?=[\\s|]|$)|(?:^|\\s)\\|+(?=\\s|$)|\\s+[—–-]+$")
    private val DANGLING_MATH_SYMBOL_BN_REGEX = Regex(
        "(?:(?<![0-9\u09E6-\u09EF\u0980-\u09FFA-Za-z)]\\s?)=+|=+(?!\\s?[0-9\u09E6-\u09EF\u0980-\u09FFA-Za-z(])|(?<![0-9\u09E6-\u09EFA-Za-z)]\\s?)[<>]+|[<>]+(?!\\s?[0-9\u09E6-\u09EFA-Za-z(]))"
    )
    private val TRAILING_ORPHAN_DEGREE_REGEX = Regex("(?<=[\u0964?!.]\\s)[0-9]{1,2}°$")
    private val STRAY_LEADING_LINE_PUNCT_REGEX = Regex("^[:;,=<>’‘'`~|\\\\/]+\\s*")
    private val GLUED_OPEN_PAREN_BN_REGEX = Regex("([\u0980-\u09FF])\\(([\u0980-\u09FF])")
    private val STANDALONE_HALANT_FRAGMENT_REGEX = Regex("(^|\\s)[\u0995-\u09B9\u09DC-\u09DF]\u09CD(?=\\s|$)")

    private val LEADING_SPECK_QUOTE_REGEX = Regex("(^|\\s)['`’]+(?=[\u0980-\u09FF])")
    private val TRAILING_SPECK_QUOTE_REGEX = Regex("([\u0980-\u09FF\u0964?!,])['`]+(?=\\s|$)")
    private val INLINE_SPECK_DOT_BN_REGEX = Regex("([\u0980-\u09FF]{2,})\\.+\\s*(?=[\u0980-\u09FF])")
    private val INLINE_SPECK_TIGHT_COLON_BN_REGEX = Regex("([\u0985-\u09DC\u09DF]{2,}):(?=[\u0985-\u09DC\u09DF])")
    private val MID_LINE_SPECK_COLON_BN_REGEX = Regex("(?<=\\s)([\u0985-\u09DC\u09DF]{2,}):\\s+(?=[\u0985-\u09DC\u09DF])")
    private val LEADING_NUMBERED_BN_MARKER_PREFIX_REGEX = Regex("^(?:[0-9\u09E6-\u09EF]{1,3}|[ক-হ])[.)]\\s+$")
    private val TRAILING_STRAY_PUNCT_AFTER_STOP_REGEX = Regex("([\u0964?!])[.,:;]+")
    private val TRAILING_COLON_SEMI_BN_LINE_REGEX = Regex(
        "([\u0980-\u09FF])(?:;+|(?<!হলো|হল|যথা|যেমন|নিম্নরূপ|আছে|হয়|হয়|উপকরণ|প্রণালি|প্রণালী|পদ্ধতি|পরিবেশন|সমাধান|উদাহরণ|গঠন|সিলেবাস|পাঠ্যক্রম|বিষয়|বিষয়|তারিখ|প্রশ্ন|উত্তর|সংজ্ঞা|সূত্র|মোট|সর্বমোট|টাকা|বিল|নাম|রোল|শ্রেণি|শ্রেণী|শাখা|নোট|বিজ্ঞপ্তি|লক্ষণ|ফলাফল|সিদ্ধান্ত|সতর্কতা|করণীয়|করণীয়|তালিকা|পার্থক্য|বৈশিষ্ট্য|কারণ|উপসংহার|ব্যাখ্যা|প্রমাণ|উদ্দীপক|বিবরণ|অংশ|উদ্দেশ্য|শিখনফল|কাজ|ভূখণ্ড|সরকার|সার্বভৌমত্ব|জনগোষ্ঠী|জনসংখ্যা):+)$"
    )
    private val LEADING_ASCII_EIGHT_BN_REGEX = Regex("^8([.)])(?=\\s+[\u0980-\u09FF])")
    private val PHONE_CONTEXT_LINE_REGEX = Regex("(?:ফোন|মোবাইল|যোগাযোগ|হেল্পলাইন|Phone|Mobile|Tel|Call|Contact)\\s*[:ঃ]?", RegexOption.IGNORE_CASE)
    private val REPEATED_PUNCT_BURST_REGEX = Regex("[.:;]{2,}")
    private val NUMBER_COLON_NOISE_REGEX = Regex(
        "(^|\\s)(?:[0-9\u09E6-\u09EF]+:[0-9\u09E6-\u09EF:]*:|(?:[0-9]+:[\u09E6-\u09EF]+|[\u09E6-\u09EF]+:[0-9]+)[0-9\u09E6-\u09EF:]*)(?=\\s|$)"
    )
    private val FORMATTED_TABLE_LINE_REGEX = Regex("^.*\\S.*\\s\\|\\s.*$")

    /**
     * Cleans common OCR artifacts, detached Bengali vowel signs, stray speck punctuation,
     * corrupt symbols, halant fragments, ghost number bursts, and context-aware Bengali spellings
     * while preserving formatted table column dividers and genuine book line breaks.
     */
    fun postProcessOfflineText(raw: String, isBengaliMode: Boolean): String {
        val isScienceMathPage = BengaliOfflineDictionary.detectScienceMathContext(raw)
        val rawLines = raw.replace("\r\n", "\n").lines()
        val hasPipeSep = BooleanArray(rawLines.size) { idx ->
            val t = rawLines[idx].trim()
            t.isNotEmpty() &&
                !FigureDocumentParser.isStandaloneFigureToken(t) &&
                !NOISE_ONLY_LINE_REGEX.matches(t) &&
                FORMATTED_TABLE_LINE_REGEX.matches(t)
        }
        val cleanedLines = rawLines.mapIndexedNotNull { idx, line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@mapIndexedNotNull ""
            if (FigureDocumentParser.isStandaloneFigureToken(trimmed)) return@mapIndexedNotNull trimmed
            if (NOISE_ONLY_LINE_REGEX.matches(trimmed)) return@mapIndexedNotNull null

            val isTableLine = if (hasPipeSep[idx]) {
                val sepCount = trimmed.split(" | ").size - 1
                val adjacentPipe = (idx > 0 && hasPipeSep[idx - 1]) ||
                    (idx < hasPipeSep.lastIndex && hasPipeSep[idx + 1])
                sepCount >= 2 || adjacentPipe
            } else {
                false
            }

            if (isTableLine) {
                val rawCells = trimmed.split(" | ")
                val cleanedCells = rawCells.map { cell ->
                    cleanSingleLineSegment(cell, isBengaliMode, isScienceMathPage) ?: ""
                }
                return@mapIndexedNotNull if (cleanedCells.all { it.isBlank() }) null else cleanedCells.joinToString(" | ")
            }

            cleanSingleLineSegment(trimmed, isBengaliMode, isScienceMathPage)
        }

        return cleanedLines
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    private fun cleanSingleLineSegment(
        rawSegment: String,
        isBengaliMode: Boolean,
        isScienceMathPage: Boolean
    ): String? {
        var current = rawSegment.trim()
        if (current.isEmpty() || NOISE_ONLY_LINE_REGEX.matches(current)) return null
        current = MULTI_SPACE_REGEX.replace(current, " ")

        if (isBengaliMode || current.any { it in '\u0980'..'\u09FF' }) {
            current = BengaliOfflineDictionary.correctEnglishOcrLine(current)
            current = DETACHED_BENGALI_SIGNS_REGEX.replace(current, "$1")
            current = BENGALI_PIPE_END_REGEX.replace(current, "$1\u0964")
            current = current.replace(Regex("([\u0980-\u09FF])\\s+\\|(\\s|$)"), "$1\u0964$2")
            current = current.replace(Regex("([\u0980-\u09FF])\\s+[lI](\\s+[\u0980-\u09FF]|$)"), "$1\u0964$2")
            current = CORRUPT_OCR_SYMBOLS_REGEX.replace(current, " ")
            current = BORDER_LINE_PIPE_NOISE_REGEX.replace(current, " ")
            current = DANGLING_MATH_SYMBOL_BN_REGEX.replace(current, " ")
            current = NUMBER_COLON_NOISE_REGEX.replace(current, " ")
            current = REPEATED_PUNCT_BURST_REGEX.replace(current, " ")
            current = GLUED_OPEN_PAREN_BN_REGEX.replace(current, "$1$2")
            current = STANDALONE_HALANT_FRAGMENT_REGEX.replace(current, "$1")
            current = LEADING_SPECK_QUOTE_REGEX.replace(current, "$1")
            current = TRAILING_SPECK_QUOTE_REGEX.replace(current, "$1")
            // Scrub isolated map/icon noise tokens (e.g. "788888", "22907017100 0", "Lpazan2et", "৪০৮৮২.")
            // before INLINE_SPECK_DOT_BN_REGEX strips the stray trailing period on tokens like "৪০৮৮২.".
            // Spares phone numbers, years, decimals, comma numbers, and round 5-7 digit numbers.
            if (isBengaliMode &&
                !PHONE_CONTEXT_LINE_REGEX.containsMatchIn(current) &&
                current.count { it in '\u0980'..'\u09FF' } >= 4
            ) {
                val tokens = current.split(" ")
                val kept = ArrayList<String>(tokens.size)
                var droppedBigDigitBurst = false
                for (tok in tokens) {
                    val isBigBurst = OfflineTesseractOcr.isUnambiguousDigitBurstWithoutConf(tok)
                    val isMixedJunk = OfflineTesseractOcr.isMixedAlnumGarbageToken(tok)
                    val isOrphanZeroAfterBurst = droppedBigDigitBurst && (tok == "0" || tok == "০")
                    if (isBigBurst || isMixedJunk || isOrphanZeroAfterBurst) {
                        droppedBigDigitBurst = isBigBurst
                        continue
                    }
                    droppedBigDigitBurst = false
                    kept.add(tok)
                }
                if (kept.size != tokens.size) {
                    current = kept.joinToString(" ")
                }
            }
            current = INLINE_SPECK_DOT_BN_REGEX.replace(current, "$1 ")
            current = INLINE_SPECK_TIGHT_COLON_BN_REGEX.replace(current, "$1 ")
            current = MID_LINE_SPECK_COLON_BN_REGEX.replace(current) { match ->
                val prefix = current.substring(0, match.range.first)
                if (LEADING_NUMBERED_BN_MARKER_PREFIX_REGEX.matches(prefix)) {
                    match.value
                } else {
                    "${match.groupValues[1]} "
                }
            }
            current = TRAILING_STRAY_PUNCT_AFTER_STOP_REGEX.replace(current, "$1")
            current = BENGALI_SPACE_BEFORE_PUNCT_REGEX.replace(current, "$1")
            current = TRAILING_COLON_SEMI_BN_LINE_REGEX.replace(current, "$1")
            if (isBengaliMode) {
                current = current.replace(Regex("([\u0980-\u09FF]{2,})\\.$"), "$1")
            }
            current = current.replace(Regex("\u0964([\u0980-\u09FFa-zA-Z0-9])"), "\u0964 $1")
            current = BengaliOfflineDictionary.correctLine(
                line = current,
                isScienceMathContext = isScienceMathPage || BengaliOfflineDictionary.detectScienceMathContext(current)
            )
            current = LEADING_ASCII_EIGHT_BN_REGEX.replace(current, "৪$1")
            current = MULTI_SPACE_REGEX.replace(current, " ").trim()
            current = TRAILING_ORPHAN_DEGREE_REGEX.replace(current, "").trim()
            current = STRAY_LEADING_LINE_PUNCT_REGEX.replace(current, "").trim()
            if (NOISE_ONLY_LINE_REGEX.matches(current) || DEGREE_FRAGMENT_ONLY_LINE_REGEX.matches(current)) {
                return null
            }
        } else {
            current = BengaliOfflineDictionary.correctEnglishOcrLine(current)
            current = current.replace(Regex("\\s+([.,?!;:])"), "$1")
        }

        return current.trim().takeIf { it.isNotEmpty() }
    }
}
