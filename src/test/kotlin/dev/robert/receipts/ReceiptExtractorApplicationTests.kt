package dev.robert.receipts

import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import

// No Ollama in the tests: the policy is not indexed at startup.
@SpringBootTest(properties = ["spring.ai.openai.api-key=test-key", "receipts.policy.reindex-on-startup=false"])
@Import(TestcontainersConfiguration::class) // the context now needs a database
class ReceiptExtractorApplicationTests {

	@Test
	fun contextLoads() {
	}

}
