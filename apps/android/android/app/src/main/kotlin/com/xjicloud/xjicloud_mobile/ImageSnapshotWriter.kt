package com.xjicloud.xjicloud_mobile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/** Writes JPEG copies or PNG/WebP conversions to a bounded private snapshot. */
internal object ImageSnapshotWriter {
    fun write(
        input: InputStream,
        sourceType: String,
        part: File,
        limit: Long,
        cancelled: () -> Boolean,
    ): SnapshotStreams.Snapshot = when {
        sourceType == "image/jpeg" -> copyJpeg(input, part, limit, cancelled)
        sourceType == "image/png" || sourceType == "image/webp" -> convertToJpeg(input, sourceType, part, limit, cancelled)
        else -> throw IllegalArgumentException("Unsupported image type")
    }

    fun inspect(file: File, cancelled: () -> Boolean): SnapshotStreams.Snapshot {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        var size = 0L
        file.inputStream().use { input ->
            while (true) {
                if (cancelled()) throw InterruptedException()
                val count = input.read(buffer)
                if (count < 0) break
                size += count
                digest.update(buffer, 0, count)
            }
        }
        return SnapshotStreams.Snapshot(size, digest.digest().joinToString("") { "%02x".format(it) })
    }

    private fun copyJpeg(input: InputStream, part: File, limit: Long, cancelled: () -> Boolean): SnapshotStreams.Snapshot =
        part.outputStream().use { output ->
            val snapshot = SnapshotStreams.copy(input, output, limit, cancelled)
            output.fd.sync()
            snapshot
        }

    private fun convertToJpeg(input: InputStream, sourceType: String, part: File, limit: Long, cancelled: () -> Boolean): SnapshotStreams.Snapshot {
        if (cancelled()) throw InterruptedException()
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val bitmap = try {
            BitmapFactory.decodeStream(input, null, options)
        } catch (_: OutOfMemoryError) {
            throw IllegalArgumentException("Image is too large")
        } ?: throw IllegalArgumentException("Image cannot be decoded")
        try {
            require(options.outMimeType == sourceType && bitmap.width > 0 && bitmap.height > 0)
            requireOpaque(bitmap, cancelled)
            if (cancelled()) throw InterruptedException()
            part.outputStream().use { output ->
                require(bitmap.compress(Bitmap.CompressFormat.JPEG, 100, output))
                output.fd.sync()
            }
            if (cancelled()) throw InterruptedException()
            require(part.length() in 1..limit)
            part.inputStream().use { encoded ->
                require(encoded.read() == 0xff && encoded.read() == 0xd8)
            }
            return inspect(part, cancelled)
        } catch (_: OutOfMemoryError) {
            throw IllegalArgumentException("Image is too large")
        } finally {
            bitmap.recycle()
        }
    }

    private fun requireOpaque(bitmap: Bitmap, cancelled: () -> Boolean) {
        if (!bitmap.hasAlpha()) return
        val row = IntArray(bitmap.width)
        for (y in 0 until bitmap.height) {
            if (cancelled()) throw InterruptedException()
            bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
            for (pixel in row) require(pixel ushr 24 == 0xff)
        }
    }
}
