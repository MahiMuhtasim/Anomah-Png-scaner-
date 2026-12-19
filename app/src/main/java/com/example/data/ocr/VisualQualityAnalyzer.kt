package com.example.data.ocr

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Corner points (TL, TR, BR, BL) in pixel coordinates for 4-corner perspective flattening.
 */
data class QuadCorners(
    val tlX: Float,
    val tlY: Float,
    val trX: Float,
    val trY: Float,
    val brX: Float,
    val brY: Float,
    val blX: Float,
    val blY: Float
)

data class ImageQualityReport(
    val isBlurry: Boolean,
    val isTooDark: Boolean,
    val isOverexposed: Boolean,
    val suggestedRotationDeg: Int,
    val blurScore: Float,
    val meanBrightness: Float
) {
    val hasAnyWarning: Boolean
        get() = isBlurry || isTooDark || isOverexposed || suggestedRotationDeg != 0
}

/**
 * Offline visual reading accuracy toolkit (Phase 3):
 * - Blur, exposure/glare, and sideways 90° orientation quality check
 * - Dark outer frame border & notebook spiral-binding hole cleanup
 * - Small-text auto-upscale + gentle unsharp masking for Bengali conjuncts
 * - Otsu thresholding for alternate-pass low-confidence line re-reads
 * - Pure-Kotlin 4-corner projective homography warp for tilted book photos
 */
object VisualQualityAnalyzer {

    /**
     * Analyzes a downscaled copy of [source] safely on a background thread.
     */
    fun analyzeBitmapQuality(source: Bitmap): ImageQualityReport {
        val maxSide = max(source.width, source.height)
        val targetMax = 360
        val scaled = if (maxSide > targetMax) {
            val scale = targetMax.toFloat() / maxSide.toFloat()
            Bitmap.createScaledBitmap(
                source,
                (source.width * scale).roundToInt().coerceAtLeast(16),
                (source.height * scale).roundToInt().coerceAtLeast(16),
                true
            )
        } else {
            source
        }
        return try {
            val w = scaled.width
            val h = scaled.height
            val pixels = IntArray(w * h)
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
            val gray = IntArray(w * h) { i ->
                val c = pixels[i]
                (299 * ((c ushr 16) and 0xFF) + 587 * ((c ushr 8) and 0xFF) + 114 * (c and 0xFF)) / 1000
            }
            analyzeGrayQuality(gray, w, h)
        } finally {
            if (scaled !== source && !scaled.isRecycled) {
                scaled.recycle()
            }
        }
    }

    /**
     * Pure-Kotlin blur (Laplacian variance), brightness/glare, and sideways 90° projection check.
     */
    fun analyzeGrayQuality(gray: IntArray, width: Int, height: Int): ImageQualityReport {
        if (width < 12 || height < 12 || gray.size < width * height) {
            return ImageQualityReport(
                isBlurry = false,
                isTooDark = false,
                isOverexposed = false,
                suggestedRotationDeg = 0,
                blurScore = 100f,
                meanBrightness = 160f
            )
        }

        // 1. Brightness & glare
        var sumLum = 0L
        var glareCount = 0
        val total = width * height
        for (i in 0 until total) {
            val v = gray[i]
            sumLum += v.toLong()
            if (v >= 248) glareCount++
        }
        val meanBrightness = sumLum.toFloat() / total.toFloat()
        val glareRatio = glareCount.toFloat() / total.toFloat()
        val isTooDark = meanBrightness < 76f
        val isOverexposed = meanBrightness > 232f || (meanBrightness > 215f && glareRatio > 0.55f)

        // 2. Laplacian variance sharpness score on interior region (skip outer 8% border)
        val x0 = (width * 0.08f).toInt().coerceAtLeast(1)
        val x1 = (width * 0.92f).toInt().coerceAtMost(width - 2)
        val y0 = (height * 0.08f).toInt().coerceAtLeast(1)
        val y1 = (height * 0.92f).toInt().coerceAtMost(height - 2)
        var lapSum = 0.0
        var lapSqSum = 0.0
        var lapCount = 0
        for (y in y0..y1) {
            val rOff = y * width
            for (x in x0..x1) {
                val idx = rOff + x
                val lap = (gray[idx] shl 2) - gray[idx - 1] - gray[idx + 1] - gray[idx - width] - gray[idx + width]
                lapSum += lap
                lapSqSum += lap.toDouble() * lap.toDouble()
                lapCount++
            }
        }
        val blurScore = if (lapCount > 0) {
            val mean = lapSum / lapCount
            (lapSqSum / lapCount - mean * mean).coerceAtLeast(0.0).toFloat()
        } else {
            100f
        }
        val isBlurry = blurScore < 85f && !isTooDark && !isOverexposed

        // 3. Strong sideways text-band orientation detection (90° hint)
        val otsu = computeOtsuThreshold(gray, width, height)
        val inkThresh = (otsu - 10).coerceIn(30, 210)
        val rowCounts = DoubleArray(y1 - y0 + 1)
        val colCounts = DoubleArray(x1 - x0 + 1)
        var inkPixels = 0
        for (y in y0..y1) {
            val rOff = y * width
            for (x in x0..x1) {
                if (gray[rOff + x] < inkThresh) {
                    rowCounts[y - y0]++
                    colCounts[x - x0]++
                    inkPixels++
                }
            }
        }
        val suggestedRotationDeg = if (inkPixels >= (x1 - x0) * (y1 - y0) * 0.02) {
            val rowVar = normalizedVariance(rowCounts, width.toDouble())
            val colVar = normalizedVariance(colCounts, height.toDouble())
            if (colVar > rowVar * 2.25 && colVar > 0.0025) 90 else 0
        } else {
            0
        }

        return ImageQualityReport(
            isBlurry = isBlurry,
            isTooDark = isTooDark,
            isOverexposed = isOverexposed,
            suggestedRotationDeg = suggestedRotationDeg,
            blurScore = blurScore,
            meanBrightness = meanBrightness
        )
    }

    private fun normalizedVariance(values: DoubleArray, norm: Double): Double {
        if (values.isEmpty() || norm <= 0.0) return 0.0
        var sum = 0.0
        for (v in values) sum += v / norm
        val mean = sum / values.size
        var varSum = 0.0
        for (v in values) {
            val d = v / norm - mean
            varSum += d * d
        }
        return varSum / values.size
    }

    /**
     * Cleans solid dark scanner borders/shadows and notebook spiral-binding holes strictly in
     * the outer 6% page margins before OCR so stray `|`, `l`, `I`, or `●` noise never appears.
     *
     * Returns the count of cleaned border/hole pixels.
     */
    fun stripDarkMarginsAndSpiralHolesInPlace(gray: IntArray, width: Int, height: Int): Int {
        if (width < 48 || height < 48 || gray.size < width * height) return 0
        val darkThresh = 125
        val maxColEdge = (width * 0.06f).toInt().coerceIn(2, 60)
        val maxRowEdge = (height * 0.06f).toInt().coerceIn(2, 60)
        var cleaned = 0

        // 1. Walk inward from left edge for continuous solid dark border strips
        for (x in 0 until maxColEdge) {
            var dark = 0
            for (y in 0 until height) {
                if (gray[y * width + x] < darkThresh) dark++
            }
            if (dark.toFloat() / height.toFloat() >= 0.72f) {
                for (y in 0 until height) {
                    gray[y * width + x] = 255
                    cleaned++
                }
            } else {
                break
            }
        }
        // Right edge
        for (x in (width - 1) downTo (width - maxColEdge)) {
            var dark = 0
            for (y in 0 until height) {
                if (gray[y * width + x] < darkThresh) dark++
            }
            if (dark.toFloat() / height.toFloat() >= 0.72f) {
                for (y in 0 until height) {
                    gray[y * width + x] = 255
                    cleaned++
                }
            } else {
                break
            }
        }
        // Top edge
        for (y in 0 until maxRowEdge) {
            var dark = 0
            val rOff = y * width
            for (x in 0 until width) {
                if (gray[rOff + x] < darkThresh) dark++
            }
            if (dark.toFloat() / width.toFloat() >= 0.72f) {
                for (x in 0 until width) {
                    gray[rOff + x] = 255
                    cleaned++
                }
            } else {
                break
            }
        }
        // Bottom edge
        for (y in (height - 1) downTo (height - maxRowEdge)) {
            var dark = 0
            val rOff = y * width
            for (x in 0 until width) {
                if (gray[rOff + x] < darkThresh) dark++
            }
            if (dark.toFloat() / width.toFloat() >= 0.72f) {
                for (x in 0 until width) {
                    gray[rOff + x] = 255
                    cleaned++
                }
            } else {
                break
            }
        }

        // 2. Spiral-binding punch holes along outer left & right 6% margins (require >= 3 repeated dark bands separated by white gutter)
        cleaned += stripRepeatedEdgeHoles(gray, width, height, leftSide = true, bandW = maxColEdge, darkThresh = 110)
        cleaned += stripRepeatedEdgeHoles(gray, width, height, leftSide = false, bandW = maxColEdge, darkThresh = 110)
        return cleaned
    }

    private fun stripRepeatedEdgeHoles(
        gray: IntArray,
        width: Int,
        height: Int,
        leftSide: Boolean,
        bandW: Int,
        darkThresh: Int
    ): Int {
        val startX = if (leftSide) 0 else width - bandW
        val endX = if (leftSide) bandW else width
        val gutterX = if (leftSide) (bandW + 2).coerceAtMost(width - 1) else (width - bandW - 3).coerceAtLeast(0)

        // Verify the inner gutter adjacent to the edge strip is mostly white so normal edge text is spared
        var gutterDark = 0
        for (y in 0 until height) {
            if (gray[y * width + gutterX] < darkThresh) gutterDark++
        }
        if (gutterDark.toFloat() / height.toFloat() > 0.08f) return 0

        // Detect vertically separated dark hole runs inside the strip
        val holeRanges = mutableListOf<IntRange>()
        var inHole = false
        var runStart = 0
        val minHoleRowDark = (bandW * 0.28f).toInt().coerceAtLeast(2)
        val maxHoleHeight = (height * 0.08f).toInt().coerceAtLeast(6)

        for (y in 0 until height) {
            var rowDark = 0
            val rOff = y * width
            for (x in startX until endX) {
                if (gray[rOff + x] < darkThresh) rowDark++
            }
            val isHoleRow = rowDark >= minHoleRowDark
            if (isHoleRow && !inHole) {
                inHole = true
                runStart = y
            } else if (!isHoleRow && inHole) {
                inHole = false
                val len = y - runStart
                if (len in 2..maxHoleHeight) {
                    holeRanges.add(runStart until y)
                }
            }
        }
        if (holeRanges.size < 3) return 0

        var cleaned = 0
        for (range in holeRanges) {
            val padTop = (range.first - 1).coerceAtLeast(0)
            val padBot = (range.last + 1).coerceAtMost(height - 1)
            for (y in padTop..padBot) {
                val rOff = y * width
                for (x in startX until endX) {
                    if (gray[rOff + x] < 255) {
                        gray[rOff + x] = 255
                        cleaned++
                    }
                }
            }
        }
        return cleaned
    }

    /**
     * Exact Otsu global threshold minimizing intra-class variance.
     */
    fun computeOtsuThreshold(gray: IntArray, width: Int, height: Int): Int {
        val total = width * height
        if (total <= 0) return 128
        val hist = IntArray(256)
        for (i in 0 until total) {
            hist[gray[i].coerceIn(0, 255)]++
        }
        var sum = 0.0
        for (t in 0..255) sum += t.toDouble() * hist[t]
        var sumB = 0.0
        var wB = 0
        var maxVar = -1.0
        var firstMaxT = 128
        var lastMaxT = 128
        for (t in 0..255) {
            wB += hist[t]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += t.toDouble() * hist[t]
            val mB = sumB / wB
            val mF = (sum - sumB) / wF
            val between = wB.toDouble() * wF.toDouble() * (mB - mF) * (mB - mF)
            when {
                between > maxVar + 1e-6 -> {
                    maxVar = between
                    firstMaxT = t
                    lastMaxT = t
                }
                abs(between - maxVar) <= 1e-6 -> {
                    lastMaxT = t
                }
            }
        }
        return (firstMaxT + lastMaxT) / 2
    }

    /**
     * Creates a crisp Otsu-binarized copy of a cropped text line strip for dual-pass re-reading.
     */
    fun binarizeOtsuBitmap(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val total = w * h
        if (w < 4 || h < 4) return source
        val pixels = IntArray(total)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val gray = IntArray(total) { i ->
            val c = pixels[i]
            (299 * ((c ushr 16) and 0xFF) + 587 * ((c ushr 8) and 0xFF) + 114 * (c and 0xFF)) / 1000
        }
        unsharpGrayInPlace(gray, w, h, strength = 0.40f)
        val thresh = computeOtsuThreshold(gray, w, h)
        val out = IntArray(total) { i ->
            val v = if (gray[i] <= thresh) 0 else 255
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Gentle 3x3 unsharp mask to crisp faint Bengali conjuncts and matras without ringing.
     */
    fun unsharpGrayInPlace(gray: IntArray, width: Int, height: Int, strength: Float = 0.45f) {
        if (width < 4 || height < 4 || strength <= 0f) return
        val copy = gray.copyOf()
        for (y in 1 until height - 1) {
            val rOff = y * width
            for (x in 1 until width - 1) {
                val idx = rOff + x
                val blur = (
                    (copy[idx] shl 2) +
                        copy[idx - 1] +
                        copy[idx + 1] +
                        copy[idx - width] +
                        copy[idx + width]
                    ) shr 3
                val sharpened = copy[idx] + ((copy[idx] - blur) * strength).roundToInt()
                gray[idx] = sharpened.coerceIn(0, 255)
            }
        }
    }

    /**
     * Upscales small/low-res captures and applies subtle unsharp masking so tiny Bengali
     * conjuncts (ক্ত, ক্ষ, জ্ঞ, ষ্ণ) separate clearly for Tesseract LSTM.
     * Safely capped at 2600px max side / 6.2M pixels to prevent OOM.
     */
    fun upscaleAndSharpenIfSmallText(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val maxSide = max(w, h)
        val minSide = min(w, h)
        val shouldUpscale = maxSide < 1850 || minSide < 1050
        if (!shouldUpscale) return source

        val targetMax = if (minSide < 900) 2200f else 2000f
        val scale = (targetMax / maxSide.toFloat()).coerceIn(1.0f, 2.4f)
        val targetW = (w * scale).roundToInt().coerceAtMost(2600).coerceAtLeast(1)
        val targetH = (h * scale).roundToInt().coerceAtMost(2600).coerceAtLeast(1)
        if (targetW.toLong() * targetH.toLong() > 6_200_000L) return source

        val scaled = Bitmap.createScaledBitmap(source, targetW, targetH, true)
        if (minSide >= 1200) return scaled

        // Gentle unsharp pass on upscaled low-res crop
        val total = targetW * targetH
        val pixels = IntArray(total)
        scaled.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        val sharpened = IntArray(total)
        System.arraycopy(pixels, 0, sharpened, 0, total)
        for (y in 1 until targetH - 1) {
            val rOff = y * targetW
            for (x in 1 until targetW - 1) {
                val idx = rOff + x
                val c = pixels[idx]
                val l = pixels[idx - 1]
                val r = pixels[idx + 1]
                val u = pixels[idx - targetW]
                val d = pixels[idx + targetW]
                val cr = (c ushr 16) and 0xFF
                val cg = (c ushr 8) and 0xFF
                val cb = c and 0xFF
                val br = (((l ushr 16) and 0xFF) + ((r ushr 16) and 0xFF) + ((u ushr 16) and 0xFF) + ((d ushr 16) and 0xFF)) shr 2
                val bg = (((l ushr 8) and 0xFF) + ((r ushr 8) and 0xFF) + ((u ushr 8) and 0xFF) + ((d ushr 8) and 0xFF)) shr 2
                val bb = ((l and 0xFF) + (r and 0xFF) + (u and 0xFF) + (d and 0xFF)) shr 2
                val nr = (cr + ((cr - br) * 0.35f).roundToInt()).coerceIn(0, 255)
                val ng = (cg + ((cg - bg) * 0.35f).roundToInt()).coerceIn(0, 255)
                val nb = (cb + ((cb - bb) * 0.35f).roundToInt()).coerceIn(0, 255)
                sharpened[idx] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888).apply {
            setPixels(sharpened, 0, targetW, 0, 0, targetW, targetH)
        }
        if (scaled !== source && scaled !== out && !scaled.isRecycled) {
            scaled.recycle()
        }
        return out
    }

    /**
     * Pure-Kotlin 4-corner perspective flatten (3x3 projective homography with bilinear sampling)
     * for tilted trapezoid book photos.
     */
    fun warpQuadPixels(
        srcPixels: IntArray,
        srcW: Int,
        srcH: Int,
        corners: QuadCorners,
        dstW: Int,
        dstH: Int
    ): IntArray {
        val hMat = computeHomographyDestToSrc(
            dstW = dstW.toDouble(),
            dstH = dstH.toDouble(),
            corners = corners
        ) ?: return IntArray(dstW * dstH) { 0xFFFFFFFF.toInt() }

        val out = IntArray(dstW * dstH)
        val h00 = hMat[0]; val h01 = hMat[1]; val h02 = hMat[2]
        val h10 = hMat[3]; val h11 = hMat[4]; val h12 = hMat[5]
        val h20 = hMat[6]; val h21 = hMat[7]; val h22 = hMat[8]

        for (y in 0 until dstH) {
            val rOff = y * dstW
            for (x in 0 until dstW) {
                val denom = h20 * x + h21 * y + h22
                if (abs(denom) < 1e-8) {
                    out[rOff + x] = 0xFFFFFFFF.toInt()
                    continue
                }
                val sx = (h00 * x + h01 * y + h02) / denom
                val sy = (h10 * x + h11 * y + h12) / denom
                if (sx < 0.0 || sy < 0.0 || sx >= srcW - 1 || sy >= srcH - 1) {
                    out[rOff + x] = 0xFFFFFFFF.toInt()
                    continue
                }
                val x0 = sx.toInt()
                val y0 = sy.toInt()
                val fx = (sx - x0).toFloat()
                val fy = (sy - y0).toFloat()
                val c00 = srcPixels[y0 * srcW + x0]
                val c10 = srcPixels[y0 * srcW + x0 + 1]
                val c01 = srcPixels[(y0 + 1) * srcW + x0]
                val c11 = srcPixels[(y0 + 1) * srcW + x0 + 1]
                out[rOff + x] = bilerpColor(c00, c10, c01, c11, fx, fy)
            }
        }
        return out
    }

    fun warpQuadPerspective(source: Bitmap, corners: QuadCorners): Bitmap {
        val topW = hypot((corners.trX - corners.tlX).toDouble(), (corners.trY - corners.tlY).toDouble())
        val botW = hypot((corners.brX - corners.blX).toDouble(), (corners.brY - corners.blY).toDouble())
        val leftH = hypot((corners.blX - corners.tlX).toDouble(), (corners.blY - corners.tlY).toDouble())
        val rightH = hypot((corners.brX - corners.trX).toDouble(), (corners.brY - corners.trY).toDouble())
        val dstW = max(topW, botW).roundToInt().coerceIn(32, 2600)
        val dstH = max(leftH, rightH).roundToInt().coerceIn(32, 2600)

        val srcPixels = IntArray(source.width * source.height)
        source.getPixels(srcPixels, 0, source.width, 0, 0, source.width, source.height)
        val dstPixels = warpQuadPixels(srcPixels, source.width, source.height, corners, dstW, dstH)
        return Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888).apply {
            setPixels(dstPixels, 0, dstW, 0, 0, dstW, dstH)
        }
    }

    private fun computeHomographyDestToSrc(
        dstW: Double,
        dstH: Double,
        corners: QuadCorners
    ): DoubleArray? {
        val src = doubleArrayOf(
            corners.tlX.toDouble(), corners.tlY.toDouble(),
            corners.trX.toDouble(), corners.trY.toDouble(),
            corners.brX.toDouble(), corners.brY.toDouble(),
            corners.blX.toDouble(), corners.blY.toDouble()
        )
        val maxX = (dstW - 1.0).coerceAtLeast(1.0)
        val maxY = (dstH - 1.0).coerceAtLeast(1.0)
        val dst = doubleArrayOf(
            0.0, 0.0,
            maxX, 0.0,
            maxX, maxY,
            0.0, maxY
        )

        val a = Array(8) { DoubleArray(9) }
        for (i in 0 until 4) {
            val u = dst[i * 2]
            val v = dst[i * 2 + 1]
            val x = src[i * 2]
            val y = src[i * 2 + 1]
            val r0 = i * 2
            val r1 = r0 + 1
            a[r0][0] = u; a[r0][1] = v; a[r0][2] = 1.0
            a[r0][6] = -u * x; a[r0][7] = -v * x; a[r0][8] = x
            a[r1][3] = u; a[r1][4] = v; a[r1][5] = 1.0
            a[r1][6] = -u * y; a[r1][7] = -v * y; a[r1][8] = y
        }

        // Gaussian elimination with partial pivoting
        for (col in 0 until 8) {
            var pivot = col
            for (r in col + 1 until 8) {
                if (abs(a[r][col]) > abs(a[pivot][col])) pivot = r
            }
            if (abs(a[pivot][col]) < 1e-10) return null
            if (pivot != col) {
                val tmp = a[col]
                a[col] = a[pivot]
                a[pivot] = tmp
            }
            val div = a[col][col]
            for (c in col..8) a[col][c] /= div
            for (r in 0 until 8) {
                if (r == col) continue
                val factor = a[r][col]
                for (c in col..8) a[r][c] -= factor * a[col][c]
            }
        }
        return doubleArrayOf(
            a[0][8], a[1][8], a[2][8],
            a[3][8], a[4][8], a[5][8],
            a[6][8], a[7][8], 1.0
        )
    }

    private fun bilerpColor(c00: Int, c10: Int, c01: Int, c11: Int, fx: Float, fy: Float): Int {
        val w00 = (1f - fx) * (1f - fy)
        val w10 = fx * (1f - fy)
        val w01 = (1f - fx) * fy
        val w11 = fx * fy
        val r = (((c00 ushr 16) and 0xFF) * w00 + ((c10 ushr 16) and 0xFF) * w10 + ((c01 ushr 16) and 0xFF) * w01 + ((c11 ushr 16) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
        val g = (((c00 ushr 8) and 0xFF) * w00 + ((c10 ushr 8) and 0xFF) * w10 + ((c01 ushr 8) and 0xFF) * w01 + ((c11 ushr 8) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
        val b = ((c00 and 0xFF) * w00 + (c10 and 0xFF) * w10 + (c01 and 0xFF) * w01 + (c11 and 0xFF) * w11).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
