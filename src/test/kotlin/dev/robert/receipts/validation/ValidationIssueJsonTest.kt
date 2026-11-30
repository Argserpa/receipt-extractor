package dev.robert.receipts.validation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.kotlinModule
import java.math.BigDecimal

class ValidationIssueJsonTest {

    private val mapper = JsonMapper.builder().addModule(kotlinModule()).build()

    @Test
    fun `issues are written with their type, data and message`() {
        val issue: ValidationIssue = TotalMismatch(BigDecimal("23.40"), BigDecimal("23.45"))

        val json = mapper.writerFor(ValidationIssue::class.java).writeValueAsString(issue)

        assertEquals(
            """{"type":"TotalMismatch","total":23.40,"sumOfLines":23.45,""" +
                """"message":"Total 23.40 does not match the VAT breakdown (23.45)"}""",
            json,
        )
    }
}
