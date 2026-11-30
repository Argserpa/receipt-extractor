package dev.robert.receipts.validation

import dev.robert.receipts.domain.Receipt
import org.springframework.stereotype.Component
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Clock
import java.time.LocalDate

/** Deterministic checks on what the model extracted: VAT arithmetic, tax id and date. */
@Component
class ReceiptValidator(private val clock: Clock) {

    fun validate(receipt: Receipt): List<ValidationIssue> = buildList {
        val lines = receipt.vatLines

        if (lines.isNotEmpty()) {
            val sumOfLines = lines.sumOf { it.base + it.vatAmount }
            if (!(receipt.total closeTo sumOfLines)) add(TotalMismatch(receipt.total, sumOfLines))
        }

        for (line in lines) {
            if (SPANISH_RATES.none { it.compareTo(line.ratePercent) == 0 }) add(InvalidVatRate(line.ratePercent))

            // base x rate / 100 with an explicit scale: Kotlin's '/' would keep the dividend's scale (18 x 21 / 100 = 4).
            val expected = (line.base * line.ratePercent).movePointLeft(2).setScale(2, RoundingMode.HALF_UP)
            if (!(line.vatAmount closeTo expected)) add(VatAmountMismatch(line.ratePercent, expected, line.vatAmount))
        }

        receipt.merchant.taxId?.let { taxId ->
            if (!SpanishTaxId.isForeignEuVatId(taxId) && !SpanishTaxId.isValid(taxId)) add(InvalidTaxId(taxId))
        }

        receipt.issueDate?.let { issueDate ->
            val today = LocalDate.now(clock)
            if (issueDate.isAfter(today)) add(FutureIssueDate(issueDate, today))
        }
    }

    private companion object {
        val TOLERANCE = BigDecimal("0.02")
        val SPANISH_RATES = listOf(0, 4, 10, 21).map(::BigDecimal)

        infix fun BigDecimal.closeTo(other: BigDecimal): Boolean = (this - other).abs() <= TOLERANCE
    }
}
