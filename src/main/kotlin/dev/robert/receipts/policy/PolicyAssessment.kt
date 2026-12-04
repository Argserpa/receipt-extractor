package dev.robert.receipts.policy

enum class ExpenseCategory { MEALS, FUEL, PARKING_TOLLS, TRANSPORT, ACCOMMODATION, OFFICE_SUPPLIES, HEALTH, OTHER }

enum class PolicyVerdict { APPROVED, NEEDS_REVIEW, REJECTED }

/** Whether the expense passes the policy, citing the rules it is based on. */
data class PolicyAssessment(
    val category: ExpenseCategory,
    val verdict: PolicyVerdict,
    val citedRuleIds: List<String>,
    /** One or two sentences, in English. */
    val reason: String,
    /** The rules the verdict call saw, in retrieval order: what a citation must come from. */
    val retrievedRuleIds: List<String> = emptyList(),
    /** Tokens of the category and verdict calls, added up: part of the cost per receipt. */
    val inputTokens: Int? = null,
    val outputTokens: Int? = null,
) {
    /** Cited ids that were not retrieved (groundedness check). */
    val ungroundedRuleIds: List<String> get() = citedRuleIds.filterNot { it in retrievedRuleIds }.distinct()
}
