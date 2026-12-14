package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.OcrMode
import com.example.data.local.PageLensDatabase
import com.example.data.local.ScanRecord
import com.example.data.local.ScanRepository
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
        val imagePath: String?
    ) : ScanUiState

    data class Result(
        val recordId: Long,
        val title: String,
        val text: String,
        val mode: OcrMode,
        val imagePath: String?,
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
            modeFiltered.filter {
                it.title.lowercase().contains(q) || it.extractedText.lowercase().contains(q)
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
                imagePath = savedPath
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
        imagePath: String?
    ) {
        val cleaned = extractedText.trim()
        if (cleaned.isBlank()) {
            _scanUiState.value = ScanUiState.EmptyDetected(mode = mode, imagePath = imagePath)
            return
        }

        val appendInfo = _appendTarget.value
        if (appendInfo != null) {
            val existing = scanRepository.getScanById(appendInfo.first)
            if (existing != null) {
                val pageCount = Regex("--- (?:পাতা|Page) \\d+ ---").findAll(existing.extractedText).count() + 2
                val divider = if (userPrefs.value.isBengaliUi) {
                    "\n\n--- পাতা $pageCount ---\n\n"
                } else {
                    "\n\n--- Page $pageCount ---\n\n"
                }
                val combinedText = existing.extractedText.trimEnd() + divider + cleaned
                val updatedRecord = existing.copy(
                    extractedText = combinedText,
                    imagePath = imagePath ?: existing.imagePath
                )
                scanRepository.updateScan(updatedRecord)
                _appendTarget.value = null
                _scanUiState.value = ScanUiState.Result(
                    recordId = updatedRecord.id,
                    title = updatedRecord.title,
                    text = combinedText,
                    mode = OcrMode.fromStored(updatedRecord.mode),
                    imagePath = updatedRecord.imagePath
                )
                return
            }
            _appendTarget.value = null
        }

        val autoTitle = buildDefaultTitle(cleaned)
        val newId = scanRepository.saveScan(
            ScanRecord(
                title = autoTitle,
                extractedText = cleaned,
                mode = mode.name,
                imagePath = imagePath
            )
        )
        _scanUiState.value = ScanUiState.Result(
            recordId = newId,
            title = autoTitle,
            text = cleaned,
            mode = mode,
            imagePath = imagePath
        )
    }

    private fun buildDefaultTitle(text: String): String {
        val firstLine = text.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            .orEmpty()
        return if (firstLine.length > 42) {
            firstLine.take(42).trimEnd() + "…"
        } else {
            firstLine.ifEmpty { "Scanned Page" }
        }
    }

    fun updateResultText(newText: String) {
        val current = _scanUiState.value as? ScanUiState.Result ?: return
        _scanUiState.value = current.copy(text = newText)
        viewModelScope.launch {
            scanRepository.updateScan(
                ScanRecord(
                    id = current.recordId,
                    title = current.title,
                    extractedText = newText,
                    mode = current.mode.name,
                    imagePath = current.imagePath
                )
            )
        }
    }

    fun updateResultTitle(newTitle: String) {
        val current = _scanUiState.value as? ScanUiState.Result ?: return
        _scanUiState.value = current.copy(title = newTitle)
        viewModelScope.launch {
            scanRepository.updateScan(
                ScanRecord(
                    id = current.recordId,
                    title = newTitle,
                    extractedText = current.text,
                    mode = current.mode.name,
                    imagePath = current.imagePath
                )
            )
        }
    }

    fun runAiHelper(action: AiHelperAction) {
        val current = _scanUiState.value as? ScanUiState.Result ?: return
        if (current.text.isBlank()) return
        val isBn = userPrefs.value.isBengaliUi
        viewModelScope.launch {
            try {
                val flow = when (action) {
                    AiHelperAction.PROOFREAD -> ocrEngine.proofreadStream(
                        text = current.text,
                        replyInBengali = isBn
                    )
                    AiHelperAction.SUMMARIZE -> ocrEngine.summarizeStream(
                        text = current.text,
                        replyInBengali = isBn
                    )
                    AiHelperAction.TRANSLATE -> ocrEngine.translateStream(
                        text = current.text,
                        replyInBengali = isBn
                    )
                }
                flow.collect { event ->
                    val latest = _scanUiState.value as? ScanUiState.Result ?: return@collect
                    val helperState = when (event) {
                        OcrStreamEvent.Loading -> AiHelperState.Loading(action)
                        is OcrStreamEvent.Streaming -> AiHelperState.Streaming(action, event.partialText)
                        is OcrStreamEvent.Success -> AiHelperState.Success(action, event.fullText)
                    }
                    _scanUiState.value = latest.copy(aiHelperState = helperState)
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
            imagePath = record.imagePath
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
            scanRepository.deleteScan(id)
            val current = _scanUiState.value as? ScanUiState.Result
            if (current != null && current.recordId == id) {
                _scanUiState.value = ScanUiState.Idle
            }
        }
    }
}
