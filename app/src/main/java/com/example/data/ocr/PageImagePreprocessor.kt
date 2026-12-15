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
        height: Int
    ): List<TableGridRect> {
        if (width < 120 || height < 90 || gray.size < width * height) return emptyList()

        val minHSpan = max(64, (width * 0.20f).roundToInt())
        val minVSpan = max(40, (height * 0.055f).roundToInt())
        val inkThresh = 160

        // 1. Collect thin horizontal continuous dark runs
        val rawHRules = mutableListOf<RuleBand>()
        for (y in 0 until height) {
            val rowOff = y * width
            var x = 0
            while (x < width) {
                if (gray[rowOff + x] < inkThresh) {
                    val startX = x
                    var gap = 0
                    var lastDarkX = x
                    x++
                    while (x < width) {
                        if (gray[rowOff + x] < inkThresh) {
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
                if (gray[y * width + x] < inkThresh) {
                    val startY = y
                    var gap = 0
                    var lastDarkY = y
                    y++
                    while (y < height) {
                        if (gray[y * width + x] < inkThresh) {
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
                            if (gray[rowOff + sx] < inkThresh) darkSamples++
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
        tables: List<TableGridRect>
    ) {
        if (tables.isEmpty() || gray.size < width * height) return
        val lineInkThresh = 175
        val clearPaperThresh = 175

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
                        if (gray[y * width + x] < lineInkThresh) {
                            if (darkRunTop < 0) darkRunTop = y
                            darkRunBot = y
                        }
                    }
                    if (darkRunTop >= 0 && (darkRunBot - darkRunTop + 1) <= 5) {
                        val aboveY = darkRunTop - 2
                        val belowY = darkRunBot + 2
                        val aboveBright = aboveY < 0 || gray[aboveY * width + x] >= clearPaperThresh
                        val belowBright = belowY >= height || gray[belowY * width + x] >= clearPaperThresh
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
                        if (gray[rowOff + x] < lineInkThresh) {
                            if (darkRunLeft < 0) darkRunLeft = x
                            darkRunRight = x
                        }
                    }
                    if (darkRunLeft >= 0 && (darkRunRight - darkRunLeft + 1) <= 5) {
                        val leftX = darkRunLeft - 2
                        val rightX = darkRunRight + 2
                        val leftBright = leftX < 0 || gray[rowOff + leftX] >= clearPaperThresh
                        val rightBright = rightX >= width || gray[rowOff + rightX] >= clearPaperThresh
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
     * Detects dense illustrations, shaded figures, bar charts, or dark diagram blocks so they
     * can be masked to white before OCR runs, while strictly sparing normal text paragraphs
     * and bordered text callout boxes (which contain regular horizontal inter-line white bands).
     */
    fun detectDenseDiagramTileMask(
        gray: IntArray,
        width: Int,
        height: Int,
        tileSizeOverride: Int? = null
    ): DiagramTileMask {
        val tileSize = tileSizeOverride ?: (min(width, height) / 36).coerceIn(16, 44)
        val cols = width / tileSize
        val rows = height / tileSize
        val empty = DiagramTileMask(tileSize, cols, rows, BooleanArray(max(1, cols * rows)))
        if (cols < 6 || rows < 6 || gray.size < width * height) return empty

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
                        if (gray[off + x] < 155) dark++
                    }
                }
                tileDensity[ty * cols + tx] = dark.toFloat() / (tileSize * tileSize).toFloat()
            }
        }

        val masked = BooleanArray(tileCount)
        val visited = BooleanArray(tileCount)
        val queue = IntArray(tileCount)

        for (start in 0 until tileCount) {
            if (visited[start] || tileDensity[start] < 0.42f) continue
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
                    if (n >= 0 && !visited[n] && tileDensity[n] >= 0.30f) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }
            }

            val spanCols = maxTx - minTx + 1
            val spanRows = maxTy - minTy + 1
            val avgDensity = densitySum / component.size.toFloat()

            // Must be substantially larger than a single heading glyph and genuinely dense
            if (spanCols >= 3 && spanRows >= 3 && component.size >= 7 && avgDensity >= 0.38f) {
                // Verify it does not have periodic white text-line gaps across the full height
                val x0 = minTx * tileSize
                val x1 = min(width, (maxTx + 1) * tileSize)
                val y0 = minTy * tileSize
                val y1 = min(height, (maxTy + 1) * tileSize)
                val boxW = (x1 - x0).coerceAtLeast(1)
                val boxH = (y1 - y0).coerceAtLeast(1)

                var whiteRowCount = 0
                for (y in y0 until y1) {
                    val off = y * width
                    var rowDark = 0
                    for (x in x0 until x1) {
                        if (gray[off + x] < 155) rowDark++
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
    fun maskDenseDiagramsInPlace(gray: IntArray, width: Int, height: Int) {
        val result = detectDenseDiagramTileMask(gray, width, height)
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
