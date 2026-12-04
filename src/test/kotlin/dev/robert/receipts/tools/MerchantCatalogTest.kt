package dev.robert.receipts.tools

import dev.robert.receipts.TestcontainersConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import

/** Against the real `merchants` table that V3__merchants.sql fills. */
// No Ollama in the tests: the policy is not indexed at startup.
@SpringBootTest(properties = ["spring.ai.openai.api-key=test-key", "receipts.policy.reindex-on-startup=false"])
@Import(TestcontainersConfiguration::class)
class MerchantCatalogTest(@param:Autowired private val catalog: MerchantCatalog) {

    @Test
    fun `finds by tax id, normalized`() {
        assertEquals("Repsol", catalog.find("a-80298839", null)?.name)
    }

    @Test
    fun `the tax id wins over the name`() {
        assertEquals("Repsol", catalog.find("A80298839", "Mercadona")?.name)
    }

    @Test
    fun `an unknown tax id falls back to the name, both ways and ignoring case`() {
        assertEquals("IKEA", catalog.find("B12345674", "ikea ibérica, s.a.")?.name)
        assertEquals("COSTCO WHOLESALE", catalog.find(null, "Costco")?.name)
    }

    @Test
    fun `unknown merchant, or a name too short to match safely, gives null`() {
        assertNull(catalog.find(null, "Bar Ejemplo"))
        assertNull(catalog.find(null, "IK"))
        assertNull(catalog.find(null, null))
    }
}
