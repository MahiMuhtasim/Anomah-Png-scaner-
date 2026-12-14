package com.example.data.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import com.google.mlkit.vision.text.Text
import kotlin.math.abs

object BookLayoutFormatter {

    /**
     * Enhances printed book pages for offline Tesseract OCR using native Skia ColorMatrix:
     * converts to crisp grayscale and boosts contrast so text stands out from paper grain/shadows.
     */
    fun enhanceBookPageForOcr(source: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val grayscale = ColorMatrix().apply { setSaturation(0f) }
        val contrast = 1.45f
        val translate = (-0.5f * contrast + 0.5f) * 255f + 12f
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        grayscale.postConcat(contrastMatrix)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(grayscale)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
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

        // Order blocks respecting multi-column layouts if present, otherwise top-to-bottom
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
                // Separate distinct blocks cleanly as paragraphs
                if (verticalJump > medianLineHeight * 0.45f || prevBlock.boundingBox?.right?.let { it < (block.boundingBox?.left ?: 0) } == true) {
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

        return normalizeBookWhitespace(output.toString())
    }

    private fun sortBlocksInReadingOrder(blocks: List<Text.TextBlock>): List<Text.TextBlock> {
        return blocks.sortedWith { a, b ->
            val ra = a.boundingBox ?: return@sortedWith 0
            val rb = b.boundingBox ?: return@sortedWith 0

            // Check if blocks sit side-by-side horizontally with vertical overlap (2-column page)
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

    fun normalizeBookWhitespace(raw: String): String {
        return raw
            .replace("\r\n", "\n")
            .lines()
            .joinToString("\n") { it.trimEnd() }
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }
}
