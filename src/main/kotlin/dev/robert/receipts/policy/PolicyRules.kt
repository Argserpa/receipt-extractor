package dev.robert.receipts.policy

import org.springframework.core.io.ResourceLoader
import org.springframework.stereotype.Component

/** The parsed policy, by id: the verdict prompt quotes each retrieved rule in full. */
@Component
class PolicyRules(resourceLoader: ResourceLoader) {

    private val byId: Map<String, PolicyRule> = PolicyIngestor
        .parse(resourceLoader.getResource(PolicyIngestor.POLICY).getContentAsString(Charsets.UTF_8))
        .associateBy { it.ruleId }

    /** "[R03] Client meals: Meals with clients ..." */
    fun describe(ruleId: String): String {
        val rule = byId[ruleId] ?: error("Unknown policy rule $ruleId")
        return "[${rule.ruleId}] ${rule.title}: ${rule.text}"
    }
}
