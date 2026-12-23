package com.example.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.example.data.local.ImportStats
import com.example.data.local.LocalBackupCodec
import com.example.data.local.PriceDatabase
import com.example.data.model.CaptureSource
import com.example.data.model.PriceEntry
import com.example.data.model.ProductNormalizer
import com.example.data.model.Store
import com.example.data.model.StorePalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import java.util.Locale
import java.util.UUID

class PriceRepository(
    private val db: PriceDatabase
) {
    constructor(context: Context) : this(PriceDatabase.getInstance(context))

    private val storeDao = db.storeDao()
    private val priceDao = db.priceDao()

    fun observeStores(): Flow<List<Store>> = storeDao.observeAllStores()

    fun observePriceEntries(): Flow<List<PriceEntry>> = priceDao.observeAllEntries()

    suspend fun saveStore(
        storeId: String?,
        name: String,
        address: String,
        note: String,
        colorHex: String
    ): Result<Unit> {
        val trimmedName = name.trim().take(80)
        val trimmedAddress = address.trim().take(160)
        val trimmedNote = note.trim().take(240)
        val safeColor = colorHex.trim().take(12).ifBlank { StorePalette.HEX_OPTIONS.first() }

        return try {
            require(trimmedName.isNotEmpty()) { "Введите название магазина." }
            val now = System.currentTimeMillis()
            val existing = if (!storeId.isNullOrBlank()) storeDao.findById(storeId) else null
            val store = Store(
                id = existing?.id ?: storeId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
                name = trimmedName,
                address = trimmedAddress,
                note = trimmedNote,
                colorHex = safeColor,
                createdAtMillis = existing?.createdAtMillis ?: now,
                updatedAtMillis = now
            )
            storeDao.upsert(store)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteStore(storeId: String): Result<Unit> {
        return try {
            require(storeId.isNotBlank()) { "ID магазина пуст." }
            storeDao.deleteById(storeId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun savePriceEntry(entry: PriceEntry): Result<Unit> {
        return try {
            val cleanName = entry.productName.trim().take(120)
            val cleanStore = entry.storeName.trim().take(80)
            require(cleanName.isNotEmpty()) { "Название товара не может быть пустым." }
            require(cleanStore.isNotEmpty()) { "Укажите название магазина." }
            require(entry.price > 0.0 && entry.price <= 1_000_000.0) { "Цена должна быть больше 0." }
            entry.oldPrice?.let {
                require(it > 0.0 && it <= 1_000_000.0) { "Старая цена должна быть больше 0." }
            }
            entry.unitAmount?.let {
                require(it > 0.0 && it <= 100_000.0) { "Объём/вес должен быть больше 0." }
            }

            val now = System.currentTimeMillis()
            val existing = if (entry.id.isNotBlank()) priceDao.findById(entry.id) else null
            val normalizedEntry = PriceEntry(
                id = existing?.id ?: entry.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
                productName = cleanName,
                normalizedKey = ProductNormalizer.normalizeProductKey(cleanName),
                brand = entry.brand.trim().take(80),
                category = entry.category.trim().take(60).ifEmpty { "Другое" },
                storeName = cleanStore,
                storeBranch = entry.storeBranch.trim().take(160),
                price = entry.price,
                oldPrice = entry.oldPrice,
                currency = entry.currency.trim().take(8).ifEmpty { "₽" },
                unitAmount = entry.unitAmount,
                unitLabel = entry.unitLabel.trim().take(16),
                promo = entry.promo,
                sourceType = CaptureSource.fromWire(entry.sourceType).wireValue,
                notes = entry.notes.trim().take(300),
                createdAtMillis = existing?.createdAtMillis ?: entry.createdAtMillis.takeIf { it > 0L } ?: now,
                updatedAtMillis = now
            )
            priceDao.upsert(normalizedEntry)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveScannedBatch(
        entries: List<PriceEntry>,
        storeName: String,
        storeBranch: String,
        storeNote: String,
        existingStores: List<Store>
    ): Result<Int> {
        return try {
            val cleanStore = storeName.trim().take(80)
            val cleanBranch = storeBranch.trim().take(160)
            val cleanStoreNote = storeNote.trim().take(240)
            require(cleanStore.isNotEmpty()) { "Введите название магазина." }
            require(entries.isNotEmpty()) { "Выберите хотя бы один товар для сохранения." }

            val now = System.currentTimeMillis()
            val preparedEntries = entries.map { entry ->
                val cleanName = entry.productName.trim().take(120)
                require(cleanName.isNotEmpty()) { "Название товара не может быть пустым." }
                require(entry.price > 0.0 && entry.price <= 1_000_000.0) { "Цена должна быть больше 0." }
                entry.oldPrice?.let {
                    require(it > 0.0 && it <= 1_000_000.0) { "Старая цена должна быть больше 0." }
                }
                entry.unitAmount?.let {
                    require(it > 0.0 && it <= 100_000.0) { "Объём/вес должен быть больше 0." }
                }

                PriceEntry(
                    id = UUID.randomUUID().toString(),
                    productName = cleanName,
                    normalizedKey = ProductNormalizer.normalizeProductKey(cleanName),
                    brand = entry.brand.trim().take(80),
                    category = entry.category.trim().take(60).ifEmpty { "Другое" },
                    storeName = cleanStore,
                    storeBranch = cleanBranch,
                    price = entry.price,
                    oldPrice = entry.oldPrice,
                    currency = entry.currency.trim().take(8).ifEmpty { "₽" },
                    unitAmount = entry.unitAmount,
                    unitLabel = entry.unitLabel.trim().take(16),
                    promo = entry.promo,
                    sourceType = CaptureSource.fromWire(entry.sourceType).wireValue,
                    notes = entry.notes.trim().take(300),
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            }

            db.withTransaction {
                val allStores = storeDao.getAllStoresOnce().ifEmpty { existingStores }
                val matchingStore = allStores.firstOrNull {
                    it.name.trim().lowercase(Locale.getDefault()) == cleanStore.lowercase(Locale.getDefault())
                }
                if (matchingStore == null) {
                    val color = StorePalette.HEX_OPTIONS[allStores.size % StorePalette.HEX_OPTIONS.size]
                    storeDao.upsert(
                        Store(
                            id = UUID.randomUUID().toString(),
                            name = cleanStore,
                            address = cleanBranch,
                            note = cleanStoreNote,
                            colorHex = color,
                            createdAtMillis = now,
                            updatedAtMillis = now
                        )
                    )
                }
                priceDao.upsertAll(preparedEntries)
            }
            Result.success(preparedEntries.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deletePriceEntry(entryId: String): Result<Unit> {
        return try {
            require(entryId.isNotBlank()) { "ID записи пуст." }
            priceDao.deleteById(entryId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun exportBackupJson(): Result<String> {
        return try {
            val stores = storeDao.getAllStoresOnce()
            val entries = priceDao.getAllEntriesOnce()
            Result.success(LocalBackupCodec.exportToJson(stores, entries))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun exportBackupCsv(): Result<String> {
        return try {
            val entries = priceDao.getAllEntriesOnce()
            Result.success(LocalBackupCodec.exportToCsv(entries))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun importBackupJson(rawJson: String): Result<ImportStats> {
        return try {
            val payload = LocalBackupCodec.parseBackupJson(rawJson)
            var storesAdded = 0
            var entriesAdded = 0

            db.withTransaction {
                val existingStores = storeDao.getAllStoresOnce()
                val existingStoreIds = existingStores.map { it.id }.toHashSet()
                val existingStoreNames = existingStores.map {
                    it.name.trim().lowercase(Locale.getDefault())
                }.toHashSet()

                val newStores = payload.stores.filter { store ->
                    val normalizedName = store.name.trim().lowercase(Locale.getDefault())
                    val isNew = store.id !in existingStoreIds && normalizedName !in existingStoreNames
                    if (isNew) {
                        existingStoreIds.add(store.id)
                        existingStoreNames.add(normalizedName)
                    }
                    isNew
                }
                if (newStores.isNotEmpty()) {
                    storeDao.upsertAll(newStores)
                    storesAdded = newStores.size
                }

                val existingEntryIds = priceDao.getAllEntriesOnce().map { it.id }.toHashSet()
                val newEntries = payload.entries.filter { entry ->
                    val isNew = entry.id !in existingEntryIds
                    if (isNew) existingEntryIds.add(entry.id)
                    isNew
                }
                if (newEntries.isNotEmpty()) {
                    priceDao.upsertAll(newEntries)
                    entriesAdded = newEntries.size
                }
            }
            Result.success(ImportStats(storesAdded = storesAdded, entriesAdded = entriesAdded))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
