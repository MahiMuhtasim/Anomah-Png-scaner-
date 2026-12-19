package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.OcrMode
import com.example.data.ocr.BookLayoutFormatter
import com.example.data.ocr.ImageQualityReport
import com.example.data.ocr.ImageUtils
import com.example.data.ocr.VisualQualityAnalyzer
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.InkNavyDeep
import com.example.ui.theme.PaperIvory
import com.example.ui.theme.SageSoft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

private enum class DragTarget {
    NONE,
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    MOVE_BOX
}

@Composable
fun CropAndAdjustScreen(
    sourceBitmap: Bitmap,
    ocrMode: OcrMode,
    isBengaliUi: Boolean,
    initialUnwrapParagraphs: Boolean = true,
    initialTwoColumnMode: Boolean = false,
    onRotateBitmap: () -> Unit,
    onConfirmCrop: (Bitmap, Float, Boolean, Boolean, Boolean) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onCancel() }

    var leftNorm by remember(sourceBitmap) { mutableFloatStateOf(0.03f) }
    var topNorm by remember(sourceBitmap) { mutableFloatStateOf(0.03f) }
    var rightNorm by remember(sourceBitmap) { mutableFloatStateOf(0.97f) }
    var bottomNorm by remember(sourceBitmap) { mutableFloatStateOf(0.97f) }

    var showFilterPreview by remember { mutableStateOf(false) }
    var autoDeskew by remember { mutableStateOf(true) }
    var unwrapParagraphs by remember(initialUnwrapParagraphs) { mutableStateOf(initialUnwrapParagraphs) }
    var twoColumnMode by remember(initialTwoColumnMode) { mutableStateOf(initialTwoColumnMode) }
    var contrastStrength by remember { mutableFloatStateOf(0.5f) }

    var filteredPreviewBitmap by remember(sourceBitmap) { mutableStateOf<ImageBitmap?>(null) }
    var ownedPreviewBitmap by remember(sourceBitmap) { mutableStateOf<Bitmap?>(null) }
    var isRenderingPreview by remember { mutableStateOf(false) }
    var qualityReport by remember(sourceBitmap) { mutableStateOf<ImageQualityReport?>(null) }

    val baseImageBitmap = remember(sourceBitmap) { sourceBitmap.asImageBitmap() }
    val density = LocalDensity.current

    LaunchedEffect(sourceBitmap) {
        qualityReport = withContext(Dispatchers.Default) {
            runCatching { VisualQualityAnalyzer.analyzeBitmapQuality(sourceBitmap) }.getOrNull()
        }
    }

    DisposableEffect(sourceBitmap) {
        onDispose {
            val old = ownedPreviewBitmap
            filteredPreviewBitmap = null
            ownedPreviewBitmap = null
            if (old != null && old !== sourceBitmap && !old.isRecycled) {
                old.recycle()
            }
        }
    }

    LaunchedEffect(sourceBitmap, showFilterPreview, contrastStrength) {
        if (!showFilterPreview) {
            val old = ownedPreviewBitmap
            filteredPreviewBitmap = null
            ownedPreviewBitmap = null
            isRenderingPreview = false
            if (old != null && old !== sourceBitmap && !old.isRecycled) {
                withFrameNanos { }
                if (!old.isRecycled) old.recycle()
            }
            return@LaunchedEffect
        }
        isRenderingPreview = true
        // Slight debounce while dragging the contrast slider for smooth 60fps interaction
        delay(60L)
        val renderedBitmap = withContext(Dispatchers.Default) {
            val maxSide = max(sourceBitmap.width, sourceBitmap.height)
            val previewSource = if (maxSide > 1000) {
                val scale = 1000f / maxSide.toFloat()
                Bitmap.createScaledBitmap(
                    sourceBitmap,
                    (sourceBitmap.width * scale).roundToInt().coerceAtLeast(1),
                    (sourceBitmap.height * scale).roundToInt().coerceAtLeast(1),
                    true
                )
            } else {
                sourceBitmap
            }
            val adaptive = BookLayoutFormatter.enhanceBookPageAdaptive(
                source = previewSource,
                contrastStrength = contrastStrength
            )
            if (previewSource !== sourceBitmap && previewSource !== adaptive && !previewSource.isRecycled) {
                previewSource.recycle()
            }
            adaptive
        }
        val old = ownedPreviewBitmap
        ownedPreviewBitmap = renderedBitmap
        filteredPreviewBitmap = renderedBitmap.asImageBitmap()
        isRenderingPreview = false
        if (old != null && old !== renderedBitmap && old !== sourceBitmap && !old.isRecycled) {
            withFrameNanos { }
            if (!old.isRecycled) old.recycle()
        }
    }

    val displayedBitmap = if (showFilterPreview && filteredPreviewBitmap != null) {
        filteredPreviewBitmap!!
    } else {
        baseImageBitmap
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0B0F14))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("crop_cancel_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(
                            if (isBengaliUi) R.string.close_cd_bn else R.string.close_cd_en
                        ),
                        tint = Color.White
                    )
                }
                Text(
                    text = stringResource(
                        if (isBengaliUi) R.string.crop_title_bn else R.string.crop_title_en
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.White.copy(alpha = 0.10f),
                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.18f))
            ) {
                Text(
                    text = when (ocrMode) {
                        OcrMode.OFFLINE_BENGALI_MIXED ->
                            if (isBengaliUi) "বাংলা + EN" else "BN + EN"
                        OcrMode.OFFLINE_BENGALI ->
                            if (isBengaliUi) "শুধু বাংলা" else "Bangla"
                        OcrMode.OFFLINE_ENGLISH ->
                            if (isBengaliUi) "ইংরেজি" else "English"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        Text(
            text = stringResource(
                if (isBengaliUi) R.string.crop_hint_bn else R.string.crop_hint_en
            ),
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.76f),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 2.dp)
        )

        val report = qualityReport
        AnimatedVisibility(visible = report?.hasAnyWarning == true) {
            if (report != null) {
                val warningText = when {
                    report.suggestedRotationDeg != 0 -> stringResource(
                        if (isBengaliUi) R.string.quality_rotate_hint_bn else R.string.quality_rotate_hint_en
                    )
                    report.isTooDark -> stringResource(
                        if (isBengaliUi) R.string.quality_dark_warning_bn else R.string.quality_dark_warning_en
                    )
                    report.isOverexposed -> stringResource(
                        if (isBengaliUi) R.string.quality_glare_warning_bn else R.string.quality_glare_warning_en
                    )
                    else -> stringResource(
                        if (isBengaliUi) R.string.quality_blur_warning_bn else R.string.quality_blur_warning_en
                    )
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AmberGlow.copy(alpha = 0.16f),
                    border = BorderStroke(0.75.dp, AmberGlow.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("crop_quality_warning_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = AmberGlow,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = warningText,
                            style = MaterialTheme.typography.labelSmall,
                            color = PaperIvory,
                            modifier = Modifier.weight(1f)
                        )
                        if (report.suggestedRotationDeg != 0) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onRotateBitmap() }
                                    .testTag("crop_quality_rotate_button")
                            ) {
                                Text(
                                    text = stringResource(
                                        if (isBengaliUi) R.string.quality_rotate_action_bn else R.string.quality_rotate_action_en
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = AmberGlow,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Smart Accuracy & Layout Controls Row (Filter Preview, Auto-Align, Smart Wrap, 2-Column)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(CircleShape)
                    .clickable { showFilterPreview = !showFilterPreview }
                    .testTag("crop_filter_preview_toggle")
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (showFilterPreview) PaperIvory else Color.White.copy(alpha = 0.10f),
                    border = BorderStroke(
                        0.75.dp,
                        if (showFilterPreview) PaperIvory else Color.White.copy(alpha = 0.20f)
                    ),
                    modifier = Modifier.height(36.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isRenderingPreview) {
                            CircularProgressIndicator(
                                color = InkNavyDeep,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Contrast,
                                contentDescription = null,
                                tint = if (showFilterPreview) InkNavyDeep else Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = stringResource(
                                if (isBengaliUi) R.string.filter_preview_bn else R.string.filter_preview_en
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (showFilterPreview) FontWeight.Bold else FontWeight.Medium,
                            color = if (showFilterPreview) InkNavyDeep else Color.White,
                            maxLines = 1
                        )
                    }
                }
            }

            CropOptionToggleChip(
                selected = autoDeskew,
                label = stringResource(
                    if (isBengaliUi) R.string.auto_align_bn else R.string.auto_align_en
                ),
                icon = Icons.Rounded.Straighten,
                onClick = { autoDeskew = !autoDeskew },
                modifier = Modifier.testTag("crop_auto_align_toggle")
            )

            CropOptionToggleChip(
                selected = unwrapParagraphs,
                label = stringResource(
                    if (isBengaliUi) R.string.unwrap_para_bn else R.string.unwrap_para_en
                ),
                icon = Icons.AutoMirrored.Rounded.WrapText,
                onClick = { unwrapParagraphs = !unwrapParagraphs },
                modifier = Modifier.testTag("crop_unwrap_toggle")
            )

            CropOptionToggleChip(
                selected = twoColumnMode,
                label = stringResource(
                    if (isBengaliUi) R.string.two_column_bn else R.string.two_column_en
                ),
                icon = Icons.Rounded.ViewColumn,
                onClick = { twoColumnMode = !twoColumnMode },
                modifier = Modifier.testTag("crop_two_column_toggle")
            )
        }

        // Interactive Crop Viewport
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            val containerWidthPx = with(density) { maxWidth.toPx() }
            val containerHeightPx = with(density) { maxHeight.toPx() }
            val imgW = sourceBitmap.width.toFloat().coerceAtLeast(1f)
            val imgH = sourceBitmap.height.toFloat().coerceAtLeast(1f)
            val scale = minOf(containerWidthPx / imgW, containerHeightPx / imgH)
            val renderedW = imgW * scale
            val renderedH = imgH * scale
            val offsetX = (containerWidthPx - renderedW) / 2f
            val offsetY = (containerHeightPx - renderedH) / 2f

            val imageRect = Rect(
                left = offsetX,
                top = offsetY,
                right = offsetX + renderedW,
                bottom = offsetY + renderedH
            )

            Image(
                bitmap = displayedBitmap,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )

            var activeTarget by remember { mutableStateOf(DragTarget.NONE) }
            val touchRadiusPx = with(density) { 42.dp.toPx() }
            val minBoxNorm = 0.10f

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(imageRect, sourceBitmap) {
                        detectDragGestures(
                            onDragStart = { start ->
                                val cropLeft = imageRect.left + leftNorm * imageRect.width
                                val cropTop = imageRect.top + topNorm * imageRect.height
                                val cropRight = imageRect.left + rightNorm * imageRect.width
                                val cropBottom = imageRect.top + bottomNorm * imageRect.height

                                val corners = listOf(
                                    DragTarget.TOP_LEFT to Offset(cropLeft, cropTop),
                                    DragTarget.TOP_RIGHT to Offset(cropRight, cropTop),
                                    DragTarget.BOTTOM_LEFT to Offset(cropLeft, cropBottom),
                                    DragTarget.BOTTOM_RIGHT to Offset(cropRight, cropBottom)
                                )
                                val nearest = corners.minByOrNull { (_, pos) ->
                                    hypot(start.x - pos.x, start.y - pos.y)
                                }
                                activeTarget = when {
                                    nearest != null && hypot(start.x - nearest.second.x, start.y - nearest.second.y) <= touchRadiusPx ->
                                        nearest.first
                                    start.x in cropLeft..cropRight && start.y in cropTop..cropBottom ->
                                        DragTarget.MOVE_BOX
                                    else -> DragTarget.NONE
                                }
                            },
                            onDragEnd = { activeTarget = DragTarget.NONE },
                            onDragCancel = { activeTarget = DragTarget.NONE },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val dx = dragAmount.x / imageRect.width.coerceAtLeast(1f)
                                val dy = dragAmount.y / imageRect.height.coerceAtLeast(1f)
                                when (activeTarget) {
                                    DragTarget.TOP_LEFT -> {
                                        leftNorm = (leftNorm + dx).coerceIn(0f, rightNorm - minBoxNorm)
                                        topNorm = (topNorm + dy).coerceIn(0f, bottomNorm - minBoxNorm)
                                    }
                                    DragTarget.TOP_RIGHT -> {
                                        rightNorm = (rightNorm + dx).coerceIn(leftNorm + minBoxNorm, 1f)
                                        topNorm = (topNorm + dy).coerceIn(0f, bottomNorm - minBoxNorm)
                                    }
                                    DragTarget.BOTTOM_LEFT -> {
                                        leftNorm = (leftNorm + dx).coerceIn(0f, rightNorm - minBoxNorm)
                                        bottomNorm = (bottomNorm + dy).coerceIn(topNorm + minBoxNorm, 1f)
                                    }
                                    DragTarget.BOTTOM_RIGHT -> {
                                        rightNorm = (rightNorm + dx).coerceIn(leftNorm + minBoxNorm, 1f)
                                        bottomNorm = (bottomNorm + dy).coerceIn(topNorm + minBoxNorm, 1f)
                                    }
                                    DragTarget.MOVE_BOX -> {
                                        val boxW = rightNorm - leftNorm
                                        val boxH = bottomNorm - topNorm
                                        val newL = (leftNorm + dx).coerceIn(0f, 1f - boxW)
                                        val newT = (topNorm + dy).coerceIn(0f, 1f - boxH)
                                        leftNorm = newL
                                        rightNorm = newL + boxW
                                        topNorm = newT
                                        bottomNorm = newT + boxH
                                    }
                                    DragTarget.NONE -> Unit
                                }
                            }
                        )
                    }
            ) {
                val l = imageRect.left + leftNorm * imageRect.width
                val t = imageRect.top + topNorm * imageRect.height
                val r = imageRect.left + rightNorm * imageRect.width
                val b = imageRect.top + bottomNorm * imageRect.height
                val w = r - l
                val h = b - t

                // Dim outside crop area
                val dim = Color.Black.copy(alpha = 0.55f)
                drawRect(dim, Offset.Zero, Size(size.width, t))
                drawRect(dim, Offset(0f, b), Size(size.width, size.height - b))
                drawRect(dim, Offset(0f, t), Size(l, h))
                drawRect(dim, Offset(r, t), Size(size.width - r, h))

                // Subtle rule-of-thirds grid
                val gridColor = Color.White.copy(alpha = 0.25f)
                drawLine(gridColor, Offset(l + w / 3f, t), Offset(l + w / 3f, b), 1.dp.toPx())
                drawLine(gridColor, Offset(l + 2f * w / 3f, t), Offset(l + 2f * w / 3f, b), 1.dp.toPx())
                drawLine(gridColor, Offset(l, t + h / 3f), Offset(r, t + h / 3f), 1.dp.toPx())
                drawLine(gridColor, Offset(l, t + 2f * h / 3f), Offset(r, t + 2f * h / 3f), 1.dp.toPx())

                // Crop border
                drawRect(
                    color = Color.White.copy(alpha = 0.85f),
                    topLeft = Offset(l, t),
                    size = Size(w, h),
                    style = Stroke(width = 1.5.dp.toPx())
                )

                // Bold Amber corner handles
                val handleLen = 24.dp.toPx()
                val stroke = 4.dp.toPx()
                drawLine(AmberGlow, Offset(l, t + handleLen), Offset(l, t), stroke, StrokeCap.Round)
                drawLine(AmberGlow, Offset(l, t), Offset(l + handleLen, t), stroke, StrokeCap.Round)

                drawLine(AmberGlow, Offset(r - handleLen, t), Offset(r, t), stroke, StrokeCap.Round)
                drawLine(AmberGlow, Offset(r, t), Offset(r, t + handleLen), stroke, StrokeCap.Round)

                drawLine(AmberGlow, Offset(l, b - handleLen), Offset(l, b), stroke, StrokeCap.Round)
                drawLine(AmberGlow, Offset(l, b), Offset(l + handleLen, b), stroke, StrokeCap.Round)

                drawLine(AmberGlow, Offset(r - handleLen, b), Offset(r, b), stroke, StrokeCap.Round)
                drawLine(AmberGlow, Offset(r, b), Offset(r, b - handleLen), stroke, StrokeCap.Round)
            }
        }

        // Expandable Live Contrast Slider when Filter Preview is Active
        AnimatedVisibility(visible = showFilterPreview) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF141B23))
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(
                            if (isBengaliUi) R.string.contrast_label_bn else R.string.contrast_label_en
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                    Text(
                        text = "${(contrastStrength * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = AmberGlow
                    )
                }
                Slider(
                    value = contrastStrength,
                    onValueChange = { contrastStrength = it },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = PaperIvory,
                        activeTrackColor = AmberGlow,
                        inactiveTrackColor = Color.White.copy(alpha = 0.22f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("crop_contrast_slider")
                )
            }
        }

        // Bottom Controls: Rotate, Reset, Scan Now
        HorizontalDivider(
            thickness = 0.75.dp,
            color = Color.White.copy(alpha = 0.12f)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF10161D))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = onRotateBitmap,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = Color.White.copy(alpha = 0.12f),
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier
                    .height(50.dp)
                    .testTag("crop_rotate_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.RotateRight,
                    contentDescription = stringResource(
                        if (isBengaliUi) R.string.rotate_cd_bn else R.string.rotate_cd_en
                    )
                )
            }

            FilledTonalButton(
                onClick = {
                    leftNorm = 0.02f
                    topNorm = 0.02f
                    rightNorm = 0.98f
                    bottomNorm = 0.98f
                    contrastStrength = 0.5f
                },
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = Color.White.copy(alpha = 0.12f),
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier
                    .height(50.dp)
                    .testTag("crop_reset_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.CropFree,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    stringResource(
                        if (isBengaliUi) R.string.reset_crop_bn else R.string.reset_crop_en
                    )
                )
            }

            Button(
                onClick = {
                    val cropped = ImageUtils.cropNormalized(
                        source = sourceBitmap,
                        leftNorm = leftNorm,
                        topNorm = topNorm,
                        rightNorm = rightNorm,
                        bottomNorm = bottomNorm
                    )
                    onConfirmCrop(cropped, contrastStrength, autoDeskew, unwrapParagraphs, twoColumnMode)
                },
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = PaperIvory,
                    contentColor = InkNavyDeep
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("crop_scan_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DocumentScanner,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        if (isBengaliUi) R.string.scan_now_bn else R.string.scan_now_en
                    ),
                    style = MaterialTheme.typography.titleSmall
                )
            }
        }
    }
}

@Composable
private fun CropOptionToggleChip(
    selected: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Surface(
            shape = CircleShape,
            color = if (selected) SageSoft.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.08f),
            border = BorderStroke(
                0.75.dp,
                if (selected) SageSoft.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.18f)
            ),
            modifier = Modifier.height(36.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) SageSoft else Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) SageSoft else Color.White.copy(alpha = 0.78f),
                    maxLines = 1
                )
            }
        }
    }
}
