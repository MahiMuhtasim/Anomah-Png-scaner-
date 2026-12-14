package com.example.data.export

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.preferences.ReaderFontStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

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

    suspend fun writeTxtToUri(context: Context, uri: Uri, text: String) {
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error("Unable to open destination file.")
        }
    }

    suspend fun writePdfToUri(
        context: Context,
        uri: Uri,
        title: String,
        text: String,
        fontStyle: ReaderFontStyle
    ) {
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                renderPdfDocument(context, title, text, fontStyle, out)
            } ?: error("Unable to open destination PDF file.")
        }
    }

    suspend fun shareTxtFile(context: Context, title: String, text: String) {
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val outFile = File(dir, sanitizeFileName(title, "txt"))
            outFile.writeText(text, Charsets.UTF_8)
            outFile
        }
        shareExportedFile(context, file, "text/plain", title)
    }

    suspend fun sharePdfFile(
        context: Context,
        title: String,
        text: String,
        fontStyle: ReaderFontStyle
    ) {
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val outFile = File(dir, sanitizeFileName(title, "pdf"))
            FileOutputStream(outFile).use { out ->
                renderPdfDocument(context, title, text, fontStyle, out)
            }
            outFile
        }
        shareExportedFile(context, file, "application/pdf", title)
    }

    private fun shareExportedFile(context: Context, file: File, mimeType: String, title: String) {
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

    private fun renderPdfDocument(
        context: Context,
        title: String,
        text: String,
        fontStyle: ReaderFontStyle,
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
        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(210, 202, 188)
            strokeWidth = 1f
        }
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(110, 120, 130)
            textSize = 9.5f
            typeface = bodyTypeface
        }

        val cleanBody = text.trim()
        val bodyLayout = StaticLayout.Builder
            .obtain(cleanBody, 0, cleanBody.length, bodyPaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(4.5f, 1.28f)
            .setIncludePad(false)
            .build()

        val titleText = title.trim().ifBlank { "Anomah Lens" }
        val titleLayout = StaticLayout.Builder
            .obtain(titleText, 0, titleText.length, titlePaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(2f, 1.15f)
            .setIncludePad(false)
            .build()

        val pdf = PdfDocument()
        try {
            var lineIndex = 0
            var pageNum = 1
            val totalLines = bodyLayout.lineCount.coerceAtLeast(1)

            while (lineIndex < totalLines) {
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create()
                val page = pdf.startPage(pageInfo)
                val canvas = page.canvas

                canvas.drawColor(Color.WHITE)

                var cursorY = MARGIN_TOP.toFloat()
                if (pageNum == 1) {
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
                }

                val availableBottom = (PAGE_HEIGHT - MARGIN_BOTTOM - 18).toFloat()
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
                    availableBottom - cursorY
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

                val footerLabel = "Anomah Lens  •  $pageNum"
                val footerW = footerPaint.measureText(footerLabel)
                canvas.drawText(
                    footerLabel,
                    PAGE_WIDTH - MARGIN_X - footerW,
                    (PAGE_HEIGHT - 28).toFloat(),
                    footerPaint
                )

                pdf.finishPage(page)
                lineIndex = if (endLine == lineIndex) lineIndex + 1 else endLine
                pageNum++
            }

            pdf.writeTo(outputStream)
            outputStream.flush()
        } finally {
            pdf.close()
        }
    }
}
