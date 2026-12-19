package com.example.data.export

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.local.DocumentBlock
import com.example.data.local.FigureDocumentParser
import com.example.data.local.FigureRenderMode
import com.example.data.local.InlineFigureRef
import com.example.data.preferences.ReaderFontStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import kotlin.math.min

object ExportUtils {
    private const val PAGE_WIDTH = 595   // A4 width at 72dpi
    private const val PAGE_HEIGHT = 842  // A4 height at 72dpi
    private const val MARGIN_X = 48
    private const val MARGIN_TOP = 54
    private const val MARGIN_BOTTOM = 54

    fun sanitizeFileName(rawTitle: String, extension: String): String {
        val cleaned = rawTitle
            .trim()
            .replace(Regex("[\\\\/:*?\"<>|\\r\\n]+"), "_")
            .replace(Regex("\\s+"), "_")
            .take(48)
            .trim('_')
        val base = cleaned.ifBlank { "Anomah_Lens_Scan" }
        return "$base.$extension"
    }

    private fun outputsDir(context: Context): File =
        File(context.filesDir, "outputs").apply { mkdirs() }

    suspend fun writeTxtToUri(context: Context, uri: Uri, text: String) {
        withContext(Dispatchers.IO) {
            val isBn = text.any { it in '\u0980'..'\u09FF' }
            val cleanTxt = FigureDocumentParser.toPlainReadableText(text, isBengaliUi = isBn)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(cleanTxt.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error("Unable to open destination file.")
        }
    }

    suspend fun writePdfToUri(
        context: Context,
        uri: Uri,
        title: String,
        text: String,
        fontStyle: ReaderFontStyle,
        isBengaliUi: Boolean = text.any { it in '\u0980'..'\u09FF' }
    ) {
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                renderPdfDocument(context, title, text, fontStyle, isBengaliUi, out)
            } ?: error("Unable to open destination PDF file.")
        }
    }

    suspend fun generatePersistentPdfFile(
        context: Context,
        recordId: Long,
        title: String,
        text: String,
        fontStyle: ReaderFontStyle,
        isBengaliUi: Boolean = text.any { it in '\u0980'..'\u09FF' }
    ): File = withContext(Dispatchers.IO) {
        val stamp = System.currentTimeMillis()
        val cleanBase = sanitizeFileName(title, "pdf").removeSuffix(".pdf")
        val outFile = File(outputsDir(context), "${cleanBase}_${recordId}_$stamp.pdf")
        FileOutputStream(outFile).use { out ->
            renderPdfDocument(context, title, text, fontStyle, isBengaliUi, out)
        }
        outFile
    }

    suspend fun generatePersistentTxtFile(
        context: Context,
        recordId: Long,
        title: String,
        text: String
    ): File = withContext(Dispatchers.IO) {
        val isBn = text.any { it in '\u0980'..'\u09FF' }
        val cleanTxt = FigureDocumentParser.toPlainReadableText(text, isBengaliUi = isBn)
        val stamp = System.currentTimeMillis()
        val cleanBase = sanitizeFileName(title, "txt").removeSuffix(".txt")
        val outFile = File(outputsDir(context), "${cleanBase}_${recordId}_$stamp.txt")
        outFile.writeText(cleanTxt, Charsets.UTF_8)
        outFile
    }

    /**
     * Renders a clean, universally readable image file for a figure:
     * - SKETCH figures are composited onto bright white paper with dark ink so they are never transparent/invisible.
     * - PHOTO figures are written cleanly as PNG or JPEG.
     */
    private fun writePortableFigureToStream(
        context: Context,
        figure: InlineFigureRef,
        out: OutputStream
    ) {
        val srcFile = FigureDocumentParser.resolveExistingFile(context, figure)
            ?: error("Figure image file is no longer available.")
        val rawBitmap = BitmapFactory.decodeFile(srcFile.absolutePath)
            ?: error("Failed to decode figure image.")
        try {
            if (figure.mode == FigureRenderMode.SKETCH) {
                val pad = 28
                val outW = rawBitmap.width + pad * 2
                val outH = rawBitmap.height + pad * 2
                val composed = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(composed)
                    canvas.drawColor(Color.WHITE)
                    val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                        colorFilter = PorterDuffColorFilter(Color.rgb(20, 24, 29), PorterDuff.Mode.SRC_IN)
                    }
                    canvas.drawBitmap(rawBitmap, pad.toFloat(), pad.toFloat(), inkPaint)
                    composed.compress(Bitmap.CompressFormat.PNG, 100, out)
                    out.flush()
                } finally {
                    if (!composed.isRecycled) composed.recycle()
                }
            } else {
                rawBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.flush()
            }
        } finally {
            if (!rawBitmap.isRecycled) rawBitmap.recycle()
        }
    }

    suspend fun writeFigureToUri(
        context: Context,
        uri: Uri,
        figure: InlineFigureRef
    ) {
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                writePortableFigureToStream(context, figure, out)
            } ?: error("Unable to open destination image file.")
        }
    }

    /**
     * Saves a standalone figure into persistent app outputs AND (on Android 10+) directly into
     * `Pictures/Anomah Lens` via scoped MediaStore without any storage permissions.
     * Returns `(persistedLocalFile, savedDirectlyToGallery)`.
     */
    suspend fun saveFigureToOutputsAndGallery(
        context: Context,
        recordId: Long,
        figure: InlineFigureRef,
        title: String,
        figureIndex: Int
    ): Pair<File, Boolean> = withContext(Dispatchers.IO) {
        val stamp = System.currentTimeMillis()
        val cleanBase = sanitizeFileName("${title}_fig_$figureIndex", "png").removeSuffix(".png")
        val localFile = File(outputsDir(context), "${cleanBase}_${recordId}_$stamp.png")
        FileOutputStream(localFile).use { out ->
            writePortableFigureToStream(context, figure, out)
        }

        var savedToGallery = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            savedToGallery = runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "${cleanBase}_$stamp.png")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/Anomah Lens"
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val itemUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching false
                resolver.openOutputStream(itemUri)?.use { out ->
                    localFile.inputStream().use { input -> input.copyTo(out) }
                    out.flush()
                }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                true
            }.getOrDefault(false)
        }

        localFile to savedToGallery
    }

    suspend fun shareFigureImage(
        context: Context,
        figure: InlineFigureRef,
        title: String,
        figureIndex: Int
    ) {
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val outFile = File(dir, sanitizeFileName("${title}_fig_$figureIndex", "png"))
            FileOutputStream(outFile).use { out ->
                writePortableFigureToStream(context, figure, out)
            }
            outFile
        }
        shareLocalFile(context, file, "image/png", title)
    }

    suspend fun shareTxtFile(context: Context, title: String, text: String) {
        val file = withContext(Dispatchers.IO) {
            val isBn = text.any { it in '\u0980'..'\u09FF' }
            val cleanTxt = FigureDocumentParser.toPlainReadableText(text, isBengaliUi = isBn)
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val outFile = File(dir, sanitizeFileName(title, "txt"))
            outFile.writeText(cleanTxt, Charsets.UTF_8)
            outFile
        }
        shareLocalFile(context, file, "text/plain", title)
    }

    suspend fun sharePdfFile(
        context: Context,
        title: String,
        text: String,
        fontStyle: ReaderFontStyle,
        isBengaliUi: Boolean = text.any { it in '\u0980'..'\u09FF' }
    ) {
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val outFile = File(dir, sanitizeFileName(title, "pdf"))
            FileOutputStream(outFile).use { out ->
                renderPdfDocument(context, title, text, fontStyle, isBengaliUi, out)
            }
            outFile
        }
        shareLocalFile(context, file, "application/pdf", title)
    }

    fun shareLocalFile(context: Context, file: File, mimeType: String, title: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    fun openLocalFile(context: Context, file: File, mimeType: String, title: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val opened = runCatching {
            context.startActivity(Intent.createChooser(viewIntent, title))
            true
        }.getOrDefault(false)
        if (!opened) {
            shareLocalFile(context, file, mimeType, title)
        }
    }

    private fun renderPdfDocument(
        context: Context,
        title: String,
        text: String,
        fontStyle: ReaderFontStyle,
        isBengaliUi: Boolean,
        outputStream: OutputStream
    ) {
        val fontRes = when (fontStyle) {
            ReaderFontStyle.BOOK_SERIF -> R.font.noto_serif_bengali
            ReaderFontStyle.CLEAN_SANS -> R.font.noto_sans_bengali
        }
        val bodyTypeface = ResourcesCompat.getFont(context, fontRes) ?: Typeface.DEFAULT
        val boldTypeface = Typeface.create(bodyTypeface, Typeface.BOLD)

        val contentWidth = PAGE_WIDTH - MARGIN_X * 2
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 41, 58)
            textSize = 16.5f
            typeface = boldTypeface
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 28, 32)
            textSize = 12f
            typeface = bodyTypeface
        }
        val captionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(75, 88, 99)
            textSize = 9.8f
            typeface = boldTypeface
            textAlign = Paint.Align.CENTER
        }
        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(210, 202, 188)
            strokeWidth = 1f
        }
        val cardFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(252, 252, 253)
            style = Paint.Style.FILL
        }
        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(214, 219, 226)
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val tableHeaderBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(239, 243, 248)
            style = Paint.Style.FILL
        }
        val tableStripeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(249, 250, 252)
            style = Paint.Style.FILL
        }
        val tableBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(160, 170, 182)
            style = Paint.Style.STROKE
            strokeWidth = 0.85f
        }
        val tableHeaderPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 41, 58)
            textSize = 10.6f
            typeface = boldTypeface
        }
        val tableCellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 28, 32)
            textSize = 10.4f
            typeface = bodyTypeface
        }
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(110, 120, 130)
            textSize = 9.5f
            typeface = bodyTypeface
        }

        val titleText = title.trim().ifBlank { "Anomah Lens" }
        val titleLayout = StaticLayout.Builder
            .obtain(titleText, 0, titleText.length, titlePaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(2f, 1.15f)
            .setIncludePad(false)
            .build()

        val blocks = FigureDocumentParser.parseDocumentBlocks(text)
        val availableBottom = (PAGE_HEIGHT - MARGIN_BOTTOM - 20).toFloat()

        val pdf = PdfDocument()
        try {
            var pageNum = 1
            var currentPage = pdf.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create()
            )
            var canvas = currentPage.canvas
            canvas.drawColor(Color.WHITE)

            var cursorY = MARGIN_TOP.toFloat()
            canvas.save()
            canvas.translate(MARGIN_X.toFloat(), cursorY)
            titleLayout.draw(canvas)
            canvas.restore()
            cursorY += titleLayout.height + 10f
            canvas.drawLine(
                MARGIN_X.toFloat(),
                cursorY,
                (PAGE_WIDTH - MARGIN_X).toFloat(),
                cursorY,
                rulePaint
            )
            cursorY += 18f

            fun finishCurrentAndStartNextPage() {
                val footerLabel = "Anomah Lens  •  $pageNum"
                val footerW = footerPaint.measureText(footerLabel)
                canvas.drawText(
                    footerLabel,
                    PAGE_WIDTH - MARGIN_X - footerW,
                    (PAGE_HEIGHT - 28).toFloat(),
                    footerPaint
                )
                pdf.finishPage(currentPage)
                pageNum++
                currentPage = pdf.startPage(
                    PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create()
                )
                canvas = currentPage.canvas
                canvas.drawColor(Color.WHITE)
                cursorY = MARGIN_TOP.toFloat()
            }

            var figureIndex = 0
            for (block in blocks) {
                when (block) {
                    is DocumentBlock.TextBlock -> {
                        val cleanBody = block.text.trim()
                        if (cleanBody.isEmpty()) continue
                        val bodyLayout = StaticLayout.Builder
                            .obtain(cleanBody, 0, cleanBody.length, bodyPaint, contentWidth)
                            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                            .setLineSpacing(4.5f, 1.28f)
                            .setIncludePad(false)
                            .build()

                        var lineIndex = 0
                        while (lineIndex < bodyLayout.lineCount) {
                            val firstLineH = bodyLayout.getLineBottom(lineIndex) - bodyLayout.getLineTop(lineIndex)
                            if (cursorY + firstLineH > availableBottom && cursorY > MARGIN_TOP + 20f) {
                                finishCurrentAndStartNextPage()
                            }

                            val startLineTop = bodyLayout.getLineTop(lineIndex)
                            var endLine = lineIndex
                            while (endLine < bodyLayout.lineCount) {
                                val lineBottomRelative = bodyLayout.getLineBottom(endLine) - startLineTop
                                if (cursorY + lineBottomRelative > availableBottom && endLine > lineIndex) {
                                    break
                                }
                                endLine++
                            }

                            val sliceHeight = if (endLine > lineIndex) {
                                (bodyLayout.getLineBottom(endLine - 1) - startLineTop).toFloat()
                            } else {
                                (availableBottom - cursorY).coerceAtLeast(18f)
                            }

                            canvas.save()
                            canvas.clipRect(
                                MARGIN_X.toFloat(),
                                cursorY,
                                (PAGE_WIDTH - MARGIN_X).toFloat(),
                                cursorY + sliceHeight + 2f
                            )
                            canvas.translate(MARGIN_X.toFloat(), cursorY - startLineTop)
                            bodyLayout.draw(canvas)
                            canvas.restore()

                            cursorY += sliceHeight
                            lineIndex = if (endLine == lineIndex) lineIndex + 1 else endLine
                            if (lineIndex < bodyLayout.lineCount) {
                                finishCurrentAndStartNextPage()
                            }
                        }
                        cursorY += 12f
                    }

                    is DocumentBlock.FigureBlock -> {
                        figureIndex++
                        val file = FigureDocumentParser.resolveExistingFile(context, block.figure)
                        val bitmap = file?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull() }
                        val prefix = if (isBengaliUi) "চিত্র" else "Figure"
                        val captionText = if (block.figure.caption.isNotBlank()) {
                            "$prefix $figureIndex: ${block.figure.caption}"
                        } else {
                            "$prefix $figureIndex"
                        }

                        if (bitmap != null) {
                            try {
                                val aspect = (bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1).toFloat())
                                    .coerceIn(0.32f, 3.2f)
                                val maxW = min(contentWidth * 0.84f, 340f)
                                val maxH = 265f
                                var drawW = min(maxW, bitmap.width.toFloat().coerceAtLeast(150f))
                                var drawH = drawW / aspect
                                if (drawH > maxH) {
                                    drawH = maxH
                                    drawW = drawH * aspect
                                }
                                val totalCardH = drawH + 34f
                                if (cursorY + totalCardH > availableBottom && cursorY > MARGIN_TOP + 24f) {
                                    finishCurrentAndStartNextPage()
                                }

                                val cardW = (drawW + 28f).coerceAtMost(contentWidth.toFloat())
                                val cardLeft = MARGIN_X + (contentWidth - cardW) / 2f
                                val cardRect = RectF(cardLeft, cursorY, cardLeft + cardW, cursorY + totalCardH)
                                canvas.drawRoundRect(cardRect, 8f, 8f, cardFillPaint)
                                canvas.drawRoundRect(cardRect, 8f, 8f, cardBorderPaint)

                                val imgLeft = MARGIN_X + (contentWidth - drawW) / 2f
                                val imgTop = cursorY + 10f
                                val destRect = RectF(imgLeft, imgTop, imgLeft + drawW, imgTop + drawH)
                                canvas.drawBitmap(bitmap, null, destRect, bitmapPaint)

                                canvas.drawText(
                                    captionText,
                                    MARGIN_X + contentWidth / 2f,
                                    imgTop + drawH + 15f,
                                    captionPaint
                                )
                                cursorY += totalCardH + 12f
                            } finally {
                                if (!bitmap.isRecycled) {
                                    bitmap.recycle()
                                }
                            }
                        } else {
                            if (cursorY + 24f > availableBottom && cursorY > MARGIN_TOP + 20f) {
                                finishCurrentAndStartNextPage()
                            }
                            canvas.drawText(
                                "[$captionText]",
                                MARGIN_X.toFloat(),
                                cursorY + 12f,
                                bodyPaint
                            )
                            cursorY += 24f
                        }
                    }

                    is DocumentBlock.TableBlock -> {
                        val rows = block.rows
                        val colCount = rows.maxOfOrNull { it.size }?.coerceAtLeast(2) ?: continue
                        val colWeights = FloatArray(colCount) { col ->
                            val maxLen = rows.maxOfOrNull { r -> r.getOrNull(col)?.length ?: 0 } ?: 6
                            when {
                                maxLen <= 5 -> 0.58f
                                maxLen <= 12 -> 0.88f
                                maxLen <= 22 -> 1.15f
                                else -> 1.45f
                            }
                        }
                        val weightSum = colWeights.sum().coerceAtLeast(1f)
                        val colWidths = FloatArray(colCount) { c ->
                            contentWidth.toFloat() * (colWeights[c] / weightSum)
                        }
                        val cellPadX = 6f
                        val cellPadY = 5f

                        fun buildRowLayouts(
                            row: List<String>,
                            isHeader: Boolean
                        ): Pair<List<StaticLayout>, Float> {
                            val cellTextPaint = if (isHeader) tableHeaderPaint else tableCellPaint
                            val cellLayouts = (0 until colCount).map { col ->
                                val cellText = row.getOrNull(col).orEmpty().ifBlank { " " }
                                val innerW = (colWidths[col] - cellPadX * 2f).toInt().coerceAtLeast(24)
                                StaticLayout.Builder
                                    .obtain(cellText, 0, cellText.length, cellTextPaint, innerW)
                                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                                    .setLineSpacing(2f, 1.18f)
                                    .setIncludePad(false)
                                    .build()
                            }
                            val maxCellH = cellLayouts.maxOf { it.height }.toFloat()
                            val rowH = (maxCellH + cellPadY * 2f).coerceAtLeast(22f)
                            return cellLayouts to rowH
                        }

                        fun drawTableRow(
                            rowIdx: Int,
                            isHeader: Boolean,
                            cellLayouts: List<StaticLayout>,
                            rowH: Float
                        ) {
                            var colX = MARGIN_X.toFloat()
                            for (col in 0 until colCount) {
                                val cellW = colWidths[col]
                                val cellRect = RectF(colX, cursorY, colX + cellW, cursorY + rowH)
                                if (isHeader) {
                                    canvas.drawRect(cellRect, tableHeaderBgPaint)
                                } else if (rowIdx % 2 == 0) {
                                    canvas.drawRect(cellRect, tableStripeBgPaint)
                                }
                                canvas.drawRect(cellRect, tableBorderPaint)

                                canvas.save()
                                canvas.translate(colX + cellPadX, cursorY + cellPadY)
                                cellLayouts[col].draw(canvas)
                                canvas.restore()

                                colX += cellW
                            }
                            cursorY += rowH
                        }

                        val headerRowData = rows.firstOrNull()?.let { buildRowLayouts(it, isHeader = true) }

                        rows.forEachIndexed { rowIdx, row ->
                            val isHeader = rowIdx == 0
                            val (cellLayouts, rowH) = if (isHeader && headerRowData != null) {
                                headerRowData
                            } else {
                                buildRowLayouts(row, isHeader = isHeader)
                            }

                            if (cursorY + rowH > availableBottom && cursorY > MARGIN_TOP + 24f) {
                                finishCurrentAndStartNextPage()
                                if (!isHeader && headerRowData != null &&
                                    cursorY + headerRowData.second + rowH <= availableBottom
                                ) {
                                    drawTableRow(0, true, headerRowData.first, headerRowData.second)
                                }
                            }

                            drawTableRow(rowIdx, isHeader, cellLayouts, rowH)
                        }
                        cursorY += 12f
                    }
                }
            }

            val finalFooter = "Anomah Lens  •  $pageNum"
            val finalFooterW = footerPaint.measureText(finalFooter)
            canvas.drawText(
                finalFooter,
                PAGE_WIDTH - MARGIN_X - finalFooterW,
                (PAGE_HEIGHT - 28).toFloat(),
                footerPaint
            )
            pdf.finishPage(currentPage)

            pdf.writeTo(outputStream)
            outputStream.flush()
        } finally {
            pdf.close()
        }
    }
}

