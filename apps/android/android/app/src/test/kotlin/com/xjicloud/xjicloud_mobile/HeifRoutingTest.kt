package com.xjicloud.xjicloud_mobile

import org.junit.Assert.*
import org.junit.Test

class HeifRoutingTest {
    // Static HEIF names and their MIME values reach the JPEG conversion path.
    @Test fun staticHeifSourcesAreAcceptedAndTranscoded() {
        for ((name, mime) in listOf("a.heic" to "image/heic", "a.heif" to "image/heif", "a.hif" to "image/heif")) {
            val type = ImageMetadata.contentType(name, mime)
            assertTrue("$name must be transcoded", ImageMetadata.requiresTranscode(type))
        }
    }

    // Sequence MIME types must never be treated as a still photograph.
    @Test fun sequenceMimeIsRejected() {
        for (mime in listOf("image/heic-sequence", "image/heif-sequence")) {
            try { ImageMetadata.contentType("a.heic", mime); fail("Accepted $mime") }
            catch (_: IllegalArgumentException) { }
        }
    }
}
