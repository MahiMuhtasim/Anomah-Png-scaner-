package com.example.data.ocr

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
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

class TextRecognitionEngine {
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

    private fun createOcrModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(
                    "You are a precision book and document OCR transcriber. " +
                        "Extract ALL visible text from the image accurately, preserving original language " +
                        "(Bengali/বাংলা, English, or mixed scripts), natural paragraph breaks, " +
                        "and punctuation. Do NOT add commentary, markdown fences, headers, or explanations—" +
                        "output ONLY the exact transcribed text. If no readable text exists in the image, " +
                        "output exactly: NO_TEXT_FOUND"
                )
            }
        )

    private fun createTextToolModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryOcrModel by lazy {
        createOcrModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackOcrModel by lazy {
        createOcrModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private val primaryToolModel by lazy {
        createTextToolModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackToolModel by lazy {
        createTextToolModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private val offlineRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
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

    suspend fun recognizeOffline(bitmap: Bitmap): String {
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        return suspendCancellableCoroutine { continuation ->
            offlineRecognizer.process(inputImage)
                .addOnSuccessListener { visionText ->
                    val cleaned = visionText.textBlocks
                        .joinToString("\n\n") { block ->
                            block.lines.joinToString(" ") { it.text.trim() }
                        }
                        .trim()
                    if (continuation.isActive) {
                        continuation.resume(cleaned)
                    }
                }
                .addOnFailureListener { exception ->
                    if (continuation.isActive) {
                        continuation.resumeWithException(exception)
                    }
                }
        }
    }

    fun recognizeWithAiStream(bitmap: Bitmap): Flow<OcrStreamEvent> = flow {
        emit(OcrStreamEvent.Loading)
        val prompt = content {
            image(bitmap)
            text(
                "Transcribe all text from this book page exactly as written, preserving Bengali and English characters and clean paragraph breaks."
            )
        }
        val fullText = runWithFallback(primaryOcrModel, fallbackOcrModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    val current = buffer.toString()
                    if (current.trim() != "NO_TEXT_FOUND") {
                        emit(OcrStreamEvent.Streaming(current))
                    }
                }
            }
            buffer.toString().trim()
        }
        emit(OcrStreamEvent.Success(if (fullText == "NO_TEXT_FOUND") "" else fullText))
    }

    fun summarizeStream(text: String, replyInBengali: Boolean): Flow<OcrStreamEvent> = flow {
        emit(OcrStreamEvent.Loading)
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

    fun translateStream(text: String): Flow<OcrStreamEvent> = flow {
        emit(OcrStreamEvent.Loading)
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
}
