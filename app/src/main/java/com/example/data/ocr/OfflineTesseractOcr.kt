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
    private val initMutex = Mutex()
    private val dataRootDir by lazy { File(context.filesDir, "tesseract") }
    private val tessDataDir by lazy { File(dataRootDir, "tessdata") }

    private suspend fun ensureTrainedDataReady() = initMutex.withLock {
        withContext(Dispatchers.IO) {
            if (!tessDataDir.exists()) {
                tessDataDir.mkdirs()
            }
            copyAssetIfMissing("tessdata/ben.traineddata", File(tessDataDir, "ben.traineddata"))
            copyAssetIfMissing("tessdata/eng.traineddata", File(tessDataDir, "eng.traineddata"))
        }
    }

    private fun copyAssetIfMissing(assetPath: String, destFile: File) {
        if (destFile.exists() && destFile.length() > 100_000L) return
        context.assets.open(assetPath).use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output)
            }
        }
    }

    suspend fun recognize(bitmap: Bitmap, languageCode: String): String {
        ensureTrainedDataReady()
        return withContext(Dispatchers.Default) {
            val enhanced = BookLayoutFormatter.enhanceBookPageForOcr(bitmap)
            val tess = TessBaseAPI()
            try {
                val initialized = tess.init(dataRootDir.absolutePath, languageCode)
                if (!initialized) {
                    error("Offline OCR engine could not load language data ($languageCode).")
                }
                tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
                tess.setImage(enhanced)
                val rawText = tess.utF8Text ?: ""
                BookLayoutFormatter.normalizeBookWhitespace(rawText)
            } finally {
                tess.recycle()
                if (enhanced !== bitmap && !enhanced.isRecycled) {
                    enhanced.recycle()
                }
            }
        }
    }
}
