package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ocr.TesseractOcrEngine
import com.example.data.repository.PriceRepository
import com.example.ui.CompareScreen
import com.example.ui.DatabaseScreen
import com.example.ui.MainViewModel
import com.example.ui.ScanScreen
import com.example.ui.UiState
import com.example.ui.theme.PriceScannerTheme

private enum class AppTab(
    val title: String,
    val icon: ImageVector,
    val tag: String
) {
    SCAN("Сканер", Icons.Rounded.CameraAlt, "nav_scan"),
    COMPARE("Сравнение", Icons.AutoMirrored.Rounded.CompareArrows, "nav_compare"),
    DATABASE("База", Icons.Rounded.Inventory2, "nav_database")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PriceScannerTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    PriceScannerAppShell()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PriceScannerAppShell() {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val viewModel: MainViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                MainViewModel(
                    repository = PriceRepository(app),
                    ocrEngine = TesseractOcrEngine()
                )
            }
        }
    )

    val storesState by viewModel.storesState.collectAsStateWithLifecycle()
    val entriesState by viewModel.entriesState.collectAsStateWithLifecycle()
    val scanState by viewModel.scanState.collectAsStateWithLifecycle()
    val liveReading by viewModel.liveReading.collectAsStateWithLifecycle()
    val comparisonGroups by viewModel.comparisonGroups.collectAsStateWithLifecycle()
    val compareQuery by viewModel.compareQuery.collectAsStateWithLifecycle()
    val compareCategory by viewModel.compareCategory.collectAsStateWithLifecycle()
    val compareSort by viewModel.compareSort.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()

    LaunchedEffect(actionMessage) {
        val msg = actionMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearActionMessage()
    }

    var activeTab by remember { mutableStateOf(AppTab.SCAN) }
    val storesList = (storesState as? UiState.Success)?.data ?: emptyList()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = when (activeTab) {
                                AppTab.SCAN -> "Сканер ценников"
                                AppTab.COMPARE -> "Сравнение цен"
                                AppTab.DATABASE -> "База и магазины"
                            },
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                )
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar {
                        AppTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = activeTab == tab,
                                onClick = { activeTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.title) },
                                label = { Text(tab.title, maxLines = 1) },
                                modifier = Modifier.testTag(tab.tag)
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
                if (useNavRail) {
                    NavigationRail {
                        AppTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = activeTab == tab,
                                onClick = { activeTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.title) },
                                label = { Text(tab.title) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (activeTab) {
                        AppTab.SCAN -> {
                            ScanScreen(
                                scanState = scanState,
                                liveReading = liveReading,
                                stores = storesList,
                                onLiveFrame = { bmp, rot ->
                                    viewModel.processLivePreviewFrame(context, bmp, rot)
                                },
                                onCaptureBitmap = { bmp, rot, source ->
                                    viewModel.analyzeCameraBitmap(context, bmp, rot, source)
                                },
                                onPickMediaUri = { uri ->
                                    viewModel.analyzePickedMediaUri(context, uri)
                                },
                                onPickPhotoUri = { uri ->
                                    viewModel.analyzePhotoUri(context, uri)
                                },
                                onAnalyzeVideoUri = { uri ->
                                    viewModel.analyzeVideoUri(context, uri)
                                },
                                onUpdateReviewStore = viewModel::updateReviewStore,
                                onSelectExistingStore = viewModel::selectExistingStoreForReview,
                                onUpdateDraft = viewModel::updateDraft,
                                onAddEmptyDraft = viewModel::addEmptyDraftRow,
                                onRemoveDraft = viewModel::removeDraftRow,
                                onSaveReview = viewModel::saveReviewedItems,
                                onDismissScan = viewModel::dismissScanFlow,
                                onSaveManualEntry = viewModel::saveManualOrEditedEntry
                            )
                        }
                        AppTab.COMPARE -> {
                            CompareScreen(
                                entriesState = entriesState,
                                groups = comparisonGroups,
                                stores = storesList,
                                query = compareQuery,
                                selectedCategory = compareCategory,
                                sortMode = compareSort,
                                onQueryChange = viewModel::setCompareQuery,
                                onCategoryChange = viewModel::setCompareCategory,
                                onSortChange = viewModel::setCompareSort,
                                onGoToScan = { activeTab = AppTab.SCAN },
                                onSaveEntry = viewModel::saveManualOrEditedEntry
                            )
                        }
                        AppTab.DATABASE -> {
                            DatabaseScreen(
                                entriesState = entriesState,
                                storesState = storesState,
                                onSaveEntry = viewModel::saveManualOrEditedEntry,
                                onDeleteEntry = viewModel::deleteEntry,
                                onSaveStore = viewModel::saveStore,
                                onDeleteStore = viewModel::deleteStore,
                                onExportJson = { uri -> viewModel.exportBackupJson(context, uri) },
                                onExportCsv = { uri -> viewModel.exportBackupCsv(context, uri) },
                                onImportJson = { uri -> viewModel.importBackupJson(context, uri) }
                            )
                        }
                    }
                }
            }
        }
    }
}
