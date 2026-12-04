package dev.robert.receipts.policy

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.core.io.DefaultResourceLoader

class PolicyParseTest {

    private val shipped = DefaultResourceLoader().getResource(PolicyIngestor.POLICY).getContentAsString(Charsets.UTF_8)

    @Test
    fun `the shipped policy has 20 rules, R01 to R20, each with a category`() {
        val rules = PolicyIngestor.parse(shipped)
        assertEquals((1..20).map { "R%02d".format(it) }, rules.map { it.ruleId })
        assertTrue(rules.all { it.category.isNotBlank() && it.text.isNotBlank() })
    }

    @Test
    fun `one rule keeps its title, category and text, without the category line or the file header`() {
        val r03 = PolicyIngestor.parse(shipped).single { it.ruleId == "R03" }
        assertEquals("Client meals", r03.title)
        assertEquals("MEALS", r03.category)
        assertTrue(r03.text.startsWith("Meals with clients or partners"), r03.text)
        assertFalse("Category:" in r03.text)
        assertFalse("Kestrel" in r03.text && "Applies to all employees" in r03.text)
    }

    @Test
    fun `a rule without category fails instead of being skipped`() {
        assertThrows<IllegalStateException> { PolicyIngestor.parse("## R01 · Title\n\nText only.") }
    }

    @Test
    fun `ids are deterministic per rule, so reindexing replaces instead of duplicating`() {
        assertEquals(PolicyIngestor.idOf("R03"), PolicyIngestor.idOf("R03"))
        assertFalse(PolicyIngestor.idOf("R03") == PolicyIngestor.idOf("R04"))
    }
}
