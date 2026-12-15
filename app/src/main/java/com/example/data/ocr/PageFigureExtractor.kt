package com.example.data.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.example.data.local.FigureDocumentParser
import com.example.data.local.FigureRenderMode
import com.example.data.local.InlineFigureRef
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin & Android Bitmap offline diagram/figure detector and sculptor:
 * - Detects dense illustrations/photos AND sparse thin-line geometry/graphs/circuits.
 * - Classifies each figure automatically as SKETCH (diagrams/line-art) vs PHOTO (halftones/photos).
 * - Sculpts SKETCH regions by carving away uneven paper shadows & noise dots while preserving
 *   smooth anti-aliased ink strokes & dots on a theme-adaptable transparent canvas.
 */
object PageFigureExtractor {

    data class FigureBox(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val fromDenseMask: Boolean = false
    ) {
        val width: Int get() = (right - left).coerceAtLeast(1)
        val height: Int get() = (bottom - top).coerceAtLeast(1)
    }

    data class PositionedExtractedFigure(
        val ref: InlineFigureRef,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    ) {
        fun toOcrLineBox(): OcrLineBox = OcrLineBox(
            text = ref.toMarkerToken(),
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            paraBreakAfter = true
        )
    }

    /**
     * Pure-Kotlin figure region detector combining dense illustration tiles and connected
     * sparse geometric line-art components while rejecting printed text paragraphs.
     */
    fun detectFigureBoxes(
        gray: IntArray,
        width: Int,
        height: Int
    ): List<FigureBox> {
        if (width < 80 || height < 80 || gray.size < width * height) return emptyList()

        val excludedTables = PageImagePreprocessor.detectBorderedTableGrids(gray, width, height)
        val rawCandidates = mutableListOf<FigureBox>()

        // 1. Dense diagram / photo tile connected components
        val tileMask = PageImagePreprocessor.detectDenseDiagramTileMask(gray, width, height)
        if (tileMask.cols >= 6 && tileMask.rows >= 6) {
            val tCols = tileMask.cols
            val tRows = tileMask.rows
            val tSize = tileMask.tileSize
            val visited = BooleanArray(tCols * tRows)
            val queue = IntArray(tCols * tRows)

            for (start in 0 until tCols * tRows) {
                if (visited[start] || !tileMask.maskedTiles[start]) continue
                var head = 0
                var tail = 0
                queue[tail++] = start
                visited[start] = true
                var minTx = tCols
                var maxTx = -1
                var minTy = tRows
                var maxTy = -1

                while (head < tail) {
                    val cur = queue[head++]
                    val tx = cur % tCols
                    val ty = cur / tCols
                    if (tx < minTx) minTx = tx
                    if (tx > maxTx) maxTx = tx
                    if (ty < minTy) minTy = ty
                    if (ty > maxTy) maxTy = ty

                    val nbs = intArrayOf(
                        if (tx > 0) cur - 1 else -1,
                        if (tx < tCols - 1) cur + 1 else -1,
                        if (ty > 0) cur - tCols else -1,
                        if (ty < tRows - 1) cur + tCols else -1
                    )
                    for (n in nbs) {
                        if (n >= 0 && !visited[n] && tileMask.maskedTiles[n]) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                }

                val pad = (tSize / 3).coerceAtLeast(6)
                rawCandidates.add(
                    FigureBox(
                        left = (minTx * tSize - pad).coerceAtLeast(0),
                        top = (minTy * tSize - pad).coerceAtLeast(0),
                        right = ((maxTx + 1) * tSize + pad).coerceAtMost(width),
                        bottom = ((maxTy + 1) * tSize + pad).coerceAtMost(height),
                        fromDenseMask = true
                    )
                )
            }
        }

        // 2. Sparse geometry / graph / circuit line-art components (downsampled 8-connected scan)
        val stride = (min(width, height) / 480).coerceIn(2, 4)
        val gw = width / stride
        val gh = height / stride
        if (gw >= 32 && gh >= 32) {
            val gDark = BooleanArray(gw * gh)
            for (gy in 0 until gh) {
                val y0 = gy * stride
                val y1 = min(height, y0 + stride)
                for (gx in 0 until gw) {
                    val x0 = gx * stride
                    val x1 = min(width, x0 + stride)
                    var hasInk = false
                    outer@ for (y in y0 until y1) {
                        val off = y * width
                        for (x in x0 until x1) {
                            if (gray[off + x] < 162) {
                                hasInk = true
                                break@outer
                            }
                        }
                    }
                    gDark[gy * gw + gx] = hasInk
                }
            }

            val visited = BooleanArray(gw * gh)
            val queue = IntArray(gw * gh)
            val minDiagW = max(56, (width * 0.085f).roundToInt())
            val minDiagH = max(56, (height * 0.075f).roundToInt())
            val minThinDim = max(24, (min(width, height) * 0.03f).roundToInt())

            for (start in 0 until gw * gh) {
                if (visited[start] || !gDark[start]) continue
                var head = 0
                var tail = 0
                queue[tail++] = start
                visited[start] = true

                var minGx = gw
                var maxGx = -1
                var minGy = gh
                var maxGy = -1
                var cellCount = 0

                while (head < tail) {
                    val cur = queue[head++]
                    cellCount++
                    val gx = cur % gw
                    val gy = cur / gw
                    if (gx < minGx) minGx = gx
                    if (gx > maxGx) maxGx = gx
                    if (gy < minGy) minGy = gy
                    if (gy > maxGy) maxGy = gy

                    for (dy in -1..1) {
                        val ny = gy + dy
                        if (ny !in 0 until gh) continue
                        val rowOff = ny * gw
                        for (dx in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            val nx = gx + dx
                            if (nx !in 0 until gw) continue
                            val n = rowOff + nx
                            if (!visited[n] && gDark[n]) {
                                visited[n] = true
                                queue[tail++] = n
                            }
                        }
                    }
                }

                val bx0 = (minGx * stride).coerceAtLeast(0)
                val by0 = (minGy * stride).coerceAtLeast(0)
                val bx1 = ((maxGx + 1) * stride).coerceAtMost(width)
                val by1 = ((maxGy + 1) * stride).coerceAtMost(height)
                val bw = bx1 - bx0
                val bh = by1 - by0
                val gSpanArea = ((maxGx - minGx + 1) * (maxGy - minGy + 1)).coerceAtLeast(1)
                val inkFill = cellCount.toFloat() / gSpanArea.toFloat()

                val extremeAspect = bw > bh * 14 || bh > bw * 14
                val coversWholePage = bw > width * 0.90f && bh > height * 0.80f
                val tooThinRule = bw < minThinDim || bh < minThinDim

                if (bw >= minDiagW &&
                    bh >= minDiagH &&
                    !extremeAspect &&
                    !coversWholePage &&
                    !tooThinRule &&
                    inkFill >= 0.025f
                ) {
                    if (!looksLikeTouchedTextParagraph(gray, width, bx0, by0, bx1, by1)) {
                        val pad = max(10, min(width, height) / 90)
                        rawCandidates.add(
                            FigureBox(
                                left = (bx0 - pad).coerceAtLeast(0),
                                top = (by0 - pad).coerceAtLeast(0),
                                right = (bx1 + pad).coerceAtMost(width),
                                bottom = (by1 + pad).coerceAtMost(height),
                                fromDenseMask = false
                            )
                        )
                    }
                }
            }
        }

        if (rawCandidates.isEmpty()) return emptyList()

        // 3. Merge nearby/overlapping candidate boxes into clean figure containers
        val mergeGap = max(18, min(width, height) / 42)
        val merged = rawCandidates.toMutableList()
        var changed = true
        while (changed) {
            changed = false
            outer@ for (i in 0 until merged.size) {
                for (j in i + 1 until merged.size) {
                    val a = merged[i]
                    val b = merged[j]
                    val overlapsX = a.left - mergeGap <= b.right && b.left - mergeGap <= a.right
                    val overlapsY = a.top - mergeGap <= b.bottom && b.top - mergeGap <= a.bottom
                    if (overlapsX && overlapsY) {
                        merged[i] = FigureBox(
                            left = min(a.left, b.left),
                            top = min(a.top, b.top),
                            right = max(a.right, b.right),
                            bottom = max(a.bottom, b.bottom),
                            fromDenseMask = a.fromDenseMask || b.fromDenseMask
                        )
                        merged.removeAt(j)
                        changed = true
                        break@outer
                    }
                }
            }
        }

        val filtered = if (excludedTables.isEmpty()) {
            merged
        } else {
            merged.filterNot { box ->
                excludedTables.any { table ->
                    val interW = (min(box.right, table.right) - max(box.left, table.left)).coerceAtLeast(0)
                    val interH = (min(box.bottom, table.bottom) - max(box.top, table.top)).coerceAtLeast(0)
                    val interArea = interW.toLong() * interH.toLong()
                    if (interArea <= 0L) return@any false
                    val boxArea = (box.width.toLong() * box.height.toLong()).coerceAtLeast(1L)
                    val tableArea = (table.width.toLong() * table.height.toLong()).coerceAtLeast(1L)
                    (interArea.toFloat() / boxArea.toFloat()) >= 0.45f ||
                        (interArea.toFloat() / tableArea.toFloat()) >= 0.55f
                }
            }
        }

        return filtered.sortedWith(compareBy<FigureBox>({ it.top }, { it.left }))
    }

    /**
     * Rejects accidentally connected text-line paragraphs by counting horizontal ink run transitions
     * across active dark rows (printed text lines have >= 9 letter transitions across wide bands
     * alongside regular inter-line white bands, unlike geometric drawings/graphs).
     */
    private fun looksLikeTouchedTextParagraph(
        gray: IntArray,
        pageWidth: Int,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int
    ): Boolean {
        val bw = (x1 - x0).coerceAtLeast(1)
        val bh = (y1 - y0).coerceAtLeast(1)
        val rowStep = (bh / 48).coerceAtLeast(1)
        val transitionsList = mutableListOf<Int>()
        var whiteRows = 0
        var sampledRows = 0
        var totalDarkPx = 0
        var totalSampledPx = 0

        var y = y0
        while (y < y1) {
            sampledRows++
            val off = y * pageWidth
            var rowDark = 0
            var transitions = 0
            var inRun = false
            for (x in x0 until x1) {
                val dark = gray[off + x] < 162
                if (dark) {
                    rowDark++
                    if (!inRun) {
                        transitions++
                        inRun = true
                    }
                } else {
                    inRun = false
                }
            }
            totalDarkPx += rowDark
            totalSampledPx += bw
            if (rowDark.toFloat() / bw.toFloat() < 0.03f) {
                whiteRows++
            } else {
                transitionsList.add(transitions)
            }
            y += rowStep
        }

        if (transitionsList.isEmpty() || sampledRows == 0) return false
        transitionsList.sort()
        val medianTransitions = transitionsList[transitionsList.size / 2]
        val whiteRowRatio = whiteRows.toFloat() / sampledRows.toFloat()
        val density = totalDarkPx.toFloat() / totalSampledPx.coerceAtLeast(1).toFloat()

        return medianTransitions >= 9 && whiteRowRatio >= 0.08f && density in 0.12f..0.42f
    }

    /**
     * Classifies a cropped figure region as either SKETCH (clean diagram, geometry, graph, circuit,
     * flowchart) or PHOTO (halftone/shaded photo or multi-tone photographic artwork).
     */
    fun classifyFigureStyle(
        gray: IntArray,
        rgbPixels: IntArray? = null
    ): FigureRenderMode {
        if (gray.isEmpty()) return FigureRenderMode.SKETCH
        var whiteCount = 0
        var darkInkCount = 0
        var midtoneCount = 0
        var coloredCount = 0
        val step = (gray.size / 30_000).coerceAtLeast(1)
        var sampled = 0

        var i = 0
        while (i < gray.size) {
            sampled++
            val l = gray[i]
            when {
                l >= 198 -> whiteCount++
                l <= 108 -> darkInkCount++
                else -> midtoneCount++
            }
            if (rgbPixels != null && i < rgbPixels.size) {
                val c = rgbPixels[i]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val chroma = max(r, max(g, b)) - min(r, min(g, b))
                if (chroma > 32) coloredCount++
            }
            i += step
        }

        if (sampled == 0) return FigureRenderMode.SKETCH
        val whiteRatio = whiteCount.toFloat() / sampled.toFloat()
        val midtoneRatio = midtoneCount.toFloat() / sampled.toFloat()
        val colorRatio = coloredCount.toFloat() / sampled.toFloat()

        // Continuous-tone photographs have heavy midtones + scarce white paper (or heavy color shading)
        if (midtoneRatio >= 0.36f && whiteRatio < 0.34f) {
            return FigureRenderMode.PHOTO
        }
        if (colorRatio >= 0.36f && midtoneRatio >= 0.28f) {
            return FigureRenderMode.PHOTO
        }
        return FigureRenderMode.SKETCH
    }

    /**
     * Sculpts a cropped diagram image into an ultra-clean, theme-tintable ARGB_8888 ink canvas:
     * - Carves away uneven paper lighting, grain, and 1-2px dust specks to pure transparency (alpha=0).
     * - Preserves thin geometry lines, smooth curves (anti-aliased edge alpha), dots, and embedded labels.
     * - Bridges 1px micro-gaps along thin lines so circles & triangles remain crisp.
     */
    fun sculptSketchPixels(
        gray: IntArray,
        width: Int,
        height: Int
    ): IntArray {
        val total = width * height
        if (width < 4 || height < 4 || gray.size < total) return IntArray(total)

        // 1. Integral image for local paper brightness estimation
        val integral = LongArray(total)
        for (y in 0 until height) {
            var rowSum = 0L
            val rowOff = y * width
            for (x in 0 until width) {
                val idx = rowOff + x
                rowSum += gray[idx].toLong()
                integral[idx] = if (y == 0) rowSum else integral[idx - width] + rowSum
            }
        }

        val winR = (max(width, height) / 16).coerceIn(10, 38)
        val alphaMap = IntArray(total)

        for (y in 0 until height) {
            val y1 = max(0, y - winR)
            val y2 = min(height - 1, y + winR)
            val rowOff = y * width
            for (x in 0 until width) {
                val x1 = max(0, x - winR)
                val x2 = min(width - 1, x + winR)
                val count = ((x2 - x1 + 1) * (y2 - y1 + 1)).coerceAtLeast(1)

                var sum = integral[y2 * width + x2]
                if (x1 > 0) sum -= integral[y2 * width + (x1 - 1)]
                if (y1 > 0) sum -= integral[(y1 - 1) * width + x2]
                if (x1 > 0 && y1 > 0) sum += integral[(y1 - 1) * width + (x1 - 1)]

                val localMean = (sum / count).toInt()
                val idx = rowOff + x
                val lum = gray[idx]
                val contrast = (localMean - lum).coerceAtLeast(0)
                if (contrast < 11) continue

                val leftL = gray[rowOff + max(0, x - 1)]
                val rightL = gray[rowOff + min(width - 1, x + 1)]
                val upL = gray[max(0, y - 1) * width + x]
                val downL = gray[min(height - 1, y + 1) * width + x]
                val grad = abs(rightL - leftL) + abs(downL - upL)

                val score = contrast + (grad * 0.22f).roundToInt()
                alphaMap[idx] = (((score - 11) * 255) / 26).coerceIn(0, 255)
            }
        }

        // 2. Despeckle isolated 1px noise dots
        val cleanedAlpha = IntArray(total)
        System.arraycopy(alphaMap, 0, cleanedAlpha, 0, total)
        for (y in 1 until height - 1) {
            val rowOff = y * width
            for (x in 1 until width - 1) {
                val idx = rowOff + x
                if (alphaMap[idx] > 0) {
                    var inkedNeighbors = 0
                    for (dy in -1..1) {
                        val nOff = (y + dy) * width
                        for (dx in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            if (alphaMap[nOff + x + dx] >= 45) inkedNeighbors++
                        }
                    }
                    if (inkedNeighbors == 0) {
                        cleanedAlpha[idx] = 0
                    }
                }
            }
        }

        // 3. Micro-bridge 1px hairline stroke gaps along horizontal, vertical, and diagonal paths
        val finalAlpha = IntArray(total)
        System.arraycopy(cleanedAlpha, 0, finalAlpha, 0, total)
        for (y in 1 until height - 1) {
            val rowOff = y * width
            for (x in 1 until width - 1) {
                val idx = rowOff + x
                if (cleanedAlpha[idx] < 30) {
                    val wA = cleanedAlpha[idx - 1]
                    val eA = cleanedAlpha[idx + 1]
                    val nA = cleanedAlpha[idx - width]
                    val sA = cleanedAlpha[idx + width]
                    val nwA = cleanedAlpha[idx - width - 1]
                    val seA = cleanedAlpha[idx + width + 1]
                    val neA = cleanedAlpha[idx - width + 1]
                    val swA = cleanedAlpha[idx + width - 1]

                    val bridged = when {
                        wA >= 135 && eA >= 135 -> (wA + eA) / 2
                        nA >= 135 && sA >= 135 -> (nA + sA) / 2
                        nwA >= 140 && seA >= 140 -> (nwA + seA) / 2
                        neA >= 140 && swA >= 140 -> (neA + swA) / 2
                        else -> 0
                    }
                    if (bridged > finalAlpha[idx]) {
                        finalAlpha[idx] = bridged.coerceIn(110, 225)
                    }
                }
            }
        }

        // 4. Emit neutral-black ARGB_8888 pixels with transparent paper (alpha = 0)
        return IntArray(total) { i ->
            val a = finalAlpha[i]
            if (a == 0) 0 else (a shl 24) or (18 shl 16) or (22 shl 8) or 26
        }
    }

    /**
     * Detects, reconstructs, saves to local internal figure storage, and returns positioned
     * figure references (aligned to `alignedBitmap` coordinates + optional margin offset for OCR).
     */
    fun extractAndSaveFigures(
        context: Context,
        alignedBitmap: Bitmap,
        ocrMarginOffsetPx: Int = 24
    ): List<PositionedExtractedFigure> {
        val w = alignedBitmap.width
        val h = alignedBitmap.height
        if (w < 80 || h < 80) return emptyList()

        val pixels = IntArray(w * h)
        alignedBitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val gray = IntArray(w * h) { i ->
            val c = pixels[i]
            (299 * ((c ushr 16) and 0xFF) + 587 * ((c ushr 8) and 0xFF) + 114 * (c and 0xFF)) / 1000
        }

        val boxes = detectFigureBoxes(gray, w, h)
        if (boxes.isEmpty()) return emptyList()

        val results = mutableListOf<PositionedExtractedFigure>()
        boxes.take(6).forEachIndexed { index, box ->
            val cw = box.width.coerceAtLeast(1)
            val ch = box.height.coerceAtLeast(1)
            val cropRgb = IntArray(cw * ch)
            val cropGray = IntArray(cw * ch)
            for (y in 0 until ch) {
                val srcOff = (box.top + y) * w + box.left
                val dstOff = y * cw
                System.arraycopy(pixels, srcOff, cropRgb, dstOff, cw)
                System.arraycopy(gray, srcOff, cropGray, dstOff, cw)
            }

            val autoStyle = classifyFigureStyle(cropGray, cropRgb)
            val figureId = UUID.randomUUID().toString().replace("-", "").take(12)

            // Build & save clean Sculpted Sketch PNG (transparent background + crisp sculpted ink)
            val sculptedArgb = sculptSketchPixels(cropGray, cw, ch)
            val sketchBmp = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888).apply {
                setPixels(sculptedArgb, 0, cw, 0, 0, cw, ch)
            }
            val trimmedSketch = trimTransparentMargin(sketchBmp, padPx = 10)
            if (trimmedSketch !== sketchBmp && !sketchBmp.isRecycled) sketchBmp.recycle()

            val outW = trimmedSketch.width.coerceAtLeast(1)
            val outH = trimmedSketch.height.coerceAtLeast(1)

            val sketchFile = FigureDocumentParser.figureFile(context, figureId, FigureRenderMode.SKETCH)
            FileOutputStream(sketchFile).use { fos ->
                trimmedSketch.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            trimmedSketch.recycle()

            // Save clean cropped original Photo JPEG (for Auto-Photo or instant user toggle)
            val origBmp = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888).apply {
                setPixels(cropRgb, 0, cw, 0, 0, cw, ch)
            }
            val origFile = FigureDocumentParser.figureFile(context, figureId, FigureRenderMode.PHOTO)
            FileOutputStream(origFile).use { fos ->
                origBmp.compress(Bitmap.CompressFormat.JPEG, 92, fos)
            }
            origBmp.recycle()

            val ref = InlineFigureRef(
                id = figureId,
                mode = autoStyle,
                width = if (autoStyle == FigureRenderMode.SKETCH) outW else cw,
                height = if (autoStyle == FigureRenderMode.SKETCH) outH else ch,
                caption = ""
            )
            results.add(
                PositionedExtractedFigure(
                    ref = ref,
                    left = box.left + ocrMarginOffsetPx,
                    top = box.top + ocrMarginOffsetPx,
                    right = box.right + ocrMarginOffsetPx,
                    bottom = box.bottom + ocrMarginOffsetPx
                )
            )
        }
        return results
    }

    /**
     * Detects bordered tables on [alignedBitmap] and returns them shifted by [ocrMarginOffsetPx]
     * so downstream OCR layout reconstruction aligns with padded OCR line bounding boxes.
     */
    fun detectTableGrids(
        alignedBitmap: Bitmap,
        ocrMarginOffsetPx: Int = 24
    ): List<PageImagePreprocessor.TableGridRect> {
        val w = alignedBitmap.width
        val h = alignedBitmap.height
        if (w < 120 || h < 90) return emptyList()

        val pixels = IntArray(w * h)
        alignedBitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val gray = IntArray(w * h) { i ->
            val c = pixels[i]
            (299 * ((c ushr 16) and 0xFF) + 587 * ((c ushr 8) and 0xFF) + 114 * (c and 0xFF)) / 1000
        }
        return PageImagePreprocessor.detectBorderedTableGrids(gray, w, h).map { t ->
            t.copy(
                left = t.left + ocrMarginOffsetPx,
                top = t.top + ocrMarginOffsetPx,
                right = t.right + ocrMarginOffsetPx,
                bottom = t.bottom + ocrMarginOffsetPx,
                colBoundaries = t.colBoundaries.map { it + ocrMarginOffsetPx },
                rowBoundaries = t.rowBoundaries.map { it + ocrMarginOffsetPx }
            )
        }
    }

    /**
     * Masks all detected figure boxes cleanly to white (255) on a copy of [source] so OCR engines
     * (like ML Kit or Tesseract) don't hallucinate stray text characters inside diagrams.
     */
    fun createFigureMaskedCopy(source: Bitmap, figureBoxes: List<PositionedExtractedFigure>, marginOffsetPx: Int): Bitmap {
        if (figureBoxes.isEmpty()) return source
        val copy = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(copy)
        val paint = android.graphics.Paint().apply {
            color = Color.WHITE
            style = android.graphics.Paint.Style.FILL
        }
        for (fig in figureBoxes) {
            val l = (fig.left - marginOffsetPx).coerceIn(0, copy.width).toFloat()
            val t = (fig.top - marginOffsetPx).coerceIn(0, copy.height).toFloat()
            val r = (fig.right - marginOffsetPx).coerceIn(0, copy.width).toFloat()
            val b = (fig.bottom - marginOffsetPx).coerceIn(0, copy.height).toFloat()
            if (r > l && b > t) {
                canvas.drawRect(l, t, r, b, paint)
            }
        }
        return copy
    }

    private fun trimTransparentMargin(src: Bitmap, padPx: Int): Bitmap {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)

        var minX = w
        var maxX = -1
        var minY = h
        var maxY = -1
        for (y in 0 until h) {
            val off = y * w
            for (x in 0 until w) {
                if (((px[off + x] ushr 24) and 0xFF) >= 24) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) return src

        val cx0 = (minX - padPx).coerceAtLeast(0)
        val cy0 = (minY - padPx).coerceAtLeast(0)
        val cx1 = (maxX + 1 + padPx).coerceAtMost(w)
        val cy1 = (maxY + 1 + padPx).coerceAtMost(h)
        val cw = (cx1 - cx0).coerceAtLeast(1)
        val ch = (cy1 - cy0).coerceAtLeast(1)
        if (cw >= w - 4 && ch >= h - 4) return src
        return Bitmap.createBitmap(src, cx0, cy0, cw, ch)
    }
}
