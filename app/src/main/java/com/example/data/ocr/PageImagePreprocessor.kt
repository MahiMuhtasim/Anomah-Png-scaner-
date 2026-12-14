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
