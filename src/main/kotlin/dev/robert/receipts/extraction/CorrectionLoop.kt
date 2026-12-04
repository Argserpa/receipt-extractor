package dev.robert.receipts.extraction

import dev.robert.receipts.domain.Receipt
import dev.robert.receipts.validation.ReceiptValidator
import dev.robert.receipts.validation.ValidationIssue
import org.slf4j.LoggerFactory

/** What the model gets back on a retry: its own last answer and what the validator found wrong with it. */
data class Feedback(val previous: Receipt, val issues: List<ValidationIssue>)

/**
 * Evaluator-optimizer: the model extracts, the deterministic validator checks, and while there are issues
 * the model gets its last answer and the issues back, up to [maxRetries] times.
 *
 * Knows nothing about Spring AI or images: an attempt is just a function, so the tests pass a fake one.
 */
class CorrectionLoop(private val validator: ReceiptValidator, private val maxRetries: Int = 2) {

    init {
        require(maxRetries >= 0) { "maxRetries must be >= 0, was $maxRetries" }
    }

    private class Candidate(val index: Int, val result: ExtractionResult, val issues: List<ValidationIssue>)

    /** `attempt(null)` is the first attempt; `attempt(feedback)` each retry. */
    fun extract(attempt: (Feedback?) -> ExtractionResult): ExtractionResult {
        // Not wrapped: if the first attempt fails there is nothing to fall back on, so the error goes up.
        val first = attempt(null)
        val candidates = mutableListOf(Candidate(0, first, validator.validate(first.receipt)))
        var attempts = 1

        for (retry in 1..maxRetries) {
            val last = candidates.last()
            if (last.issues.isEmpty()) break

            attempts++
            // A retry that throws (unparseable JSON, timeout) counts as an attempt; the next retry
            // gets feedback on the same answer, and in the end we keep the best one we have.
            val next = runCatching { attempt(Feedback(last.result.receipt, last.issues)) }
                .onFailure { log.warn("Correction attempt {} failed, keeping the best answer so far", retry, it) }
                .getOrNull()
                ?: continue
            candidates += Candidate(retry, next, validator.validate(next.receipt))
        }

        // Fewest issues wins; on a tie the latest, since it saw the most feedback.
        val best = candidates.minWith(compareBy<Candidate> { it.issues.size }.thenByDescending { it.index })
        val answered = candidates.map { it.result }
        return best.result.copy(
            issues = best.issues,
            attempts = attempts,
            // Each attempt is one call; a retry that threw made its call too.
            llmCalls = answered.sumOf { it.llmCalls } + (attempts - answered.size),
            latencyMs = answered.sumOf { it.latencyMs },
            inputTokens = answered.mapNotNull { it.inputTokens }.takeIf { it.isNotEmpty() }?.sum(),
            outputTokens = answered.mapNotNull { it.outputTokens }.takeIf { it.isNotEmpty() }?.sum(),
        )
    }

    private companion object {
        val log = LoggerFactory.getLogger(CorrectionLoop::class.java)
    }
}
