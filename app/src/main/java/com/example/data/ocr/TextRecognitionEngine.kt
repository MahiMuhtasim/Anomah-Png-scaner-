package com.example.data.ocr

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.data.local.OcrMode
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface OcrStreamEvent {
    data object Loading : OcrStreamEvent
    data class Streaming(val partialText: String) : OcrStreamEvent
    data class Success(val fullText: String) : OcrStreamEvent
}

class TextRecognitionEngine(private val context: Context) {
    companion object {
        private const val TAG = "TextRecognitionEngine"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded",
        )
    }

    private val tesseractOcr by lazy { OfflineTesseractOcr(context.applicationContext) }

    private val offlineLatinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private fun createTextToolModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryToolModel by lazy {
        createTextToolModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackToolModel by lazy {
        createTextToolModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    fun cancelOfflineRecognition() {
        tesseractOcr.cancelActiveRecognition()
    }

    suspend fun recognizeOffline(
        bitmap: Bitmap,
        mode: OcrMode,
        contrastStrength: Float = 0.5f,
        autoDeskew: Boolean = true,
        unwrapParagraphs: Boolean = true,
        twoColumnMode: Boolean = false,
        onProgress: (OcrProgress) -> Unit = {}
    ): String {
        return when (mode) {
            OcrMode.OFFLINE_ENGLISH -> recognizeEnglishFormatted(
                bitmap = bitmap,
                autoDeskew = autoDeskew,
                unwrapParagraphs = unwrapParagraphs,
                twoColumnMode = twoColumnMode,
                onProgress = onProgress
            )
            OcrMode.OFFLINE_BENGALI -> tesseractOcr.recognize(
                bitmap = bitmap,
                languageCode = "ben",
                contrastStrength = contrastStrength,
                autoDeskew = autoDeskew,
                unwrapParagraphs = unwrapParagraphs,
                twoColumnMode = twoColumnMode,
                onProgress = onProgress
            )
            OcrMode.OFFLINE_BENGALI_MIXED -> tesseractOcr.recognize(
                bitmap = bitmap,
                languageCode = "ben+eng",
                contrastStrength = contrastStrength,
                autoDeskew = autoDeskew,
                unwrapParagraphs = unwrapParagraphs,
                twoColumnMode = twoColumnMode,
                latinRefiner = { preparedBmp -> extractMlKitLatinLines(preparedBmp) },
                onProgress = onProgress
            )
        }
    }

    private suspend fun extractMlKitLatinLines(bitmap: Bitmap): List<OcrLineBox> {
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        return suspendCancellableCoroutine { continuation ->
            offlineLatinRecognizer.process(inputImage)
                .addOnSuccessListener { visionText ->
                    val boxes = visionText.textBlocks.flatMap { block ->
                        val blockLines = block.lines.filter { it.text.isNotBlank() }
                        blockLines.mapIndexedNotNull { idx, line ->
                            val rect = line.boundingBox ?: return@mapIndexedNotNull null
                            OcrLineBox(
                                text = line.text.trim(),
                                left = rect.left,
                                top = rect.top,
                                right = rect.right,
                                bottom = rect.bottom,
                                paraBreakAfter = idx == blockLines.lastIndex
                            )
                        }
                    }
                    if (continuation.isActive) {
                        continuation.resume(boxes)
                    }
                }
                .addOnFailureListener {
                    if (continuation.isActive) {
                        continuation.resume(emptyList())
                    }
                }
        }
    }

    private suspend fun processMlKitVisionText(bitmap: Bitmap): com.google.mlkit.vision.text.Text {
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        return suspendCancellableCoroutine { continuation ->
            offlineLatinRecognizer.process(inputImage)
                .addOnSuccessListener { visionText ->
                    if (continuation.isActive) {
                        continuation.resume(visionText)
                    }
                }
                .addOnFailureListener { exception ->
                    if (continuation.isActive) {
                        continuation.resumeWithException(exception)
                    }
                }
        }
    }

    private suspend fun recognizeEnglishFormatted(
        bitmap: Bitmap,
        autoDeskew: Boolean,
        unwrapParagraphs: Boolean,
        twoColumnMode: Boolean,
        onProgress: (OcrProgress) -> Unit = {}
    ): String {
        currentCoroutineContext().ensureActive()
        onProgress(OcrProgress(8, OcrStage.PREPARING_PAGE))
        val deskewed = if (autoDeskew) BookLayoutFormatter.deskewBookPage(bitmap) else bitmap
        val spineLeveled = if (autoDeskew) {
            PageImagePreprocessor.dewarpBookSpineCurves(deskewed).also {
                if (it !== deskewed && deskewed !== bitmap && !deskewed.isRecycled) {
                    deskewed.recycle()
                }
            }
        } else {
            deskewed
        }
        currentCoroutineContext().ensureActive()
        onProgress(OcrProgress(16, OcrStage.DETECTING_TABLES))
        val detectedTables = PageFigureExtractor.detectTableGrids(
            alignedBitmap = spineLeveled,
            ocrMarginOffsetPx = 0
        )

        return try {
            currentCoroutineContext().ensureActive()
            onProgress(OcrProgress(25, OcrStage.RECOGNIZING_TEXT))
            // STRICT TEXT-FIRST: read 100% of the unmasked page before looking for figures.
            val visionText = processMlKitVisionText(spineLeveled)
            currentCoroutineContext().ensureActive()
            onProgress(OcrProgress(72, OcrStage.REFINING_LINES))
            val rawEnglishLines = visionText.textBlocks.flatMap { block ->
                val blockLines = block.lines.filter { it.text.isNotBlank() }
                blockLines.mapIndexedNotNull { idx, line ->
                    val rect = line.boundingBox ?: return@mapIndexedNotNull null
                    OcrLineBox(
                        text = line.text.trim(),
                        left = rect.left,
                        top = rect.top,
                        right = rect.right,
                        bottom = rect.bottom,
                        paraBreakAfter = idx == blockLines.lastIndex
                    )
                }
            }

            currentCoroutineContext().ensureActive()
            onProgress(OcrProgress(82, OcrStage.EXTRACTING_FIGURES))
            val extractedFigures = PageFigureExtractor.extractAndSaveFigures(
                context = context,
                alignedBitmap = spineLeveled,
                ocrMarginOffsetPx = 0,
                knownTextBoxes = rawEnglishLines
            )
            currentCoroutineContext().ensureActive()
            onProgress(OcrProgress(93, OcrStage.FORMATTING_LAYOUT))
            val cleanedEnglishLines = PageFigureExtractor.filterStrayTextInsideFigures(
                textLines = rawEnglishLines,
                figures = extractedFigures
            )
            val combinedLines = cleanedEnglishLines + extractedFigures.map { it.toOcrLineBox() }
            val result = if (combinedLines.isEmpty()) {
                ""
            } else {
                BookLayoutFormatter.formatStructuredBookLines(
                    lines = combinedLines,
                    unwrapParagraphs = unwrapParagraphs,
                    twoColumnMode = twoColumnMode,
                    isBengaliMode = false,
                    detectedTables = detectedTables
                )
            }
            onProgress(OcrProgress(100, OcrStage.FORMATTING_LAYOUT))
            result
        } finally {
            if (spineLeveled !== bitmap && !spineLeveled.isRecycled) {
                spineLeveled.recycle()
            }
            if (deskewed !== bitmap && deskewed !== spineLeveled && !deskewed.isRecycled) {
                deskewed.recycle()
            }
        }
    }

    private fun ensureFirebaseAvailable(replyInBengali: Boolean) {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        if (FirebaseApp.getApps(context).isEmpty()) {
            throw IllegalStateException(
                if (replyInBengali) {
                    "অনলাইন এআই ফিচারের জন্য Firebase কনফিগারেশন প্রয়োজন। তবে অফলাইন স্ক্যানিং ও কপি-পেস্ট সম্পূর্ণ সচল আছে!"
                } else {
                    "Online AI tools require Firebase configuration in this build. Offline scanning and copy-paste remain fully functional!"
                }
            )
        }
    }

    fun summarizeStream(text: String, replyInBengali: Boolean): Flow<OcrStreamEvent> = flow {
        emit(OcrStreamEvent.Loading)
        ensureFirebaseAvailable(replyInBengali)
        val instruction = if (replyInBengali) {
            "নিচের বইয়ের অংশটির মূল ভাব ৩-৫টি সহজ বাংলা বুলেট পয়েন্টে সংক্ষেপে লিখো:\n\n$text"
        } else {
            "Summarize the key ideas from this book excerpt in 3-5 clear bullet points:\n\n$text"
        }
        val result = runWithFallback(primaryToolModel, fallbackToolModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(instruction).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    emit(OcrStreamEvent.Streaming(buffer.toString()))
                }
            }
            buffer.toString().trim()
        }
        emit(OcrStreamEvent.Success(result))
    }

    fun translateStream(text: String, replyInBengali: Boolean): Flow<OcrStreamEvent> = flow {
        emit(OcrStreamEvent.Loading)
        ensureFirebaseAvailable(replyInBengali)
        val hasBengali = text.any { it in '\u0980'..'\u09FF' }
        val instruction = if (hasBengali) {
            "Translate the following Bengali text naturally and accurately into clear English. Output only the translation:\n\n$text"
        } else {
            "নিচের ইংরেজি লেখাটি স্বাভাবিক ও প্রাঞ্জল বাংলায় অনুবাদ করো। শুধু অনুবাদটি লিখো:\n\n$text"
        }
        val result = runWithFallback(primaryToolModel, fallbackToolModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(instruction).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    emit(OcrStreamEvent.Streaming(buffer.toString()))
                }
            }
            buffer.toString().trim()
        }
        emit(OcrStreamEvent.Success(result))
    }

    fun proofreadStream(text: String, replyInBengali: Boolean): Flow<OcrStreamEvent> = flow {
        emit(OcrStreamEvent.Loading)
        ensureFirebaseAvailable(replyInBengali)
        val instruction = "The following text was extracted via offline OCR from a printed book page and may contain minor character/spelling mistakes or broken conjuncts. Fix ONLY obvious OCR spelling/character errors while preserving the exact original language (Bengali/English), meaning, line breaks, and paragraphs. Output ONLY the corrected text without commentary:\n\n$text"
        val result = runWithFallback(primaryToolModel, fallbackToolModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(instruction).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    emit(OcrStreamEvent.Streaming(buffer.toString()))
                }
            }
            buffer.toString().trim()
        }
        emit(OcrStreamEvent.Success(result))
    }
}
