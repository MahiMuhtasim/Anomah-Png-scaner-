package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.example.data.local.DocumentBlock
import com.example.data.local.FigureDocumentParser
import com.example.data.local.FigureRenderMode
import com.example.data.local.InlineFigureRef
import com.example.data.local.NoteOutputItem
import com.example.data.local.NoteOutputKind
import com.example.data.local.OcrMode
import com.example.data.preferences.ReaderColorTheme
import com.example.data.preferences.ReaderFontStyle
import com.example.ui.AiHelperAction
import com.example.ui.ScanUiState
import com.example.ui.components.AddPageSourceDialog
import com.example.ui.components.BorderedTableCard
import com.example.ui.components.FigurePreviewDialog
import com.example.ui.components.InlineFigureCard
import com.example.ui.components.OfflineExportDialog
import com.example.ui.components.OutputsStudioPanel
import com.example.ui.components.ReaderAppearancePanel
import com.example.ui.components.SourcesWorkspacePanel
import com.example.ui.components.StandaloneFiguresStrip
import com.example.ui.components.WorkspaceLayer
import com.example.ui.components.WorkspaceTabBar
import com.example.ui.components.buildEditorialOutputAnnotatedString
import com.example.ui.components.readerFontFamily
import com.example.ui.components.rememberReaderPalette
import com.example.ui.theme.FrauncesFontFamily
import com.example.ui.theme.NotoBengaliFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

fun copyTextToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun splitTextForTts(text: String, maxChunkChars: Int = 3400): List<String> {
    val cleaned = text.trim()
    if (cleaned.isEmpty()) return emptyList()
    if (cleaned.length <= maxChunkChars) return listOf(cleaned)
    val chunks = mutableListOf<String>()
    var start = 0
    while (start < cleaned.length) {
        val remaining = cleaned.length - start
        if (remaining <= maxChunkChars) {
            chunks.add(cleaned.substring(start).trim())
            break
        }
        val windowEnd = start + maxChunkChars
        var splitAt = -1
        for (i in windowEnd downTo start + (maxChunkChars / 2)) {
            val ch = cleaned[i]
            if (ch == '\n' || ch == '।' || ch == '.' || ch == '?' || ch == '!') {
                splitAt = i + 1
                break
            }
        }
        if (splitAt <= start) {
            for (i in windowEnd downTo start + (maxChunkChars / 2)) {
                if (cleaned[i].isWhitespace()) {
                    splitAt = i + 1
                    break
                }
            }
        }
        if (splitAt <= start) splitAt = windowEnd
        val part = cleaned.substring(start, splitAt).trim()
        if (part.isNotEmpty()) chunks.add(part)
        start = splitAt
    }
    return chunks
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
    onAddPagesGalleryUris: (List<Uri>) -> Unit = { uris -> uris.firstOrNull()?.let(onAddPageGalleryUri) },
    onRunAiHelper: (AiHelperAction) -> Unit,
    onClearAiHelper: () -> Unit,
    onRecordOutput: (NoteOutputKind, String, String?, String?) -> Unit = { _, _, _, _ -> },
    onDeleteOutput: (String) -> Unit = {},
    onDelete: (Long) -> Unit,
    onToggleFigureMode: (String, FigureRenderMode) -> Unit = { _, _ -> },
    onRemoveFigure: (String) -> Unit = {},
    onClose: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onClose() }

    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var activeLayer by remember(result.recordId) { mutableStateOf(WorkspaceLayer.NOTE) }
    var isEditing by remember(result.recordId) { mutableStateOf(false) }
    var editorText by remember(result.recordId, isEditing) {
        mutableStateOf(
            if (isEditing) FigureDocumentParser.toPlainReadableText(result.text, isBengaliUi)
            else ""
        )
    }
    var showAppearancePanel by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showAddPageDialog by remember { mutableStateOf(false) }
    var previewingFigureId by remember { mutableStateOf<String?>(null) }
    var isGeneratingExport by remember { mutableStateOf(false) }
    var pendingSaveOutputFile by remember { mutableStateOf<File?>(null) }
    var pendingSaveFigure by remember { mutableStateOf<InlineFigureRef?>(null) }
    var pendingSaveFigureOutput by remember { mutableStateOf<Pair<String, File>?>(null) }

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
    val figureRemovedMsg = stringResource(
        if (isBengaliUi) R.string.figure_removed_toast_bn else R.string.figure_removed_toast_en
    )
    val figureGalleryMsg = stringResource(
        if (isBengaliUi) R.string.figure_saved_gallery_bn else R.string.figure_saved_gallery_en
    )
    val pdfCreatedMsg = stringResource(
        if (isBengaliUi) R.string.output_created_pdf_bn else R.string.output_created_pdf_en
    )
    val txtCreatedMsg = stringResource(
        if (isBengaliUi) R.string.output_created_txt_bn else R.string.output_created_txt_en
    )

    val documentBlocks = remember(result.text) {
        FigureDocumentParser.parseDocumentBlocks(result.text)
    }
    val orderedFigures = remember(documentBlocks) {
        documentBlocks.filterIsInstance<DocumentBlock.FigureBlock>().map { it.figure }
    }
    val readablePlainText = remember(result.text, isBengaliUi) {
        FigureDocumentParser.toPlainReadableText(result.text, isBengaliUi)
    }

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
                        fontStyle = readerFontStyle,
                        isBengaliUi = isBengaliUi
                    )
                    val localCopy = ExportUtils.generatePersistentPdfFile(
                        context = context,
                        recordId = result.recordId,
                        title = result.title,
                        text = result.text,
                        fontStyle = readerFontStyle,
                        isBengaliUi = isBengaliUi
                    )
                    onRecordOutput(
                        NoteOutputKind.PDF_EXPORT,
                        ExportUtils.sanitizeFileName(result.title, "pdf"),
                        localCopy.absolutePath,
                        null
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
                    ExportUtils.writeTxtToUri(context, uri, readablePlainText)
                    val localCopy = ExportUtils.generatePersistentTxtFile(
                        context = context,
                        recordId = result.recordId,
                        title = result.title,
                        text = result.text
                    )
                    onRecordOutput(
                        NoteOutputKind.TXT_EXPORT,
                        ExportUtils.sanitizeFileName(result.title, "txt"),
                        localCopy.absolutePath,
                        null
                    )
                }.onSuccess {
                    onShowMessage(savedSuccessMsg)
                }.onFailure { err ->
                    onShowMessage(err.localizedMessage ?: "TXT export failed.")
                }
            }
        }
    }

    val saveExistingOutputLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val src = pendingSaveOutputFile
        pendingSaveOutputFile = null
        if (uri != null && src != null && src.exists()) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            src.inputStream().use { input -> input.copyTo(out) }
                            out.flush()
                        } ?: error("Unable to open destination.")
                    }
                }.onSuccess {
                    onShowMessage(savedSuccessMsg)
                }.onFailure { err ->
                    onShowMessage(err.localizedMessage ?: "Failed to save file.")
                }
            }
        }
    }

    val saveFigureSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        val fig = pendingSaveFigure
        val pendingOutput = pendingSaveFigureOutput
        pendingSaveFigure = null
        pendingSaveFigureOutput = null
        if (uri != null && fig != null) {
            scope.launch {
                runCatching {
                    ExportUtils.writeFigureToUri(context, uri, fig)
                }.onSuccess {
                    if (pendingOutput != null) {
                        onRecordOutput(
                            NoteOutputKind.IMAGE_DOWNLOAD,
                            pendingOutput.first,
                            pendingOutput.second.absolutePath,
                            null
                        )
                    }
                    onShowMessage(savedSuccessMsg)
                }.onFailure { err ->
                    pendingOutput?.second?.let { f -> runCatching { if (f.exists()) f.delete() } }
                    onShowMessage(err.localizedMessage ?: "Image save failed.")
                }
            }
        } else {
            pendingOutput?.second?.let { f -> runCatching { if (f.exists()) f.delete() } }
        }
    }

    val addPageGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAddPagesGalleryUris(uris)
        }
    }

    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val activeFinalUtteranceId = remember { AtomicReference<String?>(null) }
    val tts = remember {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
        }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                if (utteranceId != null && utteranceId == activeFinalUtteranceId.get()) {
                    mainHandler.post { isSpeaking = false }
                }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (utteranceId != null && utteranceId == activeFinalUtteranceId.get()) {
                    mainHandler.post { isSpeaking = false }
                }
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                if (utteranceId != null && utteranceId == activeFinalUtteranceId.get()) {
                    mainHandler.post { isSpeaking = false }
                }
            }
        })
        engine
    }

    DisposableEffect(Unit) {
        onDispose {
            activeFinalUtteranceId.set(null)
            tts.stop()
            tts.shutdown()
        }
    }

    val wordCount = remember(readablePlainText) {
        readablePlainText.trim().split(Regex("\\s+")).count { it.isNotBlank() }
    }

    val downloadSingleFigure: (Int, InlineFigureRef) -> Unit = { figIndex, fig ->
        scope.launch {
            runCatching {
                ExportUtils.saveFigureToOutputsAndGallery(
                    context = context,
                    recordId = result.recordId,
                    figure = fig,
                    title = result.title,
                    figureIndex = figIndex
                )
            }.onSuccess { (localFile, savedToGallery) ->
                val figLabel = if (isBengaliUi) "চিত্র $figIndex (${localFile.name})" else "Figure $figIndex (${localFile.name})"
                if (savedToGallery) {
                    onRecordOutput(NoteOutputKind.IMAGE_DOWNLOAD, figLabel, localFile.absolutePath, null)
                    onShowMessage(figureGalleryMsg)
                } else {
                    pendingSaveFigure = fig
                    pendingSaveFigureOutput = figLabel to localFile
                    saveFigureSafLauncher.launch(
                        ExportUtils.sanitizeFileName("${result.title}_fig_$figIndex", "png")
                    )
                }
            }.onFailure { err ->
                onShowMessage(err.localizedMessage ?: "Failed to save image.")
            }
        }
    }

    val shareSingleFigure: (Int, InlineFigureRef) -> Unit = { figIndex, fig ->
        scope.launch {
            runCatching {
                ExportUtils.shareFigureImage(context, fig, result.title, figIndex)
            }.onFailure { err ->
                onShowMessage(err.localizedMessage ?: "Unable to share image.")
            }
        }
    }

    val previewingFigureEntry: Pair<Int, InlineFigureRef>? = remember(previewingFigureId, orderedFigures) {
        val targetId = previewingFigureId ?: return@remember null
        orderedFigures.forEachIndexed { index, fig ->
            if (fig.id == targetId) return@remember (index + 1) to fig
        }
        null
    }

    if (previewingFigureEntry != null) {
        val (figIdx, figRef) = previewingFigureEntry
        FigurePreviewDialog(
            figure = figRef,
            figureIndex = figIdx,
            palette = activePalette,
            isBengaliUi = isBengaliUi,
            onToggleMode = { newMode -> onToggleFigureMode(figRef.id, newMode) },
            onDownloadImage = { downloadSingleFigure(figIdx, figRef) },
            onShareImage = { shareSingleFigure(figIdx, figRef) },
            onRemove = {
                previewingFigureId = null
                onRemoveFigure(figRef.id)
                onShowMessage(figureRemovedMsg)
            },
            onDismiss = { previewingFigureId = null }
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
                            fontStyle = readerFontStyle,
                            isBengaliUi = isBengaliUi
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
                    putExtra(Intent.EXTRA_TEXT, readablePlainText)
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
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Editorial Top Bar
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
                            "$wordCount শব্দ • ${readablePlainText.length} অক্ষর"
                        } else {
                            "$wordCount words • ${readablePlainText.length} chars"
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

        // Notebook Header Title Strip
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val coverFile = result.sourcePaths.firstOrNull { File(it).exists() }?.let { File(it) }
                    ?: result.imagePath?.let { File(it) }?.takeIf { it.exists() }
                if (coverFile != null) {
                    Surface(
                        onClick = { activeLayer = WorkspaceLayer.SOURCES },
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.size(48.dp)
                    ) {
                        AsyncImage(
                            model = coverFile,
                            contentDescription = result.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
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

        // 3-Layer NotebookLM Workspace Switcher (Sources | Note | Outputs)
        WorkspaceTabBar(
            activeLayer = activeLayer,
            sourceCount = result.sourcePaths.count { File(it).exists() },
            outputCount = result.outputs.size,
            isBengaliUi = isBengaliUi,
            onSelectLayer = { activeLayer = it }
        )

        HorizontalDivider(
            thickness = 0.75.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )

        // Scrollable Workspace Content
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (activeLayer) {
                WorkspaceLayer.SOURCES -> {
                    SourcesWorkspacePanel(
                        sourcePaths = result.sourcePaths,
                        title = result.title,
                        isBengaliUi = isBengaliUi,
                        onAddPageCamera = onAddPageCamera,
                        onAddPageGallery = {
                            addPageGalleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    )
                }

                WorkspaceLayer.NOTE -> {
                    // Reader Mode, Palette & Typography Controls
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

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(CircleShape)
                                .clickable { showAppearancePanel = !showAppearancePanel }
                                .testTag("reader_appearance_toggle")
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (showAppearancePanel) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    0.75.dp,
                                    if (showAppearancePanel) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier.height(40.dp)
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
                        }

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(
                                    onClick = { fontSizeSp = (fontSizeSp - 2f).coerceAtLeast(13f) },
                                    contentPadding = PaddingValues(horizontal = 10.dp),
                                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                ) {
                                    Text("A-", style = MaterialTheme.typography.labelMedium)
                                }
                                TextButton(
                                    onClick = { fontSizeSp = (fontSizeSp + 2f).coerceAtMost(26f) },
                                    contentPadding = PaddingValues(horizontal = 10.dp),
                                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                ) {
                                    Text("A+", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = showAppearancePanel) {
                        ReaderAppearancePanel(
                            selectedTheme = readerColorTheme,
                            selectedFontStyle = readerFontStyle,
                            isBengaliUi = isBengaliUi,
                            onSelectTheme = onSelectReaderColorTheme,
                            onSelectFontStyle = onSelectReaderFontStyle
                        )
                    }

                    // Main Book Paper Sheet with Inline Reconstructed Figures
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
                                    value = editorText,
                                    onValueChange = { edited ->
                                        editorText = edited
                                        onTextChange(FigureDocumentParser.reattachFigures(result.text, edited))
                                    },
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
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 22.dp, vertical = 20.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    var figureCounter = 0
                                    documentBlocks.forEach { block ->
                                        when (block) {
                                            is DocumentBlock.TextBlock -> {
                                                val styledBlock = remember(
                                                    block.text,
                                                    fontSizeSp,
                                                    activePalette.accentColor,
                                                    activePalette.mutedInkColor
                                                ) {
                                                    buildEditorialOutputAnnotatedString(
                                                        text = block.text,
                                                        baseFontSizeSp = fontSizeSp,
                                                        accentColor = activePalette.accentColor,
                                                        mutedColor = activePalette.mutedInkColor
                                                    )
                                                }
                                                SelectionContainer {
                                                    Text(
                                                        text = styledBlock,
                                                        style = MaterialTheme.typography.bodyLarge.copy(
                                                            fontFamily = activeFontFamily,
                                                            fontSize = fontSizeSp.sp,
                                                            lineHeight = (fontSizeSp * 1.68f).sp,
                                                            letterSpacing = 0.15.sp
                                                        ),
                                                        color = activePalette.inkColor,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .testTag("result_selectable_text")
                                                    )
                                                }
                                            }

                                            is DocumentBlock.FigureBlock -> {
                                                figureCounter++
                                                val fig = block.figure
                                                InlineFigureCard(
                                                    figure = fig,
                                                    figureIndex = figureCounter,
                                                    palette = activePalette,
                                                    isBengaliUi = isBengaliUi,
                                                    onClick = { previewingFigureId = fig.id }
                                                )
                                            }

                                            is DocumentBlock.TableBlock -> {
                                                BorderedTableCard(
                                                    rows = block.rows,
                                                    palette = activePalette,
                                                    fontFamily = activeFontFamily,
                                                    fontSizeSp = fontSizeSp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Standalone Extracted Figures Download Strip
                    StandaloneFiguresStrip(
                        figures = orderedFigures,
                        palette = activePalette,
                        isBengaliUi = isBengaliUi,
                        onPreviewFigure = { id -> previewingFigureId = id },
                        onDownloadFigure = downloadSingleFigure,
                        onShareFigure = shareSingleFigure
                    )
                }

                WorkspaceLayer.OUTPUTS -> {
                    OutputsStudioPanel(
                        outputs = result.outputs,
                        figureCount = orderedFigures.size,
                        aiHelperState = result.aiHelperState,
                        isGeneratingExport = isGeneratingExport,
                        isBengaliUi = isBengaliUi,
                        onCreatePdf = {
                            scope.launch {
                                isGeneratingExport = true
                                runCatching {
                                    ExportUtils.generatePersistentPdfFile(
                                        context = context,
                                        recordId = result.recordId,
                                        title = result.title,
                                        text = result.text,
                                        fontStyle = readerFontStyle,
                                        isBengaliUi = isBengaliUi
                                    )
                                }.onSuccess { file ->
                                    onRecordOutput(
                                        NoteOutputKind.PDF_EXPORT,
                                        file.name,
                                        file.absolutePath,
                                        null
                                    )
                                    onShowMessage(pdfCreatedMsg)
                                }.onFailure { err ->
                                    onShowMessage(err.localizedMessage ?: "PDF creation failed.")
                                }
                                isGeneratingExport = false
                            }
                        },
                        onCreateTxt = {
                            scope.launch {
                                isGeneratingExport = true
                                runCatching {
                                    ExportUtils.generatePersistentTxtFile(
                                        context = context,
                                        recordId = result.recordId,
                                        title = result.title,
                                        text = result.text
                                    )
                                }.onSuccess { file ->
                                    onRecordOutput(
                                        NoteOutputKind.TXT_EXPORT,
                                        file.name,
                                        file.absolutePath,
                                        null
                                    )
                                    onShowMessage(txtCreatedMsg)
                                }.onFailure { err ->
                                    onShowMessage(err.localizedMessage ?: "TXT creation failed.")
                                }
                                isGeneratingExport = false
                            }
                        },
                        onSaveAllFigures = {
                            scope.launch {
                                isGeneratingExport = true
                                var savedCount = 0
                                var anyGallery = false
                                orderedFigures.forEachIndexed { idx, fig ->
                                    runCatching {
                                        ExportUtils.saveFigureToOutputsAndGallery(
                                            context = context,
                                            recordId = result.recordId,
                                            figure = fig,
                                            title = result.title,
                                            figureIndex = idx + 1
                                        )
                                    }.onSuccess { (file, inGallery) ->
                                        savedCount++
                                        if (inGallery) anyGallery = true
                                        onRecordOutput(
                                            NoteOutputKind.IMAGE_DOWNLOAD,
                                            if (isBengaliUi) "চিত্র ${idx + 1} (${file.name})" else "Figure ${idx + 1} (${file.name})",
                                            file.absolutePath,
                                            null
                                        )
                                    }
                                }
                                isGeneratingExport = false
                                if (savedCount > 0) {
                                    onShowMessage(
                                        if (anyGallery) figureGalleryMsg else savedSuccessMsg
                                    )
                                }
                            }
                        },
                        onRunAiHelper = onRunAiHelper,
                        onClearAiHelper = onClearAiHelper,
                        onApplyTextToNote = { corrected ->
                            onTextChange(FigureDocumentParser.reattachFigures(result.text, corrected))
                            onClearAiHelper()
                            activeLayer = WorkspaceLayer.NOTE
                            onShowMessage(
                                if (isBengaliUi) "শুদ্ধ করা লেখাটি নোটে বসানো হয়েছে!"
                                else "Applied text to note!"
                            )
                        },
                        onCopyText = { text ->
                            copyTextToClipboard(context, result.title, text)
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onShowMessage(copiedMsg)
                        },
                        onOpenOutputFile = { item: NoteOutputItem ->
                            val path = item.filePath
                            if (path != null && File(path).exists()) {
                                val mime = when (item.kind) {
                                    NoteOutputKind.PDF_EXPORT -> "application/pdf"
                                    NoteOutputKind.IMAGE_DOWNLOAD -> "image/png"
                                    else -> "text/plain"
                                }
                                ExportUtils.openLocalFile(context, File(path), mime, item.label)
                            }
                        },
                        onSaveOutputAs = { item: NoteOutputItem ->
                            val path = item.filePath
                            if (path != null && File(path).exists()) {
                                pendingSaveOutputFile = File(path)
                                saveExistingOutputLauncher.launch(item.label)
                            }
                        },
                        onShareOutputFile = { item: NoteOutputItem ->
                            val path = item.filePath
                            if (path != null && File(path).exists()) {
                                val mime = when (item.kind) {
                                    NoteOutputKind.PDF_EXPORT -> "application/pdf"
                                    NoteOutputKind.IMAGE_DOWNLOAD -> "image/png"
                                    else -> "text/plain"
                                }
                                ExportUtils.shareLocalFile(context, File(path), mime, item.label)
                            }
                        },
                        onDeleteOutput = onDeleteOutput
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }

        HorizontalDivider(
            thickness = 0.75.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )

        // Bottom Sticky Listen / Add Page / Quick Export / Copy Dock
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
                            activeFinalUtteranceId.set(null)
                            tts.stop()
                            isSpeaking = false
                        } else {
                            val chunks = splitTextForTts(readablePlainText)
                            if (chunks.isEmpty()) return@FilledTonalIconButton
                            val hasBn = readablePlainText.any { it in '\u0980'..'\u09FF' }
                            val locale = if (hasBn) Locale.forLanguageTag("bn-BD") else Locale.US
                            tts.language = locale
                            val sessionId = System.currentTimeMillis()
                            val finalId = "anomah_lens_tts_${sessionId}_${chunks.lastIndex}"
                            activeFinalUtteranceId.set(finalId)
                            chunks.forEachIndexed { idx, chunk ->
                                val queueMode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                                tts.speak(
                                    chunk,
                                    queueMode,
                                    null,
                                    "anomah_lens_tts_${sessionId}_$idx"
                                )
                            }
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
                        copyTextToClipboard(context, result.title, readablePlainText)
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
private fun ToolbarSwitchChip(
    selected: Boolean,
    label: String,
    icon: ImageVector,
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
            color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
            contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.height(34.dp)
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
}
