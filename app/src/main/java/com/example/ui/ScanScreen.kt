package com.example.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.model.CaptureSource
import com.example.data.model.PriceEntry
import com.example.data.model.ProductCategories
import com.example.data.model.ProductNormalizer
import com.example.data.model.ScannedPriceDraft
import com.example.data.model.Store
import com.example.data.model.UnitOptions
import java.io.File

private enum class ScanInputTab(val label: String) {
    CAMERA("Камера"),
    VIDEO("Видео"),
    MANUAL("Вручную")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
    scanState: ScanUiState,
    stores: List<Store>,
    onCaptureBitmap: (android.graphics.Bitmap, Int) -> Unit,
    onPickPhotoUri: (Uri) -> Unit,
    onAnalyzeVideoUri: (Uri) -> Unit,
    onUpdateReviewStore: (String, String, String) -> Unit,
    onSelectExistingStore: (Store) -> Unit,
    onUpdateDraft: (ScannedPriceDraft) -> Unit,
    onAddEmptyDraft: () -> Unit,
    onRemoveDraft: (String) -> Unit,
    onSaveReview: () -> Unit,
    onDismissScan: () -> Unit,
    onSaveManualEntry: (PriceEntry, String, () -> Unit) -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(ScanInputTab.CAMERA) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    var pendingVideoRecordAfterPermission by remember { mutableStateOf(false) }
    var pendingVideoUri by remember { mutableStateOf<Uri?>(null) }

    val videoRecordLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { success ->
        val uri = pendingVideoUri
        if (success && uri != null) {
            onAnalyzeVideoUri(uri)
        }
    }

    val launchVideoRecorder = remember(context) {
        {
            val uri = createTempVideoUri(context)
            pendingVideoUri = uri
            videoRecordLauncher.launch(uri)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (granted && pendingVideoRecordAfterPermission) {
            pendingVideoRecordAfterPermission = false
            launchVideoRecorder()
        } else {
            pendingVideoRecordAfterPermission = false
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { onPickPhotoUri(it) }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { onAnalyzeVideoUri(it) }
    }

    when (scanState) {
        is ScanUiState.ReviewReady -> {
            BackHandler(enabled = !scanState.isSaving) { onDismissScan() }
            ScanReviewContent(
                state = scanState,
                stores = stores,
                onUpdateStore = onUpdateReviewStore,
                onSelectStore = onSelectExistingStore,
                onUpdateDraft = onUpdateDraft,
                onAddEmptyDraft = onAddEmptyDraft,
                onRemoveDraft = onRemoveDraft,
                onSave = onSaveReview,
                onBack = onDismissScan
            )
            return
        }
        is ScanUiState.Extracting,
        is ScanUiState.Analyzing -> {
            BackHandler { onDismissScan() }
            ScanProgressView(state = scanState, onCancel = onDismissScan)
            return
        }
        else -> Unit
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (scanState is ScanUiState.Error) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = scanState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismissScan) {
                        Text("Скрыть")
                    }
                }
            }
        }

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .align(Alignment.CenterHorizontally)
        ) {
            ScanInputTab.entries.forEachIndexed { index, tab ->
                SegmentedButton(
                    selected = selectedTab == tab,
                    onClick = { selectedTab = tab },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = ScanInputTab.entries.size
                    ),
                    modifier = Modifier.testTag("scan_tab_${tab.name.lowercase()}")
                ) {
                    Text(tab.label, maxLines = 1)
                }
            }
        }

        when (selectedTab) {
            ScanInputTab.CAMERA -> {
                CameraPhotoSection(
                    hasCameraPermission = hasCameraPermission,
                    onRequestPermission = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                    onCaptureBitmap = onCaptureBitmap,
                    onPickFromGallery = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                )
            }
            ScanInputTab.VIDEO -> {
                VideoScanSection(
                    onRecordVideo = {
                        if (hasCameraPermission) {
                            launchVideoRecorder()
                        } else {
                            pendingVideoRecordAfterPermission = true
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    onPickVideo = {
                        videoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                        )
                    }
                )
            }
            ScanInputTab.MANUAL -> {
                ManualPriceEntryForm(
                    stores = stores,
                    onSaveEntry = onSaveManualEntry
                )
            }
        }
    }
}

@Composable
private fun CameraPhotoSection(
    hasCameraPermission: Boolean,
    onRequestPermission: () -> Unit,
    onCaptureBitmap: (android.graphics.Bitmap, Int) -> Unit,
    onPickFromGallery: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var torchEnabled by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }
    var cameraError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (hasCameraPermission && cameraError == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.Black)
            ) {
                val previewView = remember(context) {
                    PreviewView(context).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                }

                DisposableEffect(lifecycleOwner) {
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                    val executor = ContextCompat.getMainExecutor(context)
                    var cameraProvider: ProcessCameraProvider? = null
                    cameraProviderFuture.addListener({
                        try {
                            cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            cameraProvider?.unbindAll()
                            boundCamera = cameraProvider?.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                imageCapture
                            )
                        } catch (e: Exception) {
                            Log.e("CameraPreview", "CameraX bind failed", e)
                            cameraError = "Камера недоступна на этом устройстве. Выберите фото из галереи."
                        }
                    }, executor)

                    onDispose {
                        cameraProvider?.unbindAll()
                    }
                }

                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize()
                )

                // Viewfinder corner brackets
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(36.dp)
                ) {
                    val stroke = 4.dp.toPx()
                    val len = 32.dp.toPx()
                    val color = Color.White.copy(alpha = 0.85f)
                    // Top-left
                    drawLine(color, Offset(0f, 0f), Offset(len, 0f), stroke, StrokeCap.Round)
                    drawLine(color, Offset(0f, 0f), Offset(0f, len), stroke, StrokeCap.Round)
                    // Top-right
                    drawLine(color, Offset(size.width, 0f), Offset(size.width - len, 0f), stroke, StrokeCap.Round)
                    drawLine(color, Offset(size.width, 0f), Offset(size.width, len), stroke, StrokeCap.Round)
                    // Bottom-left
                    drawLine(color, Offset(0f, size.height), Offset(len, size.height), stroke, StrokeCap.Round)
                    drawLine(color, Offset(0f, size.height), Offset(0f, size.height - len), stroke, StrokeCap.Round)
                    // Bottom-right
                    drawLine(color, Offset(size.width, size.height), Offset(size.width - len, size.height), stroke, StrokeCap.Round)
                    drawLine(color, Offset(size.width, size.height), Offset(size.width, size.height - len), stroke, StrokeCap.Round)
                }

                // Top guide pill + torch toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                        .align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = "Наведите на один или несколько ценников",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }

                    Surface(
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = CircleShape
                    ) {
                        IconButton(
                            onClick = {
                                val next = !torchEnabled
                                torchEnabled = next
                                boundCamera?.cameraControl?.enableTorch(next)
                            }
                        ) {
                            Icon(
                                imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                                contentDescription = if (torchEnabled) "Выключить фонарик" else "Включить фонарик",
                                tint = Color.White
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onPickFromGallery,
                    modifier = Modifier
                        .height(54.dp)
                        .testTag("pick_photo_button"),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Галерея")
                }

                Button(
                    onClick = {
                        val executor = ContextCompat.getMainExecutor(context)
                        imageCapture.takePicture(
                            executor,
                            object : ImageCapture.OnImageCapturedCallback() {
                                override fun onCaptureSuccess(image: ImageProxy) {
                                    try {
                                        val rotation = image.imageInfo.rotationDegrees
                                        val bitmap = image.toBitmap()
                                        onCaptureBitmap(bitmap, rotation)
                                    } finally {
                                        image.close()
                                    }
                                }

                                override fun onError(exception: ImageCaptureException) {
                                    Log.e("CameraCapture", "Photo capture failed", exception)
                                    cameraError = "Не удалось сделать снимок. Попробуйте фото из галереи."
                                }
                            }
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("capture_photo_button"),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.CameraAlt, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Снять ценник", style = MaterialTheme.typography.titleMedium)
                }
            }
        } else {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = CircleShape,
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                    Text(
                        text = cameraError ?: "Доступ к камере для сканирования",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Разрешите доступ к камере, чтобы фотографировать ценники на полке, или выберите готовое фото из галереи.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (cameraError == null) {
                            Button(
                                onClick = onRequestPermission,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("Включить камеру")
                            }
                        }
                        OutlinedButton(
                            onClick = onPickFromGallery,
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("pick_photo_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Из галереи")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoScanSection(
    onRecordVideo: () -> Unit,
    onPickVideo: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        OutlinedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Videocam,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Видео-проход вдоль полки",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "Медленно проведите камерой по витрине — ИИ извлечёт ключевые кадры и соберёт все товары и цены без дублей.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Button(
                    onClick = onRecordVideo,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("record_video_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Videocam, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Записать видео на камеру", style = MaterialTheme.typography.titleSmall)
                }

                OutlinedButton(
                    onClick = onPickVideo,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("pick_video_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.VideoLibrary, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Выбрать видео из галереи", style = MaterialTheme.typography.titleSmall)
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            ),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Советы для точного распознавания",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "• Снимайте видео длительностью 3–15 секунд с расстояния 30–60 см.\n" +
                        "• Старайтесь не смазывать ценники при движении.\n" +
                        "• После анализа вы сможете отредактировать цены и вписать любой магазин.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

@Composable
private fun ManualPriceEntryForm(
    stores: List<Store>,
    onSaveEntry: (PriceEntry, String, () -> Unit) -> Unit
) {
    var storeName by remember { mutableStateOf("") }
    var storeBranch by remember { mutableStateOf("") }
    var productName by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    var priceText by remember { mutableStateOf("") }
    var oldPriceText by remember { mutableStateOf("") }
    var unitAmountText by remember { mutableStateOf("") }
    var unitLabel by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(ProductCategories.ALL.first()) }
    var promo by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedCard(
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Магазин", style = MaterialTheme.typography.titleMedium)
                if (stores.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(stores, key = { it.id }) { store ->
                            FilterChip(
                                selected = storeName.equals(store.name, ignoreCase = true),
                                onClick = {
                                    storeName = store.name
                                    if (store.address.isNotBlank()) storeBranch = store.address
                                },
                                label = { Text(store.name) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Storefront, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = storeName,
                    onValueChange = { storeName = it },
                    label = { Text("Название магазина *") },
                    placeholder = { Text("Например: Пятёрочка, Магнит, ВкусВилл") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_store_input")
                )
                OutlinedTextField(
                    value = storeBranch,
                    onValueChange = { storeBranch = it },
                    label = { Text("Адрес или филиал (по желанию)") },
                    placeholder = { Text("ул. Ленина, 15") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        OutlinedCard(
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Товар и цена", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = productName,
                    onValueChange = { productName = it },
                    label = { Text("Название товара *") },
                    placeholder = { Text("Например: Молоко Домик в деревне 3.2%") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_product_input")
                )
                OutlinedTextField(
                    value = brand,
                    onValueChange = { brand = it },
                    label = { Text("Бренд (необязательно)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = { Text("Цена ₽ *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("manual_price_input")
                    )
                    OutlinedTextField(
                        value = oldPriceText,
                        onValueChange = { oldPriceText = it },
                        label = { Text("Старая цена") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = unitAmountText,
                        onValueChange = { unitAmountText = it },
                        label = { Text("Вес / объём") },
                        placeholder = { Text("0.93") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Row(
                        modifier = Modifier
                            .weight(1.3f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        UnitOptions.ALL.filter { it.isNotEmpty() }.forEach { unit ->
                            FilterChip(
                                selected = unitLabel == unit,
                                onClick = { unitLabel = if (unitLabel == unit) "" else unit },
                                label = { Text(unit) }
                            )
                        }
                    }
                }

                Text("Категория", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ProductCategories.ALL.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.LocalOffer,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Text("Акция / жёлтый ценник", style = MaterialTheme.typography.bodyMedium)
                    }
                    Switch(checked = promo, onCheckedChange = { promo = it })
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Заметка") },
                    placeholder = { Text("Например: цена по карте клуба") },
                    modifier = Modifier.fillMaxWidth()
                )

                validationError?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Button(
                    onClick = {
                        val parsedPrice = ProductNormalizer.parseDecimal(priceText)
                        if (storeName.isBlank()) {
                            validationError = "Введите название магазина."
                            return@Button
                        }
                        if (productName.isBlank()) {
                            validationError = "Введите название товара."
                            return@Button
                        }
                        if (parsedPrice == null || parsedPrice <= 0.0) {
                            validationError = "Введите корректную цену больше 0."
                            return@Button
                        }
                        validationError = null
                        val entry = PriceEntry(
                            productName = productName.trim(),
                            normalizedKey = ProductNormalizer.normalizeProductKey(productName),
                            brand = brand.trim(),
                            category = category,
                            storeName = storeName.trim(),
                            storeBranch = storeBranch.trim(),
                            price = parsedPrice,
                            oldPrice = ProductNormalizer.parseDecimal(oldPriceText)?.takeIf { it > 0.0 },
                            unitAmount = ProductNormalizer.parseDecimal(unitAmountText)?.takeIf { it > 0.0 },
                            unitLabel = unitLabel,
                            promo = promo,
                            sourceType = CaptureSource.MANUAL.wireValue,
                            notes = notes.trim()
                        )
                        onSaveEntry(entry, storeBranch) {
                            productName = ""
                            brand = ""
                            priceText = ""
                            oldPriceText = ""
                            unitAmountText = ""
                            notes = ""
                            promo = false
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("manual_save_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.EditNote, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Сохранить в базу", style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ScanProgressView(
    state: ScanUiState,
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = CircleShape,
            modifier = Modifier.size(84.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    modifier = Modifier.size(44.dp),
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 3.5.dp
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        when (state) {
            is ScanUiState.Extracting -> {
                Text(state.message, style = MaterialTheme.typography.titleLarge)
            }
            is ScanUiState.Analyzing -> {
                Text(
                    text = if (state.frameCount > 1) {
                        "Анализируем ${state.frameCount} кадров видео…"
                    } else {
                        "Читаем ценник с фото…"
                    },
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (state.streamedChars > 0) {
                        "Распознаём товары и цены (${state.streamedChars} симв.)"
                    } else {
                        "Определяем названия, цены, скидки и вес"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state.previews.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.previews) { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Кадр для анализа",
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(12.dp)),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                }
            }
            else -> Unit
        }
        Spacer(Modifier.height(24.dp))
        TextButton(onClick = onCancel) {
            Text("Отмена")
        }
    }
}

@Composable
private fun ScanReviewContent(
    state: ScanUiState.ReviewReady,
    stores: List<Store>,
    onUpdateStore: (String, String, String) -> Unit,
    onSelectStore: (Store) -> Unit,
    onUpdateDraft: (ScannedPriceDraft) -> Unit,
    onAddEmptyDraft: () -> Unit,
    onRemoveDraft: (String) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit
) {
    val selectedCount = state.drafts.count { it.selected }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, enabled = !state.isSaving) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Проверка ценников", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "Укажите магазин и проверьте позиции",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.previews.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.previews) { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Превью скана",
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(RoundedCornerShape(12.dp)),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                }
            }

            if (state.summaryNote.isNotBlank()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = state.summaryNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            item {
                OutlinedCard(
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Какой это магазин?", style = MaterialTheme.typography.titleMedium)

                        if (stores.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(stores, key = { it.id }) { store ->
                                    FilterChip(
                                        selected = state.storeName.equals(store.name, ignoreCase = true),
                                        onClick = { onSelectStore(store) },
                                        label = { Text(store.name) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.Storefront,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = state.storeName,
                            onValueChange = { onUpdateStore(it, state.storeBranch, state.storeNote) },
                            label = { Text("Название магазина *") },
                            placeholder = { Text("Например: Пятёрочка, Магнит, Перекрёсток") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("review_store_input")
                        )

                        OutlinedTextField(
                            value = state.storeBranch,
                            onValueChange = { onUpdateStore(state.storeName, it, state.storeNote) },
                            label = { Text("Адрес / филиал") },
                            placeholder = { Text("ул. Пушкина, 10") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("review_branch_input")
                        )

                        OutlinedTextField(
                            value = state.storeNote,
                            onValueChange = { onUpdateStore(state.storeName, state.storeBranch, it) },
                            label = { Text("Заметка о магазине (необязательно)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            items(state.drafts, key = { it.localId }) { draft ->
                DraftItemCard(
                    draft = draft,
                    onUpdate = onUpdateDraft,
                    onRemove = { onRemoveDraft(draft.localId) }
                )
            }

            item {
                OutlinedButton(
                    onClick = onAddEmptyDraft,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Добавить ещё позицию")
                }
            }
        }

        Surface(
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onBack,
                    enabled = !state.isSaving,
                    modifier = Modifier.height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Отмена")
                }
                Button(
                    onClick = onSave,
                    enabled = !state.isSaving && selectedCount > 0,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("save_scan_batch_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    if (state.isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Rounded.Check, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Сохранить в базу ($selectedCount)")
                    }
                }
            }
        }
    }
}

@Composable
private fun DraftItemCard(
    draft: ScannedPriceDraft,
    onUpdate: (ScannedPriceDraft) -> Unit,
    onRemove: () -> Unit
) {
    OutlinedCard(
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (draft.selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = draft.selected,
                    onCheckedChange = { onUpdate(draft.copy(selected = it)) }
                )
                Text(
                    text = draft.productName.ifBlank { "Новая позиция" },
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onUpdate(draft.copy(selected = !draft.selected)) },
                    maxLines = 1
                )
                IconButton(onClick = onRemove) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Удалить позицию",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = draft.productName,
                onValueChange = { onUpdate(draft.copy(productName = it)) },
                label = { Text("Название товара *") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = draft.priceText,
                    onValueChange = { onUpdate(draft.copy(priceText = it)) },
                    label = { Text("Цена ${draft.currency} *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = draft.oldPriceText,
                    onValueChange = { onUpdate(draft.copy(oldPriceText = it)) },
                    label = { Text("Старая цена") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = draft.unitAmountText,
                    onValueChange = { onUpdate(draft.copy(unitAmountText = it)) },
                    label = { Text("Вес/объём") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    modifier = Modifier
                        .weight(1.3f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    UnitOptions.ALL.filter { it.isNotEmpty() }.forEach { unit ->
                        FilterChip(
                            selected = draft.unitLabel == unit,
                            onClick = {
                                onUpdate(draft.copy(unitLabel = if (draft.unitLabel == unit) "" else unit))
                            },
                            label = { Text(unit) }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ProductCategories.ALL.forEach { cat ->
                    FilterChip(
                        selected = draft.category == cat,
                        onClick = { onUpdate(draft.copy(category = cat)) },
                        label = { Text(cat) }
                    )
                }
            }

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
                        Icons.Rounded.LocalOffer,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text("Акция", style = MaterialTheme.typography.bodyMedium)
                }
                Switch(
                    checked = draft.promo,
                    onCheckedChange = { onUpdate(draft.copy(promo = it)) }
                )
            }

            OutlinedTextField(
                value = draft.notes,
                onValueChange = { onUpdate(draft.copy(notes = it)) },
                label = { Text("Заметка к ценнику") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun createTempVideoUri(context: Context): Uri {
    val dir = File(context.cacheDir, "camera_media").apply { mkdirs() }
    val file = File(dir, "shelf_${System.currentTimeMillis()}.mp4")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}
