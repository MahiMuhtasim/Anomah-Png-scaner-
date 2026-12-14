package com.example.ui.components

import android.graphics.Bitmap
import android.util.Log
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.ocr.ImageUtils
import com.example.ui.theme.AmberGlow
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

private const val TAG = "CameraScannerView"

class CameraCaptureController {
    internal var imageCapture: ImageCapture? = null
    internal var camera: Camera? = null

    fun setTorch(enabled: Boolean) {
        runCatching {
            if (camera?.cameraInfo?.hasFlashUnit() == true) {
                camera?.cameraControl?.enableTorch(enabled)
            }
        }
    }

    fun capturePhoto(
        onBitmapCaptured: (Bitmap) -> Unit,
        onError: (String) -> Unit
    ) {
        val capture = imageCapture
        if (capture == null) {
            onError("Camera is still initializing.")
            return
        }
        val executor = Executors.newSingleThreadExecutor()
        capture.takePicture(
            executor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val bitmap = ImageUtils.imageProxyToScaledBitmap(image)
                        onBitmapCaptured(bitmap)
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to process captured image", e)
                        onError(e.localizedMessage ?: "Failed to process photo.")
                    } finally {
                        image.close()
                        executor.shutdown()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e(TAG, "Camera capture failed", exception)
                    onError(exception.localizedMessage ?: "Capture failed.")
                    executor.shutdown()
                }
            }
        )
    }
}

@Composable
fun rememberCameraCaptureController(): CameraCaptureController = remember {
    CameraCaptureController()
}

@Composable
fun CameraScannerView(
    controller: CameraCaptureController,
    torchEnabled: Boolean,
    isScanning: Boolean,
    onPreviewInteraction: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var cameraBound by remember { mutableStateOf(false) }

    val previewView = remember {
        PreviewView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    LaunchedEffect(torchEnabled, cameraBound) {
        if (cameraBound) {
            controller.setTorch(torchEnabled)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)

        val listener = Runnable {
            try {
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setFlashMode(ImageCapture.FLASH_MODE_OFF)
                    .build()

                val selector = if (cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                    CameraSelector.DEFAULT_BACK_CAMERA
                } else {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                }

                cameraProvider.unbindAll()
                val camera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    preview,
                    imageCapture
                )
                controller.imageCapture = imageCapture
                controller.camera = camera
                cameraBound = true
                controller.setTorch(torchEnabled)

                previewView.setOnTouchListener { view, event ->
                    if (event.action == MotionEvent.ACTION_UP) {
                        onPreviewInteraction()
                        val factory = previewView.meteringPointFactory
                        val point = factory.createPoint(event.x, event.y)
                        val action = FocusMeteringAction.Builder(point)
                            .setAutoCancelDuration(3, TimeUnit.SECONDS)
                            .build()
                        camera.cameraControl.startFocusAndMetering(action)
                        view.performClick()
                    }
                    true
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to bind CameraX use cases", e)
            }
        }

        cameraProviderFuture.addListener(listener, mainExecutor)

        onDispose {
            controller.setTorch(false)
            runCatching {
                val provider = cameraProviderFuture.get()
                provider.unbindAll()
            }
            controller.imageCapture = null
            controller.camera = null
            cameraBound = false
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )
        BookViewfinderOverlay(
            modifier = Modifier.fillMaxSize()
        )
        if (isScanning) {
            ActiveScanBeamOverlay(
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun BookViewfinderOverlay(
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val frameWidth = size.width * 0.85f
        val left = (size.width - frameWidth) / 2f
        val right = left + frameWidth
        val top = size.height * 0.21f
        val bottom = size.height * 0.72f
        val frameHeight = (bottom - top).coerceAtLeast(120f)

        // Balanced studio scrim outside the reading frame
        val scrim = Color.Black.copy(alpha = 0.36f)
        drawRect(color = scrim, topLeft = Offset.Zero, size = Size(size.width, top))
        drawRect(color = scrim, topLeft = Offset(0f, bottom), size = Size(size.width, size.height - bottom))
        drawRect(color = scrim, topLeft = Offset(0f, top), size = Size(left, frameHeight))
        drawRect(color = scrim, topLeft = Offset(right, top), size = Size(size.width - right, frameHeight))

        // Delicate inner framing hairline
        drawRoundRect(
            color = Color.White.copy(alpha = 0.18f),
            topLeft = Offset(left, top),
            size = Size(frameWidth, frameHeight),
            cornerRadius = CornerRadius(14.dp.toPx()),
            style = Stroke(width = 0.75.dp.toPx())
        )

        // Subtle center edge alignment ticks
        val midX = (left + right) / 2f
        val midY = (top + bottom) / 2f
        val tickLen = 10.dp.toPx()
        val tickColor = Color.White.copy(alpha = 0.32f)
        drawLine(tickColor, Offset(midX - tickLen, top), Offset(midX + tickLen, top), 1.dp.toPx())
        drawLine(tickColor, Offset(midX - tickLen, bottom), Offset(midX + tickLen, bottom), 1.dp.toPx())
        drawLine(tickColor, Offset(left, midY - tickLen), Offset(left, midY + tickLen), 1.dp.toPx())
        drawLine(tickColor, Offset(right, midY - tickLen), Offset(right, midY + tickLen), 1.dp.toPx())

        // Crisp amber-gold corner brackets
        val bracketLen = 24.dp.toPx()
        val strokeWidth = 3.dp.toPx()
        val bracketColor = AmberGlow

        // Top-Left
        drawLine(bracketColor, Offset(left, top + bracketLen), Offset(left, top), strokeWidth, StrokeCap.Round)
        drawLine(bracketColor, Offset(left, top), Offset(left + bracketLen, top), strokeWidth, StrokeCap.Round)

        // Top-Right
        drawLine(bracketColor, Offset(right - bracketLen, top), Offset(right, top), strokeWidth, StrokeCap.Round)
        drawLine(bracketColor, Offset(right, top), Offset(right, top + bracketLen), strokeWidth, StrokeCap.Round)

        // Bottom-Left
        drawLine(bracketColor, Offset(left, bottom - bracketLen), Offset(left, bottom), strokeWidth, StrokeCap.Round)
        drawLine(bracketColor, Offset(left, bottom), Offset(left + bracketLen, bottom), strokeWidth, StrokeCap.Round)

        // Bottom-Right
        drawLine(bracketColor, Offset(right - bracketLen, bottom), Offset(right, bottom), strokeWidth, StrokeCap.Round)
        drawLine(bracketColor, Offset(right, bottom), Offset(right, bottom - bracketLen), strokeWidth, StrokeCap.Round)
    }
}

@Composable
private fun ActiveScanBeamOverlay(
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "scan_beam")
    val beamProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "beam_y"
    )

    Canvas(modifier = modifier) {
        val frameWidth = size.width * 0.85f
        val left = (size.width - frameWidth) / 2f
        val right = left + frameWidth
        val top = size.height * 0.21f
        val bottom = size.height * 0.72f
        val frameHeight = (bottom - top).coerceAtLeast(120f)
        val beamY = top + 12.dp.toPx() + (frameHeight - 24.dp.toPx()) * beamProgress
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, AmberGlow, Color.Transparent),
                startX = left,
                endX = right
            ),
            start = Offset(left + 8.dp.toPx(), beamY),
            end = Offset(right - 8.dp.toPx(), beamY),
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}
