package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.CaptureSource
import com.example.data.model.PriceEntry
import com.example.data.model.ProductNormalizer
import com.example.data.model.Store
import com.example.data.model.StorePalette
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Locale

class PriceRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Для работы с базой данных необходимо войти через Google.")
    }

    fun observeStores(userId: String): Flow<List<Store>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Пользователь изменился; отказ в доступе." }
        val path = "users/$uid/stores"
        emitAll(
            db.collection("users").document(uid).collection("stores")
                .orderBy("name", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(Store::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observePriceEntries(userId: String): Flow<List<PriceEntry>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Пользователь изменился; отказ в доступе." }
        val path = "users/$uid/priceEntries"
        emitAll(
            db.collection("users").document(uid).collection("priceEntries")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(PriceEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveStore(
        storeId: String?,
        name: String,
        address: String,
        note: String,
        colorHex: String
    ): Result<Unit> {
        val uid = auth.currentUser?.uid
        val trimmedName = name.trim().take(80)
        val trimmedAddress = address.trim().take(160)
        val trimmedNote = note.trim().take(240)
        val safeColor = colorHex.trim().take(12).ifBlank { StorePalette.HEX_OPTIONS.first() }
        var docPath = "users/${uid ?: "unauthenticated"}/stores/${storeId ?: "new"}"

        return try {
            val verifiedUid = requireUserId()
            require(trimmedName.isNotEmpty()) { "Введите название магазина." }
            val collection = db.collection("users").document(verifiedUid).collection("stores")
            if (storeId.isNullOrBlank()) {
                val docRef = collection.document()
                docPath = docRef.path
                val payload = mapOf(
                    "name" to trimmedName,
                    "address" to trimmedAddress,
                    "note" to trimmedNote,
                    "colorHex" to safeColor,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                val docRef = collection.document(storeId)
                docPath = docRef.path
                docRef.update(
                    mapOf(
                        "name" to trimmedName,
                        "address" to trimmedAddress,
                        "note" to trimmedNote,
                        "colorHex" to safeColor,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val op = if (storeId.isNullOrBlank()) OperationType.CREATE else OperationType.UPDATE
            handleFirestoreError(e, op, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteStore(storeId: String): Result<Unit> {
        val uid = auth.currentUser?.uid
        var docPath = "users/${uid ?: "unauthenticated"}/stores/$storeId"
        return try {
            val verifiedUid = requireUserId()
            require(storeId.isNotBlank()) { "ID магазина пуст." }
            val docRef = db.collection("users").document(verifiedUid).collection("stores").document(storeId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun savePriceEntry(entry: PriceEntry): Result<Unit> {
        val uid = auth.currentUser?.uid
        val isCreate = entry.id.isBlank()
        var docPath = "users/${uid ?: "unauthenticated"}/priceEntries/${entry.id.ifBlank { "new" }}"
        return try {
            val verifiedUid = requireUserId()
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

            val normalizedKey = ProductNormalizer.normalizeProductKey(cleanName)
            val cleanBrand = entry.brand.trim().take(80)
            val cleanCategory = entry.category.trim().take(60).ifEmpty { "Другое" }
            val cleanBranch = entry.storeBranch.trim().take(160)
            val cleanCurrency = entry.currency.trim().take(8).ifEmpty { "₽" }
            val cleanUnitLabel = entry.unitLabel.trim().take(16)
            val cleanSource = CaptureSource.fromWire(entry.sourceType).wireValue
            val cleanNotes = entry.notes.trim().take(300)

            val collection = db.collection("users").document(verifiedUid).collection("priceEntries")
            if (isCreate) {
                val docRef = collection.document()
                docPath = docRef.path
                val payload = buildMap<String, Any> {
                    put("productName", cleanName)
                    put("normalizedKey", normalizedKey)
                    put("brand", cleanBrand)
                    put("category", cleanCategory)
                    put("storeName", cleanStore)
                    put("storeBranch", cleanBranch)
                    put("price", entry.price)
                    entry.oldPrice?.let { put("oldPrice", it) }
                    put("currency", cleanCurrency)
                    entry.unitAmount?.let { put("unitAmount", it) }
                    put("unitLabel", cleanUnitLabel)
                    put("promo", entry.promo)
                    put("sourceType", cleanSource)
                    put("notes", cleanNotes)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(payload).await()
            } else {
                val docRef = collection.document(entry.id)
                docPath = docRef.path
                val updates = mapOf<String, Any>(
                    "productName" to cleanName,
                    "normalizedKey" to normalizedKey,
                    "brand" to cleanBrand,
                    "category" to cleanCategory,
                    "storeName" to cleanStore,
                    "storeBranch" to cleanBranch,
                    "price" to entry.price,
                    "oldPrice" to (entry.oldPrice ?: FieldValue.delete()),
                    "currency" to cleanCurrency,
                    "unitAmount" to (entry.unitAmount ?: FieldValue.delete()),
                    "unitLabel" to cleanUnitLabel,
                    "promo" to entry.promo,
                    "sourceType" to cleanSource,
                    "notes" to cleanNotes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val op = if (isCreate) OperationType.CREATE else OperationType.UPDATE
            handleFirestoreError(e, op, docPath)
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
        val uid = auth.currentUser?.uid
        val basePath = "users/${uid ?: "unauthenticated"}/priceEntries"
        return try {
            val verifiedUid = requireUserId()
            val cleanStore = storeName.trim().take(80)
            val cleanBranch = storeBranch.trim().take(160)
            val cleanStoreNote = storeNote.trim().take(240)
            require(cleanStore.isNotEmpty()) { "Введите название магазина." }
            require(entries.isNotEmpty()) { "Выберите хотя бы один товар для сохранения." }

            val batch = db.batch()
            val entriesCol = db.collection("users").document(verifiedUid).collection("priceEntries")

            // Auto-register store if user typed a new store name not yet in their stores collection
            val matchingStore = existingStores.firstOrNull {
                it.name.trim().lowercase(Locale.getDefault()) == cleanStore.lowercase(Locale.getDefault())
            }
            if (matchingStore == null) {
                val storeRef = db.collection("users").document(verifiedUid).collection("stores").document()
                val color = StorePalette.HEX_OPTIONS[existingStores.size % StorePalette.HEX_OPTIONS.size]
                batch.set(
                    storeRef,
                    mapOf(
                        "name" to cleanStore,
                        "address" to cleanBranch,
                        "note" to cleanStoreNote,
                        "colorHex" to color,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            for (entry in entries) {
                val cleanName = entry.productName.trim().take(120)
                require(cleanName.isNotEmpty()) { "Название товара не может быть пустым." }
                require(entry.price > 0.0 && entry.price <= 1_000_000.0) { "Цена должна быть больше 0." }
                entry.oldPrice?.let {
                    require(it > 0.0 && it <= 1_000_000.0) { "Старая цена должна быть больше 0." }
                }
                entry.unitAmount?.let {
                    require(it > 0.0 && it <= 100_000.0) { "Объём/вес должен быть больше 0." }
                }

                val docRef = entriesCol.document()
                val payload = buildMap<String, Any> {
                    put("productName", cleanName)
                    put("normalizedKey", ProductNormalizer.normalizeProductKey(cleanName))
                    put("brand", entry.brand.trim().take(80))
                    put("category", entry.category.trim().take(60).ifEmpty { "Другое" })
                    put("storeName", cleanStore)
                    put("storeBranch", cleanBranch)
                    put("price", entry.price)
                    entry.oldPrice?.let { put("oldPrice", it) }
                    put("currency", entry.currency.trim().take(8).ifEmpty { "₽" })
                    entry.unitAmount?.let { put("unitAmount", it) }
                    put("unitLabel", entry.unitLabel.trim().take(16))
                    put("promo", entry.promo)
                    put("sourceType", CaptureSource.fromWire(entry.sourceType).wireValue)
                    put("notes", entry.notes.trim().take(300))
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                batch.set(docRef, payload)
            }

            batch.commit().await()
            Result.success(entries.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, basePath)
            Result.failure(e)
        }
    }

    suspend fun deletePriceEntry(entryId: String): Result<Unit> {
        val uid = auth.currentUser?.uid
        var docPath = "users/${uid ?: "unauthenticated"}/priceEntries/$entryId"
        return try {
            val verifiedUid = requireUserId()
            require(entryId.isNotBlank()) { "ID записи пуст." }
            val docRef = db.collection("users").document(verifiedUid).collection("priceEntries").document(entryId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
