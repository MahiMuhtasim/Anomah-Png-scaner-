package com.example.data.ocr

import android.content.Context
import android.graphics.Bitmap
import com.googlecode.tesseract.android.ResultIterator
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class OfflineTesseractOcr(private val context: Context) {
    companion object {
        private const val MODEL_VERSION_MARKER = ".tessdata_best_v1"

        private val PURE_PUNCT_BURST_REGEX = Regex("^[.,:;\"'`~|\\-_=+•·*\\\\/]{2,}$")
        private val SINGLE_STRAY_PUNCT_REGEX = Regex("^[.,:;\"'`~|•·*\\\\/]$")
        private val DIGIT_COLON_GARBAGE_REGEX = Regex("^[0-9\u09E6-\u09EF]+:[0-9\u09E6-\u09EF:.,-]*$")
        private val SHORT_LATIN_TOKEN_REGEX = Regex("^[A-Za-z]{1,4}[.,:;!?]*$")
    }

    private val initMutex = Mutex()
    private val dataRootDir by lazy { File(context.filesDir, "tesseract") }
    private val tessDataDir by lazy { File(dataRootDir, "tessdata") }

    private suspend fun ensureTrainedDataReady() = initMutex.withLock {
        withContext(Dispatchers.IO) {
            if (!tessDataDir.exists()) {
                tessDataDir.mkdirs()
            }
            val markerFile = File(tessDataDir, MODEL_VERSION_MARKER)
            val forceRefresh = !markerFile.exists()
            copyAsset("tessdata/ben.traineddata", File(tessDataDir, "ben.traineddata"), forceRefresh)
            copyAsset("tessdata/eng.traineddata", File(tessDataDir, "eng.traineddata"), forceRefresh)
            if (forceRefresh) {
                markerFile.writeText("tessdata_best_v1")
            }
        }
    }

    private fun copyAsset(assetPath: String, destFile: File, forceOverwrite: Boolean) {
        if (!forceOverwrite && destFile.exists() && destFile.length() > 500_000L) return
        context.assets.open(assetPath).use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output)
            }
        }
    }

    suspend fun recognize(
        bitmap: Bitmap,
        languageCode: String,
        contrastStrength: Float = 0.5f,
        autoDeskew: Boolean = true,
        unwrapParagraphs: Boolean = true,
        twoColumnMode: Boolean = false
    ): String {
        ensureTrainedDataReady()
        val isBengaliMode = languageCode.contains("ben")
        return withContext(Dispatchers.Default) {
            val preparedBitmap = BookLayoutFormatter.prepareBookPageForTesseract(
                source = bitmap,
                contrastStrength = contrastStrength,
                autoDeskew = autoDeskew
            )
            val tess = TessBaseAPI()
            try {
                val initialized = tess.init(dataRootDir.absolutePath, languageCode)
                if (!initialized) {
                    error("Offline OCR engine could not load language data ($languageCode).")
                }
                tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
                tess.setVariable("user_defined_dpi", "300")
                tess.setVariable("preserve_interword_spaces", "1")
                tess.setImage(preparedBitmap)

                val lineBoxes = extractConfidenceFilteredLines(
                    tess = tess,
                    isBengaliMode = isBengaliMode
                )
                if (lineBoxes.isNotEmpty()) {
                    BookLayoutFormatter.formatStructuredBookLines(
                        lines = lineBoxes,
                        unwrapParagraphs = unwrapParagraphs,
                        twoColumnMode = twoColumnMode,
                        isBengaliMode = isBengaliMode
                    )
                } else {
                    val fallbackText = tess.utF8Text ?: ""
                    BookLayoutFormatter.postProcessOfflineText(
                        raw = fallbackText,
                        isBengaliMode = isBengaliMode
                    )
                }
            } finally {
                tess.recycle()
                if (preparedBitmap !== bitmap && !preparedBitmap.isRecycled) {
                    preparedBitmap.recycle()
                }
            }
        }
    }

    private fun extractConfidenceFilteredLines(
        tess: TessBaseAPI,
        isBengaliMode: Boolean
    ): List<OcrLineBox> {
        val iterator: ResultIterator = tess.resultIterator ?: return emptyList()
        return try {
            iterator.begin()
            val collectedLines = mutableListOf<OcrLineBox>()
            val currentLineWords = mutableListOf<String>()
            var currentLineHasBengali = false
            var currentLineConf = 0f
            var currentLineRect: android.graphics.Rect? = null

            fun flushLine(endParagraph: Boolean) {
                val rect = currentLineRect
                if (currentLineWords.isNotEmpty() && rect != null) {
                    collectedLines.add(
                        OcrLineBox(
                            text = currentLineWords.joinToString(" "),
                            left = rect.left,
                            top = rect.top,
                            right = rect.right,
                            bottom = rect.bottom,
                            paraBreakAfter = endParagraph
                        )
                    )
                }
                currentLineWords.clear()
                currentLineRect = null
            }

            do {
                if (iterator.isAtBeginningOf(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)) {
                    currentLineConf = iterator.confidence(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
                    val lineRaw = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE).orEmpty()
                    currentLineHasBengali = lineRaw.any { it in '\u0980'..'\u09FF' }
                    currentLineRect = iterator.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
                }

                val word = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)?.trim().orEmpty()
                val wordConf = iterator.confidence(TessBaseAPI.PageIteratorLevel.RIL_WORD)

                if (word.isNotEmpty() && shouldKeepWord(
                        word = word,
                        wordConf = wordConf,
                        lineConf = currentLineConf,
                        lineHasBengali = currentLineHasBengali,
                        isBengaliMode = isBengaliMode
                    )
                ) {
                    currentLineWords.add(word)
                }

                val atEndOfLine = iterator.isAtFinalElement(
                    TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE,
                    TessBaseAPI.PageIteratorLevel.RIL_WORD
                )
                val atEndOfPara = iterator.isAtFinalElement(
                    TessBaseAPI.PageIteratorLevel.RIL_PARA,
                    TessBaseAPI.PageIteratorLevel.RIL_WORD
                )
                if (atEndOfLine) {
                    flushLine(endParagraph = atEndOfPara)
                }
            } while (iterator.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))

            flushLine(endParagraph = false)
            collectedLines
        } catch (_: Exception) {
            emptyList()
        } finally {
            iterator.delete()
        }
    }

    private fun shouldKeepWord(
        word: String,
        wordConf: Float,
        lineConf: Float,
        lineHasBengali: Boolean,
        isBengaliMode: Boolean
    ): Boolean {
        // Drop pure dot/colon/semicolon bursts (e.g. ".:..", ".:;")
        if (PURE_PUNCT_BURST_REGEX.matches(word)) return false

        // Drop isolated stray punctuation marks unless confident (or valid Bengali Dari / hyphen)
        if (SINGLE_STRAY_PUNCT_REGEX.matches(word) && wordConf < 68f) return false

        // Drop garbage timestamp/digit-colon hallucinations on Bengali lines (e.g. "১১:০৫:", "1:১০")
        if (isBengaliMode && DIGIT_COLON_GARBAGE_REGEX.matches(word) && wordConf < 78f) return false

        // Drop low-confidence short English hallucinations embedded inside Bengali lines (e.g. "BIRT", "CHa", "AT", "ER")
        if (isBengaliMode && lineHasBengali && SHORT_LATIN_TOKEN_REGEX.matches(word) && wordConf < 62f) {
            return false
        }

        // Drop very low-confidence illustration/bleed-through line noise
        if (lineConf < 28f && wordConf < 40f) return false

        // Drop ultra-low-confidence isolated tokens
        if (wordConf < 24f && word.length <= 5) return false

        return true
    }
}
