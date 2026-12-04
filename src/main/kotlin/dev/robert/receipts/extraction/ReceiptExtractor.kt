package dev.robert.receipts.extraction

import dev.robert.receipts.domain.Receipt
import dev.robert.receipts.tools.ModelCallCounter
import dev.robert.receipts.tools.ReceiptTools
import dev.robert.receipts.validation.field
import org.springframework.ai.chat.client.ChatClient
import org.springframework.ai.content.Media
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.io.Resource
import org.springframework.stereotype.Service
import org.springframework.util.MimeType
import tools.jackson.databind.json.JsonMapper

@Service
class ReceiptExtractor(
    chatClientBuilder: ChatClient.Builder,
    prompts: PromptLibrary,
    private val jsonMapper: JsonMapper,
    @Value("\${receipts.tools-prompt-version}") toolsPromptVersion: String,
) {

    private val prompt: Prompt = prompts.active

    /** Read at startup like the active prompt, so a missing version fails before the first request. */
    private val toolsPrompt: Prompt = prompts.load(toolsPromptVersion)

    private val chatClient: ChatClient = chatClientBuilder.build()

    /**
     * One receipt, possibly split across several photos (in top-to-bottom order).
     * With [feedback], the photos go again together with the previous answer and its issues (CorrectionLoop).
     */
    fun extract(images: List<ReceiptImage>, feedback: Feedback? = null): ExtractionResult =
        call(images, prompt, userText(images.size, feedback), tools = null)

    /**
     * Mode "tools": one request in which the model may call [tools] (Spring AI runs the tool loop),
     * with the tools prompt. The caller reads `tools.calls` afterwards.
     */
    fun extractWithTools(images: List<ReceiptImage>, tools: ReceiptTools): ExtractionResult =
        call(images, toolsPrompt, toolsPrompt.userText(images.size), tools)

    private fun call(images: List<ReceiptImage>, prompt: Prompt, userText: String, tools: ReceiptTools?): ExtractionResult {
        require(images.isNotEmpty()) { "At least one image is required" }
        val media = images.map { Media.builder().mimeType(it.mimeType).data(it.data).build() }
        val counter = ModelCallCounter()
        val startedAt = System.nanoTime()

        // responseEntity() gives us both the typed Receipt and the raw ChatResponse (model, token usage;
        // with tools, the usage is already added up over all the rounds of the tool loop).
        val result = chatClient.prompt()
            .system(prompt.system)
            .user { spec -> spec.text(userText).media(*media.toTypedArray()) }
            .advisors(counter)
            .apply { if (tools != null) tools(tools) }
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
            llmCalls = counter.calls,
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
