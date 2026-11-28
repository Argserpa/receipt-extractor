package dev.robert.receipts.extraction

import dev.robert.receipts.domain.Receipt
import org.springframework.ai.chat.client.ChatClient
import org.springframework.core.io.Resource
import org.springframework.stereotype.Service
import org.springframework.util.MimeType

@Service
class ReceiptExtractor(chatClientBuilder: ChatClient.Builder) {

    private val chatClient: ChatClient = chatClientBuilder
        .defaultSystem(Prompts.SYSTEM)
        .build()

    fun extract(image: Resource, mimeType: MimeType): ExtractionResult {
        val startedAt = System.nanoTime()

        // responseEntity() gives us both the typed Receipt and the raw ChatResponse (model, token usage).
        val result = chatClient.prompt()
            .user { spec -> spec.text(Prompts.USER).media(mimeType, image) }
            .call()
            .responseEntity(Receipt::class.java)

        val latencyMs = (System.nanoTime() - startedAt) / 1_000_000

        val receipt = result.entity()
            ?: throw ExtractionFailedException("The model did not return a receipt")
        val metadata = result.response()?.metadata

        return ExtractionResult(
            receipt = receipt,
            model = metadata?.model,
            promptVersion = Prompts.VERSION,
            latencyMs = latencyMs,
            inputTokens = metadata?.usage?.promptTokens,
            outputTokens = metadata?.usage?.completionTokens,
        )
    }
}
