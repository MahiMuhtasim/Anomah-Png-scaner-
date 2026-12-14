package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.OfflineBolt
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.OcrMode
import com.example.data.local.ScanRecord
import com.example.ui.ScanUiState
import com.example.ui.components.CameraScannerView
import com.example.ui.components.rememberCameraCaptureController
import java.io.File

@Composable
fun ScannerScreen(
    isBengaliUi: Boolean,
    ocrMode: OcrMode,
    scanUiState: ScanUiState,
    latestScan: ScanRecord?,
    onSelectMode: (OcrMode) -> Unit,
    onToggleLanguage: () -> Unit,
    onCapturedBitmap: (Bitmap) -> Unit,
    onPickedPhotoUri: (Uri) -> Unit,
    onOpenLatestScan: (ScanRecord) -> Unit,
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

    val cameraController = rememberCameraCaptureController()
    val isExtracting = scanUiState is ScanUiState.Extracting

    Box(modifier = modifier.fillMaxSize()) {
        if (hasCameraPermission) {
            CameraScannerView(
                controller = cameraController,
                torchEnabled = torchEnabled,
                isScanning = isExtracting,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            CameraPermissionFallbackContent(
                isBengaliUi = isBengaliUi,
                ocrMode = ocrMode,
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
                modifier = Modifier.fillMaxSize()
            )
        }

        // Top HUD Controls (Mode Switcher, Torch, Language Toggle) when Camera is active
        if (hasCameraPermission) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Torch button
                    IconButton(
                        onClick = { torchEnabled = !torchEnabled },
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.52f),
                            contentColor = if (torchEnabled) MaterialTheme.colorScheme.secondary else Color.White
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("torch_button")
                    ) {
                        Icon(
                            imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                            contentDescription = stringResource(
                                if (isBengaliUi) R.string.flash_cd_bn else R.string.flash_cd_en
                            )
                        )
                    }

                    // Mode Switcher Pill
                    OcrModePillSelector(
                        isBengaliUi = isBengaliUi,
                        ocrMode = ocrMode,
                        onSelectMode = onSelectMode,
                        darkOverlay = true
                    )

                    // Language Toggle
                    Surface(
                        onClick = onToggleLanguage,
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.52f),
                        contentColor = Color.White,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("language_toggle_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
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

                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.48f),
                    contentColor = Color.White
                ) {
                    Text(
                        text = stringResource(
                            if (isBengaliUi) {
                                if (ocrMode == OcrMode.AI_MULTILINGUAL) R.string.mode_ai_hint_bn
                                else R.string.mode_offline_hint_bn
                            } else {
                                if (ocrMode == OcrMode.AI_MULTILINGUAL) R.string.mode_ai_hint_en
                                else R.string.mode_offline_hint_en
                            }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Bottom Camera Capture Dock
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.72f)
                            )
                        )
                    )
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(
                        if (isBengaliUi) R.string.camera_guide_bn else R.string.camera_guide_en
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.92f),
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 420.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Gallery Picker Button
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(enabled = !isExtracting) {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                            .padding(8.dp)
                            .testTag("gallery_picker_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = stringResource(
                                    if (isBengaliUi) R.string.gallery_bn else R.string.gallery_en
                                ),
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(
                                if (isBengaliUi) R.string.gallery_bn else R.string.gallery_en
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }

                    // Primary Shutter Button
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(CircleShape)
                            .border(3.5.dp, Color.White, CircleShape)
                            .padding(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (isExtracting) MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)
                                else MaterialTheme.colorScheme.secondary
                            )
                            .clickable(enabled = !isExtracting) {
                                cameraController.capturePhoto(
                                    onBitmapCaptured = onCapturedBitmap,
                                    onError = onShowMessage
                                )
                            }
                            .testTag("capture_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isExtracting) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(28.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = stringResource(
                                    if (isBengaliUi) R.string.capture_cd_bn else R.string.capture_cd_en
                                ),
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }

                    // Latest Scan Quick Open Thumbnail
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
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.5.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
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
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (isBengaliUi) "শেষ স্ক্যান" else "Last",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(66.dp))
                    }
                }
            }
        }

        // Extracting Progress Overlay (shows live streaming text!)
        AnimatedVisibility(
            visible = scanUiState is ScanUiState.Extracting,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            val extracting = scanUiState as? ScanUiState.Extracting
            if (extracting != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.78f))
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 6.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 480.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(38.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (isBengaliUi) {
                                        if (extracting.mode == OcrMode.AI_MULTILINGUAL) R.string.extracting_ai_bn
                                        else R.string.extracting_offline_bn
                                    } else {
                                        if (extracting.mode == OcrMode.AI_MULTILINGUAL) R.string.extracting_ai_en
                                        else R.string.extracting_offline_en
                                    }
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center
                            )
                            if (extracting.partialText.isNotBlank()) {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 180.dp)
                                ) {
                                    Text(
                                        text = extracting.partialText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier
                                            .verticalScroll(rememberScrollState())
                                            .padding(12.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Empty Text Detected / Error Dialog Overlay
        val errorMessage = when (scanUiState) {
            is ScanUiState.EmptyDetected -> {
                val base = stringResource(
                    if (isBengaliUi) R.string.no_text_found_bn else R.string.no_text_found_en
                )
                if (scanUiState.mode == OcrMode.OFFLINE_ENGLISH) {
                    "$base\n\n${
                        stringResource(
                            if (isBengaliUi) R.string.offline_bangla_tip_bn
                            else R.string.offline_bangla_tip_en
                        )
                    }"
                } else {
                    base
                }
            }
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
                        tonalElevation = 6.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 440.dp)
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
                                modifier = Modifier.size(38.dp)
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
        Color.Black.copy(alpha = 0.56f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    Surface(
        shape = CircleShape,
        color = containerColor
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ModeChipItem(
                selected = ocrMode == OcrMode.AI_MULTILINGUAL,
                label = stringResource(if (isBengaliUi) R.string.mode_ai_bn else R.string.mode_ai_en),
                icon = Icons.Rounded.AutoAwesome,
                selectedColor = MaterialTheme.colorScheme.secondary,
                darkOverlay = darkOverlay,
                onClick = { onSelectMode(OcrMode.AI_MULTILINGUAL) },
                modifier = Modifier.testTag("mode_ai_chip")
            )
            ModeChipItem(
                selected = ocrMode == OcrMode.OFFLINE_ENGLISH,
                label = stringResource(if (isBengaliUi) R.string.mode_offline_bn else R.string.mode_offline_en),
                icon = Icons.Rounded.OfflineBolt,
                selectedColor = MaterialTheme.colorScheme.tertiary,
                darkOverlay = darkOverlay,
                onClick = { onSelectMode(OcrMode.OFFLINE_ENGLISH) },
                modifier = Modifier.testTag("mode_offline_chip")
            )
        }
    }
}

@Composable
private fun ModeChipItem(
    selected: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selectedColor: Color,
    darkOverlay: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (selected) selectedColor else Color.Transparent
    val contentColor = when {
        selected -> Color.White
        darkOverlay -> Color.White.copy(alpha = 0.85f)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = bgColor,
        contentColor = contentColor,
        modifier = modifier.height(40.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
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
    onSelectMode: (OcrMode) -> Unit,
    onToggleLanguage: () -> Unit,
    onRequestCamera: () -> Unit,
    onPickPhoto: () -> Unit,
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
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary
            )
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

        Spacer(modifier = Modifier.height(20.dp))

        Image(
            painter = painterResource(id = R.drawable.img_scan_hero_1797226564464),
            contentDescription = stringResource(
                if (isBengaliUi) R.string.camera_perm_title_bn else R.string.camera_perm_title_en
            ),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 540.dp)
                .height(210.dp)
                .clip(MaterialTheme.shapes.large)
        )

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
    }
}
