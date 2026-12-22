package com.example.data.ocr

import android.content.Context
import android.graphics.Bitmap
import com.googlecode.tesseract.android.ResultIterator
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

enum class OcrStage {
    PREPARING_PAGE,
    DETECTING_TABLES,
    RECOGNIZING_TEXT,
    REFINING_LINES,
    EXTRACTING_FIGURES,
    FORMATTING_LAYOUT
}

data class OcrProgress(
    val percent: Int,
    val stage: OcrStage
)

class OfflineTesseractOcr(private val context: Context) {
    private val initMutex = Mutex()
    private val activeTessLock = Any()
    private var activeTess: TessBaseAPI? = null
    private val cancelRequested = AtomicBoolean(false)
    private val dataRootDir by lazy { File(context.filesDir, "tesseract") }
    private val tessDataDir by lazy { File(dataRootDir, "tessdata") }

    /**
     * Immediately signals the running Tesseract engine to stop mid-page.
     * Safe to invoke from the main thread while OCR is executing on Dispatchers.Default.
     */
    fun cancelActiveRecognition() {
        cancelRequested.set(true)
        synchronized(activeTessLock) {
            runCatching { activeTess?.stop() }
        }
    }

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
        twoColumnMode: Boolean = false,
        latinRefiner: (suspend (Bitmap) -> List<OcrLineBox>)? = null,
        onProgress: (OcrProgress) -> Unit = {}
    ): String {
        cancelRequested.set(false)
        ensureTrainedDataReady()
        val isBengaliMode = languageCode.contains("ben")
        val lastReported = AtomicInteger(0)

        fun report(percent: Int, stage: OcrStage) {
            val clamped = percent.coerceIn(0, 100)
            val prev = lastReported.get()
            val next = if (clamped >= prev) clamped else prev
            lastReported.set(next)
            onProgress(OcrProgress(next, stage))
        }

        suspend fun checkNotCancelled() {
            currentCoroutineContext().ensureActive()
            if (cancelRequested.get()) {
                throw CancellationException("OCR cancelled by user")
            }
        }

        return withContext(Dispatchers.Default) {
            checkNotCancelled()
            report(6, OcrStage.PREPARING_PAGE)
            val alignedBitmap = BookLayoutFormatter.prepareGeometryAlignedPageForTesseract(
                source = bitmap,
                autoDeskew = autoDeskew
            )
            checkNotCancelled()
            report(14, OcrStage.DETECTING_TABLES)
            val detectedTables = PageFigureExtractor.detectTableGrids(
                alignedBitmap = alignedBitmap,
                ocrMarginOffsetPx = 24
            )
            checkNotCancelled()
            report(19, OcrStage.PREPARING_PAGE)
            // STRICT TEXT-FIRST: never mask figures before OCR runs so zero page text can ever be lost.
            val preparedBitmap = BookLayoutFormatter.prepareThresholdedPageFromAligned(
                alignedBitmap = alignedBitmap,
                contrastStrength = contrastStrength,
                extraMaskFigures = emptyList(),
                ocrMarginOffsetPx = 24
            )
            checkNotCancelled()
            report(24, OcrStage.RECOGNIZING_TEXT)

            val tess = TessBaseAPI { progressValues ->
                if (cancelRequested.get()) {
                    synchronized(activeTessLock) {
                        runCatching { activeTess?.stop() }
                    }
                } else {
                    val rawPct = progressValues.percent.coerceIn(0, 100)
                    val mappedPct = 24 + ((rawPct * 48) / 100)
                    report(mappedPct, OcrStage.RECOGNIZING_TEXT)
                }
            }
            synchronized(activeTessLock) {
                activeTess = tess
            }
            try {
                val initialized = tess.init(dataRootDir.absolutePath, languageCode)
                if (!initialized) {
                    error("Offline OCR engine could not load language data ($languageCode).")
                }
                checkNotCancelled()
                tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
                tess.setVariable("user_defined_dpi", "300")
                tess.setVariable("preserve_interword_spaces", "1")
                tess.setVariable("textord_heavy_nr", "1")
                tess.setVariable("textord_tabfind_find_tables", "0")
                tess.setImage(preparedBitmap)

                // Run monitored native recognition once so ProgressNotifier fires real 0..100% progress.
                // tess.resultIterator immediately afterward reads the cached recognition result.
                val monitoredFallbackText = tess.utF8Text ?: ""
                checkNotCancelled()
                report(73, OcrStage.REFINING_LINES)

                val rawPassResult = extractConfidenceFilteredLinesWithStats(
                    tess = tess,
                    isBengaliMode = isBengaliMode,
                    twoColumnMode = twoColumnMode,
                    pageWidth = preparedBitmap.width
                )
                checkNotCancelled()
                val rawFilteredLines = reReadLowConfidenceLinesWithOtsu(
                    tess = tess,
                    alignedBitmap = alignedBitmap,
                    ocrMarginOffsetPx = 24,
                    lines = rawPassResult.first,
                    lineConfs = rawPassResult.second,
                    isBengaliMode = isBengaliMode,
                    isCancelled = { cancelRequested.get() },
                    onLineProgress = { done, total ->
                        val stepPct = if (total > 0) 74 + ((done * 6) / total) else 80
                        report(stepPct, OcrStage.REFINING_LINES)
                    }
                )
                checkNotCancelled()

                val latinRefinementLines = if (latinRefiner != null && rawFilteredLines.isNotEmpty()) {
                    report(81, OcrStage.REFINING_LINES)
                    runCatching { latinRefiner(preparedBitmap) }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                checkNotCancelled()
                val lineBoxes = if (latinRefinementLines.isNotEmpty()) {
                    mergeDualEngineLatinLines(rawFilteredLines, latinRefinementLines)
                } else {
                    rawFilteredLines
                }

                // Extract ONLY genuine non-text figures/diagrams using OCR-discovered text boxes as protection.
                report(85, OcrStage.EXTRACTING_FIGURES)
                val extractedFigures = PageFigureExtractor.extractAndSaveFigures(
                    context = context,
                    alignedBitmap = alignedBitmap,
                    ocrMarginOffsetPx = 24,
                    knownTextBoxes = lineBoxes
                )
                checkNotCancelled()
                val cleanedTextBoxes = PageFigureExtractor.filterStrayTextInsideFigures(
                    textLines = lineBoxes,
                    figures = extractedFigures
                )

                report(94, OcrStage.FORMATTING_LAYOUT)
                val combinedBoxes = cleanedTextBoxes + extractedFigures.map { it.toOcrLineBox() }
                val finalOutput = if (combinedBoxes.isNotEmpty()) {
                    BookLayoutFormatter.formatStructuredBookLines(
                        lines = combinedBoxes,
                        unwrapParagraphs = unwrapParagraphs,
                        twoColumnMode = twoColumnMode,
                        isBengaliMode = isBengaliMode,
                        detectedTables = detectedTables
                    )
                } else {
                    BookLayoutFormatter.postProcessOfflineText(
                        raw = monitoredFallbackText,
                        isBengaliMode = isBengaliMode
                    )
                }
                checkNotCancelled()
                report(100, OcrStage.FORMATTING_LAYOUT)
                finalOutput
            } finally {
                synchronized(activeTessLock) {
                    activeTess = null
                }
                tess.recycle()
                if (preparedBitmap !== bitmap && !preparedBitmap.isRecycled) {
                    preparedBitmap.recycle()
                }
                if (alignedBitmap !== bitmap && alignedBitmap !== preparedBitmap && !alignedBitmap.isRecycled) {
                    alignedBitmap.recycle()
                }
            }
        }
    }

    private fun extractConfidenceFilteredLinesWithStats(
        tess: TessBaseAPI,
        isBengaliMode: Boolean,
        twoColumnMode: Boolean,
        pageWidth: Int = 0
    ): Pair<List<OcrLineBox>, List<Float>> {
        val iterator: ResultIterator = tess.resultIterator ?: return emptyList<OcrLineBox>() to emptyList()
        return try {
            iterator.begin()
            val rawLines = mutableListOf<RawOcrLine>()
            val currentWords = mutableListOf<RawOcrWord>()
            var currentLineConf = 0f
            var currentLineLeft = 0
            var currentLineTop = 0
            var currentLineRight = 0
            var currentLineBottom = 0
            var hasLineRect = false

            fun flushLine(endParagraph: Boolean) {
                if (currentWords.isNotEmpty() && hasLineRect) {
                    rawLines.add(
                        RawOcrLine(
                            words = currentWords.toList(),
                            lineConf = currentLineConf,
                            left = currentLineLeft,
                            top = currentLineTop,
                            right = currentLineRight,
                            bottom = currentLineBottom,
                            paraBreakAfter = endParagraph
                        )
                    )
                }
                currentWords.clear()
                hasLineRect = false
            }

            do {
                if (iterator.isAtBeginningOf(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)) {
                    currentLineConf = iterator.confidence(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
                    val rect = iterator.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
                    if (rect != null) {
                        currentLineLeft = rect.left
                        currentLineTop = rect.top
                        currentLineRight = rect.right
                        currentLineBottom = rect.bottom
                        hasLineRect = true
                    } else {
                        hasLineRect = false
                    }
                }

                val word = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)?.trim().orEmpty()
                val wordConf = iterator.confidence(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                val wordRect = iterator.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_WORD)

                if (word.isNotEmpty()) {
                    currentWords.add(
                        RawOcrWord(
                            text = word,
                            conf = wordConf,
                            left = wordRect?.left ?: currentLineLeft,
                            top = wordRect?.top ?: currentLineTop,
                            right = wordRect?.right ?: currentLineRight,
                            bottom = wordRect?.bottom ?: currentLineBottom
                        )
                    )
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
            val kept = filterExtractedLinesWithConf(
                rawLines = rawLines,
                isBengaliMode = isBengaliMode,
                twoColumnMode = twoColumnMode,
                pageWidth = pageWidth
            )
            kept.map { it.first } to kept.map { it.second }
        } catch (_: Exception) {
            emptyList<OcrLineBox>() to emptyList()
        } finally {
            iterator.delete()
        }
    }

    /**
     * Re-reads up to 5 low-confidence genuine printed lines using Otsu binarization + gentle unsharp
     * masking on a padded single-line strip. Swaps text ONLY when the alternate pass achieves higher
     * confidence and plausible characters for the active script.
     */
    private fun reReadLowConfidenceLinesWithOtsu(
        tess: TessBaseAPI,
        alignedBitmap: Bitmap,
        ocrMarginOffsetPx: Int,
        lines: List<OcrLineBox>,
        lineConfs: List<Float>,
        isBengaliMode: Boolean,
        isCancelled: () -> Boolean = { false },
        onLineProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): List<OcrLineBox> {
        if (lines.isEmpty() || lineConfs.size != lines.size || alignedBitmap.isRecycled) return lines
        val retryCandidates = lines.indices
            .filter { idx ->
                val conf = lineConfs[idx]
                val b = lines[idx]
                conf in 18f..67f &&
                    b.width >= 60 &&
                    b.height >= 14 &&
                    b.text.trim().length >= 3
            }
            .sortedBy { lineConfs[it] }
            .take(5)
        if (retryCandidates.isEmpty()) return lines

        val updated = lines.toMutableList()
        val prevPsm = tess.pageSegMode
        try {
            tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_SINGLE_LINE
            for ((step, idx) in retryCandidates.withIndex()) {
                if (isCancelled()) break
                val box = lines[idx]
                val pad = maxOf(8, (box.height * 0.25f).toInt())
                val srcL = (box.left - ocrMarginOffsetPx - pad).coerceIn(0, alignedBitmap.width - 1)
                val srcT = (box.top - ocrMarginOffsetPx - pad).coerceIn(0, alignedBitmap.height - 1)
                val srcR = (box.right - ocrMarginOffsetPx + pad).coerceIn(srcL + 1, alignedBitmap.width)
                val srcB = (box.bottom - ocrMarginOffsetPx + pad).coerceIn(srcT + 1, alignedBitmap.height)
                val cropW = srcR - srcL
                val cropH = srcB - srcT
                if (cropW < 24 || cropH < 12) continue

                val strip = Bitmap.createBitmap(alignedBitmap, srcL, srcT, cropW, cropH)
                var otsuStrip: Bitmap? = null
                try {
                    otsuStrip = VisualQualityAnalyzer.binarizeOtsuBitmap(strip)
                    tess.setImage(otsuStrip)
                    val retryText = tess.utF8Text?.trim().orEmpty().replace('\n', ' ').replace(Regex("\\s+"), " ")
                    val retryConf = tess.meanConfidence().toFloat()
                    val origConf = lineConfs[idx]
                    val validScript = if (isBengaliMode) {
                        countBengaliChars(retryText) > 0 || countLatinChars(retryText) >= 3
                    } else {
                        countLatinChars(retryText) >= 3
                    }
                    val saneLength = retryText.length >= (box.text.length * 0.78f).toInt().coerceAtLeast(3) &&
                        retryText.length <= (box.text.length * 1.35f).toInt().coerceAtLeast(box.text.length + 4)

                    val origBnWords = box.text.split(' ').count { countBengaliChars(it) >= 2 }
                    val retryBnWords = retryText.split(' ').count { countBengaliChars(it) >= 2 }
                    val retryIntroducesGarbage = isBengaliMode && retryText.split(' ').any { tok ->
                        isMixedAlnumGarbageToken(tok) || isDigitIconBurstToken(tok)
                    }
                    if (retryText.isNotEmpty() &&
                        validScript &&
                        saneLength &&
                        retryConf > origConf + 8f &&
                        retryBnWords >= origBnWords &&
                        !retryIntroducesGarbage
                    ) {
                        updated[idx] = box.copy(text = retryText)
                    }
                } catch (_: Exception) {
                    // Keep original reading on any unexpected strip OCR issue
                } finally {
                    if (otsuStrip != null && otsuStrip !== strip && !otsuStrip.isRecycled) {
                        otsuStrip.recycle()
                    }
                    if (!strip.isRecycled) {
                        strip.recycle()
                    }
                }
                onLineProgress(step + 1, retryCandidates.size)
            }
        } finally {
            tess.pageSegMode = prevPsm
        }
        return updated
    }

    internal data class RawOcrWord(
        val text: String,
        val conf: Float,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    )

    internal data class RawOcrLine(
        val words: List<RawOcrWord>,
        val lineConf: Float,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val paraBreakAfter: Boolean = false
    )

    companion object {
        private const val MODEL_VERSION_MARKER = ".tessdata_best_v1"

        /**
         * Maps single-page real progress (0..100) into overall batch progress (0..100).
         */
        fun computeBatchPercent(pageIndexZeroBased: Int, totalPages: Int, pagePercent: Int): Int {
            val safeTotal = totalPages.coerceAtLeast(1)
            val safeIndex = pageIndexZeroBased.coerceIn(0, safeTotal - 1)
            val safePage = pagePercent.coerceIn(0, 100)
            return (((safeIndex * 100) + safePage) / safeTotal).coerceIn(0, 100)
        }

        private val PURE_PUNCT_BURST_REGEX = Regex("^[.,:;\"'`‘’“”~|\\-_=+—–•·*\\\\/<>©®¢™°]{2,}$")
        private val SINGLE_STRAY_PUNCT_REGEX = Regex("^[.,:;\"'`‘’“”~|•·*\\\\/]$")
        private val DIGIT_COLON_GARBAGE_REGEX = Regex("^[0-9\u09E6-\u09EF]+:[0-9\u09E6-\u09EF:.,-]*$")
        private val STANDALONE_HALANT_WORD_REGEX = Regex("^[\u0995-\u09B9\u09DC-\u09DF]\u09CD$")
        private val ISOLATED_NUMERAL_WITH_DOT_REGEX = Regex("^[0-9\u09E6-\u09EF]{1,3}[.,]?$")
        private val PURE_PAGE_NUMBER_REGEX = Regex("^[\\[(]?[0-9\u09E6-\u09EF]{1,4}[\\])]?$")

        private val CORRUPT_SYMBOLS = setOf('©', '®', '™', '¢', '¤', '§', '¶', '†', '‡')
        private val ALLOWED_STANDALONE_PUNCT = setOf(
            "|", "\u0964", ",", ".", "?", "!", ":", ";", "-", "–", "—",
            "(", ")", "\"", "'", "‘", "’", "“", "”", "%", "/"
        )

        private val KNOWN_SCIENCE_TOKENS = setOf(
            "pH", "DNA", "RNA", "ATP", "AIDS", "CO2", "H2O", "NaCl", "HCl", "H2SO4",
            "O2", "N2", "H2", "cm", "mm", "km", "kg", "mg", "gm", "ml", "mL", "L",
            "Hz", "kHz", "MHz", "kV", "mV", "kW", "MW", "V", "mA", "A", "C", "F", "K",
            "LED", "CPU", "RAM", "ROM", "USB", "URL", "PDF", "AI", "TV", "FM", "AM"
        )

        private val SAFE_EDGE_SHORT_BN_WORDS = setOf(
            "না", "ও", "এ", "বা", "তা", "যা", "সে", "যে", "কে", "কী", "কি",
            "মা", "পা", "গা", "হয়", "হয়", "নয়", "নয়", "রয়", "রয়", "সব",
            "আর", "এর", "এই", "ওই", "ঐ", "কম", "খুব", "এক", "দুই", "দশ", "মন",
            "দিন", "রাত", "জল", "বন", "ফল", "ফুল", "কাজ", "নাম", "তাপ"
        )

        private data class CandidateLine(
            val lineBox: OcrLineBox,
            val lineConf: Float,
            val bengaliWordCount: Int,
            val bengaliCharCount: Int,
            val latinCharCount: Int,
            val tokenCount: Int,
            val hasShortOrSymbolLatinNoise: Boolean
        )

        private fun countBengaliChars(s: String): Int = s.count { it in '\u0980'..'\u09FF' }

        private fun countLatinChars(s: String): Int = s.count { it in 'A'..'Z' || it in 'a'..'z' }

        private fun isLatinToken(s: String): Boolean = countLatinChars(s) > 0 && countBengaliChars(s) == 0

        private val CHEMICAL_FORMULA_ALLOW_REGEX = Regex("^(?:[A-Z][a-z]?[0-9]?){1,5}$")
        private val NUMERIC_UNIT_ALLOW_REGEX = Regex(
            "^[0-9]+(?:st|nd|rd|th|cm|mm|km|kg|mg|gm|ml|Hz|kHz|MHz|kV|mV|kW|MW|px|dp|sp|KB|MB|GB|TB|D|G)$",
            RegexOption.IGNORE_CASE
        )
        private val REPEATED_IDENTICAL_DIGIT_BURST_REGEX = Regex("([1-9\u09E7-\u09EF])\\1{3,}")
        private val LONG_UNFORMATTED_ASCII_DIGITS_REGEX = Regex("^[0-9]{5,}$")
        private val LONG_UNFORMATTED_BN_DIGITS_REGEX = Regex("^[\u09E6-\u09EF]{5,}$")

        /**
         * Detects hallucinated mixed letter+digit+letter garbage (e.g. "Lpazan2et") from diagram/map icons
         * while sparing genuine chemical formulas (H2O, CO2, C6H12O6), ordinals (16th), and units (5km).
         */
        internal fun isMixedAlnumGarbageToken(raw: String): Boolean {
            val core = raw.trim { !it.isLetterOrDigit() }
            if (core.length < 4) return false
            if (core in KNOWN_SCIENCE_TOKENS) return false
            if (raw.contains('@') || raw.contains("http", ignoreCase = true) || raw.contains("www.", ignoreCase = true)) {
                return false
            }
            val hasLetter = core.any { it in 'A'..'Z' || it in 'a'..'z' }
            val hasDigit = core.any { it in '0'..'9' }
            if (!hasLetter || !hasDigit) return false
            if (CHEMICAL_FORMULA_ALLOW_REGEX.matches(core) || NUMERIC_UNIT_ALLOW_REGEX.matches(core)) return false
            val hasLetterDigitLetter = Regex("[A-Za-z]+[0-9]+[A-Za-z]+").containsMatchIn(core)
            val hasDigitLetterDigit = Regex("[0-9]+[A-Za-z]+[0-9]+").containsMatchIn(core)
            return hasLetterDigitLetter || hasDigitLetterDigit || core.length >= 6
        }

        private val BD_MOBILE_ASCII_REGEX = Regex("^01[3-9][0-9]{8}$")
        private val BD_MOBILE_BN_REGEX = Regex("^০১[৩-৯][০-৯]{8}$")

        /**
         * Detects map/icon dot-cluster digit hallucinations (e.g. "788888", "22907017100", "৪০৮৮২.")
         * while sparing comma-formatted book numbers (৯৫,৯৬,৯৬০), decimals (০.৪৪), 4-digit years (১৯৭১, 2024),
         * and valid Bangladesh mobile numbers (01712345678 / ০১৭১২৩৪৫৬৭৮).
         */
        internal fun isDigitIconBurstToken(raw: String): Boolean {
            val trimmed = raw.trim()
            if (trimmed.contains(',') || trimmed.contains('/') || trimmed.contains('-')) return false
            val core = trimmed.trimEnd('.', ',', ';', ':', '।')
            if (core.length < 4) return false
            if (core.contains('.')) return false
            if (BD_MOBILE_ASCII_REGEX.matches(core) || BD_MOBILE_BN_REGEX.matches(core)) return false
            if (REPEATED_IDENTICAL_DIGIT_BURST_REGEX.containsMatchIn(core)) return true
            if (LONG_UNFORMATTED_ASCII_DIGITS_REGEX.matches(core)) return true
            if (LONG_UNFORMATTED_BN_DIGITS_REGEX.matches(core)) return true
            return false
        }

        /**
         * Stricter post-processing check used when word confidence is unavailable:
         * only strips unmistakable icon/dot hallucinations (4+ identical repeated digits,
         * 8+ non-phone unformatted digits, or 5+ digits with a stray trailing ASCII period),
         * so real printed 5-7 digit textbook/roll/amount numbers are never accidentally deleted.
         */
        internal fun isUnambiguousDigitBurstWithoutConf(raw: String): Boolean {
            val trimmed = raw.trim()
            if (trimmed.contains(',') || trimmed.contains('/') || trimmed.contains('-')) return false
            val hasTrailingAsciiDot = trimmed.endsWith('.')
            val core = trimmed.trimEnd('.', ',', ';', ':', '।')
            if (core.length < 5) return false
            if (core.contains('.')) return false
            if (BD_MOBILE_ASCII_REGEX.matches(core) || BD_MOBILE_BN_REGEX.matches(core)) return false
            if (REPEATED_IDENTICAL_DIGIT_BURST_REGEX.containsMatchIn(core)) return true
            val allAsciiDigits = core.all { it in '0'..'9' }
            val allBnDigits = core.all { it in '\u09E6'..'\u09EF' }
            if ((allAsciiDigits || allBnDigits) && core.length >= 8) return true
            if ((allAsciiDigits || allBnDigits) && hasTrailingAsciiDot && core.length >= 5) return true
            return false
        }

        internal fun mergeDualEngineLatinLines(
            tessLines: List<OcrLineBox>,
            latinLines: List<OcrLineBox>
        ): List<OcrLineBox> {
            if (tessLines.isEmpty() || latinLines.isEmpty()) return tessLines
            val leadMarkerRegex = Regex("^(\\([a-j]\\)|[a-j][.)])\\s+(.*)$")
            return tessLines.map { tLine ->
                val tText = tLine.text.trim()
                if (countBengaliChars(tText) > 0 || countLatinChars(tText) < 4) {
                    return@map tLine
                }

                // Match ML Kit Latin line with high vertical overlap and overlapping X span
                val overlapping = latinLines.filter { lLine ->
                    val lText = lLine.text.trim()
                    if (lText.isEmpty() || countBengaliChars(lText) > 0 || countLatinChars(lText) < 3) {
                        return@filter false
                    }
                    val vInter = (minOf(tLine.bottom, lLine.bottom) - maxOf(tLine.top, lLine.top)).coerceAtLeast(0)
                    val vMinH = minOf(tLine.height, lLine.height).coerceAtLeast(1)
                    val hInter = (minOf(tLine.right, lLine.right) - maxOf(tLine.left, lLine.left)).coerceAtLeast(0)
                    val hMinW = minOf(tLine.width, lLine.width).coerceAtLeast(1)
                    (vInter.toFloat() / vMinH.toFloat()) >= 0.55f &&
                        (hInter.toFloat() / hMinW.toFloat()) >= 0.55f
                }
                if (overlapping.size != 1) return@map tLine

                val match = overlapping[0]
                val widthRatio = match.width.toFloat() / tLine.width.coerceAtLeast(1).toFloat()
                if (widthRatio !in 0.65f..1.45f) return@map tLine

                var refinedText = match.text.trim()
                val tMarkerMatch = leadMarkerRegex.matchEntire(tText)
                if (tMarkerMatch != null && !leadMarkerRegex.matches(refinedText)) {
                    refinedText = "${tMarkerMatch.groupValues[1]} $refinedText"
                }
                tLine.copy(text = refinedText)
            }
        }

        internal fun filterExtractedLines(
            rawLines: List<RawOcrLine>,
            isBengaliMode: Boolean,
            twoColumnMode: Boolean,
            pageWidth: Int = 0
        ): List<OcrLineBox> = filterExtractedLinesWithConf(
            rawLines = rawLines,
            isBengaliMode = isBengaliMode,
            twoColumnMode = twoColumnMode,
            pageWidth = pageWidth
        ).map { it.first }

        internal fun filterExtractedLinesWithConf(
            rawLines: List<RawOcrLine>,
            isBengaliMode: Boolean,
            twoColumnMode: Boolean,
            pageWidth: Int = 0
        ): List<Pair<OcrLineBox, Float>> {
            if (rawLines.isEmpty()) return emptyList()

            val candidates = mutableListOf<CandidateLine>()

            for (raw in rawLines) {
                if (raw.words.isEmpty()) continue

                // 1. Trim left-edge and right-edge diagram/margin noise tails separated by a wide gap or gibberish cluster
                val lineWords = trimNoisyEdgesIfDetected(raw, isBengaliMode, twoColumnMode)
                if (lineWords.isEmpty()) continue

                val totalBnChars = lineWords.sumOf { countBengaliChars(it.text) }
                val totalEnChars = lineWords.sumOf { countLatinChars(it.text) }
                val bnWords = lineWords.count { countBengaliChars(it.text) >= 2 && it.conf >= 45f }
                val lineHasBengali = totalBnChars >= 2
                val lineIsBengaliDominant = isBengaliMode && (bnWords >= 2 || (bnWords >= 1 && totalBnChars > totalEnChars))

                // 2. Per-word script, symbol & confidence filtering
                val keep = BooleanArray(lineWords.size) { true }
                for (i in lineWords.indices) {
                    val w = lineWords[i]
                    val t = w.text
                    val hasLetterOrDigit = t.any { it.isLetterOrDigit() }

                    if (PURE_PUNCT_BURST_REGEX.matches(t)) {
                        keep[i] = false
                        continue
                    }
                    if (t.any { it in CORRUPT_SYMBOLS } && w.conf < 92f) {
                        keep[i] = false
                        continue
                    }
                    if (!hasLetterOrDigit && t !in ALLOWED_STANDALONE_PUNCT) {
                        keep[i] = false
                        continue
                    }
                    if (SINGLE_STRAY_PUNCT_REGEX.matches(t) && w.conf < 68f) {
                        keep[i] = false
                        continue
                    }
                    if (isBengaliMode && DIGIT_COLON_GARBAGE_REGEX.matches(t) && w.conf < 80f) {
                        keep[i] = false
                        continue
                    }
                    if (STANDALONE_HALANT_WORD_REGEX.matches(t)) {
                        keep[i] = false
                        continue
                    }
                    if (raw.lineConf < 32f && w.conf < 48f) {
                        keep[i] = false
                        continue
                    }
                    if (w.conf < 28f && t.length <= 5) {
                        keep[i] = false
                        continue
                    }

                    // 3. Guard Bengali-context lines against Tesseract ben+eng Latin & map-icon digit hallucinations
                    if (isBengaliMode && lineHasBengali && isDigitIconBurstToken(t)) {
                        val isRepeatedDotBurst = REPEATED_IDENTICAL_DIGIT_BURST_REGEX.containsMatchIn(t)
                        val minConf = if (isRepeatedDotBurst) 90f else 80f
                        if (w.conf < minConf) {
                            keep[i] = false
                            continue
                        }
                    }
                    if (isBengaliMode && lineHasBengali && isLatinToken(t)) {
                        val core = t.trim { !it.isLetterOrDigit() }
                        val hasDigit = t.any { it.isDigit() }
                        val isKnownUnit = core in KNOWN_SCIENCE_TOKENS
                        if (isKnownUnit) {
                            val minUnitConf = if (core.length == 1) 82f else 72f
                            if (w.conf < minUnitConf) {
                                keep[i] = false
                            }
                            continue
                        }
                        if (isMixedAlnumGarbageToken(t) && w.conf < 94f) {
                            keep[i] = false
                            continue
                        }

                        val isShortEnglishConnector = core in setOf("a", "an", "in", "of", "on", "to", "is", "or", "by", "at", "as", "it")
                        val looksLikePlausibleWord: (String) -> Boolean = { candidate ->
                            val clean = candidate.trim { !it.isLetter() }
                            val hasVowel = clean.any { ch -> ch.lowercaseChar() in "aeiouy" }
                            val isMixedLower = clean.any { it.isLowerCase() }
                            clean.length >= 4 && hasVowel && isMixedLower
                        }
                        val hasStrongEnglishNeighbor = (core.length >= 3 || isShortEnglishConnector) &&
                            (core.length >= 4 || isShortEnglishConnector) &&
                            listOf(i - 1, i + 1).any { nIdx ->
                                val neighbor = lineWords.getOrNull(nIdx) ?: return@any false
                                isLatinToken(neighbor.text) &&
                                    looksLikePlausibleWord(neighbor.text) &&
                                    neighbor.conf >= 88f &&
                                    ((w.conf + neighbor.conf) / 2f) >= 85f
                            }

                        if (!hasDigit && !hasStrongEnglishNeighbor) {
                            val isAllCaps = core.length >= 2 && core.all { !it.isLetter() || it.isUpperCase() }
                            val lacksVowel = core.length >= 2 && !core.any { it.lowercaseChar() in "aeiouy" }
                            val minConf = when {
                                isAllCaps -> 95f
                                lacksVowel -> 94f
                                core.length <= 3 -> 93f
                                core.length >= 5 && looksLikePlausibleWord(core) -> 82f
                                else -> 89f
                            }
                            if (w.conf < minConf) {
                                keep[i] = false
                            }
                        }
                    }
                }

                // 4. Trim noisy edge-stranded fragments (e.g. "১." after dropped "= ore Ty", or "ড্"/"ধং"/"টা"/"ই")
                if (lineIsBengaliDominant) {
                    val firstKept = keep.indexOfFirst { it }
                    val lastKept = keep.indexOfLast { it }
                    if (firstKept >= 0 && lastKept >= firstKept) {
                        val edges = if (firstKept == lastKept) listOf(firstKept) else listOf(firstKept, lastKept)
                        for (edgeIdx in edges) {
                            val w = lineWords[edgeIdx]
                            val core = w.text.trimEnd('.', ',', ';', ':')
                            val neighborDropped = (edgeIdx == firstKept && edgeIdx > 0) ||
                                (edgeIdx == lastKept && edgeIdx < lineWords.lastIndex) ||
                                (edgeIdx > 0 && !keep[edgeIdx - 1]) ||
                                (edgeIdx < lineWords.lastIndex && !keep[edgeIdx + 1])

                            val isSubQuestionLabel = core in setOf("ক", "খ", "গ", "ঘ", "ঙ", "চ") &&
                                (w.text.endsWith('.') || w.text.endsWith(')'))
                            val isShortBnEdge = !isSubQuestionLabel &&
                                core.length <= 2 &&
                                core.isNotEmpty() &&
                                core.all { it in '\u0980'..'\u09FF' } &&
                                core !in SAFE_EDGE_SHORT_BN_WORDS
                            val isEdgeNumeral = ISOLATED_NUMERAL_WITH_DOT_REGEX.matches(w.text)

                            if (neighborDropped && (isEdgeNumeral || isShortBnEdge) && w.conf < 72f) {
                                keep[edgeIdx] = false
                            } else if ((edgeIdx == 0 || edgeIdx == lineWords.lastIndex) && isShortBnEdge && w.conf < 52f) {
                                keep[edgeIdx] = false
                            }
                        }
                    }
                }

                val keptWords = lineWords.filterIndexed { index, _ -> keep[index] }
                if (keptWords.isEmpty()) continue

                val joined = keptWords.joinToString(" ") { it.text }.trim()
                val keptBnChars = countBengaliChars(joined)
                val keptEnChars = countLatinChars(joined)
                val keptBnWords = keptWords.count { countBengaliChars(it.text) >= 2 && it.conf >= 45f }
                val hasShortOrSymbolLatinNoise = keptWords.any { w ->
                    w.text.any { it in CORRUPT_SYMBOLS || it == '=' || it == '<' || it == '>' || it == '°' } ||
                        (isLatinToken(w.text) && w.text.trim { !it.isLetterOrDigit() }.length <= 3 && w.conf < 90f)
                }

                // Compute tight bounding box strictly from KEPT words so trimmed map/diagram tails
                // never stretch the prose line box across an adjacent figure box.
                val tightLeft = keptWords.minOf { it.left }
                val tightTop = keptWords.minOf { it.top }
                val tightRight = keptWords.maxOf { it.right }
                val tightBottom = keptWords.maxOf { it.bottom }

                candidates.add(
                    CandidateLine(
                        lineBox = OcrLineBox(
                            text = joined,
                            left = tightLeft,
                            top = tightTop,
                            right = tightRight,
                            bottom = tightBottom,
                            paraBreakAfter = raw.paraBreakAfter
                        ),
                        lineConf = raw.lineConf,
                        bengaliWordCount = keptBnWords,
                        bengaliCharCount = keptBnChars,
                        latinCharCount = keptEnChars,
                        tokenCount = keptWords.size,
                        hasShortOrSymbolLatinNoise = hasShortOrSymbolLatinNoise
                    )
                )
            }

            if (candidates.isEmpty()) return emptyList()

            // 5. Page-level diagram/margin ghost-line suppression
            val pageBnLines = candidates.count { it.bengaliWordCount >= 2 }
            val pageBnChars = candidates.sumOf { it.bengaliCharCount }
            val pageEnChars = candidates.sumOf { it.latinCharCount }
            val isDominantlyBengaliPage = isBengaliMode && pageBnLines >= 2 && pageBnChars > pageEnChars

            return candidates.mapNotNull { c ->
                val text = c.lineBox.text.trim()
                val endsWithStop = text.endsWith('\u0964') || text.endsWith('?') || text.endsWith('!') || text.endsWith('.')
                val isValidListOrHeaderMarker = text.matches(
                    Regex("^(?:\\([a-zA-Z0-9\u09E6-\u09EF]+\\)|[কখগঘঙচa-dA-D][.)]|[0-9\u09E6-\u09EF]{1,3}[.)]|(?:Unit|Part|Yes|No|Note|Ans)[.:]?)$", RegexOption.IGNORE_CASE)
                )

                // Strip extreme cropped margin bleed from adjacent pages on single-column scans
                if (pageWidth > 0 && !twoColumnMode && c.tokenCount <= 2 && text.length <= 5 && !isValidListOrHeaderMarker) {
                    val isLeftEdgeBleed = c.lineBox.left < pageWidth * 0.032f && c.lineBox.right < pageWidth * 0.068f
                    val isRightEdgeBleed = c.lineBox.left > pageWidth * 0.932f && c.lineBox.right > pageWidth * 0.968f
                    if (isLeftEdgeBleed || isRightEdgeBleed) {
                        return@mapNotNull null
                    }
                }

                // Page-wide orphan artwork/margin noise guard (conservative so real short headings survive)
                if (c.tokenCount <= 2 &&
                    text.length <= 6 &&
                    c.lineConf < 55f &&
                    !endsWithStop &&
                    !isValidListOrHeaderMarker &&
                    !PURE_PAGE_NUMBER_REGEX.matches(text)
                ) {
                    return@mapNotNull null
                }

                // Standalone single-char or symbol+fragment lines like "£", "J", "#", "$ \"
                if (c.tokenCount <= 2 &&
                    text.count { it.isLetter() } <= 1 &&
                    !PURE_PAGE_NUMBER_REGEX.matches(text) &&
                    !isValidListOrHeaderMarker &&
                    text !in setOf("a", "I")
                ) {
                    return@mapNotNull null
                }

                if (isDominantlyBengaliPage) {
                    // Isolated small zero-Bengali diagram label/symbol line (e.g. "KE", "TR", "2° ¢ =")
                    if (c.bengaliCharCount == 0 &&
                        c.tokenCount <= 3 &&
                        (c.lineConf < 91f || c.hasShortOrSymbolLatinNoise)
                    ) {
                        return@mapNotNull null
                    }
                }
                c.lineBox to c.lineConf
            }
        }

        private fun isNoisyFragmentCluster(words: List<RawOcrWord>): Boolean {
            if (words.isEmpty()) return false
            val avgConf = words.map { it.conf }.average().toFloat()
            val latinGibberishCount = words.count { w ->
                val core = w.text.trim { !it.isLetterOrDigit() }
                isLatinToken(w.text) &&
                    core !in KNOWN_SCIENCE_TOKENS &&
                    (core.length <= 3 || w.conf < 86f || !core.any { it.lowercaseChar() in "aeiouy" })
            }
            val iconBurstCount = words.count { w ->
                isMixedAlnumGarbageToken(w.text) || isDigitIconBurstToken(w.text)
            }
            val allShortLowConf = words.all { it.text.length <= 2 && it.conf < 65f }
            return avgConf < 64f ||
                latinGibberishCount >= 2 ||
                iconBurstCount >= 1 ||
                allShortLowConf ||
                words.any { w ->
                    w.text.any { it in CORRUPT_SYMBOLS || it == '=' || it == '<' || it == '>' || it == '|' || it == '_' || it == '$' || it == '\\' }
                }
        }

        private fun trimNoisyEdgesIfDetected(
            raw: RawOcrLine,
            isBengaliMode: Boolean,
            twoColumnMode: Boolean
        ): List<RawOcrWord> {
            var words = raw.words
            if (!isBengaliMode || twoColumnMode || words.size < 3) return words

            val lineH = (raw.bottom - raw.top).coerceAtLeast(16)
            val lineW = (raw.right - raw.left).coerceAtLeast(lineH)
            val minJumpGap = maxOf(lineH * 3.0f, lineW * 0.14f)

            // 1. Trim right-hand diagram/margin tail after wide horizontal jump
            for (i in 1 until words.size) {
                val gap = (words[i].left - words[i - 1].right).toFloat()
                if (gap > minJumpGap) {
                    val leftPart = words.subList(0, i)
                    val rightTail = words.subList(i, words.size)
                    val leftBnChars = leftPart.sumOf { countBengaliChars(it.text) }
                    if (leftBnChars >= 6 && rightTail.size <= 5 && isNoisyFragmentCluster(rightTail)) {
                        words = leftPart
                        break
                    }
                }
            }

            // 2. Trim left-hand diagram/margin gibberish prefix before genuine Bengali prose
            if (words.size >= 4) {
                for (i in 1 until minOf(words.size - 1, 8)) {
                    val leftPrefix = words.subList(0, i)
                    val rightBody = words.subList(i, words.size)
                    val rightBnChars = rightBody.sumOf { countBengaliChars(it.text) }
                    val leftBnChars = leftPrefix.sumOf { countBengaliChars(it.text) }
                    val hasJump = (words[i].left - words[i - 1].right).toFloat() > minJumpGap
                    val firstBodyIsBn = countBengaliChars(rightBody.first().text) >= 2
                    val looksLikeNoisyLatinRunPrefix = leftBnChars <= 4 &&
                        leftPrefix.count { isLatinToken(it.text) } >= 2 &&
                        isNoisyFragmentCluster(leftPrefix)

                    if (firstBodyIsBn && rightBnChars >= 8 && ((hasJump && leftBnChars <= 4 && isNoisyFragmentCluster(leftPrefix)) || looksLikeNoisyLatinRunPrefix)) {
                        words = rightBody
                        break
                    }
                }
            }

            return words
        }
    }
}
