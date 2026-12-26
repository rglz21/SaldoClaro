package com.example

import com.example.util.OcrTextLine
import com.example.util.ReceiptOcrParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptOcrParserTest {

    @Test
    fun parsesPhysicalThermalReceiptWithSpatialTwoColumnTotals() {
        val lines = listOf(
            OcrTextLine("SUPER SELECTOS", top = 10, bottom = 36, left = 80, right = 340),
            OcrTextLine("FACTURA CONSUMIDOR FINAL", top = 44, bottom = 64, left = 60, right = 360),
            OcrTextLine("NIT: 0614-120390-101-2", top = 70, bottom = 88, left = 60, right = 320),
            OcrTextLine("Fecha: 26/12/2026 12:45", top = 94, bottom = 112, left = 40, right = 300),
            OcrTextLine("LECHE ENTERA 1L", top = 130, bottom = 150, left = 20, right = 220),
            OcrTextLine("$2.10", top = 132, bottom = 152, left = 340, right = 410),
            OcrTextLine("CAFE MOLIDO", top = 160, bottom = 180, left = 20, right = 200),
            OcrTextLine("$6.50", top = 161, bottom = 181, left = 340, right = 410),
            OcrTextLine("SUBTOTAL", top = 200, bottom = 220, left = 20, right = 140),
            OcrTextLine("$22.00", top = 202, bottom = 222, left = 330, right = 410),
            OcrTextLine("IVA 13%", top = 230, bottom = 250, left = 20, right = 120),
            OcrTextLine("$2.85", top = 231, bottom = 251, left = 340, right = 410),
            OcrTextLine("TOTAL A PAGAR", top = 264, bottom = 288, left = 20, right = 180),
            OcrTextLine("$24.85", top = 266, bottom = 290, left = 320, right = 410),
            OcrTextLine("EFECTIVO", top = 300, bottom = 320, left = 20, right = 140),
            OcrTextLine("$30.00", top = 301, bottom = 321, left = 330, right = 410),
            OcrTextLine("CAMBIO", top = 330, bottom = 350, left = 20, right = 120),
            OcrTextLine("$5.15", top = 331, bottom = 351, left = 340, right = 410),
        )

        val result = ReceiptOcrParser.parseLines(lines)
        assertNotNull(result.amount)
        assertEquals(24.85, result.amount!!, 0.001)
        assertEquals("SUPER SELECTOS", result.reason)
    }

    @Test
    fun parsesBankTransferScreenshotWithMultiLineLabels() {
        val rawText = """
            3:57
            Banco Agrícola
            Transferencia exitosa
            Monto
            $45.00
            Concepto
            Pago de internet
            Fecha: 26/12/2026
            Referencia: 883920194
        """.trimIndent()

        val result = ReceiptOcrParser.parseRawText(rawText)
        assertNotNull(result.amount)
        assertEquals(45.00, result.amount!!, 0.001)
        assertEquals("Pago de internet", result.reason)
    }

    @Test
    fun parsesWhatsAppOrSmsPurchaseScreenshot() {
        val rawText = """
            WhatsApp
            Banco Cuscatlán
            Compra aprobada por $12.50 en PANADERIA LA ESPIGA con tarjeta de crédito ****1234 el 26/12/2026.
        """.trimIndent()

        val result = ReceiptOcrParser.parseRawText(rawText)
        assertNotNull(result.amount)
        assertEquals(12.50, result.amount!!, 0.001)
        assertNotNull(result.reason)
        assertTrue(result.reason!!.contains("PANADERIA LA ESPIGA", ignoreCase = true))
    }

    @Test
    fun returnsOnlyAmountWhenNoClearExpenseReasonExists() {
        val rawText = """
            Transferencia exitosa
            $18.75
            Fecha: 26/12/2026
            Cuenta origen ****5678
            Sin descripción
        """.trimIndent()

        val result = ReceiptOcrParser.parseRawText(rawText)
        assertNotNull(result.amount)
        assertEquals(18.75, result.amount!!, 0.001)
        assertNull(result.reason)
    }

    @Test
    fun ignoresDatesAndIdsWhenNoAmountPresent() {
        val rawText = """
            FACTURA CONSUMIDOR FINAL
            Fecha: 26/12/2026
            Tel: 2250-1234
            NIT: 06141203901012
        """.trimIndent()

        val result = ReceiptOcrParser.parseRawText(rawText)
        assertNull(result.amount)
        assertNull(result.reason)
    }
}
