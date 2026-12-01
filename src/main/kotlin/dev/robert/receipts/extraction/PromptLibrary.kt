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
) {
    fun userText(photoCount: Int): String =
        if (photoCount == 1) user else userForPhotos.replace(PHOTO_COUNT, photoCount.toString())

    companion object {
        const val PHOTO_COUNT = "<count>"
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

    private companion object {
        val VERSION_PATTERN = Regex("v[0-9]+[a-z0-9-]*")
    }
}
