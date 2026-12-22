package com.example.data.ocr

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin image pre-processing helpers for curved book spines and dense illustration masking
 * prior to offline Tesseract OCR.
 */
object PageImagePreprocessor {

    data class DiagramTileMask(
        val tileSize: Int,
        val cols: Int,
        val rows: Int,
        val maskedTiles: BooleanArray
    )

    data class TableGridRect(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val colBoundaries: List<Int>,
        val rowBoundaries: List<Int>
    ) {
        val width: Int get() = (right - left).coerceAtLeast(1)
        val height: Int get() = (bottom - top).coerceAtLeast(1)
        val columnCount: Int get() = (colBoundaries.size - 1).coerceAtLeast(0)
        val rowCount: Int get() = (rowBoundaries.size - 1).coerceAtLeast(0)
    }

    private data class RuleBand(
        val startPos: Int, // y for H-rule, x for V-rule
        val endPos: Int,
        val spanStart: Int, // x0 for H-rule, y0 for V-rule
        val spanEnd: Int
    ) {
        val center: Int get() = (startPos + endPos) / 2
        val thickness: Int get() = (endPos - startPos + 1).coerceAtLeast(1)
    }

    /**
     * Detects printed bordered tables / comparison grids (2, 3, 4+ columns) purely in Kotlin
     * from crisp intersecting horizontal and vertical rule lines while ignoring dense illustrations
     * or solid black fills.
     */
    fun detectBorderedTableGrids(
        gray: IntArray,
        width: Int,
        height: Int,
        inkMaskOverride: BooleanArray? = null
    ): List<TableGridRect> {
        if (width < 120 || height < 90 || gray.size < width * height) return emptyList()

        val minHSpan = max(64, (width * 0.20f).roundToInt())
        val minVSpan = max(40, (height * 0.055f).roundToInt())
        val inkMask = inkMaskOverride?.takeIf { it.size >= width * height }
            ?: computeAdaptiveInkMask(gray, width, height)

        // 1. Collect thin horizontal continuous dark runs
        val rawHRules = mutableListOf<RuleBand>()
        for (y in 0 until height) {
            val rowOff = y * width
            var x = 0
            while (x < width) {
                if (inkMask[rowOff + x]) {
                    val startX = x
                    var gap = 0
                    var lastDarkX = x
                    x++
                    while (x < width) {
                        if (inkMask[rowOff + x]) {
                            lastDarkX = x
                            gap = 0
                        } else {
                            gap++
                            if (gap > 2) break
                        }
                        x++
                    }
                    if (lastDarkX - startX + 1 >= minHSpan) {
                        rawHRules.add(RuleBand(y, y, startX, lastDarkX + 1))
                    }
                } else {
                    x++
                }
            }
        }

        // Merge vertically adjacent scanlines belonging to the same horizontal rule (max 6px thick)
        val hRules = mergeParallelRuleBands(rawHRules, maxPerpGap = 2, maxThickness = 7)
        if (hRules.size < 2) return emptyList()

        // 2. Collect thin vertical continuous dark runs
        val rawVRules = mutableListOf<RuleBand>()
        for (x in 0 until width) {
            var y = 0
            while (y < height) {
                if (inkMask[y * width + x]) {
                    val startY = y
                    var gap = 0
                    var lastDarkY = y
                    y++
                    while (y < height) {
                        if (inkMask[y * width + x]) {
                            lastDarkY = y
                            gap = 0
                        } else {
                            gap++
                            if (gap > 2) break
                        }
                        y++
                    }
                    if (lastDarkY - startY + 1 >= minVSpan) {
                        rawVRules.add(RuleBand(x, x, startY, lastDarkY + 1))
                    }
                } else {
                    y++
                }
            }
        }

        val vRules = mergeParallelRuleBands(rawVRules, maxPerpGap = 2, maxThickness = 7)
        if (vRules.isEmpty()) return emptyList()

        // 3. Build connected grid components between intersecting H and V rules
        val hUsed = BooleanArray(hRules.size)
        val vUsed = BooleanArray(vRules.size)
        val grids = mutableListOf<TableGridRect>()
        val intersectTol = 8

        for (startH in hRules.indices) {
            if (hUsed[startH]) continue
            val hQueue = mutableListOf<Int>()
            val vQueue = mutableListOf<Int>()
            val hComp = mutableListOf<RuleBand>()
            val vComp = mutableListOf<RuleBand>()

            hUsed[startH] = true
            hQueue.add(startH)

            var hIdx = 0
            var vIdx = 0
            while (hIdx < hQueue.size || vIdx < vQueue.size) {
                while (hIdx < hQueue.size) {
                    val h = hRules[hQueue[hIdx++]]
                    hComp.add(h)
                    for (vi in vRules.indices) {
                        if (vUsed[vi]) continue
                        val v = vRules[vi]
                        val xHit = v.center in (h.spanStart - intersectTol)..(h.spanEnd + intersectTol)
                        val yHit = h.center in (v.spanStart - intersectTol)..(v.spanEnd + intersectTol)
                        if (xHit && yHit) {
                            vUsed[vi] = true
                            vQueue.add(vi)
                        }
                    }
                }
                while (vIdx < vQueue.size) {
                    val v = vRules[vQueue[vIdx++]]
                    vComp.add(v)
                    for (hi in hRules.indices) {
                        if (hUsed[hi]) continue
                        val h = hRules[hi]
                        val xHit = v.center in (h.spanStart - intersectTol)..(h.spanEnd + intersectTol)
                        val yHit = h.center in (v.spanStart - intersectTol)..(v.spanEnd + intersectTol)
                        if (xHit && yHit) {
                            hUsed[hi] = true
                            hQueue.add(hi)
                        }
                    }
                }
            }

            if (hComp.size < 2 || vComp.isEmpty()) continue

            val boxLeft = min(hComp.minOf { it.spanStart }, vComp.minOf { it.startPos }).coerceIn(0, width - 1)
            val boxRight = max(hComp.maxOf { it.spanEnd }, vComp.maxOf { it.endPos + 1 }).coerceIn(boxLeft + 1, width)
            val boxTop = min(hComp.minOf { it.startPos }, vComp.minOf { it.spanStart }).coerceIn(0, height - 1)
            val boxBottom = max(hComp.maxOf { it.endPos + 1 }, vComp.maxOf { it.spanEnd }).coerceIn(boxTop + 1, height)

            val colBoundaries = clusterBoundaryPositions(
                raw = listOf(boxLeft, boxRight) + vComp.map { it.center },
                minGap = 24
            )
            val rowBoundaries = clusterBoundaryPositions(
                raw = listOf(boxTop, boxBottom) + hComp.map { it.center },
                minGap = 14
            )

            // Require at least 2 columns (left + divider + right) and at least 2 rows (top + divider + bottom)
            if (colBoundaries.size >= 3 && rowBoundaries.size >= 3) {
                val boxW = boxRight - boxLeft
                val boxH = boxBottom - boxTop
                if (boxW >= minHSpan && boxH >= minVSpan) {
                    // Ensure interior contains readable ink density (not a solid black filled box)
                    var darkSamples = 0
                    var totalSamples = 0
                    val stepY = max(1, boxH / 32)
                    val stepX = max(1, boxW / 32)
                    var sy = boxTop + 2
                    while (sy < boxBottom - 2) {
                        val rowOff = sy * width
                        var sx = boxLeft + 2
                        while (sx < boxRight - 2) {
                            totalSamples++
                            if (inkMask[rowOff + sx]) darkSamples++
                            sx += stepX
                        }
                        sy += stepY
                    }
                    val fillRatio = if (totalSamples > 0) darkSamples.toFloat() / totalSamples.toFloat() else 0f
                    if (fillRatio in 0.015f..0.52f) {
                        grids.add(
                            TableGridRect(
                                left = boxLeft,
                                top = boxTop,
                                right = boxRight,
                                bottom = boxBottom,
                                colBoundaries = colBoundaries,
                                rowBoundaries = rowBoundaries
                            )
                        )
                    }
                }
            }
        }

        return grids.sortedWith(compareBy<TableGridRect>({ it.top }, { it.left }))
    }

    private fun mergeParallelRuleBands(
        raw: List<RuleBand>,
        maxPerpGap: Int,
        maxThickness: Int
    ): List<RuleBand> {
        if (raw.isEmpty()) return emptyList()
        val sorted = raw.sortedWith(compareBy<RuleBand>({ it.startPos }, { it.spanStart }))
        val merged = mutableListOf<RuleBand>()
        for (band in sorted) {
            var matchedIdx = -1
            for (i in merged.indices.reversed()) {
                val prev = merged[i]
                if (band.startPos - prev.endPos > maxPerpGap) break
                val overlapSpan = min(prev.spanEnd, band.spanEnd) - max(prev.spanStart, band.spanStart)
                val minLen = min(prev.spanEnd - prev.spanStart, band.spanEnd - band.spanStart).coerceAtLeast(1)
                if (overlapSpan.toFloat() / minLen.toFloat() >= 0.45f) {
                    matchedIdx = i
                    break
                }
            }
            if (matchedIdx >= 0) {
                val prev = merged[matchedIdx]
                merged[matchedIdx] = RuleBand(
                    startPos = prev.startPos,
                    endPos = max(prev.endPos, band.endPos),
                    spanStart = min(prev.spanStart, band.spanStart),
                    spanEnd = max(prev.spanEnd, band.spanEnd)
                )
            } else {
                merged.add(band)
            }
        }
        return merged.filter { it.thickness <= maxThickness }
    }

    private fun clusterBoundaryPositions(raw: List<Int>, minGap: Int): List<Int> {
        if (raw.isEmpty()) return emptyList()
        val sorted = raw.sorted()
        val result = mutableListOf<Int>()
        var sum = sorted[0]
        var count = 1
        var anchor = sorted[0]
        for (i in 1 until sorted.size) {
            if (sorted[i] - anchor < minGap) {
                sum += sorted[i]
                count++
            } else {
                result.add((sum.toFloat() / count.toFloat()).roundToInt())
                anchor = sorted[i]
                sum = sorted[i]
                count = 1
            }
        }
        result.add((sum.toFloat() / count.toFloat()).roundToInt())
        return result
    }

    /**
     * Erases thin table border rule pixels directly inside detected [tables] before OCR runs
     * so Tesseract reads cell words cleanly without `|`, `│`, `─`, or `_` noise, while sparing
     * any glyph strokes that touch or cross a grid line.
     */
    fun eraseTableBorderLinesForOcr(
        gray: IntArray,
        width: Int,
        height: Int,
        tables: List<TableGridRect>,
        inkMaskOverride: BooleanArray? = null
    ) {
        if (tables.isEmpty() || gray.size < width * height) return
        val inkMask = inkMaskOverride?.takeIf { it.size >= width * height }
            ?: computeAdaptiveInkMask(gray, width, height)

        for (table in tables) {
            val x0 = table.left.coerceIn(0, width - 1)
            val x1 = table.right.coerceIn(x0 + 1, width)
            val y0 = table.top.coerceIn(0, height - 1)
            val y1 = table.bottom.coerceIn(y0 + 1, height)

            // Erase thin horizontal grid lines (preserving perpendicular glyph strokes)
            for (ry in table.rowBoundaries) {
                val bandTop = (ry - 3).coerceAtLeast(0)
                val bandBot = (ry + 3).coerceAtMost(height - 1)
                for (x in x0 until x1) {
                    var darkRunTop = -1
                    var darkRunBot = -1
                    for (y in bandTop..bandBot) {
                        if (inkMask[y * width + x]) {
                            if (darkRunTop < 0) darkRunTop = y
                            darkRunBot = y
                        }
                    }
                    if (darkRunTop >= 0 && (darkRunBot - darkRunTop + 1) <= 5) {
                        val aboveY = darkRunTop - 2
                        val belowY = darkRunBot + 2
                        val aboveBright = aboveY < 0 || !inkMask[aboveY * width + x]
                        val belowBright = belowY >= height || !inkMask[belowY * width + x]
                        if (aboveBright && belowBright) {
                            for (y in darkRunTop..darkRunBot) {
                                gray[y * width + x] = 255
                            }
                        }
                    }
                }
            }

            // Erase thin vertical grid lines (preserving characters passing near border)
            for (cx in table.colBoundaries) {
                val bandLeft = (cx - 3).coerceAtLeast(0)
                val bandRight = (cx + 3).coerceAtMost(width - 1)
                for (y in y0 until y1) {
                    val rowOff = y * width
                    var darkRunLeft = -1
                    var darkRunRight = -1
                    for (x in bandLeft..bandRight) {
                        if (inkMask[rowOff + x]) {
                            if (darkRunLeft < 0) darkRunLeft = x
                            darkRunRight = x
                        }
                    }
                    if (darkRunLeft >= 0 && (darkRunRight - darkRunLeft + 1) <= 5) {
                        val leftX = darkRunLeft - 2
                        val rightX = darkRunRight + 2
                        val leftBright = leftX < 0 || !inkMask[rowOff + leftX]
                        val rightBright = rightX >= width || !inkMask[rowOff + rightX]
                        if (leftBright && rightBright) {
                            for (x in darkRunLeft..darkRunRight) {
                                gray[rowOff + x] = 255
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Computes a lighting-invariant binary ink mask over [gray] using a fast integral image so
     * dim camera shadows, cream paper, or vignette gradients are never mistaken for dense ink,
     * while true dark strokes and halftone/textured graphics remain crisp.
     */
    fun computeAdaptiveInkMask(
        gray: IntArray,
        width: Int,
        height: Int
    ): BooleanArray {
        val total = width * height
        val mask = BooleanArray(total)
        if (width < 8 || height < 8 || gray.size < total) return mask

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

        val winR = (min(width, height) / 26).coerceIn(12, 34)
        for (y in 0 until height) {
            val y1 = max(0, y - winR)
            val y2 = min(height - 1, y + winR)
            val rowOff = y * width
            val up2 = max(0, y - 2) * width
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
                val localDrop = localMean - lum
                val isHardBlack = lum < 42
                val isLocalInk = localDrop >= 18 && lum < 210
                val isTexturedHalftone = if (lum < 165) {
                    val left2 = gray[rowOff + max(0, x - 2)]
                    val top2 = gray[up2 + x]
                    abs(lum - left2) >= 14 || abs(lum - top2) >= 14
                } else {
                    false
                }
                mask[idx] = isHardBlack || isLocalInk || isTexturedHalftone
            }
        }
        return mask
    }

    /**
     * Checks whether a candidate bounding box exhibits horizontal printed text-line cadence
     * (multiple alternating active glyph rows and white inter-line gaps with >= 5 stroke runs per row)
     * across vertical strips so slightly tilted or dense text paragraphs are never masked as figures.
     */
    fun looksLikePrintedTextBlock(
        inkMask: BooleanArray,
        pageWidth: Int,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        pageHeight: Int = 0
    ): Boolean {
        val bw = (x1 - x0).coerceAtLeast(1)
        val bh = (y1 - y0).coerceAtLeast(1)
        if (inkMask.isEmpty() || bw < 20 || bh < 14) return false

        fun analyzeStrip(sx0: Int, sx1: Int): Triple<Int, Float, Int> {
            val sw = (sx1 - sx0).coerceAtLeast(1)
            val rowStep = (bh / 64).coerceAtLeast(1)
            val transitionsList = mutableListOf<Int>()
            var whiteRows = 0
            var sampledRows = 0
            var bandCount = 0
            var inActiveBand = false

            var y = y0
            while (y < y1) {
                sampledRows++
                val off = y * pageWidth
                var rowDark = 0
                var transitions = 0
                var inRun = false
                for (x in sx0 until sx1) {
                    if (inkMask[off + x]) {
                        rowDark++
                        if (!inRun) {
                            transitions++
                            inRun = true
                        }
                    } else {
                        inRun = false
                    }
                }
                val rowRatio = rowDark.toFloat() / sw.toFloat()
                if (rowRatio < 0.022f) {
                    whiteRows++
                    inActiveBand = false
                } else {
                    transitionsList.add(transitions)
                    if (!inActiveBand && transitions >= 3) {
                        bandCount++
                        inActiveBand = true
                    }
                }
                y += rowStep
            }

            if (transitionsList.isEmpty() || sampledRows == 0) {
                return Triple(0, 0f, 0)
            }
            transitionsList.sort()
            val medianTransitions = transitionsList[transitionsList.size / 2]
            val whiteRowRatio = whiteRows.toFloat() / sampledRows.toFloat()
            return Triple(bandCount, whiteRowRatio, medianTransitions)
        }

        // Total density over the candidate box
        val rowStep = (bh / 48).coerceAtLeast(1)
        val colStep = (bw / 48).coerceAtLeast(1)
        var darkSamples = 0
        var totalSamples = 0
        var sy = y0
        while (sy < y1) {
            val off = sy * pageWidth
            var sx = x0
            while (sx < x1) {
                totalSamples++
                if (inkMask[off + sx]) darkSamples++
                sx += colStep
            }
            sy += rowStep
        }
        val density = if (totalSamples > 0) darkSamples.toFloat() / totalSamples.toFloat() else 0f
        if (density !in 0.018f..0.48f) return false

        val (fullBands, fullWhiteRatio, fullMedianTrans) = analyzeStrip(x0, x1)

        // Single or double-line wide text heading / banner
        val maxHeadingH = if (pageHeight > 0) pageHeight * 0.14f else 180f
        if (bw > bh * 2.6f && bh <= maxHeadingH && fullMedianTrans >= 5) {
            return true
        }

        // Standard multi-line paragraph (full width)
        if (fullMedianTrans >= 5 && fullWhiteRatio >= 0.08f && fullBands >= 2) {
            return true
        }

        // Multi-strip check handles slightly tilted (1-3 deg) pages where full-width white gaps blur
        if (bw >= 150) {
            val third = bw / 3
            val strips = listOf(
                x0 to (x0 + third),
                (x0 + third) to (x0 + third * 2),
                (x0 + third * 2) to x1
            )
            val textLikeStrips = strips.count { (sx0, sx1) ->
                val (bands, whiteRatio, medTrans) = analyzeStrip(sx0, sx1)
                bands >= 2 && whiteRatio >= 0.09f && medTrans >= 4
            }
            if (textLikeStrips >= 2) return true
        }

        return false
    }

    /**
     * Detects dense illustrations, shaded figures, bar charts, or dark diagram blocks so they
     * can be masked to white before OCR runs, while strictly sparing normal text paragraphs,
     * camera shadows, and bordered text tables.
     */
    fun detectDenseDiagramTileMask(
        gray: IntArray,
        width: Int,
        height: Int,
        tileSizeOverride: Int? = null,
        inkMaskOverride: BooleanArray? = null,
        excludedTables: List<TableGridRect> = emptyList()
    ): DiagramTileMask {
        val tileSize = tileSizeOverride ?: (min(width, height) / 36).coerceIn(16, 44)
        val cols = width / tileSize
        val rows = height / tileSize
        val empty = DiagramTileMask(tileSize, cols, rows, BooleanArray(max(1, cols * rows)))
        if (cols < 6 || rows < 6 || gray.size < width * height) return empty

        val inkMask = inkMaskOverride ?: computeAdaptiveInkMask(gray, width, height)
        val tileCount = cols * rows
        val tileDensity = FloatArray(tileCount)
        for (ty in 0 until rows) {
            val yStart = ty * tileSize
            val yEnd = yStart + tileSize
            for (tx in 0 until cols) {
                val xStart = tx * tileSize
                val xEnd = xStart + tileSize
                var dark = 0
                for (y in yStart until yEnd) {
                    val off = y * width
                    for (x in xStart until xEnd) {
                        if (inkMask[off + x]) dark++
                    }
                }
                tileDensity[ty * cols + tx] = dark.toFloat() / (tileSize * tileSize).toFloat()
            }
        }

        val masked = BooleanArray(tileCount)
        val visited = BooleanArray(tileCount)
        val queue = IntArray(tileCount)
        val pageArea = width.toLong() * height.toLong()

        for (start in 0 until tileCount) {
            if (visited[start] || tileDensity[start] < 0.44f) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            visited[start] = true

            val component = mutableListOf<Int>()
            var minTx = cols
            var maxTx = -1
            var minTy = rows
            var maxTy = -1
            var densitySum = 0f

            while (head < tail) {
                val cur = queue[head++]
                component.add(cur)
                val tx = cur % cols
                val ty = cur / cols
                if (tx < minTx) minTx = tx
                if (tx > maxTx) maxTx = tx
                if (ty < minTy) minTy = ty
                if (ty > maxTy) maxTy = ty
                densitySum += tileDensity[cur]

                val neighbors = intArrayOf(
                    if (tx > 0) cur - 1 else -1,
                    if (tx < cols - 1) cur + 1 else -1,
                    if (ty > 0) cur - cols else -1,
                    if (ty < rows - 1) cur + cols else -1
                )
                for (n in neighbors) {
                    if (n >= 0 && !visited[n] && tileDensity[n] >= 0.32f) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }
            }

            val spanCols = maxTx - minTx + 1
            val spanRows = maxTy - minTy + 1
            val avgDensity = densitySum / component.size.toFloat()

            // Must be substantially larger than a single heading glyph and genuinely dense
            if (spanCols >= 3 && spanRows >= 3 && component.size >= 7 && avgDensity >= 0.40f) {
                val x0 = minTx * tileSize
                val x1 = min(width, (maxTx + 1) * tileSize)
                val y0 = minTy * tileSize
                val y1 = min(height, (maxTy + 1) * tileSize)
                val boxW = (x1 - x0).coerceAtLeast(1)
                val boxH = (y1 - y0).coerceAtLeast(1)
                val boxArea = boxW.toLong() * boxH.toLong()

                // Never wipe out most of a page or a bordered text table or printed text paragraphs
                val coversWholePage = boxArea >= (pageArea * 0.52f).toLong() ||
                    (boxW > width * 0.80f && boxH > height * 0.65f)
                val overlapsTable = excludedTables.any { table ->
                    val iw = (min(x1, table.right) - max(x0, table.left)).coerceAtLeast(0)
                    val ih = (min(y1, table.bottom) - max(y0, table.top)).coerceAtLeast(0)
                    val inter = iw.toLong() * ih.toLong()
                    inter > 0L && (inter.toFloat() / boxArea.toFloat() >= 0.40f)
                }
                if (coversWholePage || overlapsTable) continue

                if (looksLikePrintedTextBlock(inkMask, width, x0, y0, x1, y1, height)) continue

                var whiteRowCount = 0
                for (y in y0 until y1) {
                    val off = y * width
                    var rowDark = 0
                    for (x in x0 until x1) {
                        if (inkMask[off + x]) rowDark++
                    }
                    if (rowDark.toFloat() / boxW.toFloat() < 0.035f) {
                        whiteRowCount++
                    }
                }
                val whiteRowRatio = whiteRowCount.toFloat() / boxH.toFloat()
                if (whiteRowRatio < 0.14f) {
                    for (idx in component) {
                        masked[idx] = true
                    }
                }
            }
        }

        return DiagramTileMask(tileSize, cols, rows, masked)
    }

    /**
     * Clears detected dense graphic tiles directly in [gray] to white (255).
     */
    fun maskDenseDiagramsInPlace(
        gray: IntArray,
        width: Int,
        height: Int,
        excludedTables: List<TableGridRect> = emptyList()
    ) {
        val result = detectDenseDiagramTileMask(
            gray = gray,
            width = width,
            height = height,
            excludedTables = excludedTables
        )
        val tile = result.tileSize
        for (ty in 0 until result.rows) {
            for (tx in 0 until result.cols) {
                if (!result.maskedTiles[ty * result.cols + tx]) continue
                val y0 = ty * tile
                val y1 = min(height, y0 + tile)
                val x0 = tx * tile
                val x1 = min(width, x0 + tile)
                for (y in y0 until y1) {
                    val off = y * width
                    for (x in x0 until x1) {
                        gray[off + x] = 255
                    }
                }
            }
        }
    }

    /**
     * Estimates smooth per-strip vertical shifts (in grid units) to flatten gently curved
     * book-spine pages along the X axis. Positive shift[s] means strip [s] currently sits
     * lower by that amount and should be shifted upward by -shift[s] (or vice-versa when sampling).
     * Specifically: returned shift[s] is the Y offset such that row (y + shift[s]) in strip [s]
     * aligns with row y in the center reference strip.
     */
    fun estimateVerticalStripShifts(
        darkGrid: BooleanArray,
        gridW: Int,
        gridH: Int,
        numStrips: Int = 6
    ): FloatArray {
        val shifts = FloatArray(numStrips)
        if (gridW < numStrips * 8 || gridH < 24 || darkGrid.size < gridW * gridH) return shifts

        val stripW = gridW / numStrips
        val profiles = Array(numStrips) { IntArray(gridH) }
        val stripInk = IntArray(numStrips)

        for (s in 0 until numStrips) {
            val xStart = s * stripW
            val xEnd = if (s == numStrips - 1) gridW else xStart + stripW
            val prof = profiles[s]
            var ink = 0
            for (y in 0 until gridH) {
                val off = y * gridW
                var c = 0
                for (x in xStart until xEnd) {
                    if (darkGrid[off + x]) c++
                }
                prof[y] = c
                ink += c
            }
            stripInk[s] = ink
        }

        val maxShift = (gridH / 18).coerceIn(3, 14)
        val centerStrip = numStrips / 2

        fun bestRelativeShift(ref: IntArray, target: IntArray, refShift: Float): Float {
            if (ref.sum() < 12 || target.sum() < 12) return refShift
            val baseInt = refShift.roundToInt()
            var bestDelta = 0
            var bestScore = -1.0
            val minD = -maxShift / 2
            val maxD = maxShift / 2
            for (d in minD..maxD) {
                val totalShift = (baseInt + d).coerceIn(-maxShift, maxShift)
                var dot = 0.0
                for (y in 0 until gridH) {
                    val ry = y + baseInt
                    val ty = y + totalShift
                    if (ry in 0 until gridH && ty in 0 until gridH) {
                        dot += ref[ry].toDouble() * target[ty].toDouble()
                    }
                }
                if (dot > bestScore || (dot == bestScore && abs(d) < abs(bestDelta))) {
                    bestScore = dot
                    bestDelta = d
                }
            }
            // Also compare against zero shift tie-breaker
            val result = (baseInt + bestDelta).coerceIn(-maxShift, maxShift).toFloat()
            return result
        }

        // Propagate smoothly outward from center strip
        for (s in (centerStrip - 1) downTo 0) {
            shifts[s] = bestRelativeShift(profiles[s + 1], profiles[s], shifts[s + 1])
        }
        for (s in (centerStrip + 1) until numStrips) {
            shifts[s] = bestRelativeShift(profiles[s - 1], profiles[s], shifts[s - 1])
        }

        // Only apply dewarping if curvature is meaningful (>= 1.5 grid rows)
        val maxAbs = shifts.maxOfOrNull { abs(it) } ?: 0f
        if (maxAbs < 1.5f) {
            shifts.fill(0f)
        }
        return shifts
    }

    /**
     * Smoothly levels gently bowed lines near thick book spines without distorting flat pages.
     */
    fun dewarpBookSpineCurves(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 120 || h < 120) return source

        val numStrips = 6
        val step = (max(w, h) / 260).coerceAtLeast(1)
        val gridW = (w / step).coerceAtLeast(1)
        val gridH = (h / step).coerceAtLeast(1)
        val darkGrid = BooleanArray(gridW * gridH)
        val rowPixels = IntArray(w)

        var darkCount = 0
        for (gy in 0 until gridH) {
            val sy = (gy * step).coerceIn(0, h - 1)
            source.getPixels(rowPixels, 0, w, 0, sy, w, 1)
            val gridOff = gy * gridW
            for (gx in 0 until gridW) {
                val sx = (gx * step).coerceIn(0, w - 1)
                val c = rowPixels[sx]
                val lum = ((c ushr 16) and 0xFF) * 299 + ((c ushr 8) and 0xFF) * 587 + (c and 0xFF) * 114
                if (lum < 150_000) {
                    darkGrid[gridOff + gx] = true
                    darkCount++
                }
            }
        }
        if (darkCount < 80) return source

        val gridShifts = estimateVerticalStripShifts(darkGrid, gridW, gridH, numStrips)
        if (gridShifts.all { abs(it) < 0.1f }) return source

        val pixelShifts = FloatArray(numStrips) { i -> gridShifts[i] * step.toFloat() }
        val stripWidth = w.toFloat() / numStrips.toFloat()

        // Interpolate per-column vertical shift across strip centers
        val colShiftY = IntArray(w)
        for (x in 0 until w) {
            val pos = (x / stripWidth) - 0.5f
            val i0 = pos.toInt().coerceIn(0, numStrips - 1)
            val i1 = (i0 + 1).coerceIn(0, numStrips - 1)
            val t = (pos - i0).coerceIn(0f, 1f)
            colShiftY[x] = (pixelShifts[i0] * (1f - t) + pixelShifts[i1] * t).roundToInt()
        }

        val srcPixels = IntArray(w * h)
        source.getPixels(srcPixels, 0, w, 0, 0, w, h)
        val dstPixels = IntArray(w * h)
        val white = Color.WHITE

        for (y in 0 until h) {
            val dstRow = y * w
            for (x in 0 until w) {
                val sy = y + colShiftY[x]
                dstPixels[dstRow + x] = if (sy in 0 until h) {
                    srcPixels[sy * w + x]
                } else {
                    white
                }
            }
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(dstPixels, 0, w, 0, 0, w, h)
        }
    }
}
