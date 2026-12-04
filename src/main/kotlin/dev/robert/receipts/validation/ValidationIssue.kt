package dev.robert.receipts.validation

import com.fasterxml.jackson.annotation.JsonTypeInfo
import java.math.BigDecimal
import java.time.LocalDate

/** Something on the extracted receipt that doesn't add up. The model proposes, the code checks. */
@JsonTypeInfo(use = JsonTypeInfo.Id.SIMPLE_NAME, property = "type")
sealed interface ValidationIssue {
    /** In English, for the API response. */
    val message: String
}

data class TotalMismatch(val total: BigDecimal, val sumOfLines: BigDecimal) : ValidationIssue {
    override val message get() = "Total ${total.toPlainString()} does not match the VAT breakdown (${sumOfLines.toPlainString()})"
}

/** Neutral on purpose: the misread number may be the base or the VAT, and the model gets this text as feedback. */
data class VatAmountMismatch(
    val ratePercent: BigDecimal,
    val expected: BigDecimal,
    val actual: BigDecimal,
    val base: BigDecimal? = null,
) : ValidationIssue {
    override val message: String
        get() {
            val rate = ratePercent.stripTrailingZeros().toPlainString()
            val computed = base?.let { "base ${it.toPlainString()} × $rate % = " } ?: "expected "
            return "$rate % line: $computed${expected.toPlainString()}, but VAT is ${actual.toPlainString()}"
        }
}

data class InvalidVatRate(val ratePercent: BigDecimal) : ValidationIssue {
    override val message get() = "VAT rate ${ratePercent.stripTrailingZeros().toPlainString()} % is not a Spanish rate (0, 4, 10 or 21)"
}

data class InvalidTaxId(val taxId: String) : ValidationIssue {
    override val message get() = "Tax id '$taxId' is not a valid Spanish NIF, NIE or CIF"
}

data class FutureIssueDate(val issueDate: LocalDate, val today: LocalDate) : ValidationIssue {
    override val message get() = "Issue date $issueDate is after today ($today)"
}

/** The policy verdict cites a rule that was not among the retrieved ones: the model made it up or remembered it. */
data class UngroundedCitation(val ruleId: String) : ValidationIssue {
    override val message get() = "Cited policy rule $ruleId was not among the retrieved rules"
}

/** The receipt field the issue is about. No `else`: a new issue type won't compile until it gets a field. */
val ValidationIssue.field: String
    get() = when (this) {
        is TotalMismatch -> "total"
        is VatAmountMismatch -> "vatLines"
        is InvalidVatRate -> "vatLines"
        is InvalidTaxId -> "merchant.taxId"
        is FutureIssueDate -> "issueDate"
        is UngroundedCitation -> "policy"
    }
