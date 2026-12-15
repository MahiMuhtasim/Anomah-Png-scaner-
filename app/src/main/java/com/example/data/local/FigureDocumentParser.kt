package com.example.data.local

import android.content.Context
import java.io.File

enum class FigureRenderMode(val tokenValue: String) {
    SKETCH("sketch"),
    PHOTO("photo");

    companion object {
        fun fromToken(value: String?): FigureRenderMode = when (value?.lowercase()) {
            PHOTO.tokenValue, "orig", "original" -> PHOTO
            else -> SKETCH
        }
    }
}

data class InlineFigureRef(
    val id: String,
    val mode: FigureRenderMode,
    val width: Int,
    val height: Int,
    val caption: String = ""
) {
    val aspectRatio: Float
        get() = (width.toFloat() / height.coerceAtLeast(1).toFloat()).coerceIn(0.35f, 3.2f)

    fun toMarkerToken(): String {
        val safeCaption = caption.replace("|", " ").replace("]", "").replace("\n", " ").trim()
        return "[[FIG:$id|${mode.tokenValue}|${width}x${height}|$safeCaption]]"
    }
}

sealed interface DocumentBlock {
    data class TextBlock(val text: String) : DocumentBlock
    data class FigureBlock(val figure: InlineFigureRef) : DocumentBlock
    data class TableBlock(val rows: List<List<String>>) : DocumentBlock
}

/**
 * Parses, formats, updates, and cleans up inline figure markers and multi-column table blocks
 * embedded inside scan notes:
 * - Figure format: `[[FIG:<id>|<sketch|photo>|<w>x<h>|<caption>]]`
 * - Table format: consecutive lines delimited with `" | "`
 */
object FigureDocumentParser {
    private val FIGURE_LINE_REGEX = Regex(
        "^\\[\\[FIG:([A-Za-z0-9_-]+)\\|([a-zA-Z]+)\\|(\\d+)x(\\d+)\\|([^\\]\\n]*)\\]\\]$"
    )
    private val FIGURE_INLINE_ANY_REGEX = Regex(
        "\\[\\[FIG:([A-Za-z0-9_-]+)\\|([a-zA-Z]+)\\|(\\d+)x(\\d+)\\|([^\\]\\n]*)\\]\\]"
    )

    fun isStandaloneFigureToken(line: String): Boolean = FIGURE_LINE_REGEX.matches(line.trim())

    fun parseFigureToken(token: String): InlineFigureRef? {
        val m = FIGURE_LINE_REGEX.matchEntire(token.trim()) ?: return null
        val id = m.groupValues[1]
        val mode = FigureRenderMode.fromToken(m.groupValues[2])
        val w = m.groupValues[3].toIntOrNull()?.coerceAtLeast(1) ?: 400
        val h = m.groupValues[4].toIntOrNull()?.coerceAtLeast(1) ?: 300
        val caption = m.groupValues[5].trim()
        return InlineFigureRef(id = id, mode = mode, width = w, height = h, caption = caption)
    }

    private fun parsePipeTableCells(trimmedLine: String): List<String>? {
        if (trimmedLine.isEmpty() || isStandaloneFigureToken(trimmedLine)) return null
        if (!trimmedLine.contains(" | ")) return null
        val cells = trimmedLine.split(" | ").map { it.trim() }
        return if (cells.size >= 2 && cells.any { it.isNotEmpty() }) cells else null
    }

    fun parseDocumentBlocks(rawText: String): List<DocumentBlock> {
        if (rawText.isBlank()) return emptyList()
        val blocks = mutableListOf<DocumentBlock>()
        val textBuffer = StringBuilder()
        val pendingTableRaw = mutableListOf<String>()
        val pendingTableCells = mutableListOf<List<String>>()

        fun appendToTextBuffer(line: String) {
            if (textBuffer.isNotEmpty()) {
                textBuffer.append('\n')
            }
            textBuffer.append(line)
        }

        fun flushText() {
            val cleaned = textBuffer.toString().trim('\n', '\r')
            if (cleaned.isNotBlank()) {
                blocks.add(DocumentBlock.TextBlock(cleaned))
            }
            textBuffer.clear()
        }

        fun flushPendingTable() {
            if (pendingTableCells.isEmpty()) return
            if (pendingTableCells.size >= 2) {
                flushText()
                val maxCols = pendingTableCells.maxOf { it.size }.coerceAtLeast(2)
                val normalizedRows = pendingTableCells.map { row ->
                    if (row.size >= maxCols) row else row + List(maxCols - row.size) { "" }
                }
                blocks.add(DocumentBlock.TableBlock(normalizedRows))
            } else {
                // Single stray line with "|" stays normal readable text
                appendToTextBuffer(pendingTableRaw[0])
            }
            pendingTableRaw.clear()
            pendingTableCells.clear()
        }

        val normalized = rawText.replace("\r\n", "\n")
        for (line in normalized.lines()) {
            val trimmed = line.trim()
            val fig = parseFigureToken(trimmed)
            if (fig != null) {
                flushPendingTable()
                flushText()
                blocks.add(DocumentBlock.FigureBlock(fig))
                continue
            }

            val tableCells = parsePipeTableCells(trimmed)
            if (tableCells != null) {
                pendingTableRaw.add(line)
                pendingTableCells.add(tableCells)
            } else {
                flushPendingTable()
                appendToTextBuffer(line)
            }
        }
        flushPendingTable()
        flushText()
        return blocks
    }

    fun containsFigures(rawText: String): Boolean = FIGURE_INLINE_ANY_REGEX.containsMatchIn(rawText)

    fun extractFigureIds(rawText: String): Set<String> =
        FIGURE_INLINE_ANY_REGEX.findAll(rawText).map { it.groupValues[1] }.toSet()

    /**
     * Converts a document containing inline figure tokens into clean human-readable plain text
     * for clipboard copy, .TXT export, History card snippet, and TTS speech.
     */
    fun toPlainReadableText(rawText: String, isBengaliUi: Boolean): String {
        val replaced = FIGURE_INLINE_ANY_REGEX.replace(rawText) { match ->
            val caption = match.groupValues[5].trim()
            val prefix = if (isBengaliUi) "চিত্র" else "Figure"
            if (caption.isNotEmpty()) "[$prefix: $caption]" else "[$prefix]"
        }
        return replaced.replace(Regex("\n{3,}"), "\n\n").trim()
    }

    fun updateFigureMode(rawText: String, figureId: String, newMode: FigureRenderMode): String {
        return FIGURE_INLINE_ANY_REGEX.replace(rawText) { match ->
            if (match.groupValues[1] == figureId) {
                val w = match.groupValues[3].toIntOrNull()?.coerceAtLeast(1) ?: 400
                val h = match.groupValues[4].toIntOrNull()?.coerceAtLeast(1) ?: 300
                val caption = match.groupValues[5].trim()
                InlineFigureRef(figureId, newMode, w, h, caption).toMarkerToken()
            } else {
                match.value
            }
        }
    }

    fun removeFigureFromText(rawText: String, figureId: String): String {
        val updated = FIGURE_INLINE_ANY_REGEX.replace(rawText) { match ->
            if (match.groupValues[1] == figureId) "" else match.value
        }
        return updated
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    /**
     * When AI proofreading/translation returns corrected plain text, preserves any inline
     * figure markers from [originalRawText] by re-inserting them in place of [চিত্র]/[Figure]
     * placeholders or appending any remaining figures cleanly.
     */
    fun reattachFigures(originalRawText: String, newPlainText: String): String {
        val tokens = FIGURE_INLINE_ANY_REGEX.findAll(originalRawText).map { it.value }.toList()
        if (tokens.isEmpty()) return newPlainText
        var nextIdx = 0
        val placeholderRegex = Regex("\\[(?:চিত্র|Figure)(?::[^\\]\\n]*)?\\]")
        val replaced = placeholderRegex.replace(newPlainText) { match ->
            if (nextIdx < tokens.size) tokens[nextIdx++] else match.value
        }
        if (nextIdx >= tokens.size) return replaced.trim()
        val remaining = tokens.drop(nextIdx).joinToString("\n\n")
        return if (replaced.isBlank()) remaining else "${replaced.trim()}\n\n$remaining"
    }

    fun figuresDir(context: Context): File =
        File(context.filesDir, "figures").apply { mkdirs() }

    fun figureFile(context: Context, figureId: String, mode: FigureRenderMode): File {
        val dir = figuresDir(context)
        val ext = if (mode == FigureRenderMode.SKETCH) "sketch.png" else "orig.jpg"
        return File(dir, "fig_${figureId}_$ext")
    }

    /**
     * Resolves the best existing local image file for a figure reference, falling back gracefully
     * if only one version exists.
     */
    fun resolveExistingFile(context: Context, figure: InlineFigureRef): File? {
        val preferred = figureFile(context, figure.id, figure.mode)
        if (preferred.exists()) return preferred
        val fallbackMode = if (figure.mode == FigureRenderMode.SKETCH) {
            FigureRenderMode.PHOTO
        } else {
            FigureRenderMode.SKETCH
        }
        val fallback = figureFile(context, figure.id, fallbackMode)
        return fallback.takeIf { it.exists() }
    }

    fun deleteFigureFiles(context: Context, figureId: String) {
        runCatching {
            figureFile(context, figureId, FigureRenderMode.SKETCH).delete()
            figureFile(context, figureId, FigureRenderMode.PHOTO).delete()
        }
    }

    fun deleteAllFiguresInText(context: Context, rawText: String) {
        extractFigureIds(rawText).forEach { id ->
            deleteFigureFiles(context, id)
        }
    }
}
