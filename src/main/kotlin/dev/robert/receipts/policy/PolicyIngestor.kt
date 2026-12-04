package dev.robert.receipts.policy

import org.slf4j.LoggerFactory
import org.springframework.ai.document.Document
import org.springframework.ai.vectorstore.VectorStore
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.core.io.ResourceLoader
import org.springframework.stereotype.Component
import java.util.UUID

/** One rule of the expense policy: the unit we retrieve and cite. */
data class PolicyRule(val ruleId: String, val title: String, val category: String, val text: String)

/**
 * Splits policy/expense-policy.md into one document per rule and stores them in pgvector.
 * Runs at startup (receipts.policy.reindex-on-startup) and on POST /api/policy/reindex.
 */
@Component
class PolicyIngestor(
    private val vectorStore: VectorStore,
    private val resourceLoader: ResourceLoader,
    @Value("\${receipts.policy.reindex-on-startup}") private val reindexOnStartup: Boolean,
    @Value("\${receipts.policy.document-prefix}") private val documentPrefix: String,
) : ApplicationRunner {

    override fun run(args: ApplicationArguments) {
        if (reindexOnStartup) reindex()
    }

    /** Idempotent: ids come from the rule id, and they are deleted before adding, so reindexing never duplicates. */
    fun reindex(): List<PolicyRule> {
        val rules = parse(resourceLoader.getResource(POLICY).getContentAsString(Charsets.UTF_8))
        val documents = rules.map { rule ->
            Document.builder()
                .id(idOf(rule.ruleId))
                // The prefix (nomic's "search_document: ") only shapes the embedding; we never show this text.
                .text("$documentPrefix${rule.title}\n\n${rule.text}")
                .metadata(mapOf("ruleId" to rule.ruleId, "title" to rule.title, "category" to rule.category))
                .build()
        }
        vectorStore.delete(documents.map { it.id })
        vectorStore.add(documents)
        log.info("Indexed {} policy rules from {}", rules.size, POLICY)
        return rules
    }

    companion object {
        const val POLICY = "classpath:policy/expense-policy.md"
        private val log = LoggerFactory.getLogger(PolicyIngestor::class.java)
        private val HEADING = Regex("""^## (R\d+) · (.+)$""")
        private val CATEGORY = Regex("""^Category:\s*([A-Z_]+)\s*$""")

        fun idOf(ruleId: String): String = UUID.nameUUIDFromBytes(ruleId.toByteArray()).toString()

        /**
         * One rule per "## " heading; the file header before the first rule is not a rule. Each rule needs
         * the "## Rxx · Title" heading and a "Category:" line, or parsing fails: a silently skipped rule
         * would just never be retrieved.
         */
        fun parse(markdown: String): List<PolicyRule> {
            val sections = markdown.lines()
                .fold(mutableListOf<MutableList<String>>()) { acc, line ->
                    if (line.startsWith("## ")) acc += mutableListOf(line) else acc.lastOrNull()?.add(line)
                    acc
                }
            return sections.map { section ->
                val heading = HEADING.matchEntire(section.first().trim())
                    ?: error("Policy heading must look like '## R01 · Title': '${section.first()}'")
                val (ruleId, title) = heading.destructured
                val body = section.drop(1)
                val category = body.firstNotNullOfOrNull { CATEGORY.matchEntire(it.trim()) }?.groupValues?.get(1)
                    ?: error("Policy rule $ruleId has no 'Category:' line")
                val text = body.filterNot { CATEGORY.matches(it.trim()) }.joinToString("\n").trim()
                PolicyRule(ruleId, title.trim(), category, text)
            }.also { rules ->
                val duplicated = rules.groupBy { it.ruleId }.filterValues { it.size > 1 }.keys
                check(duplicated.isEmpty()) { "Duplicated policy rule ids: $duplicated" }
            }
        }
    }
}
