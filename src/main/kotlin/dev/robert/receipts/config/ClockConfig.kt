package dev.robert.receipts.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock
import java.time.ZoneId

@Configuration
class ClockConfig {
    /** "Today" for the validator is today in Madrid. Tests replace it with a fixed clock. */
    @Bean
    fun clock(): Clock = Clock.system(ZoneId.of("Europe/Madrid"))
}
