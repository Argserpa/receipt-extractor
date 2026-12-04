package dev.robert.receipts.persistence

import dev.robert.receipts.TestcontainersConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import java.time.Instant
import java.time.temporal.ChronoUnit

// The whole context starts, LLM client included; it doesn't call the model until asked, so a fake key is enough.
// No Ollama in the tests: the policy is not indexed at startup.
@SpringBootTest(properties = ["spring.ai.openai.api-key=test-key", "receipts.policy.reindex-on-startup=false"])
@Import(TestcontainersConfiguration::class)
class ExtractionRepositoryTest(@param:Autowired private val repository: ExtractionRepository) {

    /** Postgres keeps microseconds; Instant.now() may carry nanoseconds. */
    private fun record(sha: String = "a".repeat(64), inputTokens: Int? = 2885) = ExtractionRecord(
        createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS),
        imageSha256 = sha,
        model = "qwen3.6-35b",
        promptVersion = "v3",
        receiptJson = """{"merchant":{"name":"COSTCO WHOLESALE","taxId":"B86509460"},"total":365.93}""",
        issuesJson = "[]",
        issueCount = 0,
        latencyMs = 12366,
        inputTokens = inputTokens,
        outputTokens = 221,
    )

    @Test
    fun `saving assigns an id and the row reads back the same`() {
        val original = record()
        val saved = repository.save(original)

        assertNotNull(saved.id)
        assertEquals(original.copy(id = saved.id), repository.findById(saved.id!!).orElseThrow())
    }

    @Test
    fun `the same image can be stored more than once`() {
        val sha = "b".repeat(64)
        val first = repository.save(record(sha = sha))
        val second = repository.save(record(sha = sha).copy(model = "claude-sonnet-5-5"))

        assertNotEquals(first.id, second.id)
        assertEquals(2, repository.findAll().count { it.imageSha256 == sha })
    }

    @Test
    fun `null input tokens round-trip as null`() {
        val saved = repository.save(record(sha = "c".repeat(64), inputTokens = null))

        assertNull(repository.findById(saved.id!!).orElseThrow().inputTokens)
    }
}
