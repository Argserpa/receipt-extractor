package dev.robert.receipts

import org.springframework.boot.fromApplication
import org.springframework.boot.with

/** Runs the app with a throwaway Postgres from Testcontainers instead of compose.yaml. */
fun main(args: Array<String>) {
    fromApplication<ReceiptExtractorApplication>().with(TestcontainersConfiguration::class).run(*args)
}
