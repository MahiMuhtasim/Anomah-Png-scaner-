package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.export.ExportUtils
import com.example.data.local.OcrMode
import com.example.data.preferences.ReaderColorTheme
import com.example.data.preferences.ReaderFontStyle
import com.example.ui.AiHelperAction
import com.example.ui.AiHelperState
import com.example.ui.ScanUiState
import com.example.ui.components.AddPageSourceDialog
import com.example.ui.components.OfflineExportDialog
import com.example.ui.components.ProofImageViewerCard
import com.example.ui.components.ReaderAppearancePanel
import com.example.ui.components.buildEditorialOutputAnnotatedString
import com.example.ui.components.readerFontFamily
import com.example.ui.components.rememberReaderPalette
import com.example.ui.theme.FrauncesFontFamily
import com.example.ui.theme.NotoBengaliFontFamily
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

fun copyTextToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
fun ScanResultScreen(
    result: ScanUiState.Result,
    isBengaliUi: Boolean,
    readerColorTheme: ReaderColorTheme,
    readerFontStyle: ReaderFontStyle,
    onTitleChange: (String) -> Unit,
    onTextChange: (String) -> Unit,
    onSelectReaderColorTheme: (ReaderColorTheme) -> Unit,
    onSelectReaderFontStyle: (ReaderFontStyle) -> Unit,
    onAddPageCamera: () -> Unit,
    onAddPageGalleryUri: (Uri) -> Unit,
    onRunAiHelper: (AiHelperAction) -> Unit,
    onClearAiHelper: () -> Unit,
    onDelete: (Long) -> Unit,
    onClose: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onClose() }

    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var isEditing by remember { mutableStateOf(false) }
    var showProofImage by remember { mutableStateOf(false) }
    var showAppearancePanel by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showAddPageDialog by remember { mutableStateOf(false) }

    var fontSizeSp by remember { mutableFloatStateOf(17f) }
    var isSpeaking by remember { mutableStateOf(false) }
    var ttsReady by remember { mutableStateOf(false) }

    val activePalette = rememberReaderPalette(readerColorTheme)
    val activeFontFamily = readerFontFamily(readerFontStyle)

    val savedSuccessMsg = stringResource(
        if (isBengaliUi) R.string.export_saved_bn else R.string.export_saved_en
    )
    val copiedMsg = stringResource(
        if (isBengaliUi) R.string.copied_toast_bn else R.string.copied_toast_en
    )

    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    ExportUtils.writePdfToUri(
                        context = context,
                        uri = uri,
                        title = result.title,
                        text = result.text,
                        fontStyle = readerFontStyle
                    )
                }.onSuccess {
                    onShowMessage(savedSuccessMsg)
                }.onFailure { err ->
                    onShowMessage(err.localizedMessage ?: "PDF export failed.")
                }
            }
        }
    }

    val saveTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    ExportUtils.writeTxtToUri(context, uri, result.text)
                }.onSuccess {
                    onShowMessage(savedSuccessMsg)
                }.onFailure { err ->
                    onShowMessage(err.localizedMessage ?: "TXT export failed.")
                }
            }
        }
    }

    val addPageGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onAddPageGalleryUri(uri)
        }
    }

    val tts = remember {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
        }
        engine
    }

    DisposableEffect(Unit) {
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }

    val wordCount = remember(result.text) {
        result.text.trim().split(Regex("\\s+")).count { it.isNotBlank() }
    }

    val hasProofImage = remember(result.imagePath) {
        result.imagePath?.let { File(it).exists() } == true
    }

    val styledReadText = remember(
        result.text,
        fontSizeSp,
        activePalette.accentColor,
        activePalette.mutedInkColor
    ) {
        buildEditorialOutputAnnotatedString(
            text = result.text,
            baseFontSizeSp = fontSizeSp,
            accentColor = activePalette.accentColor,
            mutedColor = activePalette.mutedInkColor
        )
    }

    if (showExportDialog) {
        OfflineExportDialog(
            isBengaliUi = isBengaliUi,
            onDismiss = { showExportDialog = false },
            onSavePdf = {
                savePdfLauncher.launch(ExportUtils.sanitizeFileName(result.title, "pdf"))
            },
            onSharePdf = {
                scope.launch {
                    runCatching {
                        ExportUtils.sharePdfFile(
                            context = context,
                            title = result.title,
                            text = result.text,
                            fontStyle = readerFontStyle
                        )
                    }.onFailure { err ->
                        onShowMessage(err.localizedMessage ?: "Unable to share PDF.")
                    }
                }
            },
            onSaveTxt = {
                saveTxtLauncher.launch(ExportUtils.sanitizeFileName(result.title, "txt"))
            },
            onShareTxt = {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    putExtra(Intent.EXTRA_TEXT, result.text)
                    putExtra(Intent.EXTRA_TITLE, result.title)
                    type = "text/plain"
                }
                context.startActivity(Intent.createChooser(sendIntent, result.title))
            }
        )
    }

    if (showAddPageDialog) {
        AddPageSourceDialog(
            isBengaliUi = isBengaliUi,
            onDismiss = { showAddPageDialog = false },
            onUseCamera = onAddPageCamera,
            onUseGallery = {
                addPageGalleryLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Editorial Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("result_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(
                            if (isBengaliUi) R.string.close_cd_bn else R.string.close_cd_en
                        )
                    )
                }
                Column {
                    Text(
                        text = stringResource(
                            if (isBengaliUi) R.string.result_title_bn else R.string.result_title_en
                        ),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = FrauncesFontFamily
                        )
                    )
                    Text(
                        text = if (isBengaliUi) {
                            "$wordCount শব্দ • ${result.text.length} অক্ষর"
                        } else {
                            "$wordCount words • ${result.text.length} chars"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = when (result.mode) {
                            OcrMode.OFFLINE_BENGALI_MIXED ->
                                if (isBengaliUi) "বাংলা+EN" else "BN+EN"
                            OcrMode.OFFLINE_BENGALI ->
                                if (isBengaliUi) "বাংলা" else "Bangla"
                            OcrMode.OFFLINE_ENGLISH ->
                                if (isBengaliUi) "ইংরেজি" else "English"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }

                IconButton(
                    onClick = { onDelete(result.recordId) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("result_delete_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(
                            if (isBengaliUi) R.string.delete_cd_bn else R.string.delete_cd_en
                        ),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        HorizontalDivider(
            thickness = 0.75.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )

        // Scrollable Editorial Reading Surface
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Title & Thumbnail Strip
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val imgFile = result.imagePath?.let { File(it) }
                    if (imgFile != null && imgFile.exists()) {
                        Surface(
                            onClick = { showProofImage = !showProofImage },
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            AsyncImage(
                                model = imgFile,
                                contentDescription = result.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(50.dp)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = result.title,
                        onValueChange = onTitleChange,
                        placeholder = {
                            Text(
                                stringResource(
                                    if (isBengaliUi) R.string.scan_title_hint_bn else R.string.scan_title_hint_en
                                ),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        textStyle = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = activeFontFamily
                        ),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedBorderColor = Color.Transparent,
                            focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                            unfocusedContainerColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("result_title_input")
                    )
                }
            }

            // Reader Mode, Proof Image, Accessibility Color & Typography Controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(modifier = Modifier.padding(3.dp)) {
                        ToolbarSwitchChip(
                            selected = !isEditing,
                            label = stringResource(
                                if (isBengaliUi) R.string.select_mode_bn else R.string.select_mode_en
                            ),
                            icon = Icons.Rounded.TextFields,
                            onClick = { isEditing = false },
                            modifier = Modifier.testTag("select_mode_chip")
                        )
                        ToolbarSwitchChip(
                            selected = isEditing,
                            label = stringResource(
                                if (isBengaliUi) R.string.edit_mode_bn else R.string.edit_mode_en
                            ),
                            icon = Icons.Rounded.Edit,
                            onClick = { isEditing = true },
                            modifier = Modifier.testTag("edit_mode_chip")
                        )
                    }
                }

                if (hasProofImage) {
                    Surface(
                        onClick = { showProofImage = !showProofImage },
                        shape = CircleShape,
                        color = if (showProofImage) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            0.75.dp,
                            if (showProofImage) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .height(40.dp)
                            .testTag("proof_view_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Image,
                                contentDescription = null,
                                tint = if (showProofImage) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (isBengaliUi) R.string.proof_view_bn else R.string.proof_view_en
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (showProofImage) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Colorblind-Friendly Palette & Standard Font Style Toggle
                Surface(
                    onClick = { showAppearancePanel = !showAppearancePanel },
                    shape = CircleShape,
                    color = if (showAppearancePanel) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        0.75.dp,
                        if (showAppearancePanel) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .height(40.dp)
                        .testTag("reader_appearance_toggle")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(15.dp)
                                .clip(CircleShape)
                                .background(activePalette.paperColor)
                                .border(1.5.dp, activePalette.inkColor, CircleShape)
                        )
                        Icon(
                            imageVector = Icons.Rounded.Palette,
                            contentDescription = null,
                            tint = if (showAppearancePanel) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = stringResource(
                                if (isBengaliUi) R.string.reader_color_bn else R.string.reader_color_en
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (showAppearancePanel) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Typography Size Adjuster
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { fontSizeSp = (fontSizeSp - 2f).coerceAtLeast(13f) },
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Text("A-", style = MaterialTheme.typography.labelMedium)
                        }
                        TextButton(
                            onClick = { fontSizeSp = (fontSizeSp + 2f).coerceAtMost(26f) },
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Text("A+", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            // Expandable Reader Colorblind-Safe Theme & Typeface Panel
            AnimatedVisibility(visible = showAppearancePanel) {
                ReaderAppearancePanel(
                    selectedTheme = readerColorTheme,
                    selectedFontStyle = readerFontStyle,
                    isBengaliUi = isBengaliUi,
                    onSelectTheme = onSelectReaderColorTheme,
                    onSelectFontStyle = onSelectReaderFontStyle
                )
            }

            // Collapsible Split Photo Proof-View
            AnimatedVisibility(visible = showProofImage && result.imagePath != null) {
                result.imagePath?.let { path ->
                    ProofImageViewerCard(
                        imagePath = path,
                        title = result.title,
                        isBengaliUi = isBengaliUi
                    )
                }
            }

            // Main Book Text Paper Sheet (Adaptive Reader Theme + Standard Book Typography)
            Surface(
                shape = MaterialTheme.shapes.large,
                color = activePalette.paperColor,
                border = BorderStroke(1.dp, activePalette.borderColor),
                tonalElevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (!isEditing) {
                        Text(
                            text = stringResource(
                                if (isBengaliUi) R.string.select_tip_bn else R.string.select_tip_en
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = activePalette.mutedInkColor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(activePalette.headerBgColor)
                                .padding(horizontal = 20.dp, vertical = 8.dp)
                        )
                        HorizontalDivider(
                            thickness = 0.75.dp,
                            color = activePalette.borderColor
                        )
                    }

                    if (isEditing) {
                        OutlinedTextField(
                            value = result.text,
                            onValueChange = onTextChange,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = activeFontFamily,
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * 1.64f).sp,
                                letterSpacing = 0.15.sp
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = activePalette.inkColor,
                                unfocusedTextColor = activePalette.inkColor,
                                cursorColor = activePalette.accentColor,
                                unfocusedBorderColor = Color.Transparent,
                                focusedBorderColor = activePalette.accentColor.copy(alpha = 0.45f),
                                unfocusedContainerColor = Color.Transparent,
                                focusedContainerColor = Color.Transparent
                            ),
                            shape = MaterialTheme.shapes.large,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp)
                                .testTag("result_text_editor")
                        )
                    } else {
                        SelectionContainer {
                            Text(
                                text = styledReadText,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontFamily = activeFontFamily,
                                    fontSize = fontSizeSp.sp,
                                    lineHeight = (fontSizeSp * 1.68f).sp,
                                    letterSpacing = 0.15.sp
                                ),
                                color = activePalette.inkColor,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 22.dp, vertical = 20.dp)
                                    .testTag("result_selectable_text")
                            )
                        }
                    }
                }
            }

            // Optional Online AI Tools Strip
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.7f),
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isBengaliUi) "ঐচ্ছিক অনলাইন সহায়তা" else "Optional Online Tools",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OnlineToolPill(
                            label = stringResource(
                                if (isBengaliUi) R.string.proofread_bn else R.string.proofread_en
                            ),
                            icon = Icons.Rounded.AutoFixHigh,
                            onClick = { onRunAiHelper(AiHelperAction.PROOFREAD) },
                            modifier = Modifier.testTag("ai_proofread_chip")
                        )
                        OnlineToolPill(
                            label = stringResource(
                                if (isBengaliUi) R.string.summarize_bn else R.string.summarize_en
                            ),
                            icon = Icons.Rounded.Summarize,
                            onClick = { onRunAiHelper(AiHelperAction.SUMMARIZE) },
                            modifier = Modifier.testTag("ai_summarize_chip")
                        )
                        OnlineToolPill(
                            label = stringResource(
                                if (isBengaliUi) R.string.translate_bn else R.string.translate_en
                            ),
                            icon = Icons.Rounded.Translate,
                            onClick = { onRunAiHelper(AiHelperAction.TRANSLATE) },
                            modifier = Modifier.testTag("ai_translate_chip")
                        )
                    }
                }
            }

            // AI Helper Result Card
            AnimatedVisibility(
                visible = result.aiHelperState !is AiHelperState.Idle,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
            ) {
                AiHelperResultCard(
                    state = result.aiHelperState,
                    isBengaliUi = isBengaliUi,
                    onApplyToEditor = { corrected ->
                        onTextChange(corrected)
                        onClearAiHelper()
                        onShowMessage(
                            if (isBengaliUi) "শুদ্ধ করা লেখাটি এডিটরে বসানো হয়েছে!"
                            else "Applied corrected text!"
                        )
                    },
                    onCopy = { text ->
                        copyTextToClipboard(context, "Anomah Lens", text)
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onShowMessage(copiedMsg)
                    },
                    onDismiss = onClearAiHelper
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
        }

        HorizontalDivider(
            thickness = 0.75.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )

        // Bottom Sticky Listen / Add Page / Offline Export / Copy Dock
        Surface(
            tonalElevation = 0.dp,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = {
                        if (!ttsReady) {
                            onShowMessage(
                                if (isBengaliUi) "ভয়েস ইঞ্জিন প্রস্তুত হচ্ছে…"
                                else "Speech engine is initializing…"
                            )
                            return@FilledTonalIconButton
                        }
                        if (isSpeaking) {
                            tts.stop()
                            isSpeaking = false
                        } else {
                            val hasBn = result.text.any { it in '\u0980'..'\u09FF' }
                            val locale = if (hasBn) Locale("bn", "BD") else Locale.US
                            tts.language = locale
                            tts.speak(
                                result.text.take(3500),
                                TextToSpeech.QUEUE_FLUSH,
                                null,
                                "anomah_lens_tts"
                            )
                            isSpeaking = true
                        }
                    },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("listen_button")
                ) {
                    Icon(
                        imageVector = if (isSpeaking) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                        contentDescription = stringResource(
                            if (isBengaliUi) {
                                if (isSpeaking) R.string.stop_listen_bn else R.string.listen_bn
                            } else {
                                if (isSpeaking) R.string.stop_listen_en else R.string.listen_en
                            }
                        )
                    )
                }

                FilledTonalIconButton(
                    onClick = { showAddPageDialog = true },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("add_page_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NoteAdd,
                        contentDescription = stringResource(
                            if (isBengaliUi) R.string.add_page_bn else R.string.add_page_en
                        )
                    )
                }

                FilledTonalIconButton(
                    onClick = { showExportDialog = true },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("export_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileDownload,
                        contentDescription = stringResource(
                            if (isBengaliUi) R.string.export_bn else R.string.export_en
                        )
                    )
                }

                Button(
                    onClick = {
                        copyTextToClipboard(context, result.title, result.text)
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onShowMessage(copiedMsg)
                    },
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("copy_all_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (isBengaliUi) R.string.copy_all_bn else R.string.copy_all_en
                        ),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
            }
        }
    }
}

@Composable
private fun OnlineToolPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.height(36.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun ToolbarSwitchChip(
    selected: Boolean,
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.height(34.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(15.dp))
            Text(text = label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

@Composable
private fun AiHelperResultCard(
    state: AiHelperState,
    isBengaliUi: Boolean,
    onApplyToEditor: (String) -> Unit,
    onCopy: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    val headerText = when (state) {
                        is AiHelperState.Loading -> stringResource(
                            if (isBengaliUi) R.string.ai_transforming_bn else R.string.ai_transforming_en
                        )
                        is AiHelperState.Streaming -> aiActionLabel(state.action, isBengaliUi)
                        is AiHelperState.Success -> aiActionLabel(state.action, isBengaliUi)
                        is AiHelperState.Error -> "Error"
                        AiHelperState.Idle -> ""
                    }
                    Text(
                        text = headerText,
                        style = MaterialTheme.typography.titleSmall
                    )
                }

                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(
                            if (isBengaliUi) R.string.close_cd_bn else R.string.close_cd_en
                        ),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            when (state) {
                is AiHelperState.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(
                            text = stringResource(
                                if (isBengaliUi) R.string.ai_transforming_bn else R.string.ai_transforming_en
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                is AiHelperState.Streaming -> {
                    Text(
                        text = state.partialText,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = NotoBengaliFontFamily)
                    )
                }

                is AiHelperState.Success -> {
                    SelectionContainer {
                        Text(
                            text = state.text,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = NotoBengaliFontFamily)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (state.action == AiHelperAction.PROOFREAD || state.action == AiHelperAction.TRANSLATE) {
                            TextButton(onClick = { onApplyToEditor(state.text) }) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    stringResource(
                                        if (isBengaliUi) R.string.apply_text_bn else R.string.apply_text_en
                                    )
                                )
                            }
                        }
                        TextButton(onClick = { onCopy(state.text) }) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isBengaliUi) "কপি করুন" else "Copy")
                        }
                    }
                }

                is AiHelperState.Error -> {
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                AiHelperState.Idle -> Unit
            }
        }
    }
}

@Composable
private fun aiActionLabel(action: AiHelperAction, isBengaliUi: Boolean): String = when (action) {
    AiHelperAction.PROOFREAD -> stringResource(
        if (isBengaliUi) R.string.proofread_bn else R.string.proofread_en
    )
    AiHelperAction.SUMMARIZE -> stringResource(
        if (isBengaliUi) R.string.summarize_bn else R.string.summarize_en
    )
    AiHelperAction.TRANSLATE -> stringResource(
        if (isBengaliUi) R.string.translate_bn else R.string.translate_en
    )
}
