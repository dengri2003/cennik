package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.ProductCategories
import com.example.data.model.ScannedPriceDraft
import com.example.data.model.Store
import com.example.data.model.UnitOptions

@Composable
fun ScanReviewContent(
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
    var showRawOcr by remember { mutableStateOf(state.drafts.all { it.priceText.isBlank() }) }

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
                    text = "Укажите магазин и проверьте распознанные позиции",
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
                                Icons.Rounded.DocumentScanner,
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

            if (state.rawOcrText.isNotBlank()) {
                item {
                    OutlinedCard(
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showRawOcr = !showRawOcr }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Текст, считанный OCR",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Icon(
                                    imageVector = if (showRawOcr) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (showRawOcr) "Свернуть текст" else "Показать текст"
                                )
                            }
                            AnimatedVisibility(visible = showRawOcr) {
                                Text(
                                    text = state.rawOcrText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
                                )
                            }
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
