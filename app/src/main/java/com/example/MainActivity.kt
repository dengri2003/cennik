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
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ai.GeminiPriceAnalyzer
import com.example.data.repository.PriceRepository
import com.example.firebase.authStateFlow
import com.example.firebase.configureAppCheck
import com.example.firebase.signOut
import com.example.ui.AuthScreen
import com.example.ui.CompareScreen
import com.example.ui.DatabaseScreen
import com.example.ui.MainViewModel
import com.example.ui.ScanScreen
import com.example.ui.UiState
import com.example.ui.theme.PriceScannerTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class AppTab(
    val title: String,
    val icon: ImageVector,
    val tag: String
) {
    SCAN("Сканер", Icons.Rounded.CameraAlt, "nav_scan"),
    COMPARE("Сравнение", Icons.AutoMirrored.Rounded.CompareArrows, "nav_compare"),
    DATABASE("База и магазины", Icons.Rounded.Inventory2, "nav_database")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            PriceScannerTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppContent()
                }
            }
        }
    }
}

@Composable
private fun AppContent() {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            AuthenticatedShell(
                currentUserId = user.uid,
                userEmail = user.email.orEmpty()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedShell(
    currentUserId: String,
    userEmail: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    val viewModel: MainViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                MainViewModel(
                    repository = PriceRepository(db),
                    analyzer = GeminiPriceAnalyzer(),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val storesState by viewModel.storesState.collectAsStateWithLifecycle()
    val entriesState by viewModel.entriesState.collectAsStateWithLifecycle()
    val scanState by viewModel.scanState.collectAsStateWithLifecycle()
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
    var showSignOutDialog by remember { mutableStateOf(false) }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            title = { Text("Выйти из аккаунта?") },
            text = {
                Text(
                    if (userEmail.isNotBlank()) "Текущий профиль: $userEmail"
                    else "Ваши цены останутся в облаке и будут доступны при повторном входе."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOutDialog = false
                        signOut(credentialManager, scope)
                    }
                ) {
                    Text("Выйти")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutDialog = false }) {
                    Text("Остаться")
                }
            }
        )
    }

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
                    },
                    actions = {
                        IconButton(
                            onClick = { showSignOutDialog = true },
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = "Выйти из аккаунта"
                            )
                        }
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
                                stores = storesList,
                                onCaptureBitmap = { bmp, rot ->
                                    viewModel.analyzeCameraBitmap(bmp, rot)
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
                                onDeleteStore = viewModel::deleteStore
                            )
                        }
                    }
                }
            }
        }
    }
}
