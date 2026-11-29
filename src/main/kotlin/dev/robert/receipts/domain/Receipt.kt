package dev.robert.receipts.domain

import java.math.BigDecimal
import java.time.LocalDate

/**
 * Structured data extracted from a receipt photo.
 * Nullable fields are the ones that may be missing or unreadable on a real receipt.
 */
data class Receipt(
    val merchant: Merchant,
    val issueDate: LocalDate?,
    val currency: String,
    val total: BigDecimal,
    val vatLines: List<VatLine>,
    val paymentMethod: PaymentMethod?,
)

data class Merchant(
    val name: String,
    val taxId: String?,
)

data class VatLine(
    val ratePercent: BigDecimal,
    val base: BigDecimal,
    val vatAmount: BigDecimal,
)

enum class PaymentMethod { CARD, CASH, OTHER }
