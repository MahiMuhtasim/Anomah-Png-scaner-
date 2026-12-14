package com.example.data.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.camera.core.ImageProxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

object ImageUtils {
    private const val MAX_DIMENSION = 2400

    suspend fun loadScaledBitmapFromUri(context: Context, uri: Uri): Bitmap =
        withContext(Dispatchers.IO) {
            val rawBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val maxSide = max(info.size.width, info.size.height)
                    if (maxSide > MAX_DIMENSION) {
                        val scale = MAX_DIMENSION.toFloat() / maxSide.toFloat()
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1)
                        )
                    }
                }
            } else {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                } ?: error("Unable to open image stream")
            }
            scaleBitmapIfNeeded(rawBitmap)
        }

    fun imageProxyToScaledBitmap(imageProxy: ImageProxy): Bitmap {
        val raw = imageProxy.toBitmap()
        val rotation = imageProxy.imageInfo.rotationDegrees
        val rotated = if (rotation != 0) {
            rotateBitmap(raw, rotation.toFloat()).also {
                if (it !== raw) raw.recycle()
            }
        } else {
            raw
        }
        return scaleBitmapIfNeeded(rotated)
    }

    fun rotateBitmap(source: Bitmap, degrees: Float): Bitmap {
        val normalized = ((degrees % 360f) + 360f) % 360f
        if (normalized == 0f) return source
        val matrix = Matrix().apply { postRotate(normalized) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    fun cropNormalized(
        source: Bitmap,
        leftNorm: Float,
        topNorm: Float,
        rightNorm: Float,
        bottomNorm: Float
    ): Bitmap {
        val l = (leftNorm.coerceIn(0f, 0.95f) * source.width).roundToInt().coerceIn(0, source.width - 1)
        val t = (topNorm.coerceIn(0f, 0.95f) * source.height).roundToInt().coerceIn(0, source.height - 1)
        val r = (rightNorm.coerceIn(leftNorm + 0.05f, 1f) * source.width).roundToInt().coerceIn(l + 1, source.width)
        val b = (bottomNorm.coerceIn(topNorm + 0.05f, 1f) * source.height).roundToInt().coerceIn(t + 1, source.height)
        val cropW = (r - l).coerceAtLeast(1)
        val cropH = (b - t).coerceAtLeast(1)
        if (l == 0 && t == 0 && cropW == source.width && cropH == source.height) {
            return source
        }
        return Bitmap.createBitmap(source, l, t, cropW, cropH)
    }

    private fun scaleBitmapIfNeeded(bitmap: Bitmap): Bitmap {
        val maxSide = max(bitmap.width, bitmap.height)
        if (maxSide <= MAX_DIMENSION) return bitmap
        val ratio = MAX_DIMENSION.toFloat() / maxSide.toFloat()
        val targetWidth = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val targetHeight = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true).also {
            if (it !== bitmap) bitmap.recycle()
        }
    }

    suspend fun saveBitmapLocally(context: Context, bitmap: Bitmap): String =
        withContext(Dispatchers.IO) {
            val scansDir = File(context.filesDir, "scans").apply { mkdirs() }
            val outFile = File(scansDir, "page_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, fos)
            }
            outFile.absolutePath
        }
}
