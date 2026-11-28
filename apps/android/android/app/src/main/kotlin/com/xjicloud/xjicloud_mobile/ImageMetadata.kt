package com.xjicloud.xjicloud_mobile

internal object ImageMetadata {
    fun contentType(name: String, supplied: String): String {
        require(name.length in 1..255 && !name.contains(Regex("[/\\\\\\x00-\\x1f]")))
        val ext = name.substringAfterLast('.', "").lowercase()
        val expected = when (ext) { "jpg", "jpeg" -> "image/jpeg"; "png" -> "image/png"; "webp" -> "image/webp"; "heic", "heif", "hif" -> "image/heif"; else -> throw IllegalArgumentException() }
        val mime = supplied.lowercase().substringBefore(';').trim()
        require(!mime.endsWith("-sequence"))
        require(mime.isEmpty() || mime == expected || (expected == "image/jpeg" && mime == "image/jpg") ||
            (expected == "image/heif" && mime in setOf("image/heif", "image/heic", "image/heic-sequence")))
        return expected
    }

    fun requiresTranscode(contentType: String): Boolean = when (contentType) {
        "image/jpeg" -> false
        "image/png", "image/webp", "image/heif" -> true
        else -> throw IllegalArgumentException()
    }
}
