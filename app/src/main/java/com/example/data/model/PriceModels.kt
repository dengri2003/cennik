package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.util.Locale
import kotlin.math.roundToInt

enum class CaptureSource(val wireValue: String, val displayLabel: String) {
    CAMERA("CAMERA", "Камера"),
    PHOTO("PHOTO", "Фото"),
    VIDEO("VIDEO", "Видео"),
    MANUAL("MANUAL", "Вручную");

    companion object {
        fun fromWire(raw: String?): CaptureSource =
            entries.firstOrNull { it.wireValue == raw } ?: MANUAL
    }
}

object ProductCategories {
    val ALL = listOf(
        "Молочное",
        "Хлеб и выпечка",
        "Мясо и птица",
        "Рыба",
        "Овощи и фрукты",
        "Бакалея",
        "Напитки",
        "Сладости",
        "Заморозка",
        "Бытовая химия",
        "Другое"
    )
}

object UnitOptions {
    val ALL = listOf("", "кг", "г", "л", "мл", "шт")
}

object StorePalette {
    val HEX_OPTIONS = listOf(
        "#0E6B4B",
        "#E8611A",
        "#355C7D",
        "#7D3C98",
        "#B03A2E",
        "#117864"
    )
}

@Keep
@IgnoreExtraProperties
data class Store(
    @DocumentId val id: String = "",
    val name: String = "",
    val address: String = "",
    val note: String = "",
    val colorHex: String = "#0E6B4B",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PriceEntry(
    @DocumentId val id: String = "",
    val productName: String = "",
    val normalizedKey: String = "",
    val brand: String = "",
    val category: String = "Другое",
    val storeName: String = "",
    val storeBranch: String = "",
    val price: Double = 0.0,
    val oldPrice: Double? = null,
    val currency: String = "₽",
    val unitAmount: Double? = null,
    val unitLabel: String = "",
    val promo: Boolean = false,
    val sourceType: String = CaptureSource.MANUAL.wireValue,
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun captureSource(): CaptureSource = CaptureSource.fromWire(sourceType)

    fun discountPercent(): Int? {
        val old = oldPrice ?: return null
        if (old <= price || old <= 0.0) return null
        return (((old - price) / old) * 100.0).roundToInt().coerceIn(1, 99)
    }

    /**
     * Normalizes price per 1 кг, 1 л, or 1 шт when unitAmount & unitLabel are present.
     */
    fun normalizedUnitPrice(): Pair<Double, String>? {
        val amount = unitAmount ?: return null
        if (amount <= 0.0 || price <= 0.0) return null
        return when (unitLabel.trim().lowercase(Locale.getDefault())) {
            "г", "гр", "g" -> (price / (amount / 1000.0)) to "кг"
            "кг", "kg" -> (price / amount) to "кг"
            "мл", "ml" -> (price / (amount / 1000.0)) to "л"
            "л", "l" -> (price / amount) to "л"
            "шт", "pcs" -> (price / amount) to "шт"
            else -> null
        }
    }

    fun formattedUnitSummary(): String? {
        val amount = unitAmount ?: return null
        val label = unitLabel.trim()
        if (label.isEmpty()) return null
        val cleanAmount = if (amount % 1.0 == 0.0) amount.toInt().toString() else String.format(Locale.US, "%.2f", amount).trimEnd('0').trimEnd('.')
        return "$cleanAmount $label"
    }
}

data class ScannedPriceDraft(
    val localId: String,
    val selected: Boolean = true,
    val productName: String = "",
    val brand: String = "",
    val category: String = "Другое",
    val priceText: String = "",
    val oldPriceText: String = "",
    val currency: String = "₽",
    val unitAmountText: String = "",
    val unitLabel: String = "",
    val promo: Boolean = false,
    val notes: String = ""
)

data class ProductComparisonGroup(
    val normalizedKey: String,
    val displayName: String,
    val category: String,
    val entriesSortedByPrice: List<PriceEntry>,
    val bestEntry: PriceEntry,
    val highestEntry: PriceEntry,
    val distinctStoreCount: Int,
    val savingsAmount: Double,
    val savingsPercent: Int
)

enum class CompareSortMode(val label: String) {
    MAX_SAVINGS("Выгода %"),
    MOST_STORES("Больше магазинов"),
    LOWEST_PRICE("Дешевле"),
    ALPHABETICAL("По названию")
}

object ProductNormalizer {
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val PUNCT_REGEX = Regex("[^\\p{L}\\p{Nd}\\s.%]+")

    fun normalizeProductKey(name: String): String {
        val cleaned = name
            .trim()
            .lowercase(Locale.getDefault())
            .replace('ё', 'е')
            .replace(',', '.')
            .replace(PUNCT_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
        return cleaned.take(120).ifEmpty { "товар" }
    }

    fun parseDecimal(raw: String): Double? {
        val normalized = raw.trim().replace(',', '.').replace(" ", "")
        return normalized.toDoubleOrNull()
    }

    fun formatPrice(price: Double, currency: String = "₽"): String {
        val formatted = if (price % 1.0 == 0.0) {
            String.format(Locale.US, "%.0f", price)
        } else {
            String.format(Locale.US, "%.2f", price)
        }
        return "$formatted $currency"
    }

    fun groupForComparison(entries: List<PriceEntry>): List<ProductComparisonGroup> {
        if (entries.isEmpty()) return emptyList()
        return entries
            .groupBy { entry ->
                entry.normalizedKey.ifBlank { normalizeProductKey(entry.productName) }
            }
            .mapNotNull { (key, groupEntries) ->
                // Pick the latest entry per store for fair cross-store comparison, while keeping full list sorted
                val sorted = groupEntries.sortedWith(
                    compareBy<PriceEntry> { it.price }
                        .thenByDescending { it.createdAt?.seconds ?: 0L }
                )
                val best = sorted.firstOrNull() ?: return@mapNotNull null
                val highest = sorted.last()
                val storesCount = sorted.map { it.storeName.trim().lowercase(Locale.getDefault()) }.distinct().size
                val diff = (highest.price - best.price).coerceAtLeast(0.0)
                val pct = if (highest.price > best.price && highest.price > 0.0) {
                    ((diff / highest.price) * 100.0).roundToInt().coerceIn(0, 99)
                } else 0
                ProductComparisonGroup(
                    normalizedKey = key,
                    displayName = best.productName,
                    category = best.category,
                    entriesSortedByPrice = sorted,
                    bestEntry = best,
                    highestEntry = highest,
                    distinctStoreCount = storesCount,
                    savingsAmount = diff,
                    savingsPercent = pct
                )
            }
    }
}
