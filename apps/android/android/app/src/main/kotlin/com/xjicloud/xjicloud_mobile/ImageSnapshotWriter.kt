package com.xjicloud.xjicloud_mobile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/** Writes JPEG copies or metadata-preserving JPEG conversions to a bounded snapshot. */
internal object ImageSnapshotWriter {
    internal val gpsTags = listOf(
        ExifInterface.TAG_GPS_VERSION_ID, ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_TIMESTAMP,
        ExifInterface.TAG_GPS_SATELLITES, ExifInterface.TAG_GPS_STATUS,
        ExifInterface.TAG_GPS_MEASURE_MODE, ExifInterface.TAG_GPS_DOP,
        ExifInterface.TAG_GPS_SPEED_REF, ExifInterface.TAG_GPS_SPEED,
        ExifInterface.TAG_GPS_TRACK_REF, ExifInterface.TAG_GPS_TRACK,
        ExifInterface.TAG_GPS_IMG_DIRECTION_REF, ExifInterface.TAG_GPS_IMG_DIRECTION,
        ExifInterface.TAG_GPS_MAP_DATUM, ExifInterface.TAG_GPS_DEST_LATITUDE_REF,
        ExifInterface.TAG_GPS_DEST_LATITUDE, ExifInterface.TAG_GPS_DEST_LONGITUDE_REF,
        ExifInterface.TAG_GPS_DEST_LONGITUDE, ExifInterface.TAG_GPS_PROCESSING_METHOD,
        ExifInterface.TAG_GPS_AREA_INFORMATION, ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_GPS_DIFFERENTIAL,
    )

    fun write(input: InputStream, sourceType: String, part: File, limit: Long, cancelled: () -> Boolean): SnapshotStreams.Snapshot =
        if (!ImageMetadata.requiresTranscode(sourceType)) copyJpeg(input, part, limit, cancelled)
        else convertToJpeg(input, sourceType, part, limit, cancelled)

    fun inspect(file: File, cancelled: () -> Boolean): SnapshotStreams.Snapshot {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        var size = 0L
        file.inputStream().use { input -> while (true) { if (cancelled()) throw InterruptedException(); val count = input.read(buffer); if (count < 0) break; size += count; digest.update(buffer, 0, count) } }
        return SnapshotStreams.Snapshot(size, digest.digest().joinToString("") { "%02x".format(it) })
    }

    private fun copyJpeg(input: InputStream, part: File, limit: Long, cancelled: () -> Boolean) = part.outputStream().use { output ->
        val result = SnapshotStreams.copy(input, output, limit, cancelled); output.fd.sync(); result
    }

    private fun convertToJpeg(input: InputStream, sourceType: String, part: File, limit: Long, cancelled: () -> Boolean): SnapshotStreams.Snapshot {
        val source = File.createTempFile("image-source-", ".tmp", part.parentFile)
        var bitmap: Bitmap? = null
        try {
            source.outputStream().use { output -> SnapshotStreams.copy(input, output, limit, cancelled); output.fd.sync() }
            if (sourceType == "image/heif") {
                val header = source.inputStream().use { it.readNBytes(4096).toString(Charsets.ISO_8859_1) }
                require(!header.contains("msf1")) { "HEIF sequences are unsupported" }
            }
            val exif = ExifInterface(source.absolutePath)
            val gps = gpsTags.associateWith { exif.getAttribute(it) }.filterValues { it != null }
            require(gps.isEmpty() || exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE) != null && exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE) != null) { "GPS metadata cannot be read" }
            val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888; inScaled = false }
            bitmap = try { BitmapFactory.decodeFile(source.absolutePath, options) } catch (_: OutOfMemoryError) { throw IllegalArgumentException("Image is too large") }
                ?: throw IllegalArgumentException("Image cannot be decoded")
            require((options.outMimeType == sourceType || sourceType == "image/heif" && options.outMimeType == "image/heic") && bitmap.width > 0 && bitmap.height > 0)
            val normalized = orient(bitmap, exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL))
            try {
                val opaque = if (sourceType == "image/heif") flatten(normalized)
                    else { requireOpaque(normalized, cancelled); normalized }
                try { part.outputStream().use { output -> require(opaque.compress(Bitmap.CompressFormat.JPEG, 100, output)); output.fd.sync() } }
                finally { if (opaque !== normalized) opaque.recycle() }
            } finally { if (normalized !== bitmap) normalized.recycle() }
            require(part.length() in 1..limit)
            val outputExif = ExifInterface(part.absolutePath)
            gps.forEach { (tag, value) -> outputExif.setAttribute(tag, value) }
            outputExif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
            outputExif.saveAttributes()
            gps.forEach { (tag, value) ->
                require(outputExif.getAttribute(tag) == value) { "GPS metadata cannot be written" }
            }
            require(outputExif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0) == ExifInterface.ORIENTATION_NORMAL)
            return inspect(part, cancelled)
        } catch (_: OutOfMemoryError) { throw IllegalArgumentException("Image is too large") }
        finally { bitmap?.recycle(); source.delete() }
    }

    private fun orient(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix().apply { when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(-90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
        } }
        return if (matrix.isIdentity) bitmap else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    // Rejects PNG/WebP images with any non-opaque pixel.
    private fun requireOpaque(bitmap: Bitmap, cancelled: () -> Boolean) {
        if (!bitmap.hasAlpha()) return
        val row = IntArray(bitmap.width)
        for (y in 0 until bitmap.height) {
            if (cancelled()) throw InterruptedException()
            bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
            for (pixel in row) require(pixel ushr 24 == 0xff)
        }
    }

    // Flattens HEIF transparency onto an opaque white background.
    private fun flatten(bitmap: Bitmap): Bitmap {
        if (!bitmap.hasAlpha()) return bitmap
        val result = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(result).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(bitmap, 0f, 0f, null) }
        return result
    }
}
