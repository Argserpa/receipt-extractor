package dev.robert.receipts.api

import dev.robert.receipts.policy.PolicyHit
import dev.robert.receipts.policy.PolicyIngestor
import dev.robert.receipts.policy.PolicySearch
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

@RestController
@RequestMapping("/api/policy")
class PolicyController(private val ingestor: PolicyIngestor, private val search: PolicySearch) {

    @GetMapping("/search")
    fun search(@RequestParam q: String, @RequestParam(defaultValue = "3") k: Int): List<PolicyHit> {
        if (q.isBlank()) throw ResponseStatusException(HttpStatus.BAD_REQUEST, "q must not be blank")
        if (k !in 1..20) throw ResponseStatusException(HttpStatus.BAD_REQUEST, "k must be between 1 and 20")
        return search.search(q, k)
    }

    @PostMapping("/reindex")
    fun reindex(): Map<String, Any> {
        val rules = ingestor.reindex()
        return mapOf("indexed" to rules.size, "ruleIds" to rules.map { it.ruleId })
    }
}
