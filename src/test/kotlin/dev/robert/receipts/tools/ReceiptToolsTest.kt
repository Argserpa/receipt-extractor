package dev.robert.receipts.tools

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.ai.support.ToolCallbacks
import java.math.BigDecimal

class ReceiptToolsTest {

    private val tools = ReceiptTools { _, _ -> null } // no catalog: these tests need no database

    @Test
    fun `validateTaxId accepts a good CIF and returns it normalized`() {
        assertEquals(TaxIdCheck(true, "B12345674"), tools.validateTaxId("b-1234.5674"))
    }

    @Test
    fun `validateTaxId rejects a wrong check digit and returns no normalized id`() {
        assertEquals(TaxIdCheck(false, null), tools.validateTaxId("B12345675"))
    }

    @Test
    fun `validateTaxId accepts another EU VAT number like the validator does`() {
        assertTrue(tools.validateTaxId("IE9827384L").valid)
    }

    @Test
    fun `checkVatBreakdown uses the same rules as the validator`() {
        val ok = tools.checkVatBreakdown(BigDecimal("21.78"), listOf(VatLineInput(BigDecimal("21"), BigDecimal("18.00"), BigDecimal("3.78"))))
        val wrong = tools.checkVatBreakdown(BigDecimal("25.00"), listOf(VatLineInput(BigDecimal("21"), BigDecimal("18.00"), BigDecimal("3.78"))))

        assertEquals(VatCheck(true, emptyList()), ok)
        assertFalse(wrong.ok)
        assertEquals(listOf("Total 25.00 does not match the VAT breakdown (21.78)"), wrong.problems)
    }

    @Test
    fun `every call is counted per tool`() {
        tools.validateTaxId("B12345674")
        tools.validateTaxId("B12345675")
        tools.findMerchant(null, "Bar")

        assertEquals(mapOf("validateTaxId" to 2, "findMerchant" to 1), tools.calls)
    }

    @Test
    fun `calls is a copy that later calls do not change`() {
        val before = tools.calls
        tools.validateTaxId("B12345674")
        assertEquals(emptyMap<String, Int>(), before)
    }

    @Test
    fun `Spring AI sees the three tools with their descriptions`() {
        val definitions = ToolCallbacks.from(tools).map { it.toolDefinition }

        assertEquals(setOf("validateTaxId", "checkVatBreakdown", "findMerchant"), definitions.map { it.name() }.toSet())
        definitions.forEach { assertTrue(it.description().length > 80, "${it.name()} needs a real description") }
        val vat = definitions.first { it.name() == "checkVatBreakdown" }.inputSchema()
        assertTrue("ratePercent" in vat && "vatAmount" in vat, vat)
    }

    @Test
    fun `findMerchant returns null when the catalog does not know the merchant`() {
        assertNull(tools.findMerchant("B12345674", "Bar Ejemplo"))
    }
}
