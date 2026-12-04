package dev.robert.receipts.tools

import dev.robert.receipts.domain.VatLine
import dev.robert.receipts.validation.SpanishTaxId
import dev.robert.receipts.validation.VatRules
import org.springframework.ai.tool.annotation.Tool
import org.springframework.ai.tool.annotation.ToolParam
import java.math.BigDecimal

data class TaxIdCheck(val valid: Boolean, val normalized: String?)

data class VatLineInput(
    @field:ToolParam(description = "VAT rate in percent, e.g. 21 or 10") val ratePercent: BigDecimal,
    @field:ToolParam(description = "Taxable base of this rate, before VAT") val base: BigDecimal,
    @field:ToolParam(description = "VAT amount of this rate") val vatAmount: BigDecimal,
)

data class VatCheck(val ok: Boolean, val problems: List<String>)

/**
 * Tools the model can call while extracting (mode "tools"). One instance per request, so [calls]
 * counts what the model used on that receipt only.
 *
 * The descriptions are what the model reads to decide whether to call a tool.
 */
class ReceiptTools(private val catalog: MerchantLookup) {

    private val counts = mutableMapOf<String, Int>()

    /** How many times each tool was called on this request. A copy: nobody outside can touch the counter. */
    val calls: Map<String, Int> get() = counts.toMap()

    @Tool(
        description = "Checks whether a Spanish tax id (NIF, NIE or CIF, e.g. B12345674) has a correct check " +
            "character, or is a valid-looking VAT number from another EU country (e.g. IE9827384L). " +
            "Use it on the merchant's tax id before answering: a wrong check character usually means a misread " +
            "digit or letter, so look at the image again. Returns valid=true/false and the id without spaces " +
            "or dashes.",
    )
    fun validateTaxId(
        @ToolParam(description = "The tax id exactly as read from the receipt") taxId: String,
    ): TaxIdCheck {
        counts.merge("validateTaxId", 1, Int::plus)
        val valid = SpanishTaxId.isAcceptable(taxId)
        return TaxIdCheck(valid, SpanishTaxId.normalize(taxId).takeIf { valid })
    }

    @Tool(
        description = "Checks the VAT arithmetic of a receipt: each line's VAT must be base x rate / 100, the rate " +
            "must be a Spanish one (0, 4, 10, 21) and the total must equal the sum of bases plus VAT, " +
            "with a 2-cent tolerance. Use it after reading the VAT breakdown. Returns ok=true, or the list " +
            "of problems; when there are problems, re-read the numbers on the image instead of adjusting them " +
            "to make the sum work.",
    )
    fun checkVatBreakdown(
        @ToolParam(description = "Total amount paid, as printed") total: BigDecimal,
        @ToolParam(description = "One entry per VAT rate printed in the breakdown") lines: List<VatLineInput>,
    ): VatCheck {
        counts.merge("checkVatBreakdown", 1, Int::plus)
        val problems = VatRules.check(total, lines.map { VatLine(it.ratePercent, it.base, it.vatAmount) })
        return VatCheck(problems.isEmpty(), problems.map { it.message })
    }

    @Tool(
        description = "Looks the merchant up in the company's list of known suppliers, by tax id or, if there " +
            "is none, by name. Use it when the merchant's name or tax id is hard to read. Returns the " +
            "supplier's tax id, brand name and expense category, or null when the merchant is not on the list " +
            "(most merchants are not: null says nothing about the receipt being wrong).",
    )
    fun findMerchant(
        @ToolParam(description = "Tax id read from the receipt, if any", required = false) taxId: String?,
        @ToolParam(description = "Merchant name read from the receipt, if any", required = false) name: String?,
    ): MerchantInfo? {
        counts.merge("findMerchant", 1, Int::plus)
        return catalog.find(taxId, name)
    }
}
