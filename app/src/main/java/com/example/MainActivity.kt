package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val showMessage: (String) -> Unit = { msg ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    val isBengali = userPrefs.isBengaliUi
    val activeResult = scanUiState as? ScanUiState.Result

    if (activeResult != null) {
        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { innerPadding ->
            ScanResultScreen(
                result = activeResult,
                isBengaliUi = isBengali,
                onTitleChange = viewModel::updateResultTitle,
                onTextChange = viewModel::updateResultText,
                onRunAiHelper = viewModel::runAiHelper,
                onClearAiHelper = viewModel::clearAiHelper,
                onDelete = viewModel::deleteScan,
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
                        NavigationBar {
                            NavigationBarItem(
                                selected = selectedTab == AppTab.SCAN,
                                onClick = { viewModel.selectTab(AppTab.SCAN) },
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
                            NavigationBarItem(
                                selected = selectedTab == AppTab.SAVED,
                                onClick = { viewModel.selectTab(AppTab.SAVED) },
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
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail(modifier = Modifier.fillMaxHeight()) {
                            NavigationRailItem(
                                selected = selectedTab == AppTab.SCAN,
                                onClick = { viewModel.selectTab(AppTab.SCAN) },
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
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        when (selectedTab) {
                            AppTab.SCAN -> ScannerScreen(
                                isBengaliUi = isBengali,
                                ocrMode = userPrefs.preferredMode,
                                scanUiState = scanUiState,
                                latestScan = latestScan,
                                onSelectMode = viewModel::setOcrMode,
                                onToggleLanguage = viewModel::toggleUiLanguage,
                                onCapturedBitmap = viewModel::processCapturedBitmap,
                                onPickedPhotoUri = viewModel::processImageUri,
                                onOpenLatestScan = viewModel::openSavedScan,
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
