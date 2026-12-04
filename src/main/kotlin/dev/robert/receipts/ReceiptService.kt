package dev.robert.receipts

import dev.robert.receipts.extraction.CorrectionLoop
import dev.robert.receipts.extraction.ExtractionResult
import dev.robert.receipts.extraction.ReceiptExtractor
import dev.robert.receipts.extraction.ReceiptImage
import dev.robert.receipts.persistence.ExtractionRecord
import dev.robert.receipts.persistence.ExtractionRepository
import dev.robert.receipts.tools.MerchantCatalog
import dev.robert.receipts.tools.ReceiptTools
import dev.robert.receipts.validation.ReceiptValidator
import dev.robert.receipts.validation.ValidationIssue
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.json.JsonMapper
import java.security.MessageDigest
import java.time.Clock
import java.time.Instant
import java.util.HexFormat

/**
 * Extract and validate, save, return. The controller only checks the request.
 *
 * Two modes (receipts.mode): "loop", where the code validates and retries with the issues as feedback,
 * and "tools", where the model checks its own reading with tools in a single request and the code
 * validates once, only to measure.
 */
@Service
class ReceiptService(
    private val extractor: ReceiptExtractor,
    private val correctionLoop: CorrectionLoop,
    private val validator: ReceiptValidator,
    private val merchants: MerchantCatalog,
    private val repository: ExtractionRepository,
    private val jsonMapper: JsonMapper,
    private val clock: Clock,
    @Value("\${receipts.mode}") mode: String,
) {

    private val mode: String = mode.lowercase().also {
        require(it in MODES) { "receipts.mode must be one of $MODES, was '$mode'" }
    }

    /** One receipt, possibly in several photos (top to bottom). */
    fun process(images: List<ReceiptImage>): ExtractionResult {
        val result = when (mode) {
            // The loop validates every attempt and returns the issues of the one it keeps.
            "loop" -> correctionLoop.extract { feedback -> extractor.extract(images, feedback) }
            else -> {
                val tools = ReceiptTools(merchants) // one per request, so its counter is this receipt's
                val extracted = extractor.extractWithTools(images, tools)
                extracted.copy(issues = validator.validate(extracted.receipt), toolCalls = tools.calls)
            }
        }.copy(mode = mode)

        val saved = repository.save(
            ExtractionRecord(
                createdAt = Instant.now(clock),
                imageSha256 = sha256(images),
                model = result.model,
                promptVersion = result.promptVersion,
                receiptJson = jsonMapper.writeValueAsString(result.receipt),
                // Typed writer, so each issue keeps its "type" like in the API response.
                issuesJson = jsonMapper.writerFor(ISSUE_LIST).writeValueAsString(result.issues),
                issueCount = result.issues.size,
                latencyMs = result.latencyMs,
                inputTokens = result.inputTokens,
                outputTokens = result.outputTokens,
                attempts = result.attempts,
                mode = result.mode,
                llmCalls = result.llmCalls,
                toolCallsJson = jsonMapper.writeValueAsString(result.toolCalls),
            ),
        )
        return result.copy(extractionId = saved.id)
    }

    private companion object {
        val MODES = setOf("loop", "tools")
        val ISSUE_LIST = object : TypeReference<List<ValidationIssue>>() {}

        /** SHA-256 of all the photos in order. With one photo it is just the hash of that photo. */
        fun sha256(images: List<ReceiptImage>): String {
            val digest = MessageDigest.getInstance("SHA-256")
            images.forEach { digest.update(it.data.contentAsByteArray) }
            return HexFormat.of().formatHex(digest.digest())
        }
    }
}
