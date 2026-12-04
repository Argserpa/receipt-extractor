package dev.robert.receipts.extraction

import dev.robert.receipts.domain.Receipt
import dev.robert.receipts.validation.field
import org.springframework.ai.chat.client.ChatClient
import org.springframework.ai.content.Media
import org.springframework.core.io.Resource
import org.springframework.stereotype.Service
import org.springframework.util.MimeType
import tools.jackson.databind.json.JsonMapper

@Service
class ReceiptExtractor(
    chatClientBuilder: ChatClient.Builder,
    prompts: PromptLibrary,
    private val jsonMapper: JsonMapper,
) {

    private val prompt: Prompt = prompts.active

    private val chatClient: ChatClient = chatClientBuilder
        .defaultSystem(prompt.system)
        .build()

    /**
     * One receipt, possibly split across several photos (in top-to-bottom order).
     * With [feedback], the photos go again together with the previous answer and its issues (CorrectionLoop).
     */
    fun extract(images: List<ReceiptImage>, feedback: Feedback? = null): ExtractionResult {
        require(images.isNotEmpty()) { "At least one image is required" }
        val media = images.map { Media.builder().mimeType(it.mimeType).data(it.data).build() }
        val startedAt = System.nanoTime()

        // responseEntity() gives us both the typed Receipt and the raw ChatResponse (model, token usage).
        val result = chatClient.prompt()
            .user { spec -> spec.text(userText(images.size, feedback)).media(*media.toTypedArray()) }
            .call()
            .responseEntity(Receipt::class.java)

        val latencyMs = (System.nanoTime() - startedAt) / 1_000_000

        val receipt = result.entity()
            ?: throw ExtractionFailedException("The model did not return a receipt")
        val metadata = result.response()?.metadata

        return ExtractionResult(
            receipt = receipt,
            model = metadata?.model,
            promptVersion = prompt.version,
            latencyMs = latencyMs,
            inputTokens = metadata?.usage?.promptTokens,
            outputTokens = metadata?.usage?.completionTokens,
        )
    }

    /**
     * No user params are passed, so Spring AI sends this text as is: the curly braces of the JSON
     * are not read as template variables.
     */
    private fun userText(photoCount: Int, feedback: Feedback?): String {
        val request = prompt.userText(photoCount)
        if (feedback == null) return request
        val correction = prompt.correctionText(
            previousJson = jsonMapper.writeValueAsString(feedback.previous),
            issues = feedback.issues.map { "- ${it.field}: ${it.message}" },
        )
        return "$request\n\n$correction"
    }
}

data class ReceiptImage(val data: Resource, val mimeType: MimeType)
