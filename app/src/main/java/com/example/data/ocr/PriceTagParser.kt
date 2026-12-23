package com.example.data.ocr

import com.example.data.model.CaptureSource
import com.example.data.model.ProductNormalizer
import com.example.data.model.ScannedPriceDraft
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

data class OcrAnalysisResult(
    val items: List<ScannedPriceDraft>,
    val rawText: String,
    val detectedStoreHint: String,
    val summaryNote: String
)

data class LiveOcrReading(
    val productHint: String,
    val priceText: String,
    val currency: String = "₽",
    val promo: Boolean = false,
    val rawSnippet: String
)

object PriceTagParser {

    private val STORE_KEYWORDS: List<Pair<Regex, String>> = listOf(
        Regex("пят[её]рочк", RegexOption.IGNORE_CASE) to "Пятёрочка",
        Regex("магнит", RegexOption.IGNORE_CASE) to "Магнит",
        Regex("перекр[её]сток", RegexOption.IGNORE_CASE) to "Перекрёсток",
        Regex("вкусвилл|vkusvill", RegexOption.IGNORE_CASE) to "ВкусВилл",
        Regex("лента", RegexOption.IGNORE_CASE) to "Лента",
        Regex("ашан|auchan", RegexOption.IGNORE_CASE) to "Ашан",
        Regex("дикси", RegexOption.IGNORE_CASE) to "Дикси",
        Regex("окей|о'кей|okmarket", RegexOption.IGNORE_CASE) to "О’КЕЙ",
        Regex("красное.{0,3}белое|к&б", RegexOption.IGNORE_CASE) to "Красное&Белое",
        Regex("светофор", RegexOption.IGNORE_CASE) to "Светофор",
        Regex("верный", RegexOption.IGNORE_CASE) to "Верный",
        Regex("монетка", RegexOption.IGNORE_CASE) to "Монетка",
        Regex("ярче", RegexOption.IGNORE_CASE) to "Ярче!",
        Regex("азбука\\s+вкуса", RegexOption.IGNORE_CASE) to "Азбука Вкуса",
        Regex("metro|метро", RegexOption.IGNORE_CASE) to "METRO",
        Regex("fix\\s*price|фикс\\s*прайс", RegexOption.IGNORE_CASE) to "Fix Price",
        Regex("spar|спар", RegexOption.IGNORE_CASE) to "SPAR"
    )

    private val PROMO_REGEX = Regex(
        "акци[яи]|скидк|выгод|спеццена|красн|желт|по\\s+карт|promo|sale|-\\s*\\d+\\s*%",
        RegexOption.IGNORE_CASE
    )
    private val UNIT_REGEX = Regex(
        """(?<![\p{L}\p{Nd}])(\d+(?:[.,]\d+)?)\s*(кг|гр?|мл|л|шт|kg|ml|g|l)(?![\p{L}\p{Nd}])""",
        RegexOption.IGNORE_CASE
    )
    private val EXPLICIT_CURRENCY_PRICE_REGEX = Regex(
        """(?<!\d)(\d{1,5})(?:[.,\s](\d{2}))?\s*(?:₽|р\.?|руб\.?|rub)(?![\p{L}\p{Nd}])""",
        RegexOption.IGNORE_CASE
    )
    private val DECIMAL_PRICE_REGEX = Regex("""(?<!\d)(\d{1,5})[.,](\d{2})(?!\d)""")
    private val SPLIT_KOPECK_PRICE_REGEX = Regex("""(?<!\d)(\d{1,5})\s+(\d{2})(?!\d)""")
    private val INTEGER_PRICE_LINE_REGEX = Regex(
        """(?:цена|стоимость|итого)?\s*(\d{2,5})\s*(?:₽|р\.?|руб\.?)?(?![\p{L}\p{Nd}])""",
        RegexOption.IGNORE_CASE
    )
    private val NOISE_LINE_REGEX = Regex(
        """^(цена|по карте|обычная цена|без карты|акция|скидка|руб|руб\.|р\.|₽|за\s+1\s*(кг|л|шт)|штрихкод|арт\.?|код)[!.:]*$""",
        RegexOption.IGNORE_CASE
    )
    private val LONG_DIGITS_REGEX = Regex("""\d{6,}""")
    private val DATE_REGEX = Regex("""(?<!\d)\d{2}[./-]\d{2}[./-]\d{2,4}(?!\d)""")
    private val PERCENT_REGEX = Regex("""(?<!\d)\d+(?:[.,]\d+)?\s*%""")

    fun parseFrames(frameTexts: List<String>, source: CaptureSource): OcrAnalysisResult {
        val cleanedFrames = frameTexts.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanedFrames.isEmpty()) {
            return OcrAnalysisResult(
                items = emptyList(),
                rawText = "",
                detectedStoreHint = "",
                summaryNote = "Текст на изображении не найден. Проверьте резкость или добавьте позицию вручную."
            )
        }

        val combinedRaw = if (cleanedFrames.size == 1) {
            cleanedFrames.first()
        } else {
            cleanedFrames.mapIndexed { index, text -> "— Кадр ${index + 1} —\n$text" }.joinToString("\n\n")
        }

        val storeHint = cleanedFrames.firstNotNullOfOrNull { detectStoreHint(it) }.orEmpty()
        val rawDrafts = cleanedFrames.flatMap { parseSingleText(it) }
        val deduped = deduplicateDrafts(rawDrafts)

        val summary = when {
            deduped.isEmpty() -> "Цифры цены распознались не полностью — посмотрите текст ниже или заполните поля вручную."
            source == CaptureSource.VIDEO -> "Офлайн-OCR обработал кадров: ${cleanedFrames.size}, найдено позиций: ${deduped.size}."
            else -> "Офлайн-OCR распознал позиций: ${deduped.size}. Проверьте название, цену и укажите магазин."
        }

        return OcrAnalysisResult(
            items = deduped,
            rawText = combinedRaw,
            detectedStoreHint = storeHint,
            summaryNote = summary
        )
    }

    fun parseQuickLiveFrame(rawText: String): LiveOcrReading? {
        val cleaned = rawText.trim()
        if (cleaned.isEmpty()) return null
        val parsed = parseSingleText(cleaned).firstOrNull() ?: return null
        if (parsed.priceText.isBlank()) return null
        return LiveOcrReading(
            productHint = parsed.productName.ifBlank { "Товар в кадре" },
            priceText = parsed.priceText,
            currency = parsed.currency,
            promo = parsed.promo,
            rawSnippet = cleaned.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(3)
                .joinToString(" • ")
        )
    }

    fun parseSingleText(rawText: String): List<ScannedPriceDraft> {
        val lines = rawText
            .replace('—', '-')
            .replace('–', '-')
            .lines()
            .map { normalizeOcrLine(it) }
            .filter { it.isNotEmpty() }

        if (lines.isEmpty()) return emptyList()

        // Split into candidate tag blocks whenever we already saw a price line and encounter fresh text lines.
        val blocks = splitIntoTagBlocks(lines)
        val parsed = blocks.mapNotNull { parseBlock(it) }
        if (parsed.isNotEmpty()) return parsed

        // Fallback: parse all lines as one single tag block if splitting missed price context.
        return listOfNotNull(parseBlock(lines))
    }

    private fun splitIntoTagBlocks(lines: List<String>): List<List<String>> {
        val blocks = mutableListOf<MutableList<String>>()
        var current = mutableListOf<String>()
        var currentHasPrice = false

        for (line in lines) {
            val linePrices = extractPricesFromLine(line)
            val hasLetters = line.any { it.isLetter() }
            if (currentHasPrice && hasLetters && linePrices.isEmpty() && current.size >= 2) {
                blocks.add(current)
                current = mutableListOf(line)
                currentHasPrice = false
            } else {
                current.add(line)
                if (linePrices.isNotEmpty()) {
                    currentHasPrice = true
                }
            }
        }
        if (current.isNotEmpty()) {
            blocks.add(current)
        }
        return blocks
    }

    private fun parseBlock(lines: List<String>): ScannedPriceDraft? {
        val fullText = lines.joinToString("\n")
        val allPrices = mutableListOf<Double>()

        for (line in lines) {
            allPrices.addAll(extractPricesFromLine(line))
        }

        val filteredPrices = allPrices
            .filter { it in 1.0..99_999.0 }
            .distinct()

        if (filteredPrices.isEmpty()) return null

        val isPromo = PROMO_REGEX.containsMatchIn(fullText) || filteredPrices.size >= 2
        val sortedPrices = filteredPrices.sorted()
        val currentPrice: Double
        val oldPrice: Double?

        if (sortedPrices.size >= 2) {
            val minP = sortedPrices.first()
            val candidateOld = sortedPrices.lastOrNull { it > minP && it <= minP * 3.5 }
            currentPrice = minP
            oldPrice = candidateOld
        } else {
            currentPrice = sortedPrices.first()
            oldPrice = null
        }

        val (unitAmount, unitLabel) = extractUnit(fullText)
        val title = extractProductTitle(lines)
        val category = inferCategory(title.ifBlank { fullText })

        return ScannedPriceDraft(
            localId = UUID.randomUUID().toString(),
            selected = true,
            productName = title,
            category = category,
            priceText = formatPriceInput(currentPrice),
            oldPriceText = oldPrice?.let { formatPriceInput(it) } ?: "",
            currency = "₽",
            unitAmountText = unitAmount?.let { formatAmountInput(it) } ?: "",
            unitLabel = unitLabel,
            promo = isPromo
        )
    }

    internal fun extractPricesFromLine(rawLine: String): List<Double> {
        val sanitized = rawLine
            .replace(DATE_REGEX, " ")
            .replace(PERCENT_REGEX, " ")
            .replace(UNIT_REGEX, " ")
            .replace(LONG_DIGITS_REGEX, " ")
            .trim()
        if (sanitized.isEmpty()) return emptyList()

        val found = mutableListOf<Double>()

        EXPLICIT_CURRENCY_PRICE_REGEX.findAll(sanitized).forEach { match ->
            val whole = match.groupValues[1]
            val frac = match.groupValues[2]
            val value = if (frac.isNotEmpty()) "$whole.$frac".toDoubleOrNull() else whole.toDoubleOrNull()
            if (value != null && value in 1.0..99_999.0) {
                found.add(value)
            }
        }
        if (found.isNotEmpty()) return found

        DECIMAL_PRICE_REGEX.findAll(sanitized).forEach { match ->
            val value = "${match.groupValues[1]}.${match.groupValues[2]}".toDoubleOrNull()
            if (value != null && value in 1.0..99_999.0) {
                found.add(value)
            }
        }
        if (found.isNotEmpty()) return found

        SPLIT_KOPECK_PRICE_REGEX.findAll(sanitized).forEach { match ->
            val whole = match.groupValues[1].toIntOrNull() ?: return@forEach
            val kop = match.groupValues[2]
            if (whole in 1..25_000) {
                val value = "$whole.$kop".toDoubleOrNull()
                if (value != null) found.add(value)
            }
        }
        if (found.isNotEmpty()) return found

        // Allow plain integer price only when the line is price-dominant (not a brand/date/house number).
        val lettersCount = sanitized.count { it.isLetter() }
        val digitsCount = sanitized.count { it.isDigit() }
        if (digitsCount >= 2 && lettersCount <= 12) {
            INTEGER_PRICE_LINE_REGEX.findAll(sanitized).forEach { match ->
                val value = match.groupValues[1].toDoubleOrNull()
                if (value != null && value in 10.0..50_000.0) {
                    found.add(value)
                }
            }
        }

        return found
    }

    internal fun extractUnit(text: String): Pair<Double?, String> {
        val match = UNIT_REGEX.find(text) ?: return null to ""
        val amount = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null to ""
        if (amount <= 0.0 || amount > 50_000.0) return null to ""
        val rawUnit = match.groupValues[2].lowercase(Locale.getDefault())
        val unit = when (rawUnit) {
            "г", "гр", "g" -> "г"
            "кг", "kg" -> "кг"
            "мл", "ml" -> "мл"
            "л", "l" -> "л"
            "шт" -> "шт"
            else -> ""
        }
        return amount to unit
    }

    private fun extractProductTitle(lines: List<String>): String {
        val candidateLines = lines.mapNotNull { line ->
            val withoutPrices = line
                .replace(EXPLICIT_CURRENCY_PRICE_REGEX, " ")
                .replace(DECIMAL_PRICE_REGEX, " ")
                .replace(DATE_REGEX, " ")
                .replace(LONG_DIGITS_REGEX, " ")
                .replace(Regex("""\s+"""), " ")
                .trim(' ', '-', ':', '|', '.', ',')

            val letters = withoutPrices.count { it.isLetter() }
            if (letters < 3) return@mapNotNull null
            if (NOISE_LINE_REGEX.matches(withoutPrices)) return@mapNotNull null
            if (STORE_KEYWORDS.any { it.first.containsMatchIn(withoutPrices) } && withoutPrices.length < 24) {
                return@mapNotNull null
            }
            withoutPrices
        }

        if (candidateLines.isEmpty()) return ""
        return candidateLines
            .take(2)
            .joinToString(" ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(90)
    }

    fun detectStoreHint(text: String): String {
        return STORE_KEYWORDS.firstOrNull { (regex, _) -> regex.containsMatchIn(text) }?.second.orEmpty()
    }

    fun inferCategory(text: String): String {
        val lower = text.lowercase(Locale.getDefault())
        return when {
            listOf("молок", "кефир", "йогурт", "творог", "сметан", "сыр", "сливк", "ряженк", "масло слив").any { it in lower } -> "Молочное"
            listOf("хлеб", "батон", "багет", "булоч", "лаваш", "выпеч", "круассан", "тост").any { it in lower } -> "Хлеб и выпечка"
            listOf("куриц", "филе", "индейк", "говядин", "свинин", "фарш", "колбас", "сосиск", "ветчин", "бекон").any { it in lower } -> "Мясо и птица"
            listOf("рыб", "лосос", "форел", "семг", "селед", "сельдь", "скумбр", "кревет", "тунец", "икр").any { it in lower } -> "Рыба"
            listOf("яблок", "банан", "апельсин", "мандарин", "томат", "помидор", "огур", "картоф", "лук", "морков", "капуст", "перец", "лимон", "виноград").any { it in lower } -> "Овощи и фрукты"
            listOf("греч", "рис", "макарон", "спагет", "мука", "сахар", "соль", "круп", "овсян", "масло подсолн", "консерв", "майонез", "кетчуп").any { it in lower } -> "Бакалея"
            listOf("сок", "вода", "кола", "лимонад", "чай", "кофе", "напит", "морс", "квас").any { it in lower } -> "Напитки"
            listOf("шоколад", "печень", "конфет", "торт", "пирожн", "вафл", "зефир", "мармелад", "пряник").any { it in lower } -> "Сладости"
            listOf("морожен", "пельмен", "вареник", "заморож", "блинчик", "пицца").any { it in lower } -> "Заморозка"
            listOf("мыло", "шампун", "порошок", "гель", "бумага туал", "салфет", "средство", "губк", "зубн").any { it in lower } -> "Бытовая химия"
            else -> "Другое"
        }
    }

    private fun deduplicateDrafts(drafts: List<ScannedPriceDraft>): List<ScannedPriceDraft> {
        if (drafts.size <= 1) return drafts
        val result = mutableListOf<ScannedPriceDraft>()
        for (draft in drafts) {
            val price = ProductNormalizer.parseDecimal(draft.priceText)
            val key = if (draft.productName.isNotBlank()) {
                ProductNormalizer.normalizeProductKey(draft.productName)
            } else {
                ""
            }
            val duplicateIdx = result.indexOfFirst { existing ->
                val existingPrice = ProductNormalizer.parseDecimal(existing.priceText)
                val samePrice = price != null && existingPrice != null && abs(price - existingPrice) <= 0.5
                val existingKey = if (existing.productName.isNotBlank()) {
                    ProductNormalizer.normalizeProductKey(existing.productName)
                } else {
                    ""
                }
                val tokensNew = key.split(' ').filter { it.length >= 4 }.toSet()
                val tokensPrev = existingKey.split(' ').filter { it.length >= 4 }.toSet()
                val sharesToken = tokensNew.isNotEmpty() && tokensPrev.isNotEmpty() &&
                    tokensNew.intersect(tokensPrev).isNotEmpty()
                when {
                    key.isNotEmpty() && existingKey.isNotEmpty() -> samePrice && (key == existingKey || sharesToken)
                    key.isEmpty() && existingKey.isEmpty() -> samePrice
                    else -> false
                }
            }

            if (duplicateIdx >= 0) {
                val prev = result[duplicateIdx]
                val betterName = if (draft.productName.length > prev.productName.length) draft.productName else prev.productName
                val betterOldPrice = prev.oldPriceText.ifBlank { draft.oldPriceText }
                val betterUnitAmt = prev.unitAmountText.ifBlank { draft.unitAmountText }
                val betterUnitLbl = prev.unitLabel.ifBlank { draft.unitLabel }
                val betterCategory = if (prev.category != "Другое") prev.category else draft.category
                result[duplicateIdx] = prev.copy(
                    productName = betterName,
                    oldPriceText = betterOldPrice,
                    unitAmountText = betterUnitAmt,
                    unitLabel = betterUnitLbl,
                    category = betterCategory,
                    promo = prev.promo || draft.promo
                )
            } else {
                result.add(draft)
            }
        }
        return result
    }

    private fun normalizeOcrLine(line: String): String {
        return line
            .replace('\u00A0', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun formatPriceInput(value: Double): String {
        return if (value % 1.0 == 0.0) {
            value.toInt().toString()
        } else {
            String.format(Locale.US, "%.2f", value)
        }
    }

    private fun formatAmountInput(value: Double): String {
        return if (value % 1.0 == 0.0) {
            value.toInt().toString()
        } else {
            String.format(Locale.US, "%.3f", value).trimEnd('0').trimEnd('.')
        }
    }
}
