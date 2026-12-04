package dev.robert.receipts.validation

import dev.robert.receipts.domain.Merchant
import dev.robert.receipts.domain.PaymentMethod
import dev.robert.receipts.domain.Receipt
import dev.robert.receipts.domain.VatLine
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private val MADRID: ZoneId = ZoneId.of("Europe/Madrid")

/** 30 Nov 2026, 11:00 in Madrid. */
private val CLOCK: Clock = Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), MADRID)

private fun line(rate: String, base: String, vat: String) =
    VatLine(ratePercent = BigDecimal(rate), base = BigDecimal(base), vatAmount = BigDecimal(vat))

/** A receipt that passes every check. Each test changes one thing. */
private fun receipt(
    taxId: String? = "B12345674",
    issueDate: LocalDate? = LocalDate.of(2026, 11, 27),
    total: String = "23.45",
    vatLines: List<VatLine> = listOf(line("10", "14.50", "1.45"), line("21", "6.20", "1.30")),
) = Receipt(
    merchant = Merchant(name = "Supermercado Ejemplo", taxId = taxId),
    issueDate = issueDate,
    currency = "EUR",
    total = BigDecimal(total),
    vatLines = vatLines,
    paymentMethod = PaymentMethod.CARD,
)

/** BigDecimal.equals compares the scale too (2.1 != 2.10), so amounts are compared with compareTo. */
private fun assertAmount(expected: String, actual: BigDecimal) =
    assertEquals(0, BigDecimal(expected).compareTo(actual), "expected $expected but was $actual")

class ReceiptValidatorTest {

    private val validator = ReceiptValidator(CLOCK)

    @Test
    fun `valid receipt has no issues`() {
        assertEquals(emptyList<ValidationIssue>(), validator.validate(receipt()))
    }

    @Test
    fun `missing optional data is not an issue`() {
        val sparse = receipt(taxId = null, issueDate = null, total = "9.99", vatLines = emptyList())
        assertEquals(emptyList<ValidationIssue>(), validator.validate(sparse))
    }

    @Test
    fun `several problems are all reported`() {
        val bad = receipt(taxId = "B12345675", issueDate = LocalDate.of(2026, 12, 25), total = "30.00")
        val types = validator.validate(bad).map { it::class }.toSet()
        assertEquals(setOf(InvalidTaxId::class, FutureIssueDate::class, TotalMismatch::class), types)
    }

    @Test
    fun `every issue explains itself`() {
        val bad = receipt(
            taxId = "B12345675",
            issueDate = LocalDate.of(2026, 12, 25),
            total = "30.00",
            vatLines = listOf(line("7", "10.00", "2.00")),
        )
        val issues = validator.validate(bad)
        assertEquals(5, issues.size, "tax id, date, total, rate and VAT amount: $issues")
        issues.forEach { assertTrue(it.message.isNotBlank(), "empty message in $it") }
    }

    @Nested
    inner class Total {

        @Test
        fun `total must equal base plus VAT of all lines`() {
            val issue = assertInstanceOf(TotalMismatch::class.java, validator.validate(receipt(total = "23.40")).single())
            assertAmount("23.40", issue.total)
            assertAmount("23.45", issue.sumOfLines)
        }

        @Test
        fun `two cents of rounding are accepted, three are not`() {
            assertEquals(emptyList<ValidationIssue>(), validator.validate(receipt(total = "23.47")))
            assertEquals(1, validator.validate(receipt(total = "23.48")).size)
        }

        @Test
        fun `receipt without breakdown skips the check`() {
            assertEquals(emptyList<ValidationIssue>(), validator.validate(receipt(total = "9.99", vatLines = emptyList())))
        }
    }

    @Nested
    inner class VatLines {

        @Test
        fun `rate must be 0, 4, 10 or 21`() {
            val sevenPercent = receipt(total = "10.70", vatLines = listOf(line("7", "10.00", "0.70")))
            val issue = assertInstanceOf(InvalidVatRate::class.java, validator.validate(sevenPercent).single())
            assertAmount("7", issue.ratePercent)
        }

        @Test
        fun `21 and 21_0 are the same rate`() {
            val withScale = receipt(total = "21.78", vatLines = listOf(line("21.0", "18.00", "3.78")))
            assertEquals(emptyList<ValidationIssue>(), validator.validate(withScale))
        }

        @Test
        fun `VAT amount must be base times rate`() {
            val wrongVat = receipt(total = "12.50", vatLines = listOf(line("21", "10.00", "2.50")))
            val issue = assertInstanceOf(VatAmountMismatch::class.java, validator.validate(wrongVat).single())
            assertAmount("21", issue.ratePercent)
            assertAmount("2.10", issue.expected)
            assertAmount("2.50", issue.actual)
        }

        @Test
        fun `big bases allow per-item rounding drift of 0_05 percent`() {
            // Costco prints 188.63 x 10 % as 18.82 (per-item VAT); 0.05 % of 188.63 is 0.094, so 4 cents pass, 10 don't.
            val costco = receipt(total = "207.45", vatLines = listOf(line("10", "188.63", "18.82")))
            assertEquals(emptyList<ValidationIssue>(), validator.validate(costco))

            val tooFar = receipt(total = "207.39", vatLines = listOf(line("10", "188.63", "18.76")))
            val issue = assertInstanceOf(VatAmountMismatch::class.java, validator.validate(tooFar).single())
            assertEquals("10 % line: base 188.63 × 10 % = 18.86, but VAT is 18.76", issue.message)
        }

        @Test
        fun `a base without decimals does not break the VAT maths`() {
            // 18 x 21 / 100 with Kotlin's '/' keeps the scale of 18 * 21 (zero decimals) and gives 4, not 3.78.
            val wholeEuros = receipt(total = "21.78", vatLines = listOf(line("21", "18", "3.78")))
            assertEquals(emptyList<ValidationIssue>(), validator.validate(wholeEuros))
        }
    }

    @Nested
    inner class TaxIds {

        @ParameterizedTest
        @ValueSource(
            strings = [
                "B12345674", // CIF, digit control
                "A46103834", // CIF, digit control
                "Q2826000H", // CIF, letter control (P, Q, R, S, N, W)
                "G12345674", // CIF types like G accept a digit...
                "G1234567D", // ...or the equivalent letter
                "12345678Z", // DNI
                "X1234567L", // NIE
                "b-12345674", // normalised: uppercase, no dashes
                "B 12345674", // normalised: no spaces
                "ESB12345674", // EU VAT number of a Spanish company
            ],
        )
        fun `valid Spanish tax ids`(taxId: String) {
            assertTrue(SpanishTaxId.isValid(taxId), taxId)
        }

        @ParameterizedTest
        @ValueSource(
            strings = [
                "B12345675", // wrong control digit
                "A4610383D", // A, B, E and H need a digit, not a letter
                "Q28260008", // P, Q, R, S, N and W need a letter, not a digit
                "12345678A", // wrong DNI letter
                "X1234567T", // wrong NIE letter
                "B1234567", // too short
                "ABCDEFGHI",
                "",
            ],
        )
        fun `invalid Spanish tax ids`(taxId: String) {
            assertFalse(SpanishTaxId.isValid(taxId), taxId)
        }

        @Test
        fun `invalid tax id is reported as printed`() {
            val issue = assertInstanceOf(InvalidTaxId::class.java, validator.validate(receipt(taxId = "B12345675")).single())
            assertEquals("B12345675", issue.taxId)
        }
    }

    @Nested
    inner class IssueDate {

        @Test
        fun `today is fine, tomorrow is not`() {
            assertEquals(emptyList<ValidationIssue>(), validator.validate(receipt(issueDate = LocalDate.of(2026, 11, 30))))

            val issue = assertInstanceOf(
                FutureIssueDate::class.java,
                validator.validate(receipt(issueDate = LocalDate.of(2026, 12, 1))).single(),
            )
            assertEquals(LocalDate.of(2026, 12, 1), issue.issueDate)
            assertEquals(LocalDate.of(2026, 11, 30), issue.today)
        }

        @Test
        fun `today means today in Madrid, not in UTC`() {
            // 23:30 UTC on 30 Nov is already 00:30 on 1 Dec in Madrid.
            val nearMidnight = ReceiptValidator(Clock.fixed(Instant.parse("2026-11-30T23:30:00Z"), MADRID))
            assertEquals(emptyList<ValidationIssue>(), nearMidnight.validate(receipt(issueDate = LocalDate.of(2026, 12, 1))))
        }
    }

    @Test
    fun `each issue points at the field it is about`() {
        val one = BigDecimal.ONE
        assertEquals("total", TotalMismatch(one, one).field)
        assertEquals("vatLines", VatAmountMismatch(one, one, one).field)
        assertEquals("vatLines", InvalidVatRate(one).field)
        assertEquals("merchant.taxId", InvalidTaxId("X").field)
        assertEquals("issueDate", FutureIssueDate(LocalDate.MIN, LocalDate.MIN).field)
        assertEquals("policy", UngroundedCitation("R99").field)
    }
}
