package dev.robert.receipts.extraction

import org.springframework.beans.factory.annotation.Value
import org.springframework.core.io.ResourceLoader
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap

/**
 * One prompt version, read from classpath:prompts/<version>/.
 * Avoid curly braces in prompt text: Spring AI treats them as template variables.
 */
data class Prompt(
    val version: String,
    val system: String,
    val user: String,
    /** User message when one receipt arrives as several photos; [PHOTO_COUNT] is replaced by the count. */
    val userForPhotos: String,
    /** Retry message (CorrectionLoop); [PREVIOUS_JSON] and [ISSUES] are replaced. Null if this version has none. */
    val correction: String? = null,
    /** Policy step 1 (PolicyAssessor): classify the extracted receipt; [RECEIPT_JSON] is replaced. */
    val category: String? = null,
    /** Policy step 3: verdict from the receipt and the retrieved rules; [RECEIPT_JSON], [CATEGORY], [RULES]. */
    val verdict: String? = null,
) {
    fun userText(photoCount: Int): String =
        if (photoCount == 1) user else userForPhotos.replace(PHOTO_COUNT, photoCount.toString())

    /** The retry message: the model's previous JSON, one issue per line, and the instruction to fix only those. */
    fun correctionText(previousJson: String, issues: List<String>): String {
        val template = checkNotNull(correction) { "Prompt $version has no correction.md, so it cannot retry" }
        return template
            .replace(PREVIOUS_JSON, previousJson)
            .replace(ISSUES, issues.joinToString("\n"))
    }

    fun categoryText(receiptJson: String): String =
        required(category, "category.md").replace(RECEIPT_JSON, receiptJson)

    fun verdictText(receiptJson: String, category: String, rules: List<String>): String =
        required(verdict, "verdict.md")
            .replace(RECEIPT_JSON, receiptJson)
            .replace(CATEGORY, category)
            .replace(RULES, rules.joinToString("\n\n"))

    private fun required(text: String?, file: String): String =
        checkNotNull(text) { "Prompt $version has no $file" }

    companion object {
        const val RECEIPT_JSON = "<receipt-json>"
        const val CATEGORY = "<category>"
        const val RULES = "<rules>"
        const val PHOTO_COUNT = "<count>"
        const val PREVIOUS_JSON = "<previous-json>"
        const val ISSUES = "<issues>"
    }
}

/**
 * Versioned prompts stored as files, so every evaluation run can say which prompt produced it.
 * The active version comes from receipts.prompt-version and is read once, at startup:
 * an unknown version stops the service from starting instead of failing on the first request.
 */
@Component
class PromptLibrary(
    private val resourceLoader: ResourceLoader,
    @Value("\${receipts.prompt-version}") activeVersion: String,
) {
    private val cache = ConcurrentHashMap<String, Prompt>()

    val active: Prompt = load(activeVersion)

    fun load(version: String): Prompt = cache.computeIfAbsent(version) { read(it) }

    private fun read(version: String): Prompt {
        require(VERSION_PATTERN.matches(version)) { "Invalid prompt version '$version': expected something like v3" }
        return Prompt(
            version = version,
            system = file(version, "system.md"),
            user = file(version, "user.md"),
            userForPhotos = file(version, "user-photos.md"),
            correction = optionalFile(version, "correction.md"),
            category = optionalFile(version, "category.md"),
            verdict = optionalFile(version, "verdict.md"),
        )
    }

    private fun file(version: String, name: String): String {
        val location = "classpath:prompts/$version/$name"
        val resource = resourceLoader.getResource(location)
        check(resource.exists()) {
            "Prompt version '$version' not found: missing $location (set RECEIPTS_PROMPT to an existing version)"
        }
        val text = resource.getContentAsString(Charsets.UTF_8).trim()
        check(text.isNotEmpty()) { "Prompt file $location is empty" }
        return text
    }

    private fun optionalFile(version: String, name: String): String? =
        if (resourceLoader.getResource("classpath:prompts/$version/$name").exists()) file(version, name) else null

    private companion object {
        val VERSION_PATTERN = Regex("v[0-9]+[a-z0-9-]*")
    }
}
