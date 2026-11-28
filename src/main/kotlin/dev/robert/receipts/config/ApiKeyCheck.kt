package dev.robert.receipts.config

import org.springframework.beans.factory.InitializingBean
import org.springframework.core.env.Environment
import org.springframework.stereotype.Component

/**
 * Hace fallar el arranque si falta la API key del proveedor activo.
 *
 * Sin esto, Spring Boot deja el placeholder sin resolver (o vacío) como valor de la key
 * y el error no aparece hasta la primera petición (401 Invalid API Key).
 */
@Component
class ApiKeyCheck(private val env: Environment) : InitializingBean {

    override fun afterPropertiesSet() {
        val (property, envVar) = when (val provider = env.getProperty("spring.ai.model.chat")) {
            "openai" -> "spring.ai.openai.api-key" to "LLAMA_API_KEY"
            "anthropic" -> "spring.ai.anthropic.api-key" to "ANTHROPIC_API_KEY"
            else -> error("Proveedor de chat no soportado: spring.ai.model.chat=$provider")
        }
        val key = env.getProperty(property)
        check(!key.isNullOrBlank() && !key.startsWith("\${")) {
            "Falta la API key del proveedor '${env.getProperty("spring.ai.model.chat")}': define la variable de entorno $envVar"
        }
    }
}
