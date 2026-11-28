package dev.robert.receipts.api

import dev.robert.receipts.extraction.ExtractionResult
import dev.robert.receipts.extraction.ReceiptExtractor
import org.springframework.core.io.ByteArrayResource
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.util.MimeType
import org.springframework.util.MimeTypeUtils
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import org.springframework.web.server.ResponseStatusException

@RestController
@RequestMapping("/api/receipts")
class ReceiptController(private val extractor: ReceiptExtractor) {

    @PostMapping(consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    fun extract(@RequestParam("image") image: MultipartFile): ExtractionResult {
        if (image.isEmpty) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "The image is empty")
        }
        val mimeType = resolveMimeType(image)
            ?: throw ResponseStatusException(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "Unsupported image '${image.originalFilename}'. Use JPEG, PNG, GIF or WebP.",
            )
        return extractor.extract(ByteArrayResource(image.bytes), mimeType)
    }

    /** Trusts the declared content type first; falls back to the file extension (curl often sends octet-stream). */
    private fun resolveMimeType(image: MultipartFile): MimeType? {
        val byContentType = image.contentType?.lowercase()?.let { SUPPORTED_TYPES[it] }
        if (byContentType != null) return byContentType

        return when (image.originalFilename?.substringAfterLast('.', "")?.lowercase()) {
            "jpg", "jpeg" -> MimeTypeUtils.IMAGE_JPEG
            "png" -> MimeTypeUtils.IMAGE_PNG
            "gif" -> MimeTypeUtils.IMAGE_GIF
            "webp" -> IMAGE_WEBP
            else -> null
        }
    }

    private companion object {
        val IMAGE_WEBP = MimeType("image", "webp")

        val SUPPORTED_TYPES: Map<String, MimeType> = mapOf(
            MimeTypeUtils.IMAGE_JPEG_VALUE to MimeTypeUtils.IMAGE_JPEG,
            MimeTypeUtils.IMAGE_PNG_VALUE to MimeTypeUtils.IMAGE_PNG,
            MimeTypeUtils.IMAGE_GIF_VALUE to MimeTypeUtils.IMAGE_GIF,
            "image/webp" to IMAGE_WEBP,
        )
    }
}
