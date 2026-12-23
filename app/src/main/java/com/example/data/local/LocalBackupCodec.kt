package com.example.data.local

import com.example.data.model.CaptureSource
import com.example.data.model.PriceEntry
import com.example.data.model.ProductNormalizer
import com.example.data.model.Store
import com.example.data.model.StorePalette
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class BackupPayload(
    val stores: List<Store>,
    val entries: List<PriceEntry>
)

data class ImportStats(
    val storesAdded: Int,
    val entriesAdded: Int
)

object LocalBackupCodec {
    private const val BACKUP_FORMAT_VERSION = 1

    fun exportToJson(stores: List<Store>, entries: List<PriceEntry>): String {
        val root = JSONObject().apply {
            put("version", BACKUP_FORMAT_VERSION)
            put("exportedAtMillis", System.currentTimeMillis())

            val storesArray = JSONArray()
            stores.forEach { store ->
                storesArray.put(
                    JSONObject().apply {
                        put("id", store.id)
                        put("name", store.name)
                        put("address", store.address)
                        put("note", store.note)
                        put("colorHex", store.colorHex)
                        put("createdAtMillis", store.createdAtMillis)
                        put("updatedAtMillis", store.updatedAtMillis)
                    }
                )
            }
            put("stores", storesArray)

            val entriesArray = JSONArray()
            entries.forEach { entry ->
                entriesArray.put(
                    JSONObject().apply {
                        put("id", entry.id)
                        put("productName", entry.productName)
                        put("normalizedKey", entry.normalizedKey)
                        put("brand", entry.brand)
                        put("category", entry.category)
                        put("storeName", entry.storeName)
                        put("storeBranch", entry.storeBranch)
                        put("price", entry.price)
                        if (entry.oldPrice != null) put("oldPrice", entry.oldPrice)
                        put("currency", entry.currency)
                        if (entry.unitAmount != null) put("unitAmount", entry.unitAmount)
                        put("unitLabel", entry.unitLabel)
                        put("promo", entry.promo)
                        put("sourceType", entry.sourceType)
                        put("notes", entry.notes)
                        put("createdAtMillis", entry.createdAtMillis)
                        put("updatedAtMillis", entry.updatedAtMillis)
                    }
                )
            }
            put("priceEntries", entriesArray)
        }
        return root.toString(2)
    }

    fun parseBackupJson(rawJson: String): BackupPayload {
        val trimmed = rawJson.trim()
        require(trimmed.isNotEmpty()) { "Выбран пустой файл резервной копии." }

        val root = try {
            JSONObject(trimmed)
        } catch (_: Exception) {
            throw IllegalArgumentException("Файл не является корректным JSON.")
        }

        val stores = mutableListOf<Store>()
        val storesArray = root.optJSONArray("stores") ?: JSONArray()
        for (i in 0 until storesArray.length()) {
            val obj = storesArray.optJSONObject(i) ?: continue
            val name = obj.optString("name", "").trim().take(80)
            if (name.isEmpty()) continue
            val now = System.currentTimeMillis()
            stores.add(
                Store(
                    id = obj.optString("id", "").trim().ifBlank { UUID.randomUUID().toString() },
                    name = name,
                    address = obj.optString("address", "").trim().take(160),
                    note = obj.optString("note", "").trim().take(240),
                    colorHex = obj.optString("colorHex", StorePalette.HEX_OPTIONS.first())
                        .trim()
                        .ifBlank { StorePalette.HEX_OPTIONS.first() },
                    createdAtMillis = obj.optLong("createdAtMillis", now).takeIf { it > 0L } ?: now,
                    updatedAtMillis = obj.optLong("updatedAtMillis", now).takeIf { it > 0L } ?: now
                )
            )
        }

        val entries = mutableListOf<PriceEntry>()
        val entriesArray = root.optJSONArray("priceEntries") ?: JSONArray()
        for (i in 0 until entriesArray.length()) {
            val obj = entriesArray.optJSONObject(i) ?: continue
            val productName = obj.optString("productName", "").trim().take(120)
            val storeName = obj.optString("storeName", "").trim().take(80)
            val price = obj.optDouble("price", Double.NaN)
            if (productName.isEmpty() || storeName.isEmpty() || price.isNaN() || price <= 0.0) {
                continue
            }
            val now = System.currentTimeMillis()
            val oldPrice = if (obj.has("oldPrice") && !obj.isNull("oldPrice")) {
                obj.optDouble("oldPrice", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
            } else null
            val unitAmount = if (obj.has("unitAmount") && !obj.isNull("unitAmount")) {
                obj.optDouble("unitAmount", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
            } else null

            entries.add(
                PriceEntry(
                    id = obj.optString("id", "").trim().ifBlank { UUID.randomUUID().toString() },
                    productName = productName,
                    normalizedKey = obj.optString("normalizedKey", "")
                        .trim()
                        .ifBlank { ProductNormalizer.normalizeProductKey(productName) },
                    brand = obj.optString("brand", "").trim().take(80),
                    category = obj.optString("category", "Другое").trim().ifBlank { "Другое" },
                    storeName = storeName,
                    storeBranch = obj.optString("storeBranch", "").trim().take(160),
                    price = price,
                    oldPrice = oldPrice,
                    currency = obj.optString("currency", "₽").trim().ifBlank { "₽" },
                    unitAmount = unitAmount,
                    unitLabel = obj.optString("unitLabel", "").trim().take(16),
                    promo = obj.optBoolean("promo", false),
                    sourceType = CaptureSource.fromWire(obj.optString("sourceType", "")).wireValue,
                    notes = obj.optString("notes", "").trim().take(300),
                    createdAtMillis = obj.optLong("createdAtMillis", now).takeIf { it > 0L } ?: now,
                    updatedAtMillis = obj.optLong("updatedAtMillis", now).takeIf { it > 0L } ?: now
                )
            )
        }

        require(stores.isNotEmpty() || entries.isNotEmpty()) {
            "В файле не найдено магазинов или записей цен."
        }
        return BackupPayload(stores = stores, entries = entries)
    }

    fun exportToCsv(entries: List<PriceEntry>): String {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        return buildString {
            append('\uFEFF')
            appendLine(
                listOf(
                    "Дата",
                    "Товар",
                    "Бренд",
                    "Категория",
                    "Магазин",
                    "Филиал",
                    "Цена",
                    "Старая цена",
                    "Валюта",
                    "Вес/объём",
                    "Ед.",
                    "Акция",
                    "Источник",
                    "Заметка"
                ).joinToString(";") { csvEscape(it) }
            )
            entries.forEach { entry ->
                val row = listOf(
                    dateFormat.format(Date(entry.createdAtMillis)),
                    entry.productName,
                    entry.brand,
                    entry.category,
                    entry.storeName,
                    entry.storeBranch,
                    formatCsvNumber(entry.price),
                    entry.oldPrice?.let { formatCsvNumber(it) } ?: "",
                    entry.currency,
                    entry.unitAmount?.let { formatCsvNumber(it) } ?: "",
                    entry.unitLabel,
                    if (entry.promo) "Да" else "Нет",
                    entry.captureSource().displayLabel,
                    entry.notes
                )
                appendLine(row.joinToString(";") { csvEscape(it) })
            }
        }
    }

    private fun formatCsvNumber(value: Double): String {
        return if (value % 1.0 == 0.0) {
            value.toInt().toString()
        } else {
            String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
        }
    }

    private fun csvEscape(raw: String): String {
        val needsQuotes = raw.contains(';') || raw.contains(',') || raw.contains('"') ||
            raw.contains('\n') || raw.contains('\r')
        if (!needsQuotes) return raw
        return "\"${raw.replace("\"", "\"\"")}\""
    }
}
