package com.example.data.ocr

import android.content.Context
import android.graphics.Bitmap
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

    suspend fun recognize(bitmap: Bitmap, languageCode: String): String {
        ensureTrainedDataReady()
        return withContext(Dispatchers.Default) {
            val adaptiveBitmap = BookLayoutFormatter.enhanceBookPageAdaptive(bitmap)
            val tess = TessBaseAPI()
            try {
                val initialized = tess.init(dataRootDir.absolutePath, languageCode)
                if (!initialized) {
                    error("Offline OCR engine could not load language data ($languageCode).")
                }
                tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
                tess.setVariable("user_defined_dpi", "300")
                tess.setVariable("preserve_interword_spaces", "1")
                tess.setImage(adaptiveBitmap)
                val rawText = tess.utF8Text ?: ""
                BookLayoutFormatter.postProcessOfflineText(
                    raw = rawText,
                    isBengaliMode = languageCode.contains("ben")
                )
            } finally {
                tess.recycle()
                if (adaptiveBitmap !== bitmap && !adaptiveBitmap.isRecycled) {
                    adaptiveBitmap.recycle()
                }
            }
        }
    }
}
