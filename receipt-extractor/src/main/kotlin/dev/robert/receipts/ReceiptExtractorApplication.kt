package dev.robert.receipts

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication
class ReceiptExtractorApplication

fun main(args: Array<String>) {
	runApplication<ReceiptExtractorApplication>(*args)
}
