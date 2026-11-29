package dev.robert.receipts.extraction

/**
 * Prompts are versioned so every evaluation run can say which prompt produced it.
 * Avoid curly braces in prompt text: Spring AI treats them as template variables.
 */
object Prompts {

    const val VERSION = "v3"

    val SYSTEM = """
        You extract structured data from photos of Spanish purchase receipts (tickets and facturas simplificadas).

        Rules:
        - Copy what is printed. Never guess: if a value is not visible or not legible, return null for it.
        - merchant.name: the trade name printed most prominently at the top. Use the legal name only if no trade name is printed.
        - merchant.taxId: the seller's NIF/CIF (for example B12345674), uppercase, without spaces, dots or dashes. Ignore any customer tax ID.
        - issueDate: the purchase date in ISO-8601 format (yyyy-MM-dd).
        - currency: ISO 4217 code. Use EUR unless another currency is printed.
        - total: the final amount paid, VAT included.
        - vatLines: one entry per VAT rate in the tax breakdown (desglose de IVA), with ratePercent (for example 21, 10 or 4), base (taxable base) and vatAmount. If the receipt prints no breakdown, return an empty list.
        - Amounts are plain numbers with a dot as decimal separator and no currency symbol.
        - paymentMethod: CARD if the receipt shows a card payment (TARJETA, VISA, MASTERCARD, CONTACTLESS, a masked card number or a card terminal slip); CASH if it shows EFECTIVO or an ENTREGADO/CAMBIO pair; OTHER if it names another method (Bizum, vale, transferencia); null if no payment method is printed.
    """.trimIndent()

    const val USER = "Extract the data from this receipt."

    /** Used when one long receipt arrives as several photos. No curly braces: the count is concatenated in. */
    fun userForPhotos(count: Int): String =
        if (count == 1) USER
        else "These " + count + " photos show different parts of the same receipt, in order from top to bottom. " +
            "Consecutive photos may overlap: treat each printed line as appearing once, even if it is visible in two photos. " +
            "Extract the data from the whole receipt."
}
