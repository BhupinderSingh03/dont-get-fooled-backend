package com.dontgetfooled.image

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import org.springframework.stereotype.Repository
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

class InvalidImageException(message: String) : RuntimeException(message)

/** A cleaned-up image ready to store: always JPEG, at most [ImageProcessor.MAX_WIDTH] wide. */
class ProcessedImage(val bytes: ByteArray, val width: Int, val height: Int) {
    val contentType = "image/jpeg"
}

/**
 * Validates and normalises uploads. Re-encoding drops all metadata (EXIF, including GPS
 * location from phone photos) and anything that isn't pixel data.
 */
@Component
class ImageProcessor {

    fun process(upload: ByteArray): ProcessedImage {
        if (upload.isEmpty()) throw InvalidImageException("The image file is empty.")
        if (upload.size > MAX_UPLOAD_BYTES) throw InvalidImageException("Image is too large. Maximum size is 5 MB.")
        checkDimensionsBeforeDecoding(upload)
        val source = ImageIO.read(upload.inputStream())
            ?: throw InvalidImageException("Unsupported image. Please upload a JPG or PNG.")

        val scale = minOf(1.0, MAX_WIDTH.toDouble() / source.width)
        val width = (source.width * scale).toInt().coerceAtLeast(1)
        val height = (source.height * scale).toInt().coerceAtLeast(1)
        // Draw onto a white RGB canvas: removes transparency (JPEG has none) and resizes
        val target = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        target.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            color = java.awt.Color.WHITE
            fillRect(0, 0, width, height)
            drawImage(source, 0, 0, width, height, null)
            dispose()
        }
        return ProcessedImage(encodeJpeg(target), width, height)
    }

    /** Reads only the header so a tiny file claiming huge dimensions can't exhaust memory. */
    private fun checkDimensionsBeforeDecoding(upload: ByteArray) {
        ImageIO.createImageInputStream(upload.inputStream()).use { input ->
            val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull()
                ?: throw InvalidImageException("Unsupported image. Please upload a JPG or PNG.")
            try {
                reader.input = input
                val w = reader.getWidth(0)
                val h = reader.getHeight(0)
                if (w.toLong() * h > MAX_PIXELS) throw InvalidImageException("Image dimensions are too large.")
            } finally {
                reader.dispose()
            }
        }
    }

    private fun encodeJpeg(image: BufferedImage): ByteArray {
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        val out = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(out).use { ios ->
            writer.output = ios
            val params = writer.defaultWriteParam.apply {
                compressionMode = ImageWriteParam.MODE_EXPLICIT
                compressionQuality = 0.82f
            }
            writer.write(null, IIOImage(image, null, null), params)
            writer.dispose()
        }
        return out.toByteArray()
    }

    companion object {
        const val MAX_WIDTH = 1200
        const val MAX_UPLOAD_BYTES = 5 * 1024 * 1024
        const val MAX_PIXELS = 40_000_000L
    }
}

class StoredImage(val contentType: String, val bytes: ByteArray)

/** Image bytes live in their own table so loading posts never pulls image data. */
@Repository
class PostImageRepository(private val jdbc: JdbcTemplate) {

    fun save(postId: UUID, image: ProcessedImage) {
        jdbc.update(
            "INSERT INTO post_images (post_id, content_type, data, width, height, created_at) VALUES (?, ?, ?, ?, ?, ?)",
            postId, image.contentType, image.bytes, image.width, image.height, Timestamp.from(Instant.now()),
        )
    }

    fun find(postId: UUID): StoredImage? =
        jdbc.query(
            "SELECT content_type, data FROM post_images WHERE post_id = ?",
            { rs, _ -> StoredImage(rs.getString(1), rs.getBytes(2)) },
            postId,
        ).firstOrNull()
}
