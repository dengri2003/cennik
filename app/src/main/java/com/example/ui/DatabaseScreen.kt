package com.example.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.example.data.model.CaptureSource
import com.example.data.model.PriceEntry
import com.example.data.model.ProductCategories
import com.example.data.model.ProductNormalizer
import com.example.data.model.Store
import com.example.data.model.StorePalette
import com.example.data.model.UnitOptions
import com.example.ui.theme.PriceMonoStyle
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.TableChart
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class DatabaseSubTab(val label: String) {
    ENTRIES("Цены"),
    STORES("Магазины"),
    BACKUP("Файл")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatabaseScreen(
    entriesState: UiState<List<PriceEntry>>,
    storesState: UiState<List<Store>>,
    onSaveEntry: (PriceEntry, String, () -> Unit) -> Unit,
    onDeleteEntry: (String) -> Unit,
    onSaveStore: (String?, String, String, String, String, () -> Unit) -> Unit,
    onDeleteStore: (String) -> Unit,
    onExportJson: (Uri) -> Unit,
    onExportCsv: (Uri) -> Unit,
    onImportJson: (Uri) -> Unit
) {
    var subTab by remember { mutableStateOf(DatabaseSubTab.ENTRIES) }
    var editingEntry by remember { mutableStateOf<PriceEntry?>(null) }
    var editingStore by remember { mutableStateOf<Store?>(null) }
    var showCreateStoreDialog by remember { mutableStateOf(false) }

    val stores = (storesState as? UiState.Success)?.data ?: emptyList()
    val entries = (entriesState as? UiState.Success)?.data ?: emptyList()

    editingEntry?.let { entry ->
        EntryEditorDialog(
            initialEntry = entry,
            stores = stores,
            title = if (entry.id.isBlank()) "Добавить цену" else "Редактировать запись",
            onDismiss = { editingEntry = null },
            onSave = { updated, branch ->
                onSaveEntry(updated, branch) { editingEntry = null }
            }
        )
    }

    if (showCreateStoreDialog || editingStore != null) {
        StoreEditorDialog(
            initialStore = editingStore,
            onDismiss = {
                showCreateStoreDialog = false
                editingStore = null
            },
            onSave = { id, name, address, note, colorHex ->
                onSaveStore(id, name, address, note, colorHex) {
                    showCreateStoreDialog = false
                    editingStore = null
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            DatabaseSubTab.entries.forEachIndexed { index, tab ->
                SegmentedButton(
                    selected = subTab == tab,
                    onClick = { subTab = tab },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = DatabaseSubTab.entries.size
                    ),
                    modifier = Modifier.testTag("db_tab_${tab.name.lowercase()}")
                ) {
                    val label = when (tab) {
                        DatabaseSubTab.ENTRIES -> "${tab.label} (${entries.size})"
                        DatabaseSubTab.STORES -> "${tab.label} (${stores.size})"
                        DatabaseSubTab.BACKUP -> tab.label
                    }
                    Text(label, maxLines = 1)
                }
            }
        }

        when (subTab) {
            DatabaseSubTab.ENTRIES -> {
                EntriesDatabaseList(
                    entriesState = entriesState,
                    stores = stores,
                    onAddNew = { editingEntry = PriceEntry(sourceType = CaptureSource.MANUAL.wireValue) },
                    onEdit = { editingEntry = it },
                    onDelete = onDeleteEntry
                )
            }
            DatabaseSubTab.STORES -> {
                StoresDatabaseList(
                    storesState = storesState,
                    entries = entries,
                    onAddStore = { showCreateStoreDialog = true },
                    onEditStore = { editingStore = it },
                    onDeleteStore = onDeleteStore
                )
            }
            DatabaseSubTab.BACKUP -> {
                BackupRestoreSection(
                    entriesCount = entries.size,
                    storesCount = stores.size,
                    onExportJson = onExportJson,
                    onExportCsv = onExportCsv,
                    onImportJson = onImportJson
                )
            }
        }
    }
}

@Composable
private fun EntriesDatabaseList(
    entriesState: UiState<List<PriceEntry>>,
    stores: List<Store>,
    onAddNew: () -> Unit,
    onEdit: (PriceEntry) -> Unit,
    onDelete: (String) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var storeFilter by remember { mutableStateOf<String?>(null) }
    var promoOnly by remember { mutableStateOf(false) }

    when (entriesState) {
        is UiState.Loading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        is UiState.Error -> {
            Text(entriesState.message, color = MaterialTheme.colorScheme.error)
        }
        is UiState.Success -> {
            val allEntries = entriesState.data
            val storeNames = remember(allEntries, stores) {
                (stores.map { it.name } + allEntries.map { it.storeName })
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinctBy { it.lowercase(Locale.getDefault()) }
            }
            val filtered = remember(allEntries, search, storeFilter, promoOnly) {
                allEntries.filter { entry ->
                    val matchesSearch = search.isBlank() ||
                        entry.productName.contains(search, ignoreCase = true) ||
                        entry.storeName.contains(search, ignoreCase = true) ||
                        entry.notes.contains(search, ignoreCase = true)
                    val matchesStore = storeFilter == null ||
                        entry.storeName.equals(storeFilter, ignoreCase = true)
                    val matchesPromo = !promoOnly || entry.promo
                    matchesSearch && matchesStore && matchesPromo
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = search,
                            onValueChange = { search = it },
                            placeholder = { Text("Поиск по базе цен…") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = {
                                if (search.isNotEmpty()) {
                                    IconButton(onClick = { search = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Очистить")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = onAddNew,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("db_add_entry_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Добавить цену")
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = promoOnly,
                            onClick = { promoOnly = !promoOnly },
                            label = { Text("Акции") },
                            leadingIcon = {
                                Icon(Icons.Rounded.LocalOffer, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                        FilterChip(
                            selected = storeFilter == null,
                            onClick = { storeFilter = null },
                            label = { Text("Все магазины") }
                        )
                        storeNames.forEach { name ->
                            FilterChip(
                                selected = storeFilter.equals(name, ignoreCase = true),
                                onClick = {
                                    storeFilter = if (storeFilter.equals(name, ignoreCase = true)) null else name
                                },
                                label = { Text(name) }
                            )
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item {
                        OutlinedCard(
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (allEntries.isEmpty()) {
                                    "База пока пуста. Отсканируйте ценник или добавьте запись кнопкой +."
                                } else {
                                    "Нет записей по выбранным фильтрам."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { entry ->
                        PriceEntryCard(
                            entry = entry,
                            onEdit = { onEdit(entry) },
                            onDelete = { onDelete(entry.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PriceEntryCard(
    entry: PriceEntry,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("d MMM", Locale.forLanguageTag("ru")) }
    val dateStr = dateFormat.format(Date(entry.createdAtMillis))

    OutlinedCard(
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.productName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = buildString {
                            append(entry.storeName)
                            if (entry.storeBranch.isNotBlank()) append(" • ${entry.storeBranch}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = ProductNormalizer.formatPrice(entry.price, entry.currency),
                        style = PriceMonoStyle,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    entry.oldPrice?.let { old ->
                        Text(
                            text = ProductNormalizer.formatPrice(old, entry.currency),
                            style = MaterialTheme.typography.bodySmall.copy(
                                textDecoration = TextDecoration.LineThrough
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = entry.captureSource().displayLabel,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    entry.formattedUnitSummary()?.let { unit ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = unit,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (entry.promo) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = entry.discountPercent()?.let { "−$it%" } ?: "Акция",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    IconButton(onClick = onEdit) {
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = "Редактировать цену",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Удалить запись",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (entry.notes.isNotBlank()) {
                Text(
                    text = entry.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StoresDatabaseList(
    storesState: UiState<List<Store>>,
    entries: List<PriceEntry>,
    onAddStore: () -> Unit,
    onEditStore: (Store) -> Unit,
    onDeleteStore: (String) -> Unit
) {
    val comparisonGroups = remember(entries) { ProductNormalizer.groupForComparison(entries) }

    when (storesState) {
        is UiState.Loading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        is UiState.Error -> {
            Text(storesState.message, color = MaterialTheme.colorScheme.error)
        }
        is UiState.Success -> {
            val stores = storesState.data
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Button(
                        onClick = onAddStore,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("add_store_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Добавить свой магазин")
                    }
                }

                if (stores.isEmpty()) {
                    item {
                        OutlinedCard(
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Список магазинов пуст. Добавьте магазины вручную или укажите название при сохранении скана.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                } else {
                    items(stores, key = { it.id }) { store ->
                        val itemsCount = entries.count {
                            it.storeName.trim().equals(store.name.trim(), ignoreCase = true)
                        }
                        val bestWins = comparisonGroups.count { group ->
                            group.distinctStoreCount > 1 &&
                                group.bestEntry.storeName.trim().equals(store.name.trim(), ignoreCase = true)
                        }
                        val badgeColor = remember(store.colorHex) {
                            runCatching { Color(store.colorHex.toColorInt()) }
                                .getOrDefault(Color(0xFF0E6B4B))
                        }

                        OutlinedCard(
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    color = badgeColor.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Rounded.Storefront,
                                            contentDescription = null,
                                            tint = badgeColor
                                        )
                                    }
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = store.name,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    if (store.address.isNotBlank()) {
                                        Text(
                                            text = store.address,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (store.note.isNotBlank()) {
                                        Text(
                                            text = store.note,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = buildString {
                                            append("Цен в базе: $itemsCount")
                                            if (bestWins > 0) append(" • Лучших цен: $bestWins")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }

                                IconButton(onClick = { onEditStore(store) }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Редактировать магазин")
                                }
                                IconButton(onClick = { onDeleteStore(store.id) }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Удалить магазин",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BackupRestoreSection(
    entriesCount: Int,
    storesCount: Int,
    onExportJson: (Uri) -> Unit,
    onExportCsv: (Uri) -> Unit,
    onImportJson: (Uri) -> Unit
) {
    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let(onExportJson)
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        uri?.let(onExportCsv)
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let(onImportJson)
    }

    val fileDate = remember {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        OutlinedCard(
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Локальная резервная копия", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "Все данные хранятся на этом устройстве (магазинов: $storesCount, цен: $entriesCount). " +
                        "Вы можете сохранить базу в файл или перенести её с другого телефона без облака.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = { exportJsonLauncher.launch("cennik-backup-$fileDate.json") },
                    enabled = storesCount > 0 || entriesCount > 0,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("export_json_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Экспорт базы (.json)")
                }

                OutlinedButton(
                    onClick = { exportCsvLauncher.launch("cennik-prices-$fileDate.csv") },
                    enabled = entriesCount > 0,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("export_csv_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.TableChart, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Выгрузить таблицу (.csv)")
                }

                OutlinedButton(
                    onClick = {
                        importJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("import_json_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Импорт из файла (.json)")
                }
            }
        }
    }
}

@Composable
fun EntryEditorDialog(
    initialEntry: PriceEntry,
    stores: List<Store>,
    title: String,
    onDismiss: () -> Unit,
    onSave: (PriceEntry, String) -> Unit
) {
    var storeName by remember { mutableStateOf(initialEntry.storeName) }
    var storeBranch by remember { mutableStateOf(initialEntry.storeBranch) }
    var productName by remember { mutableStateOf(initialEntry.productName) }
    var priceText by remember {
        mutableStateOf(if (initialEntry.price > 0.0) initialEntry.price.toString().removeSuffix(".0") else "")
    }
    var oldPriceText by remember {
        mutableStateOf(initialEntry.oldPrice?.toString()?.removeSuffix(".0") ?: "")
    }
    var unitAmountText by remember {
        mutableStateOf(initialEntry.unitAmount?.toString()?.removeSuffix(".0") ?: "")
    }
    var unitLabel by remember { mutableStateOf(initialEntry.unitLabel) }
    var category by remember { mutableStateOf(initialEntry.category) }
    var promo by remember { mutableStateOf(initialEntry.promo) }
    var notes by remember { mutableStateOf(initialEntry.notes) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (stores.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        stores.forEach { st ->
                            FilterChip(
                                selected = storeName.equals(st.name, ignoreCase = true),
                                onClick = {
                                    storeName = st.name
                                    if (st.address.isNotBlank()) storeBranch = st.address
                                },
                                label = { Text(st.name) }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = storeName,
                    onValueChange = { storeName = it },
                    label = { Text("Магазин *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = storeBranch,
                    onValueChange = { storeBranch = it },
                    label = { Text("Адрес / филиал") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = productName,
                    onValueChange = { productName = it },
                    label = { Text("Товар *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = { Text("Цена *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = oldPriceText,
                        onValueChange = { oldPriceText = it },
                        label = { Text("Старая") },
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
                        value = unitAmountText,
                        onValueChange = { unitAmountText = it },
                        label = { Text("Вес") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Row(
                        modifier = Modifier
                            .weight(1.3f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        UnitOptions.ALL.filter { it.isNotEmpty() }.forEach { u ->
                            FilterChip(
                                selected = unitLabel == u,
                                onClick = { unitLabel = if (unitLabel == u) "" else u },
                                label = { Text(u) }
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
                    Text("Акция", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = promo, onCheckedChange = { promo = it })
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Заметка") },
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val price = ProductNormalizer.parseDecimal(priceText)
                    if (storeName.isBlank() || productName.isBlank() || price == null || price <= 0.0) {
                        error = "Заполните магазин, товар и цену больше 0."
                        return@Button
                    }
                    onSave(
                        initialEntry.copy(
                            storeName = storeName.trim(),
                            storeBranch = storeBranch.trim(),
                            productName = productName.trim(),
                            normalizedKey = ProductNormalizer.normalizeProductKey(productName),
                            category = category,
                            price = price,
                            oldPrice = ProductNormalizer.parseDecimal(oldPriceText)?.takeIf { it > 0.0 },
                            unitAmount = ProductNormalizer.parseDecimal(unitAmountText)?.takeIf { it > 0.0 },
                            unitLabel = unitLabel,
                            promo = promo,
                            notes = notes.trim()
                        ),
                        storeBranch.trim()
                    )
                }
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )
}

@Composable
private fun StoreEditorDialog(
    initialStore: Store?,
    onDismiss: () -> Unit,
    onSave: (String?, String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf(initialStore?.name ?: "") }
    var address by remember { mutableStateOf(initialStore?.address ?: "") }
    var note by remember { mutableStateOf(initialStore?.note ?: "") }
    var colorHex by remember { mutableStateOf(initialStore?.colorHex ?: StorePalette.HEX_OPTIONS.first()) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialStore == null) "Новый магазин" else "Редактировать магазин") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название магазина *") },
                    placeholder = { Text("Например: ВкусВилл, Рынок, Ашан") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Адрес или район") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Заметка (карта, часы работы и т.д.)") },
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Цвет метки", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StorePalette.HEX_OPTIONS.forEach { hex ->
                        val c = Color(hex.toColorInt())
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(c)
                                .clickable { colorHex = hex },
                            contentAlignment = Alignment.Center
                        ) {
                            if (colorHex == hex) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                        }
                    }
                }
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isBlank()) {
                        error = "Введите название магазина."
                        return@Button
                    }
                    onSave(initialStore?.id, name.trim(), address.trim(), note.trim(), colorHex)
                }
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )
}
