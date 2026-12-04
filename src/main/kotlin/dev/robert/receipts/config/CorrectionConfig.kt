package dev.robert.receipts.config

import dev.robert.receipts.extraction.CorrectionLoop
import dev.robert.receipts.validation.ReceiptValidator
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class CorrectionConfig {
    /** A bean here, not @Component on the class, so CorrectionLoop stays a plain class the tests build by hand. */
    @Bean
    fun correctionLoop(
        validator: ReceiptValidator,
        @Value("\${receipts.max-retries}") maxRetries: Int,
    ): CorrectionLoop = CorrectionLoop(validator, maxRetries)
}
