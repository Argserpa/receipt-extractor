package dev.robert.receipts.extraction

import dev.robert.receipts.domain.Receipt
import dev.robert.receipts.validation.ValidationIssue

/** What the API returns: the receipt, the checks it failed, and the numbers the evals need (model, latency, tokens). */
data class ExtractionResult(
    val receipt: Receipt,
    val model: String?,
    val promptVersion: String,
    val latencyMs: Long,
    val inputTokens: Int?,
    val outputTokens: Int?,
    val issues: List<ValidationIssue> = emptyList(),
    /** Row in `extractions`, so every eval result points at its stored extraction. */
    val extractionId: Long? = null,
    /** Model calls made: 1 plus the correction retries (CorrectionLoop). */
    val attempts: Int = 1,
)

class ExtractionFailedException(message: String) : RuntimeException(message)
