package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.security.configureAppCheck
import com.example.ui.AppTab
import com.example.ui.PageLensViewModel
import com.example.ui.ScanUiState
import com.example.ui.screens.CropAndAdjustScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.ScanResultScreen
import com.example.ui.screens.ScannerScreen
import com.example.ui.theme.PageLensTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before setContent or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            PageLensTheme {
                PageLensApp()
            }
        }
    }
}

@Composable
fun PageLensApp(viewModel: PageLensViewModel = viewModel()) {
    val userPrefs by viewModel.userPrefs.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val scanUiState by viewModel.scanUiState.collectAsStateWithLifecycle()
    val filteredScans by viewModel.filteredScans.collectAsStateWithLifecycle()
    val latestScan by viewModel.latestScan.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val historyFilter by viewModel.historyFilter.collectAsStateWithLifecycle()
    val appendTarget by viewModel.appendTarget.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val showMessage: (String) -> Unit = { msg ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    val isBengali = userPrefs.isBengaliUi
    val activeCrop = scanUiState as? ScanUiState.Cropping
    val activeResult = scanUiState as? ScanUiState.Result

    if (activeCrop != null) {
        CropAndAdjustScreen(
            sourceBitmap = activeCrop.bitmap,
            ocrMode = activeCrop.mode,
            isBengaliUi = isBengali,
            initialUnwrapParagraphs = userPrefs.unwrapParagraphs,
            initialTwoColumnMode = userPrefs.twoColumnMode,
            onRotateBitmap = viewModel::rotatePendingCropBitmap,
            onConfirmCrop = viewModel::confirmCropAndScan,
            onCancel = viewModel::closeScanResult
        )
    } else if (activeResult != null) {
        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { innerPadding ->
            ScanResultScreen(
                result = activeResult,
                isBengaliUi = isBengali,
                readerColorTheme = userPrefs.readerColorTheme,
                readerFontStyle = userPrefs.readerFontStyle,
                onTitleChange = viewModel::updateResultTitle,
                onTextChange = viewModel::updateResultText,
                onSelectReaderColorTheme = viewModel::setReaderColorTheme,
                onSelectReaderFontStyle = viewModel::setReaderFontStyle,
                onAddPageCamera = {
                    viewModel.startAddPageFromCamera(activeResult.recordId, activeResult.title)
                },
                onAddPageGalleryUri = { uri ->
                    viewModel.addPageFromUri(activeResult.recordId, activeResult.title, uri)
                },
                onAddPagesGalleryUris = { uris ->
                    viewModel.addPagesFromUris(activeResult.recordId, activeResult.title, uris)
                },
                onRunAiHelper = viewModel::runAiHelper,
                onClearAiHelper = viewModel::clearAiHelper,
                onRecordOutput = viewModel::recordNoteOutput,
                onDeleteOutput = viewModel::deleteNoteOutput,
                onDelete = viewModel::deleteScan,
                onToggleFigureMode = viewModel::updateFigureMode,
                onRemoveFigure = viewModel::removeFigureFromCurrentScan,
                onClose = viewModel::closeScanResult,
                onShowMessage = showMessage,
                modifier = Modifier.padding(innerPadding)
            )
        }
    } else {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = if (!useRail) Modifier else Modifier.navigationBarsPadding()
                    )
                },
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (!useRail) {
                        Column {
                            HorizontalDivider(
                                thickness = 0.75.dp,
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                tonalElevation = 0.dp
                            ) {
                                val navColors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                NavigationBarItem(
                                    selected = selectedTab == AppTab.SCAN,
                                    onClick = { viewModel.selectTab(AppTab.SCAN) },
                                    colors = navColors,
                                    icon = {
                                        Icon(
                                            imageVector = if (selectedTab == AppTab.SCAN) {
                                                Icons.Rounded.DocumentScanner
                                            } else {
                                                Icons.Outlined.DocumentScanner
                                            },
                                            contentDescription = stringResource(
                                                if (isBengali) R.string.nav_scan_bn else R.string.nav_scan_en
                                            )
                                        )
                                    },
                                    label = {
                                        Text(
                                            stringResource(
                                                if (isBengali) R.string.nav_scan_bn else R.string.nav_scan_en
                                            ),
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    modifier = Modifier.testTag("nav_scan")
                                )
                                NavigationBarItem(
                                    selected = selectedTab == AppTab.SAVED,
                                    onClick = { viewModel.selectTab(AppTab.SAVED) },
                                    colors = navColors,
                                    icon = {
                                        Icon(
                                            imageVector = if (selectedTab == AppTab.SAVED) {
                                                Icons.Rounded.Bookmarks
                                            } else {
                                                Icons.Outlined.Bookmarks
                                            },
                                            contentDescription = stringResource(
                                                if (isBengali) R.string.nav_saved_bn else R.string.nav_saved_en
                                            )
                                        )
                                    },
                                    label = {
                                        Text(
                                            stringResource(
                                                if (isBengali) R.string.nav_saved_bn else R.string.nav_saved_en
                                            ),
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    modifier = Modifier.testTag("nav_saved")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        val railColors = NavigationRailItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            NavigationRailItem(
                                selected = selectedTab == AppTab.SCAN,
                                onClick = { viewModel.selectTab(AppTab.SCAN) },
                                colors = railColors,
                                icon = {
                                    Icon(
                                        imageVector = if (selectedTab == AppTab.SCAN) {
                                            Icons.Rounded.DocumentScanner
                                        } else {
                                            Icons.Outlined.DocumentScanner
                                        },
                                        contentDescription = stringResource(
                                            if (isBengali) R.string.nav_scan_bn else R.string.nav_scan_en
                                        )
                                    )
                                },
                                label = {
                                    Text(
                                        stringResource(
                                            if (isBengali) R.string.nav_scan_bn else R.string.nav_scan_en
                                        )
                                    )
                                },
                                modifier = Modifier.testTag("nav_scan")
                            )
                            NavigationRailItem(
                                selected = selectedTab == AppTab.SAVED,
                                onClick = { viewModel.selectTab(AppTab.SAVED) },
                                colors = railColors,
                                icon = {
                                    Icon(
                                        imageVector = if (selectedTab == AppTab.SAVED) {
                                            Icons.Rounded.Bookmarks
                                        } else {
                                            Icons.Outlined.Bookmarks
                                        },
                                        contentDescription = stringResource(
                                            if (isBengali) R.string.nav_saved_bn else R.string.nav_saved_en
                                        )
                                    )
                                },
                                label = {
                                    Text(
                                        stringResource(
                                            if (isBengali) R.string.nav_saved_bn else R.string.nav_saved_en
                                        )
                                    )
                                },
                                modifier = Modifier.testTag("nav_saved")
                            )
                        }
                        VerticalDivider(
                            thickness = 0.75.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        when (selectedTab) {
                            AppTab.SCAN -> ScannerScreen(
                                isBengaliUi = isBengali,
                                ocrMode = userPrefs.preferredMode,
                                scanUiState = scanUiState,
                                latestScan = latestScan,
                                appendTargetTitle = appendTarget?.second,
                                onCancelAppendMode = viewModel::cancelAddPageMode,
                                onSelectMode = viewModel::setOcrMode,
                                onToggleLanguage = viewModel::toggleUiLanguage,
                                onCapturedBitmap = viewModel::processCapturedBitmap,
                                onPickedPhotoUri = viewModel::processImageUri,
                                onPickedPhotoUris = viewModel::processMultipleImageUris,
                                onOpenLatestScan = viewModel::openSavedScan,
                                onCancelScan = {
                                    viewModel.cancelActiveScan()
                                    showMessage(
                                        if (isBengali) "স্ক্যান বাতিল করা হয়েছে" else "Scan cancelled"
                                    )
                                },
                                onDismissErrorOrEmpty = viewModel::closeScanResult,
                                onShowMessage = showMessage
                            )

                            AppTab.SAVED -> HistoryScreen(
                                scans = filteredScans,
                                searchQuery = searchQuery,
                                activeFilter = historyFilter,
                                isBengaliUi = isBengali,
                                onSearchChange = viewModel::updateSearchQuery,
                                onFilterChange = viewModel::setHistoryFilter,
                                onOpenScan = viewModel::openSavedScan,
                                onDeleteScan = viewModel::deleteScan,
                                onNavigateToScanner = { viewModel.selectTab(AppTab.SCAN) },
                                onShowMessage = showMessage
                            )
                        }
                    }
                }
            }
        }
    }
}
