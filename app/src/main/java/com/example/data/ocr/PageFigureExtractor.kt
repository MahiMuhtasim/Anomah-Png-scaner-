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
    fun isProseTextLine(box: OcrLineBox): Boolean {
        val t = box.text.trim()
        if (t.isEmpty() || FigureDocumentParser.isStandaloneFigureToken(t)) return false
        val letterOrDigitCount = t.count { it.isLetterOrDigit() }
        if (letterOrDigitCount >= 8) return true
        val words = t.split(Regex("\\s+")).count { w -> w.any { it.isLetterOrDigit() } }
        return words >= 2 && letterOrDigitCount >= 4
    }

    private fun boxIntersectionArea(
        ax0: Int, ay0: Int, ax1: Int, ay1: Int,
        bx0: Int, by0: Int, bx1: Int, by1: Int
    ): Long {
        val iw = (min(ax1, bx1) - max(ax0, bx0)).coerceAtLeast(0)
        val ih = (min(ay1, by1) - max(ay0, by0)).coerceAtLeast(0)
        return iw.toLong() * ih.toLong()
    }

    private fun trimBoxAwayFromProseText(
        box: FigureBox,
        proseBoxes: List<OcrLineBox>,
        minW: Int,
        minH: Int
    ): FigureBox? {
        if (proseBoxes.isEmpty()) return box
        var l = box.left
        var t = box.top
        var r = box.right
        var b = box.bottom
        val margin = 4

        for (line in proseBoxes) {
            val inter = boxIntersectionArea(l, t, r, b, line.left, line.top, line.right, line.bottom)
            if (inter <= 0L) continue
            val lineW = line.width.coerceAtLeast(1)
            val lineH = line.height.coerceAtLeast(1)
            val boxW = (r - l).coerceAtLeast(1)
            val boxH = (b - t).coerceAtLeast(1)
            val overlapX = (min(r, line.right) - max(l, line.left)).coerceAtLeast(0)
            val overlapY = (min(b, line.bottom) - max(t, line.top)).coerceAtLeast(0)

            // Trim edge-grazing horizontal prose lines above/below the figure
            if (overlapX.toFloat() / lineW.toFloat() >= 0.35f && overlapY < boxH * 0.45f) {
                if (line.centerY < t + boxH * 0.28f && line.bottom + margin < b) {
                    t = max(t, line.bottom + margin)
                } else if (line.centerY > b - boxH * 0.28f && line.top - margin > t) {
                    b = min(b, line.top - margin)
                }
            }
            // Trim edge-grazing side-by-side prose lines left/right of the figure
            if (overlapY.toFloat() / lineH.toFloat() >= 0.35f && overlapX < boxW * 0.45f) {
                if (line.centerX < l + boxW * 0.32f && line.right + margin < r) {
                    l = max(l, line.right + margin)
                } else if (line.centerX > r - boxW * 0.32f && line.left - margin > l) {
                    r = min(r, line.left - margin)
                }
            }
        }

        val nw = r - l
        val nh = b - t
        return if (nw >= minW && nh >= minH) {
            box.copy(left = l, top = t, right = r, bottom = b)
        } else {
            null
        }
    }

    private fun overlapsSubstantialText(
        box: FigureBox,
        knownTextBoxes: List<OcrLineBox>,
        proseBoxes: List<OcrLineBox>
    ): Boolean {
        if (knownTextBoxes.isEmpty()) return false
        val boxArea = (box.width.toLong() * box.height.toLong()).coerceAtLeast(1L)
        var proseInsideCount = 0

        for (line in proseBoxes) {
            val cx = line.centerX
            val cy = line.centerY
            val centerInBox = cx >= box.left && cx <= box.right && cy >= box.top && cy <= box.bottom
            val inter = boxIntersectionArea(
                box.left, box.top, box.right, box.bottom,
                line.left, line.top, line.right, line.bottom
            )
            val lineArea = (line.width.toLong() * line.height.toLong()).coerceAtLeast(1L)
            if (centerInBox || inter.toFloat() / lineArea.toFloat() >= 0.45f) {
                proseInsideCount++
            }
        }

        if (proseInsideCount >= 1) return true

        var totalTextAreaInside = 0L
        var anyTextLineCount = 0
        var hasCalloutHeaderInside = false
        for (line in knownTextBoxes) {
            if (FigureDocumentParser.isStandaloneFigureToken(line.text)) continue
            val inter = boxIntersectionArea(
                box.left, box.top, box.right, box.bottom,
                line.left, line.top, line.right, line.bottom
            )
            if (inter > 0L) {
                totalTextAreaInside += inter
                val lineArea = (line.width.toLong() * line.height.toLong()).coerceAtLeast(1L)
                if (inter.toFloat() / lineArea.toFloat() >= 0.30f) {
                    anyTextLineCount++
                    if (ExtendedDocumentPatterns.isCalloutBoxTextLine(line.text)) {
                        hasCalloutHeaderInside = true
                    }
                }
            }
        }
        val textAreaRatio = totalTextAreaInside.toFloat() / boxArea.toFloat()
        if (hasCalloutHeaderInside) return true
        if (anyTextLineCount >= 2 && textAreaRatio >= 0.10f) return true
        return textAreaRatio >= 0.22f
    }

    /**
     * Rejects bordered single-row rectangular text/activity boxes (e.g. "কাজ : ...") that have
     * continuous top/bottom box lines and horizontal text-line cadence inside the inner padding.
     */
    private fun looksLikeBorderedTextBox(
        inkMask: BooleanArray,
        pageWidth: Int,
        pageHeight: Int,
        box: FigureBox
    ): Boolean {
        val bw = box.width
        val bh = box.height
        if (bw < 100 || bh < 34 || bw < bh * 1.4f) return false
        val padX = (bw * 0.04f).roundToInt().coerceIn(4, 18)
        val padY = (bh * 0.14f).roundToInt().coerceIn(4, 14)
        val ix0 = (box.left + padX).coerceIn(0, pageWidth - 1)
        val ix1 = (box.right - padX).coerceIn(ix0 + 1, pageWidth)
        val iy0 = (box.top + padY).coerceIn(0, pageHeight - 1)
        val iy1 = (box.bottom - padY).coerceIn(iy0 + 1, pageHeight)
        if (ix1 - ix0 < 60 || iy1 - iy0 < 14) return false
        return PageImagePreprocessor.looksLikePrintedTextBlock(
            inkMask = inkMask,
            pageWidth = pageWidth,
            x0 = ix0,
            y0 = iy0,
            x1 = ix1,
            y1 = iy1,
            pageHeight = pageHeight
        )
    }

    /**
     * Removes only tiny stray single-token OCR label artifacts (<= 3 chars, like vertex letters A/B/O)
     * or unmistakable map-icon garbage sitting strictly inside verified non-text figures so genuine
     * short Bengali words are never deleted.
     */
    fun filterStrayTextInsideFigures(
        textLines: List<OcrLineBox>,
        figures: List<PositionedExtractedFigure>
    ): List<OcrLineBox> {
        if (textLines.isEmpty() || figures.isEmpty()) return textLines
        return textLines.filterNot { line ->
            val t = line.text.trim()
            val isIconGarbage = OfflineTesseractOcr.isDigitIconBurstToken(t) ||
                OfflineTesseractOcr.isMixedAlnumGarbageToken(t)
            if (!isIconGarbage && isProseTextLine(line)) return@filterNot false
            if (!isIconGarbage && t.length > 3) return@filterNot false
            val cx = line.centerX
            val cy = line.centerY
            figures.any { fig ->
                cx >= fig.left + 2 && cx <= fig.right - 2 &&
                    cy >= fig.top + 2 && cy <= fig.bottom - 2
            }
        }
    }

    fun detectFigureBoxes(
        gray: IntArray,
        width: Int,
        height: Int,
        knownTextBoxes: List<OcrLineBox> = emptyList()
    ): List<FigureBox> {
        if (width < 80 || height < 80 || gray.size < width * height) return emptyList()

        val excludedTables = PageImagePreprocessor.detectBorderedTableGrids(gray, width, height)
        val proseBoxes = knownTextBoxes.filter { isProseTextLine(it) }
        val inkMask = PageImagePreprocessor.computeAdaptiveInkMask(gray, width, height)
        val pageArea = width.toLong() * height.toLong()
        val rawCandidates = mutableListOf<FigureBox>()

        fun exceedsPageFigureCap(bx0: Int, by0: Int, bx1: Int, by1: Int): Boolean {
            val bw = (bx1 - bx0).coerceAtLeast(1)
            val bh = (by1 - by0).coerceAtLeast(1)
            val area = bw.toLong() * bh.toLong()
            return area >= (pageArea * 0.52f).toLong() || (bw > width * 0.80f && bh > height * 0.65f)
        }

        // 1. Dense diagram / photo tile connected components
        val tileMask = PageImagePreprocessor.detectDenseDiagramTileMask(
            gray = gray,
            width = width,
            height = height,
            inkMaskOverride = inkMask,
            excludedTables = excludedTables
        )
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
                val cx0 = (minTx * tSize - pad).coerceAtLeast(0)
                val cy0 = (minTy * tSize - pad).coerceAtLeast(0)
                val cx1 = ((maxTx + 1) * tSize + pad).coerceAtMost(width)
                val cy1 = ((maxTy + 1) * tSize + pad).coerceAtMost(height)
                if (!exceedsPageFigureCap(cx0, cy0, cx1, cy1)) {
                    rawCandidates.add(
                        FigureBox(
                            left = cx0,
                            top = cy0,
                            right = cx1,
                            bottom = cy1,
                            fromDenseMask = true
                        )
                    )
                }
            }
        }

        // 2. Sparse geometry / graph / circuit line-art components (downsampled 8-connected scan)
        val stride = (min(width, height) / 560).coerceIn(2, 3)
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
                            if (inkMask[off + x]) {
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
                val tooThinRule = bw < minThinDim || bh < minThinDim

                if (bw >= minDiagW &&
                    bh >= minDiagH &&
                    !extremeAspect &&
                    !tooThinRule &&
                    !exceedsPageFigureCap(bx0, by0, bx1, by1) &&
                    inkFill >= 0.025f
                ) {
                    if (!PageImagePreprocessor.looksLikePrintedTextBlock(inkMask, width, bx0, by0, bx1, by1, height)) {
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
        val mergeGap = max(16, min(width, height) / 48)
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
                        val candL = min(a.left, b.left)
                        val candT = min(a.top, b.top)
                        val candR = max(a.right, b.right)
                        val candB = max(a.bottom, b.bottom)
                        // Prevent merging separate elements into a page-swallowing box
                        if (exceedsPageFigureCap(candL, candT, candR, candB)) continue
                        merged[i] = FigureBox(
                            left = candL,
                            top = candT,
                            right = candR,
                            bottom = candB,
                            fromDenseMask = a.fromDenseMask || b.fromDenseMask
                        )
                        merged.removeAt(j)
                        changed = true
                        break@outer
                    }
                }
            }
        }

        val minTrimW = max(56, (width * 0.085f).roundToInt())
        val minTrimH = max(56, (height * 0.075f).roundToInt())

        val filtered = merged.mapNotNull { rawBox ->
            val box = trimBoxAwayFromProseText(rawBox, proseBoxes, minTrimW, minTrimH) ?: return@mapNotNull null
            if (exceedsPageFigureCap(box.left, box.top, box.right, box.bottom)) {
                return@mapNotNull null
            }
            // Reject thin spine/shadow/tabletop strips hugging the outer 2% photo edges
            val touchesVertEdge = box.left <= (width * 0.02f).roundToInt() || box.right >= (width * 0.98f).roundToInt()
            val touchesHorizEdge = box.top <= (height * 0.02f).roundToInt() || box.bottom >= (height * 0.98f).roundToInt()
            val isThinEdgeStrip = (touchesVertEdge && box.width < box.height * 0.28f) ||
                (touchesHorizEdge && box.height < box.width * 0.22f)
            if (isThinEdgeStrip) {
                return@mapNotNull null
            }
            if (overlapsSubstantialText(box, knownTextBoxes, proseBoxes)) {
                return@mapNotNull null
            }
            if (PageImagePreprocessor.looksLikePrintedTextBlock(
                    inkMask = inkMask,
                    pageWidth = width,
                    x0 = box.left,
                    y0 = box.top,
                    x1 = box.right,
                    y1 = box.bottom,
                    pageHeight = height
                )
            ) {
                return@mapNotNull null
            }
            if (looksLikeBorderedTextBox(inkMask, width, height, box)) {
                return@mapNotNull null
            }
            val overlapsTable = excludedTables.any { table ->
                val interArea = boxIntersectionArea(
                    box.left, box.top, box.right, box.bottom,
                    table.left, table.top, table.right, table.bottom
                )
                if (interArea <= 0L) return@any false
                val boxArea = (box.width.toLong() * box.height.toLong()).coerceAtLeast(1L)
                val tableArea = (table.width.toLong() * table.height.toLong()).coerceAtLeast(1L)
                (interArea.toFloat() / boxArea.toFloat()) >= 0.45f ||
                    (interArea.toFloat() / tableArea.toFloat()) >= 0.55f
            }
            if (overlapsTable) null else box
        }

        // If candidate figures collectively swallow > 46% of the entire page, it's a shadowed photo, not diagrams.
        val totalFigArea = filtered.sumOf { it.width.toLong() * it.height.toLong() }
        if (totalFigArea > (pageArea * 0.46f).toLong() && knownTextBoxes.size >= 3) {
            return emptyList()
        }

        return filtered.sortedWith(compareBy<FigureBox>({ it.top }, { it.left }))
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
        ocrMarginOffsetPx: Int = 24,
        knownTextBoxes: List<OcrLineBox> = emptyList()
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
        // Strip dark scanner/tabletop borders and spiral binding holes before figure detection
        // so book spines & page borders are never mistaken for diagrams.
        VisualQualityAnalyzer.stripDarkMarginsAndSpiralHolesInPlace(gray, w, h)

        val alignedTextBoxes = if (ocrMarginOffsetPx != 0) {
            knownTextBoxes.map { b ->
                b.copy(
                    left = (b.left - ocrMarginOffsetPx).coerceIn(0, w),
                    top = (b.top - ocrMarginOffsetPx).coerceIn(0, h),
                    right = (b.right - ocrMarginOffsetPx).coerceIn(0, w),
                    bottom = (b.bottom - ocrMarginOffsetPx).coerceIn(0, h)
                )
            }
        } else {
            knownTextBoxes
        }

        val boxes = detectFigureBoxes(gray, w, h, knownTextBoxes = alignedTextBoxes)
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
