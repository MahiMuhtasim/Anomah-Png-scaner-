package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.FigureDocumentParser
import com.example.data.local.FigureRenderMode
import com.example.data.local.NoteOutputItem
import com.example.data.local.NoteOutputKind
import com.example.data.local.NoteWorkspaceCodec
import com.example.data.local.OcrMode
import com.example.data.local.PageLensDatabase
import com.example.data.local.ScanRecord
import com.example.data.local.ScanRepository
import com.example.data.ocr.BookLayoutFormatter
import com.example.data.ocr.ImageUtils
import com.example.data.ocr.OcrStreamEvent
import com.example.data.ocr.TextRecognitionEngine
import com.example.data.preferences.UserPrefs
import com.example.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AppTab {
    SCAN,
    SAVED
}

enum class HistoryFilter {
    ALL,
    BENGALI,
    ENGLISH
}

enum class AiHelperAction {
    PROOFREAD,
    SUMMARIZE,
    TRANSLATE
}

sealed interface AiHelperState {
    data object Idle : AiHelperState
    data class Loading(val action: AiHelperAction) : AiHelperState
    data class Streaming(val action: AiHelperAction, val partialText: String) : AiHelperState
    data class Success(val action: AiHelperAction, val text: String) : AiHelperState
    data class Error(val message: String) : AiHelperState
}

sealed interface ScanUiState {
    data object Idle : ScanUiState
    data class Cropping(
        val bitmap: Bitmap,
        val mode: OcrMode
    ) : ScanUiState

    data class Extracting(
        val mode: OcrMode,
        val imagePath: String?,
        val currentPage: Int = 1,
        val totalPages: Int = 1
    ) : ScanUiState

    data class Result(
        val recordId: Long,
        val title: String,
        val text: String,
        val mode: OcrMode,
        val imagePath: String?,
        val sourcePaths: List<String> = listOfNotNull(imagePath),
        val outputs: List<NoteOutputItem> = emptyList(),
        val createdAt: Long = System.currentTimeMillis(),
        val aiHelperState: AiHelperState = AiHelperState.Idle
    ) : ScanUiState

    data class EmptyDetected(
        val mode: OcrMode,
        val imagePath: String?
    ) : ScanUiState

    data class Error(
        val message: String,
        val mode: OcrMode,
        val imagePath: String?
    ) : ScanUiState
}

class PageLensViewModel(application: Application) : AndroidViewModel(application) {
    companion object {
        private const val TAG = "PageLensViewModel"
        private val PAGE_DIVIDER_REGEX = Regex("--- (?:পাতা|Page) \\d+ ---")
    }

    private val database = PageLensDatabase.getInstance(application)
    private val scanRepository = ScanRepository(database.scanDao())
    private val prefsRepository = UserPreferencesRepository(application)
    private val ocrEngine = TextRecognitionEngine(application)

    val userPrefs: StateFlow<UserPrefs> = prefsRepository.userPrefs
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = UserPrefs()
        )

    private val _selectedTab = MutableStateFlow(AppTab.SCAN)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _historyFilter = MutableStateFlow(HistoryFilter.ALL)
    val historyFilter: StateFlow<HistoryFilter> = _historyFilter.asStateFlow()

    val filteredScans: StateFlow<List<ScanRecord>> = combine(
        scanRepository.allScans,
        _searchQuery,
        _historyFilter
    ) { scans, query, filter ->
        val modeFiltered = when (filter) {
            HistoryFilter.ALL -> scans
            HistoryFilter.BENGALI -> scans.filter {
                val m = OcrMode.fromStored(it.mode)
                m == OcrMode.OFFLINE_BENGALI || m == OcrMode.OFFLINE_BENGALI_MIXED
            }
            HistoryFilter.ENGLISH -> scans.filter {
                OcrMode.fromStored(it.mode) == OcrMode.OFFLINE_ENGLISH
            }
        }
        if (query.isBlank()) {
            modeFiltered
        } else {
            val q = query.trim().lowercase()
            modeFiltered.filter { record ->
                record.title.lowercase().contains(q) ||
                    FigureDocumentParser.toPlainReadableText(record.extractedText, isBengaliUi = true)
                        .lowercase().contains(q) ||
                    FigureDocumentParser.toPlainReadableText(record.extractedText, isBengaliUi = false)
                        .lowercase().contains(q)
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList()
    )

    val latestScan: StateFlow<ScanRecord?> = scanRepository.allScans
        .combine(MutableStateFlow(Unit)) { list, _ -> list.firstOrNull() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = null
        )

    private val _appendTarget = MutableStateFlow<Pair<Long, String>?>(null)
    val appendTarget: StateFlow<Pair<Long, String>?> = _appendTarget.asStateFlow()

    private val _scanUiState = MutableStateFlow<ScanUiState>(ScanUiState.Idle)
    val scanUiState: StateFlow<ScanUiState> = _scanUiState.asStateFlow()

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    fun toggleUiLanguage() {
        viewModelScope.launch {
            prefsRepository.setBengaliUi(!userPrefs.value.isBengaliUi)
        }
    }

    fun setOcrMode(mode: OcrMode) {
        viewModelScope.launch {
            prefsRepository.setPreferredMode(mode)
        }
    }

    fun setUnwrapParagraphs(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepository.setUnwrapParagraphs(enabled)
        }
    }

    fun setTwoColumnMode(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepository.setTwoColumnMode(enabled)
        }
    }

    fun setReaderColorTheme(theme: com.example.data.preferences.ReaderColorTheme) {
        viewModelScope.launch {
            prefsRepository.setReaderColorTheme(theme)
        }
    }

    fun setReaderFontStyle(style: com.example.data.preferences.ReaderFontStyle) {
        viewModelScope.launch {
            prefsRepository.setReaderFontStyle(style)
        }
    }

    fun startAddPageFromCamera(recordId: Long, title: String) {
        _appendTarget.value = recordId to title
        _scanUiState.value = ScanUiState.Idle
        _selectedTab.value = AppTab.SCAN
    }

    fun addPageFromUri(recordId: Long, title: String, uri: Uri) {
        _appendTarget.value = recordId to title
        processImageUri(uri)
    }

    fun addPagesFromUris(recordId: Long, title: String, uris: List<Uri>) {
        if (uris.isEmpty()) return
        _appendTarget.value = recordId to title
        processMultipleImageUris(uris)
    }

    fun cancelAddPageMode() {
        val target = _appendTarget.value
        _appendTarget.value = null
        if (target != null) {
            viewModelScope.launch {
                val existing = scanRepository.getScanById(target.first)
                if (existing != null) {
                    openSavedScan(existing)
                }
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setHistoryFilter(filter: HistoryFilter) {
        _historyFilter.value = filter
    }

    fun processImageUri(uri: Uri) {
        viewModelScope.launch {
            val mode = userPrefs.value.preferredMode
            try {
                val bitmap = ImageUtils.loadScaledBitmapFromUri(getApplication(), uri)
                _scanUiState.value = ScanUiState.Cropping(bitmap = bitmap, mode = mode)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load selected image", e)
                _scanUiState.value = ScanUiState.Error(
                    message = e.localizedMessage ?: "Failed to read selected image.",
                    mode = mode,
                    imagePath = null
                )
            }
        }
    }

    fun processMultipleImageUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (uris.size == 1) {
            processImageUri(uris.first())
            return
        }
        viewModelScope.launch {
            val prefs = userPrefs.value
            val mode = prefs.preferredMode
            val savedPaths = mutableListOf<String>()
            var accumulatedText = ""
            try {
                uris.forEachIndexed { index, uri ->
                    var pageBitmap: Bitmap? = null
                    try {
                        pageBitmap = ImageUtils.loadScaledBitmapFromUri(getApplication(), uri)
                        val savedPath = ImageUtils.saveBitmapLocally(getApplication(), pageBitmap)
                        if (savedPath != null) {
                            savedPaths.add(savedPath)
                        }
                        _scanUiState.value = ScanUiState.Extracting(
                            mode = mode,
                            imagePath = savedPath ?: savedPaths.firstOrNull(),
                            currentPage = index + 1,
                            totalPages = uris.size
                        )
                        val pageText = ocrEngine.recognizeOffline(
                            bitmap = pageBitmap,
                            mode = mode,
                            contrastStrength = 0.5f,
                            autoDeskew = true,
                            unwrapParagraphs = prefs.unwrapParagraphs,
                            twoColumnMode = prefs.twoColumnMode
                        ).trim()
                        if (pageText.isNotEmpty()) {
                            accumulatedText = if (accumulatedText.isBlank()) {
                                pageText
                            } else {
                                val nextDividerNum = PAGE_DIVIDER_REGEX.findAll(accumulatedText).count() + 2
                                BookLayoutFormatter.stitchMultiPageTexts(
                                    existingText = accumulatedText,
                                    nextPageText = pageText,
                                    nextPageNumber = nextDividerNum,
                                    isBengaliUi = prefs.isBengaliUi
                                )
                            }
                        }
                    } finally {
                        if (pageBitmap != null && !pageBitmap.isRecycled) {
                            pageBitmap.recycle()
                        }
                    }
                }
                handleExtractedResult(
                    extractedText = accumulatedText,
                    mode = mode,
                    savedPaths = savedPaths
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Batch multi-page recognition failed", e)
                _scanUiState.value = ScanUiState.Error(
                    message = e.localizedMessage ?: "Multi-page text extraction failed.",
                    mode = mode,
                    imagePath = savedPaths.firstOrNull()
                )
            }
        }
    }

    fun processCapturedBitmap(bitmap: Bitmap) {
        val mode = userPrefs.value.preferredMode
        _scanUiState.value = ScanUiState.Cropping(bitmap = bitmap, mode = mode)
    }

    fun rotatePendingCropBitmap() {
        val current = _scanUiState.value as? ScanUiState.Cropping ?: return
        val rotated = ImageUtils.rotateBitmap(current.bitmap, 90f)
        _scanUiState.value = current.copy(bitmap = rotated)
    }

    fun confirmCropAndScan(
        croppedBitmap: Bitmap,
        contrastStrength: Float = 0.5f,
        autoDeskew: Boolean = true,
        unwrapParagraphs: Boolean = userPrefs.value.unwrapParagraphs,
        twoColumnMode: Boolean = userPrefs.value.twoColumnMode
    ) {
        val mode = (_scanUiState.value as? ScanUiState.Cropping)?.mode ?: userPrefs.value.preferredMode
        viewModelScope.launch {
            prefsRepository.setUnwrapParagraphs(unwrapParagraphs)
            prefsRepository.setTwoColumnMode(twoColumnMode)
            _scanUiState.value = ScanUiState.Extracting(mode = mode, imagePath = null)
            processBitmapInternal(
                bitmap = croppedBitmap,
                mode = mode,
                contrastStrength = contrastStrength,
                autoDeskew = autoDeskew,
                unwrapParagraphs = unwrapParagraphs,
                twoColumnMode = twoColumnMode
            )
        }
    }

    private suspend fun processBitmapInternal(
        bitmap: Bitmap,
        mode: OcrMode,
        contrastStrength: Float,
        autoDeskew: Boolean,
        unwrapParagraphs: Boolean,
        twoColumnMode: Boolean
    ) {
        var savedPath: String? = null
        try {
            savedPath = ImageUtils.saveBitmapLocally(getApplication(), bitmap)
            _scanUiState.value = ScanUiState.Extracting(mode = mode, imagePath = savedPath)

            val extracted = ocrEngine.recognizeOffline(
                bitmap = bitmap,
                mode = mode,
                contrastStrength = contrastStrength,
                autoDeskew = autoDeskew,
                unwrapParagraphs = unwrapParagraphs,
                twoColumnMode = twoColumnMode
            )
            handleExtractedResult(
                extractedText = extracted,
                mode = mode,
                savedPaths = listOfNotNull(savedPath)
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Offline text recognition failed", e)
            _scanUiState.value = ScanUiState.Error(
                message = e.localizedMessage ?: "Text extraction failed.",
                mode = mode,
                imagePath = savedPath
            )
        }
    }

    private suspend fun handleExtractedResult(
        extractedText: String,
        mode: OcrMode,
        savedPaths: List<String>
    ) {
        val primaryImagePath = savedPaths.firstOrNull()
        val cleaned = extractedText.trim()
        if (cleaned.isBlank()) {
            _scanUiState.value = ScanUiState.EmptyDetected(mode = mode, imagePath = primaryImagePath)
            return
        }

        val appendInfo = _appendTarget.value
        if (appendInfo != null) {
            val existing = scanRepository.getScanById(appendInfo.first)
            if (existing != null) {
                val nextDividerNum = PAGE_DIVIDER_REGEX.findAll(existing.extractedText).count() + 2
                val combinedText = BookLayoutFormatter.stitchMultiPageTexts(
                    existingText = existing.extractedText,
                    nextPageText = cleaned,
                    nextPageNumber = nextDividerNum,
                    isBengaliUi = userPrefs.value.isBengaliUi
                )
                val updatedSourcePathsData = NoteWorkspaceCodec.appendSourcePaths(
                    existingData = existing.sourcePathsData,
                    fallbackImagePath = existing.imagePath,
                    newPaths = savedPaths
                )
                val parsedSources = NoteWorkspaceCodec.parseSourcePaths(
                    updatedSourcePathsData,
                    existing.imagePath ?: primaryImagePath
                )
                val updatedRecord = existing.copy(
                    extractedText = combinedText,
                    imagePath = existing.imagePath ?: primaryImagePath,
                    sourcePathsData = updatedSourcePathsData
                )
                scanRepository.updateScan(updatedRecord)
                _appendTarget.value = null
                _scanUiState.value = ScanUiState.Result(
                    recordId = updatedRecord.id,
                    title = updatedRecord.title,
                    text = combinedText,
                    mode = OcrMode.fromStored(updatedRecord.mode),
                    imagePath = updatedRecord.imagePath,
                    sourcePaths = parsedSources,
                    outputs = NoteWorkspaceCodec.parseOutputs(updatedRecord.outputsData),
                    createdAt = updatedRecord.createdAt
                )
                return
            }
            _appendTarget.value = null
        }

        val autoTitle = buildDefaultTitle(cleaned)
        val encodedSources = NoteWorkspaceCodec.encodeSourcePaths(savedPaths)
        val createdAt = System.currentTimeMillis()
        val newId = scanRepository.saveScan(
            ScanRecord(
                title = autoTitle,
                extractedText = cleaned,
                mode = mode.name,
                imagePath = primaryImagePath,
                createdAt = createdAt,
                sourcePathsData = encodedSources
            )
        )
        _scanUiState.value = ScanUiState.Result(
            recordId = newId,
            title = autoTitle,
            text = cleaned,
            mode = mode,
            imagePath = primaryImagePath,
            sourcePaths = savedPaths,
            outputs = emptyList(),
            createdAt = createdAt
        )
    }

    private fun buildDefaultTitle(text: String): String {
        val firstLine = text.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() && !FigureDocumentParser.isStandaloneFigureToken(it) }
            .orEmpty()
        return when {
            firstLine.length > 42 -> firstLine.take(42).trimEnd() + "…"
            firstLine.isNotEmpty() -> firstLine
            FigureDocumentParser.containsFigures(text) ->
                if (userPrefs.value.isBengaliUi) "চিত্র ও নোট" else "Scanned Figure"
            else -> "Scanned Page"
        }
    }

    private suspend fun persistResult(result: ScanUiState.Result) {
        scanRepository.updateScan(
            ScanRecord(
                id = result.recordId,
                title = result.title,
                extractedText = result.text,
                mode = result.mode.name,
                imagePath = result.imagePath,
                createdAt = result.createdAt,
                sourcePathsData = NoteWorkspaceCodec.encodeSourcePaths(result.sourcePaths),
                outputsData = NoteWorkspaceCodec.encodeOutputs(result.outputs)
            )
        )
    }

    fun updateResultText(newText: String) {
        val current = _scanUiState.value as? ScanUiState.Result ?: return
        val updated = current.copy(text = newText)
        _scanUiState.value = updated
        viewModelScope.launch {
            persistResult(updated)
        }
    }

    fun updateResultTitle(newTitle: String) {
        val current = _scanUiState.value as? ScanUiState.Result ?: return
        val updated = current.copy(title = newTitle)
        _scanUiState.value = updated
        viewModelScope.launch {
            persistResult(updated)
        }
    }

    fun updateFigureMode(figureId: String, newMode: FigureRenderMode) {
        val current = _scanUiState.value as? ScanUiState.Result ?: return
        val updated = FigureDocumentParser.updateFigureMode(current.text, figureId, newMode)
        if (updated != current.text) {
            updateResultText(updated)
        }
    }

    fun removeFigureFromCurrentScan(figureId: String) {
        val current = _scanUiState.value as? ScanUiState.Result ?: return
        val updated = FigureDocumentParser.removeFigureFromText(current.text, figureId)
        updateResultText(updated)
        FigureDocumentParser.deleteFigureFiles(getApplication(), figureId)
    }

    fun recordNoteOutput(
        kind: NoteOutputKind,
        label: String,
        filePath: String? = null,
        textContent: String? = null
    ) {
        val current = _scanUiState.value as? ScanUiState.Result ?: return
        val newItem = NoteOutputItem(
            kind = kind,
            label = label,
            filePath = filePath,
            textContent = textContent
        )
        val updated = current.copy(
            outputs = NoteWorkspaceCodec.prependOutput(current.outputs, newItem)
        )
        _scanUiState.value = updated
        viewModelScope.launch {
            persistResult(updated)
        }
    }

    fun deleteNoteOutput(outputId: String) {
        val current = _scanUiState.value as? ScanUiState.Result ?: return
        val target = current.outputs.firstOrNull { it.id == outputId } ?: return
        NoteWorkspaceCodec.deleteOutputFile(target)
        val updated = current.copy(
            outputs = current.outputs.filterNot { it.id == outputId }
        )
        _scanUiState.value = updated
        viewModelScope.launch {
            persistResult(updated)
        }
    }

    fun runAiHelper(action: AiHelperAction) {
        val current = _scanUiState.value as? ScanUiState.Result ?: return
        val isBn = userPrefs.value.isBengaliUi
        val readableInput = FigureDocumentParser.toPlainReadableText(current.text, isBn)
        if (readableInput.isBlank()) return
        viewModelScope.launch {
            try {
                val flow = when (action) {
                    AiHelperAction.PROOFREAD -> ocrEngine.proofreadStream(
                        text = readableInput,
                        replyInBengali = isBn
                    )
                    AiHelperAction.SUMMARIZE -> ocrEngine.summarizeStream(
                        text = readableInput,
                        replyInBengali = isBn
                    )
                    AiHelperAction.TRANSLATE -> ocrEngine.translateStream(
                        text = readableInput,
                        replyInBengali = isBn
                    )
                }
                flow.collect { event ->
                    val latest = _scanUiState.value as? ScanUiState.Result ?: return@collect
                    when (event) {
                        OcrStreamEvent.Loading -> {
                            _scanUiState.value = latest.copy(
                                aiHelperState = AiHelperState.Loading(action)
                            )
                        }
                        is OcrStreamEvent.Streaming -> {
                            _scanUiState.value = latest.copy(
                                aiHelperState = AiHelperState.Streaming(action, event.partialText)
                            )
                        }
                        is OcrStreamEvent.Success -> {
                            val outputKind = when (action) {
                                AiHelperAction.PROOFREAD -> NoteOutputKind.AI_PROOFREAD
                                AiHelperAction.SUMMARIZE -> NoteOutputKind.AI_SUMMARY
                                AiHelperAction.TRANSLATE -> NoteOutputKind.AI_TRANSLATION
                            }
                            val outputLabel = when (action) {
                                AiHelperAction.PROOFREAD ->
                                    if (isBn) "শুদ্ধ করা নোট (AI)" else "Proofread Note (AI)"
                                AiHelperAction.SUMMARIZE ->
                                    if (isBn) "নোটের সারাংশ (AI)" else "Study Summary (AI)"
                                AiHelperAction.TRANSLATE ->
                                    if (isBn) "অনূদিত নোট (AI)" else "Translated Note (AI)"
                            }
                            val outputItem = NoteOutputItem(
                                kind = outputKind,
                                label = outputLabel,
                                textContent = event.fullText
                            )
                            val updated = latest.copy(
                                aiHelperState = AiHelperState.Success(action, event.fullText),
                                outputs = NoteWorkspaceCodec.prependOutput(latest.outputs, outputItem)
                            )
                            _scanUiState.value = updated
                            persistResult(updated)
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Online AI helper timed out", e)
                val latest = _scanUiState.value as? ScanUiState.Result ?: return@launch
                _scanUiState.value = latest.copy(
                    aiHelperState = AiHelperState.Error(
                        if (isBn) "সময় বেশি লাগছে। ইন্টারনেট পরীক্ষা করে আবার চেষ্টা করুন।"
                        else "Timed out. Please check your internet connection and retry."
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Online AI helper failed", e)
                val latest = _scanUiState.value as? ScanUiState.Result ?: return@launch
                _scanUiState.value = latest.copy(
                    aiHelperState = AiHelperState.Error(
                        e.localizedMessage ?: "Online AI processing failed."
                    )
                )
            }
        }
    }

    fun clearAiHelper() {
        val current = _scanUiState.value as? ScanUiState.Result ?: return
        _scanUiState.value = current.copy(aiHelperState = AiHelperState.Idle)
    }

    fun openSavedScan(record: ScanRecord) {
        _appendTarget.value = null
        val mode = OcrMode.fromStored(record.mode)
        _scanUiState.value = ScanUiState.Result(
            recordId = record.id,
            title = record.title,
            text = record.extractedText,
            mode = mode,
            imagePath = record.imagePath,
            sourcePaths = NoteWorkspaceCodec.parseSourcePaths(record.sourcePathsData, record.imagePath),
            outputs = NoteWorkspaceCodec.parseOutputs(record.outputsData),
            createdAt = record.createdAt
        )
    }

    fun closeScanResult() {
        val wasCropping = _scanUiState.value is ScanUiState.Cropping
        if (wasCropping && _appendTarget.value != null) {
            cancelAddPageMode()
        } else {
            _appendTarget.value = null
            _scanUiState.value = ScanUiState.Idle
        }
    }

    fun deleteScan(id: Long) {
        viewModelScope.launch {
            val existing = scanRepository.getScanById(id)
            if (existing != null) {
                FigureDocumentParser.deleteAllFiguresInText(getApplication(), existing.extractedText)
                NoteWorkspaceCodec.deleteAllOutputFiles(existing.outputsData)
            }
            scanRepository.deleteScan(id)
            val current = _scanUiState.value as? ScanUiState.Result
            if (current != null && current.recordId == id) {
                _scanUiState.value = ScanUiState.Idle
            }
        }
    }
}
