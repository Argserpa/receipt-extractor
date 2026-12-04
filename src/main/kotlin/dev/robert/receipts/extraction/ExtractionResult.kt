package dev.robert.receipts.extraction

import dev.robert.receipts.domain.Receipt
import dev.robert.receipts.policy.PolicyAssessment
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
    /** Extractions tried: 1 plus the correction retries (CorrectionLoop). Always 1 in mode "tools". */
    val attempts: Int = 1,
    /** "loop" (code validates and retries) or "tools" (the model calls tools). */
    val mode: String = "loop",
    /** Calls to the model: attempts in mode "loop", rounds of the tool loop in mode "tools". */
    val llmCalls: Int = 1,
    /** How many times the model called each tool (mode "tools"). */
    val toolCalls: Map<String, Int> = emptyMap(),
    /** Category, verdict and cited rules (day 11); null if the policy step is off or failed. */
    val policy: PolicyAssessment? = null,
)

class ExtractionFailedException(message: String) : RuntimeException(message)
