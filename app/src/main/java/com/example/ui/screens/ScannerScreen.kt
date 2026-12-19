package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.R
import com.example.data.local.OcrMode
import com.example.data.local.ScanRecord
import com.example.data.ocr.OcrStage
import com.example.ui.ScanUiState
import com.example.ui.components.CameraScannerView
import com.example.ui.components.rememberCameraCaptureController
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.FrauncesFontFamily
import com.example.ui.theme.InkNavyDeep
import com.example.ui.theme.PaperIvory
import com.example.ui.theme.SageSoft
import kotlinx.coroutines.delay
import java.io.File

@Composable
fun ScannerScreen(
    isBengaliUi: Boolean,
    ocrMode: OcrMode,
    scanUiState: ScanUiState,
    latestScan: ScanRecord?,
    appendTargetTitle: String? = null,
    onCancelAppendMode: () -> Unit = {},
    onSelectMode: (OcrMode) -> Unit,
    onToggleLanguage: () -> Unit,
    onCapturedBitmap: (Bitmap) -> Unit,
    onPickedPhotoUri: (Uri) -> Unit,
    onPickedPhotoUris: (List<Uri>) -> Unit = { uris -> uris.firstOrNull()?.let(onPickedPhotoUri) },
    onOpenLatestScan: (ScanRecord) -> Unit,
    onCancelScan: () -> Unit = {},
    onDismissErrorOrEmpty: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var torchEnabled by remember { mutableStateOf(false) }
    var isCameraPaused by remember { mutableStateOf(false) }
    var interactionNonce by remember { mutableIntStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPickedPhotoUri(uri)
        }
    }

    val batchPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onPickedPhotoUris(uris)
        }
    }

    val cameraController = rememberCameraCaptureController()
    val isExtracting = scanUiState is ScanUiState.Extracting
    val isIdle = scanUiState is ScanUiState.Idle
    val isCameraActive = hasCameraPermission && !isCameraPaused && isIdle

    // Standard Battery Saver: automatically pause live camera sensor after 45s of inactivity
    LaunchedEffect(isCameraActive, interactionNonce) {
        if (isCameraActive) {
            delay(45_000L)
            torchEnabled = false
            isCameraPaused = true
        }
    }

    LaunchedEffect(isCameraActive) {
        if (!isCameraActive && torchEnabled) {
            torchEnabled = false
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (hasCameraPermission) {
            if (isCameraActive) {
                CameraScannerView(
                    controller = cameraController,
                    torchEnabled = torchEnabled,
                    isScanning = isExtracting,
                    onPreviewInteraction = { interactionNonce++ },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                CameraStandbyContent(
                    isBengaliUi = isBengaliUi,
                    onWakeCamera = {
                        isCameraPaused = false
                        interactionNonce++
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        } else {
            CameraPermissionFallbackContent(
                isBengaliUi = isBengaliUi,
                ocrMode = ocrMode,
                appendTargetTitle = appendTargetTitle,
                onCancelAppendMode = onCancelAppendMode,
                onSelectMode = onSelectMode,
                onToggleLanguage = onToggleLanguage,
                onRequestCamera = {
                    permissionLauncher.launch(Manifest.permission.CAMERA)
                },
                onPickPhoto = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onPickBatchPhotos = {
                    batchPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (hasCameraPermission) {
            // Sleek Editorial Studio Top HUD
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xCC090E13),
                                Color(0x66090E13),
                                Color.Transparent
                            )
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Camera Standby / Battery Saver Toggle
                        Surface(
                            shape = CircleShape,
                            color = if (isCameraPaused) AmberGlow.copy(alpha = 0.22f) else Color(0x990D151B),
                            border = BorderStroke(
                                1.dp,
                                if (isCameraPaused) AmberGlow.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.16f)
                            ),
                            modifier = Modifier.size(48.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    if (isCameraPaused) {
                                        isCameraPaused = false
                                        interactionNonce++
                                    } else {
                                        torchEnabled = false
                                        isCameraPaused = true
                                    }
                                },
                                colors = IconButtonDefaults.iconButtonColors(
                                    contentColor = if (isCameraPaused) AmberGlow else SageSoft
                                ),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("camera_power_toggle")
                            ) {
                                Icon(
                                    imageVector = if (isCameraPaused) Icons.Rounded.VideocamOff else Icons.Rounded.Videocam,
                                    contentDescription = stringResource(
                                        if (isCameraPaused) {
                                            if (isBengaliUi) R.string.camera_wake_cd_bn else R.string.camera_wake_cd_en
                                        } else {
                                            if (isBengaliUi) R.string.camera_pause_cd_bn else R.string.camera_pause_cd_en
                                        }
                                    ),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // Flash Torch Toggle
                        Surface(
                            shape = CircleShape,
                            color = Color(0x990D151B),
                            border = BorderStroke(
                                1.dp,
                                Color.White.copy(alpha = if (isCameraPaused) 0.08f else 0.16f)
                            ),
                            modifier = Modifier.size(48.dp)
                        ) {
                            IconButton(
                                enabled = !isCameraPaused,
                                onClick = {
                                    torchEnabled = !torchEnabled
                                    interactionNonce++
                                },
                                colors = IconButtonDefaults.iconButtonColors(
                                    contentColor = if (torchEnabled) MaterialTheme.colorScheme.secondary else Color.White,
                                    disabledContentColor = Color.White.copy(alpha = 0.35f)
                                ),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("torch_button")
                            ) {
                                Icon(
                                    imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                                    contentDescription = stringResource(
                                        if (isBengaliUi) R.string.flash_cd_bn else R.string.flash_cd_en
                                    ),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    // Minimal Editorial Brand Pill with Live/Standby Indicator
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0x990D151B),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (isCameraPaused) AmberGlow else SageSoft)
                                )
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = FrauncesFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.2.sp
                                    ),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = BuildConfig.VERSION_NAME,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.62f),
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = {
                            interactionNonce++
                            onToggleLanguage()
                        },
                        shape = CircleShape,
                        color = Color(0x990D151B),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        contentColor = Color.White,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("language_toggle_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Translate,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isBengaliUi) "EN" else "বাং",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                OcrModePillSelector(
                    isBengaliUi = isBengaliUi,
                    ocrMode = ocrMode,
                    onSelectMode = { mode ->
                        interactionNonce++
                        onSelectMode(mode)
                    },
                    darkOverlay = true
                )

                if (appendTargetTitle != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    AppendPageBanner(
                        targetTitle = appendTargetTitle,
                        isBengaliUi = isBengaliUi,
                        darkOverlay = true,
                        onCancel = onCancelAppendMode
                    )
                }
            }

            // Bottom Precision Shutter Dock
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xAA080C10),
                                Color(0xEB080C10)
                            )
                        )
                    )
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (isCameraPaused) {
                        stringResource(
                            if (isBengaliUi) R.string.camera_standby_auto_hint_bn else R.string.camera_standby_auto_hint_en
                        )
                    } else {
                        stringResource(
                            when (ocrMode) {
                                OcrMode.OFFLINE_BENGALI_MIXED ->
                                    if (isBengaliUi) R.string.mode_bn_en_hint_bn else R.string.mode_bn_en_hint_en
                                OcrMode.OFFLINE_BENGALI ->
                                    if (isBengaliUi) R.string.mode_bn_only_hint_bn else R.string.mode_bn_only_hint_en
                                OcrMode.OFFLINE_ENGLISH ->
                                    if (isBengaliUi) R.string.mode_en_only_hint_bn else R.string.mode_en_only_hint_en
                            }
                        )
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.84f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 460.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(enabled = !isExtracting) {
                                interactionNonce++
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                            .testTag("gallery_picker_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.14f))
                                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = stringResource(
                                    if (isBengaliUi) R.string.gallery_bn else R.string.gallery_en
                                ),
                                tint = Color.White,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(5.dp))
                        Text(
                            text = stringResource(
                                if (isBengaliUi) R.string.gallery_bn else R.string.gallery_en
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.90f)
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(enabled = !isExtracting) {
                                interactionNonce++
                                batchPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                            .testTag("batch_gallery_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.14f))
                                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CollectionsBookmark,
                                contentDescription = stringResource(
                                    if (isBengaliUi) R.string.batch_pick_bn else R.string.batch_pick_en
                                ),
                                tint = Color.White,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(5.dp))
                        Text(
                            text = stringResource(
                                if (isBengaliUi) R.string.batch_scan_bn else R.string.batch_scan_en
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.90f)
                        )
                    }

                    // Tactile Dual-Ring Optical Shutter Button (wakes camera if paused)
                    Box(
                        modifier = Modifier
                            .size(78.dp)
                            .clip(CircleShape)
                            .border(
                                2.5.dp,
                                if (isCameraPaused) AmberGlow.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.92f),
                                CircleShape
                            )
                            .padding(6.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isExtracting -> PaperIvory.copy(alpha = 0.65f)
                                    isCameraPaused -> AmberGlow.copy(alpha = 0.90f)
                                    else -> PaperIvory
                                }
                            )
                            .clickable(enabled = !isExtracting) {
                                if (isCameraPaused) {
                                    isCameraPaused = false
                                    interactionNonce++
                                } else {
                                    interactionNonce++
                                    cameraController.capturePhoto(
                                        onBitmapCaptured = onCapturedBitmap,
                                        onError = onShowMessage
                                    )
                                }
                            }
                            .testTag("capture_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isExtracting) {
                            CircularProgressIndicator(
                                color = InkNavyDeep,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(26.dp)
                            )
                        } else {
                            Icon(
                                imageVector = if (isCameraPaused) Icons.Rounded.Videocam else Icons.Rounded.CameraAlt,
                                contentDescription = stringResource(
                                    if (isCameraPaused) {
                                        if (isBengaliUi) R.string.camera_wake_cd_bn else R.string.camera_wake_cd_en
                                    } else {
                                        if (isBengaliUi) R.string.capture_cd_bn else R.string.capture_cd_en
                                    }
                                ),
                                tint = InkNavyDeep,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    if (latestScan != null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onOpenLatestScan(latestScan) }
                                .padding(8.dp)
                                .testTag("latest_scan_quick_button")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                val thumbFile = latestScan.imagePath?.let { File(it) }
                                if (thumbFile != null && thumbFile.exists()) {
                                    AsyncImage(
                                        model = thumbFile,
                                        contentDescription = latestScan.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = latestScan.extractedText.take(2),
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(5.dp))
                            Text(
                                text = if (isBengaliUi) "শেষ স্ক্যান" else "Last",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.90f)
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(66.dp))
                    }
                }
            }
        }

        // Real-Time Extracting Progress Overlay (genuine percent + stage + Cancel)
        AnimatedVisibility(
            visible = scanUiState is ScanUiState.Extracting,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            val extracting = scanUiState as? ScanUiState.Extracting
            if (extracting != null) {
                BackHandler(enabled = true) {
                    onCancelScan()
                }
                val realPercent = extracting.progressPercent.coerceIn(0, 100)
                val targetFraction = realPercent / 100f
                val animatedFraction by animateFloatAsState(
                    targetValue = targetFraction,
                    animationSpec = tween(durationMillis = 180),
                    label = "ocr_real_progress"
                )
                val stageText = stringResource(
                    when (extracting.stage) {
                        OcrStage.PREPARING_PAGE ->
                            if (isBengaliUi) R.string.ocr_stage_preparing_bn else R.string.ocr_stage_preparing_en
                        OcrStage.DETECTING_TABLES ->
                            if (isBengaliUi) R.string.ocr_stage_tables_bn else R.string.ocr_stage_tables_en
                        OcrStage.RECOGNIZING_TEXT ->
                            if (isBengaliUi) R.string.ocr_stage_recognizing_bn else R.string.ocr_stage_recognizing_en
                        OcrStage.REFINING_LINES ->
                            if (isBengaliUi) R.string.ocr_stage_refining_bn else R.string.ocr_stage_refining_en
                        OcrStage.EXTRACTING_FIGURES ->
                            if (isBengaliUi) R.string.ocr_stage_figures_bn else R.string.ocr_stage_figures_en
                        OcrStage.FORMATTING_LAYOUT ->
                            if (isBengaliUi) R.string.ocr_stage_formatting_bn else R.string.ocr_stage_formatting_en
                    }
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.74f))
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        tonalElevation = 4.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 400.dp)
                            .testTag("extracting_progress_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(84.dp)
                            ) {
                                CircularProgressIndicator(
                                    progress = { animatedFraction },
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    strokeWidth = 7.dp,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Text(
                                    text = "$realPercent%",
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.testTag("extracting_percent_text")
                                )
                            }

                            Text(
                                text = stringResource(
                                    when (extracting.mode) {
                                        OcrMode.OFFLINE_BENGALI_MIXED ->
                                            if (isBengaliUi) R.string.extracting_bn_en_bn else R.string.extracting_bn_en_en
                                        OcrMode.OFFLINE_BENGALI ->
                                            if (isBengaliUi) R.string.extracting_bn_only_bn else R.string.extracting_bn_only_en
                                        OcrMode.OFFLINE_ENGLISH ->
                                            if (isBengaliUi) R.string.extracting_en_only_bn else R.string.extracting_en_only_en
                                    }
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center
                            )

                            Text(
                                text = stageText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.testTag("extracting_stage_text")
                            )

                            LinearProgressIndicator(
                                progress = { animatedFraction },
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )

                            if (extracting.totalPages > 1) {
                                Text(
                                    text = stringResource(
                                        if (isBengaliUi) R.string.extracting_page_progress_bn else R.string.extracting_page_progress_en,
                                        extracting.currentPage,
                                        extracting.totalPages
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center
                                )
                            }

                            Spacer(modifier = Modifier.height(2.dp))

                            OutlinedButton(
                                onClick = onCancelScan,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("cancel_scan_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.StopCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(
                                        if (isBengaliUi) R.string.cancel_scan_bn else R.string.cancel_scan_en
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }

        // Empty Text Detected / Error Dialog Overlay
        val errorMessage = when (scanUiState) {
            is ScanUiState.EmptyDetected -> stringResource(
                if (isBengaliUi) R.string.no_text_found_bn else R.string.no_text_found_en
            )
            is ScanUiState.Error -> scanUiState.message
            else -> null
        }

        AnimatedVisibility(
            visible = errorMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            if (errorMessage != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.68f))
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        tonalElevation = 4.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 420.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center
                            )
                            Button(
                                onClick = onDismissErrorOrEmpty,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("retry_scan_button")
                            ) {
                                Text(
                                    stringResource(
                                        if (isBengaliUi) R.string.retry_bn else R.string.retry_en
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OcrModePillSelector(
    isBengaliUi: Boolean,
    ocrMode: OcrMode,
    onSelectMode: (OcrMode) -> Unit,
    darkOverlay: Boolean
) {
    val containerColor = if (darkOverlay) {
        Color(0xA60D151B)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val borderStroke = if (darkOverlay) {
        BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Surface(
        shape = CircleShape,
        color = containerColor,
        border = borderStroke
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ModeChipItem(
                selected = ocrMode == OcrMode.OFFLINE_BENGALI_MIXED,
                label = stringResource(if (isBengaliUi) R.string.mode_bn_en_bn else R.string.mode_bn_en_en),
                darkOverlay = darkOverlay,
                onClick = { onSelectMode(OcrMode.OFFLINE_BENGALI_MIXED) },
                modifier = Modifier.testTag("mode_bn_en_chip")
            )
            ModeChipItem(
                selected = ocrMode == OcrMode.OFFLINE_BENGALI,
                label = stringResource(if (isBengaliUi) R.string.mode_bn_only_bn else R.string.mode_bn_only_en),
                darkOverlay = darkOverlay,
                onClick = { onSelectMode(OcrMode.OFFLINE_BENGALI) },
                modifier = Modifier.testTag("mode_bn_only_chip")
            )
            ModeChipItem(
                selected = ocrMode == OcrMode.OFFLINE_ENGLISH,
                label = stringResource(if (isBengaliUi) R.string.mode_en_only_bn else R.string.mode_en_only_en),
                darkOverlay = darkOverlay,
                onClick = { onSelectMode(OcrMode.OFFLINE_ENGLISH) },
                modifier = Modifier.testTag("mode_en_only_chip")
            )
        }
    }
}

@Composable
private fun ModeChipItem(
    selected: Boolean,
    label: String,
    darkOverlay: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = when {
        selected && darkOverlay -> PaperIvory
        selected -> MaterialTheme.colorScheme.primary
        else -> Color.Transparent
    }
    val contentColor = when {
        selected && darkOverlay -> InkNavyDeep
        selected -> MaterialTheme.colorScheme.onPrimary
        darkOverlay -> Color.White.copy(alpha = 0.80f)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = bgColor,
        contentColor = contentColor,
        modifier = modifier.height(36.dp)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CameraPermissionFallbackContent(
    isBengaliUi: Boolean,
    ocrMode: OcrMode,
    appendTargetTitle: String?,
    onCancelAppendMode: () -> Unit,
    onSelectMode: (OcrMode) -> Unit,
    onToggleLanguage: () -> Unit,
    onRequestCamera: () -> Unit,
    onPickPhoto: () -> Unit,
    onPickBatchPhotos: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = FrauncesFontFamily
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = BuildConfig.VERSION_NAME,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FilledTonalButton(
                onClick = onToggleLanguage,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier.testTag("language_toggle_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Translate,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isBengaliUi) "English" else "বাংলা")
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        OcrModePillSelector(
            isBengaliUi = isBengaliUi,
            ocrMode = ocrMode,
            onSelectMode = onSelectMode,
            darkOverlay = false
        )

        if (appendTargetTitle != null) {
            Spacer(modifier = Modifier.height(12.dp))
            AppendPageBanner(
                targetTitle = appendTargetTitle,
                isBengaliUi = isBengaliUi,
                darkOverlay = false,
                onCancel = onCancelAppendMode
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Surface(
            shape = MaterialTheme.shapes.large,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 540.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_scan_hero_1797226564464),
                contentDescription = stringResource(
                    if (isBengaliUi) R.string.camera_perm_title_bn else R.string.camera_perm_title_en
                ),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = stringResource(
                if (isBengaliUi) R.string.camera_perm_title_bn else R.string.camera_perm_title_en
            ),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 500.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = stringResource(
                if (isBengaliUi) R.string.camera_perm_desc_bn else R.string.camera_perm_desc_en
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 500.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = onRequestCamera,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .height(54.dp)
                .testTag("allow_camera_button")
        ) {
            Icon(imageVector = Icons.Rounded.CameraAlt, contentDescription = null)
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(
                    if (isBengaliUi) R.string.allow_camera_bn else R.string.allow_camera_en
                ),
                style = MaterialTheme.typography.titleMedium
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
            onClick = onPickPhoto,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .height(52.dp)
                .testTag("gallery_picker_fallback_button")
        ) {
            Icon(imageVector = Icons.Rounded.PhotoLibrary, contentDescription = null)
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(
                    if (isBengaliUi) R.string.pick_photo_bn else R.string.pick_photo_en
                ),
                style = MaterialTheme.typography.titleSmall
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedButton(
            onClick = onPickBatchPhotos,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .height(52.dp)
                .testTag("batch_gallery_fallback_button")
        ) {
            Icon(imageVector = Icons.Rounded.CollectionsBookmark, contentDescription = null)
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(
                    if (isBengaliUi) R.string.batch_pick_bn else R.string.batch_pick_en
                ),
                style = MaterialTheme.typography.titleSmall
            )
        }
    }
}

@Composable
private fun AppendPageBanner(
    targetTitle: String,
    isBengaliUi: Boolean,
    darkOverlay: Boolean,
    onCancel: () -> Unit
) {
    val bgColor = if (darkOverlay) Color(0xCC241C0F) else MaterialTheme.colorScheme.secondaryContainer
    val borderColor = if (darkOverlay) Color(0x99F59E0B) else MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
    val contentColor = if (darkOverlay) PaperIvory else MaterialTheme.colorScheme.onSecondaryContainer

    Surface(
        shape = CircleShape,
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.NoteAdd,
                contentDescription = null,
                tint = if (darkOverlay) Color(0xFFFBBF24) else MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "${stringResource(if (isBengaliUi) R.string.adding_page_banner_bn else R.string.adding_page_banner_en)} $targetTitle",
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 220.dp)
            )
            IconButton(
                onClick = onCancel,
                modifier = Modifier
                    .size(36.dp)
                    .testTag("cancel_append_mode_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(
                        if (isBengaliUi) R.string.close_cd_bn else R.string.close_cd_en
                    ),
                    tint = contentColor,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun CameraStandbyContent(
    isBengaliUi: Boolean,
    onWakeCamera: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0A1015),
                        InkNavyDeep,
                        Color(0xFF0A1015)
                    )
                )
            )
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = Color(0xCC111A22),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 380.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(AmberGlow.copy(alpha = 0.16f))
                        .border(1.dp, AmberGlow.copy(alpha = 0.45f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BatterySaver,
                        contentDescription = null,
                        tint = AmberGlow,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Text(
                    text = stringResource(
                        if (isBengaliUi) R.string.camera_standby_title_bn else R.string.camera_standby_title_en
                    ),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = stringResource(
                        if (isBengaliUi) R.string.camera_standby_desc_bn else R.string.camera_standby_desc_en
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center
                )

                Button(
                    onClick = onWakeCamera,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AmberGlow,
                        contentColor = InkNavyDeep
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("wake_camera_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (isBengaliUi) R.string.camera_wake_cd_bn else R.string.camera_wake_cd_en
                        ),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }
        }
    }
}

