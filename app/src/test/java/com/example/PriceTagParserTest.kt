package com.example

import com.example.data.model.CaptureSource
import com.example.data.ocr.PriceTagParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceTagParserTest {

    @Test
    fun `parses russian promo price tag with old price weight and store hint`() {
        val ocrText = """
            ПЯТЁРОЧКА
            АКЦИЯ!
            Молоко Домик в деревне 3.2% 930 мл
            119.90 ₽
            89.90 ₽
        """.trimIndent()

        val result = PriceTagParser.parseFrames(listOf(ocrText), CaptureSource.CAMERA)
        assertEquals("Пятёрочка", result.detectedStoreHint)
        assertEquals(1, result.items.size)

        val item = result.items.first()
        assertTrue(item.productName.contains("Молоко"))
        assertEquals("89.90", item.priceText)
        assertEquals("119.90", item.oldPriceText)
        assertEquals("930", item.unitAmountText)
        assertEquals("мл", item.unitLabel)
        assertEquals("Молочное", item.category)
        assertTrue(item.promo)
    }

    @Test
    fun `deduplicates same product across multiple video frames`() {
        val frame1 = """
            Гречка Мистраль 900 г
            104.50 р
        """.trimIndent()
        val frame2 = """
            Крупа гречневая Мистраль Ядрица 900 г
            104.50 ₽
        """.trimIndent()

        val result = PriceTagParser.parseFrames(listOf(frame1, frame2), CaptureSource.VIDEO)
        assertEquals(1, result.items.size)
        assertEquals("104.50", result.items.first().priceText)
        assertEquals("Бакалея", result.items.first().category)
    }

    @Test
    fun `extracts live reading from preview frame`() {
        val live = PriceTagParser.parseQuickLiveFrame("Кофе Jacobs Monarch 95 г\n299 90 ₽")
        assertNotNull(live)
        assertEquals("299.90", live!!.priceText)
        assertTrue(live.productHint.contains("Кофе"))
    }
}
