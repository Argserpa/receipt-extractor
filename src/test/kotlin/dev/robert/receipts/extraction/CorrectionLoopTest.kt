package dev.robert.receipts.extraction

import dev.robert.receipts.domain.Merchant
import dev.robert.receipts.domain.PaymentMethod
import dev.robert.receipts.domain.Receipt
import dev.robert.receipts.domain.VatLine
import dev.robert.receipts.validation.InvalidTaxId
import dev.robert.receipts.validation.ReceiptValidator
import dev.robert.receipts.validation.TotalMismatch
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private val CLOCK: Clock = Clock.fixed(Instant.parse("2026-12-05T10:00:00Z"), ZoneId.of("Europe/Madrid"))

/** Valid receipt: 18.00 + 3.78 = 21.78. */
private fun validReceipt() = Receipt(
    merchant = Merchant(name = "Bar Ejemplo", taxId = "B12345674"),
    issueDate = LocalDate.of(2026, 12, 4),
    currency = "EUR",
    total = BigDecimal("21.78"),
    vatLines = listOf(VatLine(BigDecimal("21"), BigDecimal("18.00"), BigDecimal("3.78"))),
    paymentMethod = PaymentMethod.CARD,
)

/** One issue: the total does not match the breakdown. */
private fun oneIssue() = validReceipt().copy(total = BigDecimal("25.00"))

/** Two issues: wrong total and a wrong NIF check digit. */
private fun twoIssues() = oneIssue().copy(merchant = Merchant(name = "Bar Ejemplo", taxId = "B12345675"))

private fun resultFor(
    receipt: Receipt,
    latencyMs: Long = 1000,
    inputTokens: Int? = 100,
    outputTokens: Int? = 10,
) = ExtractionResult(
    receipt = receipt,
    model = "test-model",
    promptVersion = "test",
    latencyMs = latencyMs,
    inputTokens = inputTokens,
    outputTokens = outputTokens,
)

/** Fake model: returns the given results in order and records the feedback it was called with. */
private class ScriptedModel(private vararg val results: ExtractionResult) {
    val feedbacks = mutableListOf<Feedback?>()

    fun attempt(feedback: Feedback?): ExtractionResult {
        feedbacks += feedback
        return results[feedbacks.size - 1]
    }
}

class CorrectionLoopTest {

    private val validator = ReceiptValidator(CLOCK)
    private val loop = CorrectionLoop(validator, maxRetries = 2)

    @Test
    fun `a valid first answer is returned without retrying`() {
        val model = ScriptedModel(resultFor(validReceipt()))

        val result = loop.extract(model::attempt)

        assertEquals(1, result.attempts)
        assertEquals(listOf<Feedback?>(null), model.feedbacks)
        assertEquals(emptyList<Any>(), result.issues)
    }

    @Test
    fun `an invalid answer is retried with the receipt and its issues`() {
        val first = resultFor(oneIssue())
        val second = resultFor(validReceipt())
        val model = ScriptedModel(first, second)

        val result = loop.extract(model::attempt)

        assertEquals(2, result.attempts)
        assertEquals(validReceipt(), result.receipt)
        assertEquals(emptyList<Any>(), result.issues)

        val feedback = model.feedbacks[1]!!
        assertEquals(oneIssue(), feedback.previous)
        assertEquals(listOf(TotalMismatch::class), feedback.issues.map { it::class })
    }

    @Test
    fun `gives up after maxRetries and keeps the answer with fewest issues`() {
        val model = ScriptedModel(resultFor(twoIssues()), resultFor(oneIssue()), resultFor(twoIssues()))

        val result = loop.extract(model::attempt)

        assertEquals(3, result.attempts)
        assertEquals(oneIssue(), result.receipt)
        assertEquals(listOf(TotalMismatch::class), result.issues.map { it::class })
    }

    @Test
    fun `on a tie the latest answer wins`() {
        val a = resultFor(oneIssue().copy(currency = "AAA"))
        val b = resultFor(oneIssue().copy(currency = "BBB"))
        val c = resultFor(oneIssue().copy(currency = "CCC"))

        val model = ScriptedModel(a, b, c)

        val result = loop.extract(model::attempt)

        assertEquals("CCC", result.receipt.currency)
    }

    @Test
    fun `each retry gets feedback on the previous answer, not on the best one`() {
        val model = ScriptedModel(resultFor(oneIssue()), resultFor(twoIssues()), resultFor(validReceipt()))

        loop.extract(model::attempt)

        assertEquals(
            setOf(TotalMismatch::class, InvalidTaxId::class),
            model.feedbacks[2]!!.issues.map { it::class }.toSet(),
        )
        assertEquals(twoIssues(), model.feedbacks[2]!!.previous)
    }

    @Test
    fun `latency and tokens are added up across attempts`() {
        val model = ScriptedModel(
            resultFor(oneIssue(), latencyMs = 1000, inputTokens = 100, outputTokens = 10),
            resultFor(validReceipt(), latencyMs = 1100, inputTokens = 120, outputTokens = 12),
        )

        val result = loop.extract(model::attempt)

        assertEquals(2100L, result.latencyMs)
        assertEquals(220, result.inputTokens)
        assertEquals(22, result.outputTokens)
    }

    @Test
    fun `missing token counts are skipped, and stay null if none are known`() {
        val mixed = ScriptedModel(
            resultFor(oneIssue(), inputTokens = null, outputTokens = null),
            resultFor(validReceipt(), inputTokens = 50, outputTokens = 5),
        )
        val unknown = ScriptedModel(
            resultFor(oneIssue(), inputTokens = null, outputTokens = null),
            resultFor(validReceipt(), inputTokens = null, outputTokens = null),
        )

        val mixedResult = loop.extract(mixed::attempt)
        val unknownResult = loop.extract(unknown::attempt)

        assertEquals(50, mixedResult.inputTokens)
        assertEquals(5, mixedResult.outputTokens)
        assertNull(unknownResult.inputTokens)
        assertNull(unknownResult.outputTokens)
    }

    @Test
    fun `with maxRetries 0 there is a single attempt`() {
        val onlyOnce = CorrectionLoop(validator, maxRetries = 0)
        val first = resultFor(oneIssue())
        val model = ScriptedModel(first)

        val result = onlyOnce.extract(model::attempt)

        assertEquals(1, result.attempts)
        assertSame(first.receipt, result.receipt)
        assertEquals(1, result.issues.size)
    }
}
