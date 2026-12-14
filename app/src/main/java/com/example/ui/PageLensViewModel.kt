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
    AI,
    OFFLINE
}

enum class AiHelperAction {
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
    data class Extracting(
        val mode: OcrMode,
        val imagePath: String?,
        val partialText: String = ""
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
    private val ocrEngine = TextRecognitionEngine()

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
            HistoryFilter.AI -> scans.filter { it.mode == OcrMode.AI_MULTILINGUAL.name }
            HistoryFilter.OFFLINE -> scans.filter { it.mode == OcrMode.OFFLINE_ENGLISH.name }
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

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setHistoryFilter(filter: HistoryFilter) {
        _historyFilter.value = filter
    }

    fun processImageUri(uri: Uri) {
        viewModelScope.launch {
            val mode = userPrefs.value.preferredMode
            _scanUiState.value = ScanUiState.Extracting(mode = mode, imagePath = null)
            try {
                val bitmap = ImageUtils.loadScaledBitmapFromUri(getApplication(), uri)
                processBitmapInternal(bitmap, mode)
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
        viewModelScope.launch {
            val mode = userPrefs.value.preferredMode
            _scanUiState.value = ScanUiState.Extracting(mode = mode, imagePath = null)
            processBitmapInternal(bitmap, mode)
        }
    }

    private suspend fun processBitmapInternal(bitmap: Bitmap, mode: OcrMode) {
        var savedPath: String? = null
        try {
            savedPath = ImageUtils.saveBitmapLocally(getApplication(), bitmap)
            _scanUiState.value = ScanUiState.Extracting(mode = mode, imagePath = savedPath)

            when (mode) {
                OcrMode.OFFLINE_ENGLISH -> {
                    val extracted = ocrEngine.recognizeOffline(bitmap)
                    handleExtractedResult(
                        extractedText = extracted,
                        mode = mode,
                        imagePath = savedPath
                    )
                }

                OcrMode.AI_MULTILINGUAL -> {
                    ocrEngine.recognizeWithAiStream(bitmap).collect { event ->
                        when (event) {
                            OcrStreamEvent.Loading -> {
                                _scanUiState.value = ScanUiState.Extracting(
                                    mode = mode,
                                    imagePath = savedPath
                                )
                            }

                            is OcrStreamEvent.Streaming -> {
                                _scanUiState.value = ScanUiState.Extracting(
                                    mode = mode,
                                    imagePath = savedPath,
                                    partialText = event.partialText
                                )
                            }

                            is OcrStreamEvent.Success -> {
                                handleExtractedResult(
                                    extractedText = event.fullText,
                                    mode = mode,
                                    imagePath = savedPath
                                )
                            }
                        }
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "OCR timed out", e)
            val isBn = userPrefs.value.isBengaliUi
            _scanUiState.value = ScanUiState.Error(
                message = if (isBn) {
                    "সময় বেশি লাগছে। ইন্টারনেট সংযোগ পরীক্ষা করে আবার চেষ্টা করুন, অথবা অফলাইন (EN) মোড ব্যবহার করুন।"
                } else {
                    "Request timed out. Check your connection and retry, or switch to Offline (EN) mode."
                },
                mode = mode,
                imagePath = savedPath
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Text recognition failed", e)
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
        viewModelScope.launch {
            try {
                val flow = when (action) {
                    AiHelperAction.SUMMARIZE -> ocrEngine.summarizeStream(
                        text = current.text,
                        replyInBengali = userPrefs.value.isBengaliUi
                    )
                    AiHelperAction.TRANSLATE -> ocrEngine.translateStream(current.text)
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
                Log.e(TAG, "AI helper timed out", e)
                val latest = _scanUiState.value as? ScanUiState.Result ?: return@launch
                _scanUiState.value = latest.copy(
                    aiHelperState = AiHelperState.Error(
                        if (userPrefs.value.isBengaliUi) "সময় বেশি লাগছে। আবার চেষ্টা করুন।"
                        else "Timed out. Please try again."
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI helper failed", e)
                val latest = _scanUiState.value as? ScanUiState.Result ?: return@launch
                _scanUiState.value = latest.copy(
                    aiHelperState = AiHelperState.Error(
                        e.localizedMessage ?: "AI processing failed."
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
        val mode = runCatching { OcrMode.valueOf(record.mode) }.getOrDefault(OcrMode.AI_MULTILINGUAL)
        _scanUiState.value = ScanUiState.Result(
            recordId = record.id,
            title = record.title,
            text = record.extractedText,
            mode = mode,
            imagePath = record.imagePath
        )
    }

    fun closeScanResult() {
        _scanUiState.value = ScanUiState.Idle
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
