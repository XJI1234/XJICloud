package com.xjicloud.xjicloud_mobile

import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import android.app.Instrumentation
import android.os.Bundle
import java.io.File

class HeifSnapshotTest : Instrumentation() {
    // Executes each case independently and reports failures through instrumentation output.
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments); start() }

    override fun onStart() {
        val cases = listOf(
            "gps-heif" to { testGpsIsPreserved("gps-exif-identifier.heic", "image/heic") },
            // PNG/WebP GPS fixtures are Ticket 03; API 35 reads no GPS from the current files.
            "static" to ::testNoGpsStaticHeifProducesJpeg,
            "transparent" to ::testTransparentHeifProducesOpaqueJpeg,
            "invalid" to ::testSequenceAndTruncatedHeifFail,
        )
        val results = cases.map { (name, test) ->
            try {
                test()
                "$name: PASS"
            } catch (error: Throwable) {
                val trace = error.stackTraceToString().lineSequence().take(8).joinToString(" <- ")
                "$name: FAIL ${error.javaClass.simpleName}: ${error.message} | $trace"
            }
        }
        finish(if (results.any { it.contains(": FAIL") }) 0 else -1, Bundle().apply { putString("stream", results.joinToString("\n", prefix = "\n", postfix = "\n")) })
    }

    // Assertions keep the test APK independent of additional test libraries.
    private fun assertTrue(value: Boolean) { if (!value) throw AssertionError("expected true") }
    private fun assertTrue(message: String, value: Boolean) { if (!value) throw AssertionError(message) }
    private fun assertFalse(value: Boolean) = assertTrue(!value)
    private fun assertEquals(expected: Any?, actual: Any?) { if (expected != actual) throw AssertionError("expected $expected, got $actual") }
    private fun assertEquals(message: String, expected: Any?, actual: Any?) { if (expected != actual) throw AssertionError(message) }
    private fun assertEquals(expected: Float, actual: Float, delta: Float) { if (kotlin.math.abs(expected - actual) > delta) throw AssertionError("values differ") }
    private fun fail(message: String): Nothing = throw AssertionError(message)

    // Copies one public test fixture into the test process's private cache.
    private fun fixture(name: String): File {
        val file = File(targetContext.cacheDir, "fixture-$name")
        context.assets.open("heif/$name").use { input -> file.outputStream().use { input.copyTo(it) } }
        return file
    }

    // Converts one fixture through the same snapshot boundary used by selection.
    private fun convert(input: File, suppliedType: String): File {
        val output = File.createTempFile("heif-test-", ".jpg", targetContext.cacheDir)
        try {
            val type = ImageMetadata.contentType(input.name, suppliedType)
            input.inputStream().use { ImageSnapshotWriter.write(it, type, output, 20_000_000) { false } }
            return output
        } catch (error: Throwable) { output.delete(); throw error }
    }

    // Verifies that synthetic source GPS survives HEIF-to-JPEG conversion.
    private fun testGpsIsPreserved(name: String, type: String) {
        run {
            val source = fixture(name)
            val original = ExifInterface(source.absolutePath)
            val sourceLocation = FloatArray(2)
            assertTrue("fixture GPS missing: $name", original.getLatLong(sourceLocation))
            val output = convert(source, type)
            try {
                val actual = ExifInterface(output.absolutePath)
                val location = FloatArray(2)
                assertTrue("output GPS missing: $name", actual.getLatLong(location))
                assertEquals(sourceLocation[0], location[0], 0.00001f)
                assertEquals(sourceLocation[1], location[1], 0.00001f)
                for (tag in listOf(ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE_REF, ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP)) {
                    assertEquals("$name $tag", original.getAttribute(tag), actual.getAttribute(tag))
                }
                assertEquals(1, actual.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1))
            } finally { source.delete(); output.delete() }
        }
    }

    // Checks the static control's size, JPEG encoding and absence of invented GPS.
    fun testNoGpsStaticHeifProducesJpeg() {
        val source = fixture("no-gps.heic")
        val output = convert(source, "image/heic")
        try {
            assertEquals(0xff, output.inputStream().use { it.read() })
            val bitmap = BitmapFactory.decodeFile(output.absolutePath) ?: throw AssertionError("JPEG decode failed")
            assertEquals(451, bitmap.width)
            assertEquals(461, bitmap.height)
            assertFalse(ExifInterface(output.absolutePath).getLatLong(FloatArray(2)))
            bitmap.recycle()
        } finally { source.delete(); output.delete() }
    }

    // Ensures the known transparent HEIF is flattened to an opaque JPEG background.
    fun testTransparentHeifProducesOpaqueJpeg() {
        val source = fixture("alpha.heic")
        val output = convert(source, "image/heic")
        try {
            val bitmap = BitmapFactory.decodeFile(output.absolutePath) ?: throw AssertionError("JPEG decode failed")
            assertEquals(512, bitmap.width)
            assertEquals(512, bitmap.height)
            val pixel = bitmap.getPixel(0, 0)
            assertEquals(255, Color.alpha(pixel))
            assertTrue((Color.red(pixel) < 9 && Color.green(pixel) < 9 && Color.blue(pixel) < 9) || (Color.red(pixel) > 246 && Color.green(pixel) > 246 && Color.blue(pixel) > 246))
            bitmap.recycle()
        } finally { source.delete(); output.delete() }
    }

    // Rejects sequence containers and truncated images instead of publishing a JPEG.
    fun testSequenceAndTruncatedHeifFail() {
        val sequence = fixture("sequence.heif")
        val still = fixture("no-gps.heic")
        val truncated = File(targetContext.cacheDir, "truncated.heic")
        truncated.writeBytes(still.readBytes().copyOf(64))
        try {
            for (input in listOf(sequence, truncated)) {
                val part = File.createTempFile("invalid-", ".part", targetContext.cacheDir)
                try {
                    try {
                        input.inputStream().use { ImageSnapshotWriter.write(it, "image/heif", part, 20_000_000) { false } }
                        fail("Accepted invalid HEIF: ${input.name}")
                    } catch (_: IllegalArgumentException) { }
                } finally { part.delete() }
            }
        } finally { sequence.delete(); still.delete(); truncated.delete() }
    }
}
