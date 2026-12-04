package dev.robert.receipts.extraction

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.core.io.DefaultResourceLoader

class PromptLibraryTest {

    private fun library(active: String = "v2") = PromptLibrary(DefaultResourceLoader(), active)

    @ParameterizedTest
    @ValueSource(strings = ["v2", "v3"])
    fun `every shipped version loads`(version: String) {
        val prompt = library(version).active
        assertEquals(version, prompt.version)
        assertTrue(prompt.system.startsWith("You extract structured data"))
        assertEquals("Extract the data from this receipt.", prompt.user)
    }

    @Test
    fun `no curly braces, which Spring AI would read as template variables`() {
        for (version in listOf("v2", "v3")) {
            val p = library().load(version)
            for (text in listOf(p.system, p.user, p.userForPhotos)) {
                assertTrue('{' !in text && '}' !in text, "curly brace in prompt $version")
            }
        }
    }

    @Test
    fun `one photo uses the plain user message, several photos say how many`() {
        val prompt = library().active
        assertEquals(prompt.user, prompt.userText(1))
        assertTrue(prompt.userText(3).startsWith("These 3 photos show different parts of the same receipt"))
    }

    @Test
    fun `the correction message carries the previous JSON and one issue per line`() {
        val text = library("v3").active.correctionText(
            previousJson = """{"total":25.00}""",
            issues = listOf("- total: Total 25.00 does not match the VAT breakdown (21.78)", "- merchant.taxId: bad"),
        )
        assertTrue("""{"total":25.00}""" in text, text)
        assertTrue("- total: Total 25.00 does not match the VAT breakdown (21.78)\n- merchant.taxId: bad" in text, text)
        assertTrue('<' !in text, "placeholder left in: $text")
    }

    @Test
    fun `a version without correction md cannot retry`() {
        val v2 = library("v2").active
        assertThrows<IllegalStateException> { v2.correctionText("{}", emptyList()) }
    }

    @Test
    fun `files are read once`() {
        val library = library()
        assertSame(library.load("v3"), library.load("v3"))
    }

    @Test
    fun `unknown version fails at startup with a clear message`() {
        val error = assertThrows<IllegalStateException> { library("v99") }
        assertTrue("v99" in error.message!!, error.message)
        assertTrue("RECEIPTS_PROMPT" in error.message!!, error.message)
    }

    @Test
    fun `a version cannot point outside the prompts folder`() {
        assertThrows<IllegalArgumentException> { library("../application") }
    }
}
