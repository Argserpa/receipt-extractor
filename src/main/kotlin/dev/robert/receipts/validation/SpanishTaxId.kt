package dev.robert.receipts.validation

/** Checks the control character of a Spanish DNI, NIE or CIF. */
object SpanishTaxId {

    private const val DNI_LETTERS = "TRWAGMYFPDXBNJZSQVHLCKE"
    private const val CIF_FIRST_LETTERS = "ABCDEFGHJNPQRSUVW"
    private const val CIF_CONTROL_LETTERS = "JABCDEFGHI"
    private const val CIF_LETTER_CONTROL = "PQRSNW"
    private const val CIF_DIGIT_CONTROL = "ABEH"

    /** EU VAT number prefixes other than Spain's. Their numbers can't be checked with Spanish rules. */
    private val FOREIGN_EU_PREFIXES = setOf(
        "AT", "BE", "BG", "CY", "CZ", "DE", "DK", "EE", "EL", "FI", "FR", "HR", "HU", "IE",
        "IT", "LT", "LU", "LV", "MT", "NL", "PL", "PT", "RO", "SE", "SI", "SK", "XI",
    )

    fun isValid(raw: String): Boolean {
        val id = normalize(raw).let { if (it.length == 11 && it.startsWith("ES")) it.substring(2) else it }
        if (id.length != 9) return false
        return when (id[0]) {
            in '0'..'9' -> isValidDni(id)
            'X', 'Y', 'Z' -> isValidDni("XYZ".indexOf(id[0]).toString() + id.substring(1))
            in CIF_FIRST_LETTERS -> isValidCif(id)
            else -> false
        }
    }

    /** An intra-EU VAT number from another country (IE…, NL…). Spanish CIFs start with one letter, never two. */
    fun isForeignEuVatId(raw: String): Boolean {
        val id = normalize(raw)
        return id.length > 2 && id.substring(0, 2) in FOREIGN_EU_PREFIXES && id[2].isDigit()
    }

    /** Uppercase, without spaces, dashes or dots: "b-12.345.674" -> "B12345674". */
    fun normalize(raw: String) = raw.uppercase().filterNot { it == ' ' || it == '-' || it == '.' }

    /** What the validator accepts: a Spanish id with the right check character, or another EU VAT number. */
    fun isAcceptable(raw: String): Boolean = isForeignEuVatId(raw) || isValid(raw)

    private fun isValidDni(id: String): Boolean {
        val number = id.substring(0, 8)
        if (!number.all { it.isDigit() }) return false
        return id[8] == DNI_LETTERS[number.toInt() % 23]
    }

    private fun isValidCif(id: String): Boolean {
        val digits = id.substring(1, 8)
        if (!digits.all { it.isDigit() }) return false

        val sum = digits.mapIndexed { i, c ->
            val d = c.digitToInt()
            if (i % 2 == 1) d else (d * 2).let { it / 10 + it % 10 } // positions 2, 4, 6 as they are; 1, 3, 5, 7 doubled
        }.sum()
        val control = (10 - sum % 10) % 10
        val asDigit = '0' + control
        val asLetter = CIF_CONTROL_LETTERS[control]

        return when (id[0]) {
            in CIF_LETTER_CONTROL -> id[8] == asLetter
            in CIF_DIGIT_CONTROL -> id[8] == asDigit
            else -> id[8] == asDigit || id[8] == asLetter
        }
    }
}
