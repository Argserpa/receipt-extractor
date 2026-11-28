package dev.robert.receipts.extraction

import dev.robert.receipts.domain.Receipt

/** What the API returns: the receipt plus the numbers the evals need (model, latency, tokens). */
data class ExtractionResult(
    val receipt: Receipt,
    val model: String?,
    val promptVersion: String,
    val latencyMs: Long,
    val inputTokens: Int?,
    val outputTokens: Int?,
)

class ExtractionFailedException(message: String) : RuntimeException(message)
