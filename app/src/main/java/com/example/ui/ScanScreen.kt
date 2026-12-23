package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.PermMedia
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.CaptureSource
import com.example.data.model.PriceEntry
import com.example.data.model.ProductCategories
import com.example.data.model.ProductNormalizer
import com.example.data.model.ScannedPriceDraft
import com.example.data.model.Store
import com.example.data.model.UnitOptions
import com.example.data.ocr.LiveOcrReading

private enum class ScanInputTab(val label: String) {
    CAMERA("Камера"),
    GALLERY("Фото и видео"),
    MANUAL("Вручную")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
    scanState: ScanUiState,
    liveReading: LiveOcrReading?,
    stores: List<Store>,
    onLiveFrame: (Bitmap, Int) -> Unit,
    onCaptureBitmap: (Bitmap, Int, CaptureSource) -> Unit,
    onPickMediaUri: (Uri) -> Unit,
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

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let(onPickMediaUri)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let(onPickPhotoUri)
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let(onAnalyzeVideoUri)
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
                CameraScanSection(
                    hasCameraPermission = hasCameraPermission,
                    liveReading = liveReading,
                    onRequestPermission = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                    onLiveFrame = onLiveFrame,
                    onCaptureBitmap = onCaptureBitmap,
                    onVideoRecorded = onAnalyzeVideoUri,
                    onPickFromGallery = {
                        mediaPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                        )
                    }
                )
            }
            ScanInputTab.GALLERY -> {
                GalleryPickerSection(
                    onPickAnyMedia = {
                        mediaPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                        )
                    },
                    onPickPhoto = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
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
private fun GalleryPickerSection(
    onPickAnyMedia: () -> Unit,
    onPickPhoto: () -> Unit,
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
                                imageVector = Icons.Rounded.PermMedia,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Готовые фото и видео",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "Выберите снимок ценника или видеозапись полки — офлайн-OCR разберёт кадры на устройстве без интернета.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Button(
                    onClick = onPickAnyMedia,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("pick_any_media_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.PermMedia, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Выбрать фото или видео", style = MaterialTheme.typography.titleSmall)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onPickPhoto,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("pick_photo_only_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Фото")
                    }

                    OutlinedButton(
                        onClick = onPickVideo,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("pick_video_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.VideoLibrary, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Видео")
                    }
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
                    text = "Советы для офлайн-распознавания",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "• Держите ценник ровно, без сильного наклона и бликов.\n" +
                        "• Для видео достаточно 3–15 секунд плавного прохода вдоль полки.\n" +
                        "• Если цифры распознались неидеально, сырой текст доступен на экране проверки.",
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
                    text = if (state.totalFrames > 1) {
                        "Распознаём кадры видео (${state.processedFrames}/${state.totalFrames})…"
                    } else {
                        "Считываем текст ценника (Tesseract OCR)…"
                    },
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Поиск названия, цены, скидки и веса полностью офлайн",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state.previews.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.previews) { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Кадр для распознавания",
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
