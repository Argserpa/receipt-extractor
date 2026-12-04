package dev.robert.receipts.policy

import dev.robert.receipts.domain.Merchant
import dev.robert.receipts.domain.Receipt
import dev.robert.receipts.extraction.PromptLibrary
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.core.io.DefaultResourceLoader
import java.math.BigDecimal
import java.time.LocalDate

class PolicyAssessorTest {

    private val receipt = Receipt(
        merchant = Merchant("POPEYES", "B88400569"),
        issueDate = LocalDate.of(2026, 11, 29),
        currency = "EUR",
        total = BigDecimal("49.89"),
        vatLines = emptyList(),
        paymentMethod = null,
    )

    @Test
    fun `retrieval keeps the category's rules and the general ones`() {
        assertEquals("category == 'MEALS' || category == 'GENERAL'", PolicyAssessor.filterFor(ExpenseCategory.MEALS))
    }

    @Test
    fun `the search query is one line with merchant, category, total and date`() {
        assertEquals("POPEYES, meals, 49.89 EUR, 2026-11-29", PolicyAssessor.summary(receipt, ExpenseCategory.MEALS))
        assertEquals(
            "POPEYES, parking tolls, 49.89 EUR",
            PolicyAssessor.summary(receipt.copy(issueDate = null), ExpenseCategory.PARKING_TOLLS),
        )
    }

    @Test
    fun `a cited rule that was not retrieved is ungrounded`() {
        val assessment = PolicyAssessment(
            category = ExpenseCategory.MEALS,
            verdict = PolicyVerdict.NEEDS_REVIEW,
            citedRuleIds = listOf("R03", "R17", "R17"),
            reason = "",
            retrievedRuleIds = listOf("R03", "R04", "R01"),
        )
        assertEquals(listOf("R17"), assessment.ungroundedRuleIds)
    }

    @Test
    fun `the verdict prompt quotes each retrieved rule with its id`() {
        val rules = PolicyRules(DefaultResourceLoader())
        val text = PromptLibrary(DefaultResourceLoader(), "v3").active
            .verdictText("""{"total":49.89}""", "MEALS", listOf(rules.describe("R03"), rules.describe("R04")))

        assertTrue("[R03] Client meals: Meals with clients or partners" in text, text)
        assertTrue("[R04] Meals while travelling:" in text, text)
        assertTrue("""{"total":49.89}""" in text && "category MEALS" in text, text)
        assertFalse(Regex("<[a-z-]+>").containsMatchIn(text), "placeholder left in: $text")
    }

    @Test
    fun `the category prompt lists every category`() {
        val text = PromptLibrary(DefaultResourceLoader(), "v3").active.categoryText("{}")
        ExpenseCategory.entries.forEach { assertTrue("- ${it.name}:" in text, "missing ${it.name}") }
    }

    @Test
    fun `the verdict schema makes every field required`() {
        val schema = org.springframework.ai.converter.BeanOutputConverter(PolicyAssessor.VerdictAnswer::class.java).jsonSchema
        val required = Regex(""""required"\s*:\s*\[([^]]*)]""").find(schema)?.groupValues?.get(1).orEmpty()
        listOf("verdict", "citedRuleIds", "reason").forEach { assertTrue("\"$it\"" in required, schema) }
    }
}
