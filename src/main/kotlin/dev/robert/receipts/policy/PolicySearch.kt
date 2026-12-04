package dev.robert.receipts.policy

import org.springframework.ai.vectorstore.SearchRequest
import org.springframework.ai.vectorstore.VectorStore
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service

data class PolicyHit(val ruleId: String, val title: String, val category: String, val score: Double?)

@Service
class PolicySearch(
    private val vectorStore: VectorStore,
    @Value("\${receipts.policy.query-prefix}") private val queryPrefix: String,
) {

    /** The [k] rules closest to [query]; [filter] is a Spring AI filter expression on the metadata, e.g. category. */
    fun search(query: String, k: Int = 3, filter: String? = null): List<PolicyHit> {
        val request = SearchRequest.builder()
            .query("$queryPrefix$query")
            .topK(k)
            .apply { if (filter != null) filterExpression(filter) }
            .build()
        return vectorStore.similaritySearch(request).map {
            PolicyHit(
                ruleId = it.metadata["ruleId"].toString(),
                title = it.metadata["title"].toString(),
                category = it.metadata["category"].toString(),
                score = it.score,
            )
        }
    }
}
