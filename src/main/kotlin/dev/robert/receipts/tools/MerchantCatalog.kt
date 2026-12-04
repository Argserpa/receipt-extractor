package dev.robert.receipts.tools

import dev.robert.receipts.validation.SpanishTaxId
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

data class MerchantInfo(val taxId: String, val name: String, val category: String)

/** What findMerchant needs; an interface so the tool tests run without a database. */
fun interface MerchantLookup {
    fun find(taxId: String?, name: String?): MerchantInfo?
}

/** The `merchants` table: a small vendor list (V3__merchants.sql). */
@Repository
class MerchantCatalog(private val jdbc: JdbcClient) : MerchantLookup {

    /** Exact tax id first; otherwise a case-insensitive name match in either direction ("IKEA" ~ "IKEA Ibérica"). */
    override fun find(taxId: String?, name: String?): MerchantInfo? {
        taxId?.takeIf { it.isNotBlank() }?.let { id ->
            byTaxId(SpanishTaxId.normalize(id))?.let { return it }
        }
        val wanted = name?.trim()?.takeIf { it.length >= 3 } ?: return null
        return jdbc.sql(
            """
            SELECT tax_id, name, category FROM merchants
            WHERE name ILIKE '%' || :name || '%' OR :name ILIKE '%' || name || '%'
            ORDER BY length(name) DESC
            LIMIT 1
            """.trimIndent(),
        )
            .param("name", wanted)
            .query { rs, _ -> MerchantInfo(rs.getString("tax_id"), rs.getString("name"), rs.getString("category")) }
            .optional()
            .orElse(null)
    }

    private fun byTaxId(taxId: String): MerchantInfo? =
        jdbc.sql("SELECT tax_id, name, category FROM merchants WHERE tax_id = :taxId")
            .param("taxId", taxId)
            .query { rs, _ -> MerchantInfo(rs.getString("tax_id"), rs.getString("name"), rs.getString("category")) }
            .optional()
            .orElse(null)
}
