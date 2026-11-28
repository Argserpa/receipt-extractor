package dev.robert.receipts.api

import dev.robert.receipts.extraction.ExtractionFailedException
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

@RestControllerAdvice
class ApiErrorHandler {

    /** The model answered but we could not turn the answer into a Receipt: an upstream problem, hence 502. */
    @ExceptionHandler(ExtractionFailedException::class)
    fun handleExtractionFailed(e: ExtractionFailedException): ProblemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, e.message)
}
