package dev.robert.receipts

import dev.robert.receipts.extraction.ExtractionResult
import dev.robert.receipts.extraction.ReceiptExtractor
import dev.robert.receipts.extraction.ReceiptImage
import dev.robert.receipts.persistence.ExtractionRecord
import dev.robert.receipts.persistence.ExtractionRepository
import dev.robert.receipts.validation.ReceiptValidator
import dev.robert.receipts.validation.ValidationIssue
import org.springframework.stereotype.Service
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.json.JsonMapper
import java.security.MessageDigest
import java.time.Clock
import java.time.Instant
import java.util.HexFormat

/** Extract, validate, save, return. The controller only checks the request. */
@Service
class ReceiptService(
    private val extractor: ReceiptExtractor,
    private val validator: ReceiptValidator,
    private val repository: ExtractionRepository,
    private val jsonMapper: JsonMapper,
    private val clock: Clock,
) {

    /** One receipt, possibly in several photos (top to bottom). */
    fun process(images: List<ReceiptImage>): ExtractionResult {
        val extracted = extractor.extract(images)
        val result = extracted.copy(issues = validator.validate(extracted.receipt))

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
            ),
        )
        return result.copy(extractionId = saved.id)
    }

    private companion object {
        val ISSUE_LIST = object : TypeReference<List<ValidationIssue>>() {}

        /** SHA-256 of all the photos in order. With one photo it is just the hash of that photo. */
        fun sha256(images: List<ReceiptImage>): String {
            val digest = MessageDigest.getInstance("SHA-256")
            images.forEach { digest.update(it.data.contentAsByteArray) }
            return HexFormat.of().formatHex(digest.digest())
        }
    }
}
