package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.CaptureSource
import com.example.data.model.CompareSortMode
import com.example.data.model.PriceEntry
import com.example.data.model.ProductComparisonGroup
import com.example.data.model.ProductNormalizer
import com.example.data.model.ScannedPriceDraft
import com.example.data.model.Store
import com.example.data.model.StorePalette
import com.example.data.ocr.LiveOcrReading
import com.example.data.ocr.MediaFrameExtractor
import com.example.data.ocr.TesseractOcrEngine
import com.example.data.repository.PriceRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface ScanUiState {
    data object Idle : ScanUiState
    data class Extracting(val message: String) : ScanUiState
    data class Analyzing(
        val processedFrames: Int,
        val totalFrames: Int,
        val previews: List<Bitmap>
    ) : ScanUiState
    data class ReviewReady(
        val drafts: List<ScannedPriceDraft>,
        val rawOcrText: String,
        val previews: List<Bitmap>,
        val source: CaptureSource,
        val storeName: String,
        val storeBranch: String,
        val storeNote: String,
        val summaryNote: String,
        val isSaving: Boolean = false
    ) : ScanUiState
    data class Error(val message: String) : ScanUiState
}

class MainViewModel(
    private val repository: PriceRepository,
    private val ocrEngine: TesseractOcrEngine
) : ViewModel() {

    val storesState: StateFlow<UiState<List<Store>>> = repository.observeStores()
        .map<List<Store>, UiState<List<Store>>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing stores", error)
            emit(UiState.Error(error.message ?: "Не удалось загрузить магазины"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val entriesState: StateFlow<UiState<List<PriceEntry>>> = repository.observePriceEntries()
        .map<List<PriceEntry>, UiState<List<PriceEntry>>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing price entries", error)
            emit(UiState.Error(error.message ?: "Не удалось загрузить цены"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    private val _scanState = MutableStateFlow<ScanUiState>(ScanUiState.Idle)
    val scanState: StateFlow<ScanUiState> = _scanState.asStateFlow()

    private val _liveReading = MutableStateFlow<LiveOcrReading?>(null)
    val liveReading: StateFlow<LiveOcrReading?> = _liveReading.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _compareQuery = MutableStateFlow("")
    val compareQuery: StateFlow<String> = _compareQuery.asStateFlow()

    private val _compareCategory = MutableStateFlow<String?>(null)
    val compareCategory: StateFlow<String?> = _compareCategory.asStateFlow()

    private val _compareSort = MutableStateFlow(CompareSortMode.MAX_SAVINGS)
    val compareSort: StateFlow<CompareSortMode> = _compareSort.asStateFlow()

    private val liveAnalysisBusy = AtomicBoolean(false)
    @Volatile
    private var lastLiveAnalysisMs: Long = 0L

    val comparisonGroups: StateFlow<List<ProductComparisonGroup>> = combine(
        entriesState,
        _compareQuery,
        _compareCategory,
        _compareSort
    ) { state, query, category, sort ->
        val entries = (state as? UiState.Success)?.data ?: return@combine emptyList()
        val allGroups = ProductNormalizer.groupForComparison(entries)
        val filtered = allGroups.filter { group ->
            val matchesQuery = query.isBlank() ||
                group.displayName.contains(query, ignoreCase = true) ||
                group.entriesSortedByPrice.any { it.storeName.contains(query, ignoreCase = true) }
            val matchesCategory = category == null || group.category.equals(category, ignoreCase = true)
            matchesQuery && matchesCategory
        }
        when (sort) {
            CompareSortMode.MAX_SAVINGS -> filtered.sortedWith(
                compareByDescending<ProductComparisonGroup> { it.distinctStoreCount > 1 }
                    .thenByDescending { it.savingsPercent }
                    .thenByDescending { it.savingsAmount }
            )
            CompareSortMode.MOST_STORES -> filtered.sortedWith(
                compareByDescending<ProductComparisonGroup> { it.distinctStoreCount }
                    .thenByDescending { it.entriesSortedByPrice.size }
            )
            CompareSortMode.LOWEST_PRICE -> filtered.sortedBy { it.bestEntry.price }
            CompareSortMode.ALPHABETICAL -> filtered.sortedBy { it.displayName.lowercase(Locale.getDefault()) }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList()
    )

    fun setCompareQuery(value: String) {
        _compareQuery.value = value
    }

    fun setCompareCategory(value: String?) {
        _compareCategory.value = value
    }

    fun setCompareSort(mode: CompareSortMode) {
        _compareSort.value = mode
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    fun dismissScanFlow() {
        _scanState.value = ScanUiState.Idle
    }

    fun clearLiveReading() {
        _liveReading.value = null
    }

    fun processLivePreviewFrame(context: Context, rawBitmap: Bitmap, rotationDegrees: Int) {
        if (_scanState.value !is ScanUiState.Idle) {
            if (!rawBitmap.isRecycled) rawBitmap.recycle()
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastLiveAnalysisMs < LIVE_THROTTLE_MS || !liveAnalysisBusy.compareAndSet(false, true)) {
            if (!rawBitmap.isRecycled) rawBitmap.recycle()
            return
        }
        lastLiveAnalysisMs = now

        val appContext = context.applicationContext
        viewModelScope.launch {
            try {
                val scaled = withContext(Dispatchers.Default) {
                    MediaFrameExtractor.scaleAndRotateBitmap(rawBitmap, rotationDegrees, maxDimension = 960)
                }
                if (scaled !== rawBitmap && !rawBitmap.isRecycled) {
                    rawBitmap.recycle()
                }
                val reading = ocrEngine.recognizeLiveFrame(appContext, scaled)
                if (!scaled.isRecycled) scaled.recycle()
                if (reading != null) {
                    _liveReading.value = reading
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "Live frame OCR skipped: ${e.message}")
            } finally {
                liveAnalysisBusy.set(false)
            }
        }
    }

    fun analyzeCameraBitmap(context: Context, rawBitmap: Bitmap, rotationDegrees: Int, source: CaptureSource = CaptureSource.CAMERA) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            try {
                _scanState.value = ScanUiState.Extracting("Подготовка снимка ценника…")
                val prepared = withContext(Dispatchers.Default) {
                    MediaFrameExtractor.scaleAndRotateBitmap(rawBitmap, rotationDegrees)
                }
                runOfflineOcr(appContext, listOf(prepared), source)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Camera bitmap OCR failed", e)
                _scanState.value = ScanUiState.Error(e.localizedMessage ?: "Ошибка обработки фото.")
            }
        }
    }

    fun analyzePickedMediaUri(context: Context, uri: Uri) {
        val mime = context.contentResolver.getType(uri).orEmpty()
        if (mime.startsWith("video/")) {
            analyzeVideoUri(context, uri)
        } else {
            analyzePhotoUri(context, uri)
        }
    }

    fun analyzePhotoUri(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            try {
                _scanState.value = ScanUiState.Extracting("Загрузка выбранного фото…")
                val bitmap = MediaFrameExtractor.loadScaledBitmapFromUri(appContext, uri)
                runOfflineOcr(appContext, listOf(bitmap), CaptureSource.PHOTO)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Photo URI OCR failed", e)
                _scanState.value = ScanUiState.Error(e.localizedMessage ?: "Не удалось прочитать фото.")
            }
        }
    }

    fun analyzeVideoUri(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            try {
                _scanState.value = ScanUiState.Extracting("Извлекаем ключевые кадры из видео…")
                val frames = MediaFrameExtractor.extractVideoFrames(appContext, uri)
                runOfflineOcr(appContext, frames, CaptureSource.VIDEO)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Video URI OCR failed", e)
                _scanState.value = ScanUiState.Error(e.localizedMessage ?: "Не удалось обработать видео.")
            }
        }
    }

    private suspend fun runOfflineOcr(
        appContext: Context,
        frames: List<Bitmap>,
        source: CaptureSource
    ) {
        _scanState.value = ScanUiState.Analyzing(
            processedFrames = 0,
            totalFrames = frames.size,
            previews = frames
        )
        val result = ocrEngine.analyzeFrames(appContext, frames, source) { done, total ->
            val current = _scanState.value
            if (current is ScanUiState.Analyzing) {
                _scanState.value = current.copy(processedFrames = done, totalFrames = total)
            }
        }

        val drafts = if (result.items.isNotEmpty()) {
            result.items
        } else {
            listOf(ScannedPriceDraft(localId = UUID.randomUUID().toString()))
        }

        _scanState.value = ScanUiState.ReviewReady(
            drafts = drafts,
            rawOcrText = result.rawText,
            previews = frames,
            source = source,
            storeName = result.detectedStoreHint,
            storeBranch = "",
            storeNote = "",
            summaryNote = result.summaryNote
        )
    }

    fun updateReviewStore(name: String, branch: String, note: String) {
        val current = _scanState.value as? ScanUiState.ReviewReady ?: return
        _scanState.value = current.copy(
            storeName = name,
            storeBranch = branch,
            storeNote = note
        )
    }

    fun selectExistingStoreForReview(store: Store) {
        val current = _scanState.value as? ScanUiState.ReviewReady ?: return
        _scanState.value = current.copy(
            storeName = store.name,
            storeBranch = store.address,
            storeNote = store.note
        )
    }

    fun updateDraft(updated: ScannedPriceDraft) {
        val current = _scanState.value as? ScanUiState.ReviewReady ?: return
        _scanState.value = current.copy(
            drafts = current.drafts.map { if (it.localId == updated.localId) updated else it }
        )
    }

    fun addEmptyDraftRow() {
        val current = _scanState.value as? ScanUiState.ReviewReady ?: return
        _scanState.value = current.copy(
            drafts = current.drafts + ScannedPriceDraft(localId = UUID.randomUUID().toString())
        )
    }

    fun removeDraftRow(localId: String) {
        val current = _scanState.value as? ScanUiState.ReviewReady ?: return
        val remaining = current.drafts.filterNot { it.localId == localId }
        _scanState.value = current.copy(drafts = remaining)
    }

    fun saveReviewedItems() {
        val current = _scanState.value as? ScanUiState.ReviewReady ?: return
        if (current.isSaving) return

        val cleanStore = current.storeName.trim()
        if (cleanStore.isEmpty()) {
            _actionMessage.value = "Укажите название магазина перед сохранением."
            return
        }

        val selectedDrafts = current.drafts.filter { it.selected }
        if (selectedDrafts.isEmpty()) {
            _actionMessage.value = "Отметьте хотя бы один товар."
            return
        }

        val entriesToSave = mutableListOf<PriceEntry>()
        for (draft in selectedDrafts) {
            val name = draft.productName.trim()
            val price = ProductNormalizer.parseDecimal(draft.priceText)
            if (name.isEmpty() || price == null || price <= 0.0 || price > 1_000_000.0) {
                _actionMessage.value = "Проверьте название и цену у отмеченных товаров."
                return
            }
            val oldPrice = ProductNormalizer.parseDecimal(draft.oldPriceText)
                ?.takeIf { it > 0.0 && it <= 1_000_000.0 }
            val unitAmount = ProductNormalizer.parseDecimal(draft.unitAmountText)
                ?.takeIf { it > 0.0 && it <= 100_000.0 }
            entriesToSave.add(
                PriceEntry(
                    productName = name,
                    normalizedKey = ProductNormalizer.normalizeProductKey(name),
                    brand = draft.brand.trim(),
                    category = draft.category,
                    storeName = cleanStore,
                    storeBranch = current.storeBranch.trim(),
                    price = price,
                    oldPrice = oldPrice,
                    currency = draft.currency.ifBlank { "₽" },
                    unitAmount = unitAmount,
                    unitLabel = draft.unitLabel.trim(),
                    promo = draft.promo,
                    sourceType = current.source.wireValue,
                    notes = draft.notes.trim()
                )
            )
        }

        viewModelScope.launch {
            _scanState.value = current.copy(isSaving = true)
            val existingStores = (storesState.value as? UiState.Success)?.data ?: emptyList()
            val result = repository.saveScannedBatch(
                entries = entriesToSave,
                storeName = cleanStore,
                storeBranch = current.storeBranch,
                storeNote = current.storeNote,
                existingStores = existingStores
            )
            result.fold(
                onSuccess = { count ->
                    _scanState.value = ScanUiState.Idle
                    _actionMessage.value = "Сохранено в базу: $count поз. ($cleanStore)"
                },
                onFailure = { err ->
                    _scanState.value = current.copy(isSaving = false)
                    _actionMessage.value = err.localizedMessage ?: "Не удалось сохранить цены."
                }
            )
        }
    }

    fun saveManualOrEditedEntry(
        entry: PriceEntry,
        ensureStoreBranch: String = "",
        onDone: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = repository.savePriceEntry(entry)
            result.fold(
                onSuccess = {
                    val existingStores = (storesState.value as? UiState.Success)?.data ?: emptyList()
                    val cleanStore = entry.storeName.trim()
                    val exists = existingStores.any {
                        it.name.trim().equals(cleanStore, ignoreCase = true)
                    }
                    if (!exists && cleanStore.isNotEmpty()) {
                        repository.saveStore(
                            storeId = null,
                            name = cleanStore,
                            address = ensureStoreBranch.trim(),
                            note = "",
                            colorHex = StorePalette.HEX_OPTIONS[
                                existingStores.size % StorePalette.HEX_OPTIONS.size
                            ]
                        )
                    }
                    _actionMessage.value = if (entry.id.isBlank()) {
                        "Товар «${entry.productName}» добавлен в базу"
                    } else {
                        "Запись обновлена"
                    }
                    onDone()
                },
                onFailure = { err ->
                    _actionMessage.value = err.localizedMessage ?: "Ошибка сохранения записи"
                }
            )
        }
    }

    fun deleteEntry(entryId: String) {
        viewModelScope.launch {
            repository.deletePriceEntry(entryId).fold(
                onSuccess = { _actionMessage.value = "Запись удалена" },
                onFailure = { err -> _actionMessage.value = err.localizedMessage ?: "Ошибка удаления" }
            )
        }
    }

    fun saveStore(
        storeId: String?,
        name: String,
        address: String,
        note: String,
        colorHex: String,
        onDone: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.saveStore(storeId, name, address, note, colorHex).fold(
                onSuccess = {
                    _actionMessage.value = if (storeId == null) "Магазин «$name» сохранён" else "Магазин обновлён"
                    onDone()
                },
                onFailure = { err ->
                    _actionMessage.value = err.localizedMessage ?: "Ошибка сохранения магазина"
                }
            )
        }
    }

    fun deleteStore(storeId: String) {
        viewModelScope.launch {
            repository.deleteStore(storeId).fold(
                onSuccess = { _actionMessage.value = "Магазин удалён" },
                onFailure = { err -> _actionMessage.value = err.localizedMessage ?: "Ошибка удаления магазина" }
            )
        }
    }

    fun exportBackupJson(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            repository.exportBackupJson().fold(
                onSuccess = { json ->
                    runCatching {
                        withContext(Dispatchers.IO) {
                            appContext.contentResolver.openOutputStream(uri)?.use { stream ->
                                stream.write(json.toByteArray(Charsets.UTF_8))
                                stream.flush()
                            } ?: error("Не удалось открыть файл для записи.")
                        }
                    }.fold(
                        onSuccess = { _actionMessage.value = "Резервная копия JSON сохранена" },
                        onFailure = { err -> _actionMessage.value = err.localizedMessage ?: "Ошибка записи файла" }
                    )
                },
                onFailure = { err ->
                    _actionMessage.value = err.localizedMessage ?: "Не удалось подготовить экспорт"
                }
            )
        }
    }

    fun exportBackupCsv(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            repository.exportBackupCsv().fold(
                onSuccess = { csv ->
                    runCatching {
                        withContext(Dispatchers.IO) {
                            appContext.contentResolver.openOutputStream(uri)?.use { stream ->
                                stream.write(csv.toByteArray(Charsets.UTF_8))
                                stream.flush()
                            } ?: error("Не удалось открыть файл для записи.")
                        }
                    }.fold(
                        onSuccess = { _actionMessage.value = "Таблица цен CSV сохранена" },
                        onFailure = { err -> _actionMessage.value = err.localizedMessage ?: "Ошибка записи CSV" }
                    )
                },
                onFailure = { err ->
                    _actionMessage.value = err.localizedMessage ?: "Не удалось подготовить CSV"
                }
            )
        }
    }

    fun importBackupJson(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val rawResult = runCatching {
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readText()
                    } ?: error("Не удалось прочитать выбранный файл.")
                }
            }
            val rawJson = rawResult.getOrElse { err ->
                _actionMessage.value = err.localizedMessage ?: "Ошибка чтения файла"
                return@launch
            }
            repository.importBackupJson(rawJson).fold(
                onSuccess = { stats ->
                    _actionMessage.value = "Импорт завершён: магазинов +${stats.storesAdded}, цен +${stats.entriesAdded}"
                },
                onFailure = { err ->
                    _actionMessage.value = err.localizedMessage ?: "Некорректный файл резервной копии"
                }
            )
        }
    }

    override fun onCleared() {
        ocrEngine.release()
        super.onCleared()
    }

    private companion object {
        const val TAG = "MainViewModel"
        const val STOP_TIMEOUT_MILLIS = 5000L
        const val LIVE_THROTTLE_MS = 850L
    }
}
