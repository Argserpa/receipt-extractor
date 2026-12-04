package dev.robert.receipts.policy

import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.annotation.JsonPropertyOrder
import dev.robert.receipts.domain.Receipt
import dev.robert.receipts.extraction.PromptLibrary
import org.springframework.ai.chat.client.ChatClient
import org.springframework.ai.chat.client.ResponseEntity
import org.springframework.ai.chat.model.ChatResponse
import org.springframework.ai.converter.BeanOutputConverter
import org.springframework.stereotype.Service
import tools.jackson.databind.json.JsonMapper

/**
 * After extraction: classify the expense, retrieve the rules for that category (plus the general ones)
 * and ask for a verdict that cites them. Three steps, two model calls, no image:
 *
 * 1. category: a cheap call with the receipt JSON;
 * 2. retrieval: top 5 rules filtered by category == <category> || category == GENERAL;
 * 3. verdict: the receipt and the retrieved rules, each with its id, citing only those ids.
 *
 * The caller checks groundedness with [PolicyAssessment.ungroundedRuleIds].
 */
@Service
class PolicyAssessor(
    chatClientBuilder: ChatClient.Builder,
    prompts: PromptLibrary,
    private val search: PolicySearch,
    private val rules: PolicyRules,
    private val jsonMapper: JsonMapper,
) {
    private val prompt = prompts.active
    private val chatClient = chatClientBuilder.build()

    // required = true puts the field in the JSON schema's "required" list: Kotlin's non-null alone does not,
    // and Haiku then sometimes left "verdict" out.
    internal data class CategoryAnswer(@field:JsonProperty(required = true) val category: ExpenseCategory)

    @JsonPropertyOrder("verdict", "citedRuleIds", "reason")
    internal data class VerdictAnswer(
        @field:JsonProperty(required = true) val verdict: PolicyVerdict,
        @field:JsonProperty(required = true) val citedRuleIds: List<String>,
        @field:JsonProperty(required = true) val reason: String,
    )

    fun assess(receipt: Receipt): PolicyAssessment {
        val receiptJson = jsonMapper.writeValueAsString(receipt)

        val categoryCall = ask(prompt.categoryText(receiptJson), CategoryAnswer::class.java)
        val category = categoryCall.entity()?.category ?: ExpenseCategory.OTHER

        val hits = search.search(query = summary(receipt, category), k = TOP_K, filter = filterFor(category))
        val retrieved = hits.map { it.ruleId }

        val verdictCall = ask(
            prompt.verdictText(receiptJson, category.name, retrieved.map(rules::describe)),
            VerdictAnswer::class.java,
        )
        val verdict = verdictCall.entity()
            ?: VerdictAnswer(PolicyVerdict.NEEDS_REVIEW, emptyList(), "The model gave no verdict.")

        val usages = listOf(categoryCall.response(), verdictCall.response()).mapNotNull { it?.metadata?.usage }
        return PolicyAssessment(
            category = category,
            verdict = verdict.verdict,
            citedRuleIds = verdict.citedRuleIds.map { it.trim().uppercase() },
            reason = verdict.reason,
            retrievedRuleIds = retrieved,
            inputTokens = usages.mapNotNull { it.promptTokens }.takeIf { it.isNotEmpty() }?.sum(),
            outputTokens = usages.mapNotNull { it.completionTokens }.takeIf { it.isNotEmpty() }?.sum(),
        )
    }

    /**
     * Like responseEntity(type), but a reply that does not convert fails with the reply in the message,
     * so the log shows what the model said instead of only a Jackson error.
     */
    private fun <T : Any> ask(text: String, type: Class<T>): ResponseEntity<ChatResponse, T> {
        val converter = BeanOutputConverter(type)
        // No user params: the JSON's curly braces go as they are, not as template variables.
        val response = chatClient.prompt().user("$text\n\n${converter.format}").call().chatResponse()
        val reply = response?.result?.output?.text.orEmpty()
        val entity = runCatching { converter.convert(reply) }.getOrElse {
            throw IllegalStateException("Could not read a ${type.simpleName} from the model's reply: ${reply.take(1000)}", it)
        }
        return ResponseEntity(response, entity)
    }

    companion object {
        const val TOP_K = 5

        /** Rules of the category, plus the general ones (deadline, full invoice, fines) that apply to everything. */
        fun filterFor(category: ExpenseCategory) = "category == '${category.name}' || category == 'GENERAL'"

        /** The search query: one line with what the receipt is. */
        fun summary(receipt: Receipt, category: ExpenseCategory): String =
            listOfNotNull(
                receipt.merchant.name,
                category.name.lowercase().replace('_', ' '),
                "${receipt.total.toPlainString()} ${receipt.currency}",
                receipt.issueDate?.toString(),
            ).joinToString(", ")
    }
}
