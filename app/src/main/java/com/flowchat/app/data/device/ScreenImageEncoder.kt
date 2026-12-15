package com.flowchat.app.data.device

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import com.flowchat.app.domain.device.DeviceScreenImage
import com.flowchat.app.domain.device.ScreenImageRegion
import com.flowchat.app.domain.device.ScreenPixelBuffer
import com.flowchat.app.domain.model.ChatImage
import java.io.OutputStream
import java.util.Base64

internal object ScreenImageEncoder {
    const val MaxEdge = 3840
    const val MaxBytes = 4 * 1024 * 1024

    fun encode(source: Bitmap, screenId: String, capturedAt: Long, region: ScreenImageRegion? = null): DeviceScreenImage {
        require(source.width > 0 && source.height > 0)
        val crop = region?.pixels(source.width, source.height)?.let { Rect(it.left, it.top, it.right, it.bottom) }
            ?: Rect(0, 0, source.width, source.height)
        var scale = minOf(1f, MaxEdge.toFloat() / maxOf(crop.width(), crop.height()))
        repeat(4) {
            val width = (crop.width() * scale).toInt().coerceAtLeast(1)
            val height = (crop.height() * scale).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                Canvas(bitmap).apply {
                    drawColor(Color.WHITE)
                    drawBitmap(source, crop, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
                }
                // Keep text and fine strokes lossless whenever the payload budget permits.
                for ((format, quality) in listOf(Bitmap.CompressFormat.PNG to 100, Bitmap.CompressFormat.JPEG to 95, Bitmap.CompressFormat.JPEG to 85)) {
                    val encoded = ScreenshotOutputStream().use { output ->
                        output.result(bitmap.compress(format, quality, output))
                    } ?: continue
                    return DeviceScreenImage(
                        ChatImage(if (format == Bitmap.CompressFormat.PNG) "image/png" else "image/jpeg", Base64.getEncoder().encodeToString(encoded)),
                        screenId, width, height, capturedAt, source.width, source.height, region,
                        visualKey = ScreenImageMatcher.fingerprint(bitmap),
                        comparisonPixels = if (format == Bitmap.CompressFormat.PNG && maxOf(width, height) <= 800) {
                            val pixels = IntArray(width * height)
                            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
                            ScreenPixelBuffer(width, height, pixels)
                        } else null)
                }
            } finally { bitmap.recycle() }
            scale *= .75f
        }
        throw ScreenCaptureFailure("screen_image_too_large")
    }
}

// Android codecs can swallow stream exceptions. On overflow discard the entire attempt
// and accept subsequent writes without allocating, so the next codec can try normally.
internal class ScreenshotOutputStream : OutputStream() {
    private var buffer: ByteArray? = ByteArray(16 * 1024)
    private var size = 0

    override fun write(value: Int) {
        val target = reserve(1) ?: return
        target[size++] = value.toByte()
    }

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        if (offset < 0 || length < 0 || offset > bytes.size - length) throw IndexOutOfBoundsException()
        val target = reserve(length) ?: return
        bytes.copyInto(target, size, offset, offset + length)
        size += length
    }

    private fun reserve(length: Int): ByteArray? {
        val current = buffer ?: return null
        if (length > ScreenImageEncoder.MaxBytes - size) {
            buffer = null
            return null
        }
        if (size + length <= current.size) return current
        val capacity = maxOf(current.size * 2, size + length).coerceAtMost(ScreenImageEncoder.MaxBytes)
        return current.copyOf(capacity).also { buffer = it }
    }

    fun result(compressed: Boolean): ByteArray? {
        check(compressed) { "Screenshot encoding failed." }
        return buffer?.copyOf(size)
    }
}

internal class ScreenCaptureFailure(val code: String) : Exception(code)
