package dev.robert.receipts.persistence

import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Table
import org.springframework.data.repository.CrudRepository
import java.time.Instant

/** One row of `extractions`: what was sent, what came back and what it cost. `id = null` means not saved yet. */
@Table("extractions")
data class ExtractionRecord(
    @Id val id: Long? = null,
    val createdAt: Instant,
    val imageSha256: String,
    val model: String?,
    val promptVersion: String,
    val receiptJson: String,
    val issuesJson: String,
    val issueCount: Int,
    val latencyMs: Long,
    val inputTokens: Int?,
    val outputTokens: Int?,
    val attempts: Int = 1,
    val mode: String = "loop",
    val llmCalls: Int = 1,
    val toolCallsJson: String = "{}",
    val policyJson: String? = null,
)

interface ExtractionRepository : CrudRepository<ExtractionRecord, Long>
