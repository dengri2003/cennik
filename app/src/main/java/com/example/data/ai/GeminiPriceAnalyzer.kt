package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.CaptureSource
import com.example.data.model.ProductCategories
import com.example.data.model.ScannedPriceDraft
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

data class ScanAnalysisResult(
    val detectedStoreHint: String,
    val summaryNote: String,
    val items: List<ScannedPriceDraft>
)

class GeminiPriceAnalyzer {
    private val priceScanSchema = Schema.obj(
        properties = mapOf(
            "detectedStoreHint" to Schema.string(
                description = "Store name if a logo or store branding is visible on price tags, else empty string"
            ),
            "summaryNote" to Schema.string(
                description = "Short Russian summary of what was spotted on the shelf or price tags"
            ),
            "items" to Schema.array(
                description = "List of distinct grocery products with price tags recognized across the images",
                items = Schema.obj(
                    properties = mapOf(
                        "productName" to Schema.string(
                            description = "Concise Russian product name including fat percentage or flavor if shown"
                        ),
                        "brand" to Schema.string(
                            description = "Brand name if visible, else empty string"
                        ),
                        "category" to Schema.enumeration(
                            values = ProductCategories.ALL,
                            description = "Best matching grocery category in Russian"
                        ),
                        "price" to Schema.double(
                            description = "Current shelf or promo price as a positive number"
                        ),
                        "oldPrice" to Schema.double(
                            description = "Original crossed-out price before discount if visible, otherwise null",
                            nullable = true
                        ),
                        "currency" to Schema.string(
                            description = "Currency symbol, usually ₽"
                        ),
                        "unitAmount" to Schema.double(
                            description = "Weight or volume numeric value if printed (e.g. 0.93 or 500), otherwise null",
                            nullable = true
                        ),
                        "unitLabel" to Schema.string(
                            description = "Unit of measurement: кг, г, л, мл, шт, or empty string"
                        ),
                        "isPromo" to Schema.boolean(
                            description = "True if yellow/red discount tag, акция, выгода, or crossed-out old price is visible"
                        ),
                        "notes" to Schema.string(
                            description = "Short extra detail like 'по карте магазина' or 'цена за 100г' if shown, else empty string"
                        )
                    ),
                    optionalProperties = listOf("oldPrice", "unitAmount")
                )
            )
        )
    )

    private val systemPrompt = content {
        text(
            """
            Ты — эксперт по анализу ценников и витрин продуктовых магазинов.
            Твоя задача: внимательно изучить фотографию ценника(ов) или серию кадров из видеопрохода вдоль полки магазина и извлечь ВСЕ читаемые товары и их цены.
            Правила:
            1. Если на нескольких кадрах видео виден один и тот же товар с той же ценой — объедини его в одну запись без дублей.
            2. На российских и СНГ ценниках обращай внимание на: крупную цену (часто по карте/акции), зачёркнутую старую цену (oldPrice), мелкие подписи веса/объёма (например 930 мл, 0.9 л, 450 г, 1 кг, 10 шт) и цену за кг/100 г.
            3. Если указана цена за 100 г или 1 кг, но на ценнике также есть цена за упаковку — бери актуальную цену продажи на ценнике и укажи уточнение в notes.
            4. Отвечай строго на русском языке, аккуратно формируя названия товаров (например: «Молоко Домик в деревне 3.2%»).
            5. Если на ценнике не видно ни одного товара с ценой, верни пустой массив items и понятное пояснение в summaryNote.
            """.trimIndent()
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = priceScanSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    suspend fun analyzeFrames(
        frames: List<Bitmap>,
        source: CaptureSource,
        onStreamProgress: (Int) -> Unit = {}
    ): ScanAnalysisResult {
        require(frames.isNotEmpty()) { "Нет изображений для анализа." }

        val instructionText = when (source) {
            CaptureSource.VIDEO ->
                "Проанализируй эти ${frames.size} кадров из видео в продуктовом магазине. Извлеки все уникальные товары с ценами без повторов."
            else ->
                "Проанализируй фото ценников из продуктового магазина и извлеки все товары, цены, скидки и вес/объём."
        }

        val prompt: Content = content {
            frames.forEach { bitmap ->
                image(bitmap)
            }
            text(instructionText)
        }

        val rawJson = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onStreamProgress(buffer.length)
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            error("Модель вернула пустой ответ. Попробуйте переснять ценник чётче.")
        }

        return parseResult(rawJson)
    }

    private fun parseResult(rawJson: String): ScanAnalysisResult {
        val root = JSONObject(rawJson)
        val storeHint = root.optString("detectedStoreHint", "").trim()
        val summary = root.optString("summaryNote", "").trim()
        val array = root.optJSONArray("items")

        val drafts = mutableListOf<ScannedPriceDraft>()
        if (array != null) {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val name = obj.optString("productName", "").trim()
                val price = obj.optDouble("price", 0.0)
                if (name.isEmpty() || price <= 0.0 || price.isNaN()) continue

                val oldPriceVal = if (obj.has("oldPrice") && !obj.isNull("oldPrice")) {
                    obj.optDouble("oldPrice", 0.0).takeIf { it > 0.0 && !it.isNaN() }
                } else null

                val unitAmountVal = if (obj.has("unitAmount") && !obj.isNull("unitAmount")) {
                    obj.optDouble("unitAmount", 0.0).takeIf { it > 0.0 && !it.isNaN() }
                } else null

                val rawCategory = obj.optString("category", "Другое").trim()
                val matchedCategory = ProductCategories.ALL.firstOrNull {
                    it.equals(rawCategory, ignoreCase = true)
                } ?: "Другое"

                drafts.add(
                    ScannedPriceDraft(
                        localId = UUID.randomUUID().toString(),
                        selected = true,
                        productName = name,
                        brand = obj.optString("brand", "").trim(),
                        category = matchedCategory,
                        priceText = formatNumberForInput(price),
                        oldPriceText = oldPriceVal?.let { formatNumberForInput(it) } ?: "",
                        currency = obj.optString("currency", "₽").trim().ifEmpty { "₽" },
                        unitAmountText = unitAmountVal?.let { formatNumberForInput(it) } ?: "",
                        unitLabel = obj.optString("unitLabel", "").trim(),
                        promo = obj.optBoolean("isPromo", oldPriceVal != null),
                        notes = obj.optString("notes", "").trim()
                    )
                )
            }
        }

        return ScanAnalysisResult(
            detectedStoreHint = storeHint,
            summaryNote = summary,
            items = drafts
        )
    }

    private fun formatNumberForInput(value: Double): String {
        return if (value % 1.0 == 0.0) {
            String.format(Locale.US, "%.0f", value)
        } else {
            String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
        }
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase(Locale.US)
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private companion object {
        const val TAG = "GeminiPriceAnalyzer"
        const val PRIMARY_TIMEOUT_MS = 25_000L
        const val FALLBACK_TIMEOUT_MS = 35_000L
        val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )
    }
}
