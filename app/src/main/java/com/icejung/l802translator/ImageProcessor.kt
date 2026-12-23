package com.icejung.l802translator

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayOutputStream

/** A photo decoded from the phone, already rotated upright, scaled down and JPEG-compressed. */
class PreparedImage(
    val bitmap: Bitmap,
    val jpegBytes: ByteArray,
)

/**
 * Loads a camera/gallery photo from a content Uri for Gemini image input.
 *  - Keeps the long edge at most [MAX_LONG_EDGE] px (plenty for reading text, small upload).
 *  - Applies EXIF orientation so sideways camera captures come out upright.
 *  - Compresses to JPEG so the request stays well inside the inline_data size limit.
 */
object ImageProcessor {

    private const val MAX_LONG_EDGE = 1280
    private const val JPEG_QUALITY = 82

    fun load(context: Context, uri: Uri): PreparedImage {
        val resolver = context.contentResolver

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = resolver.openInputStream(uri)
            ?: throw IllegalStateException("사진 파일을 열 수 없습니다.")
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalStateException("지원하지 않는 사진 형식입니다.")
        }

        val orientation = try {
            resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, MAX_LONG_EDGE)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: throw IllegalStateException("사진을 디코딩할 수 없습니다.")

        val upright = applyOrientation(decoded, orientation)
        val scaled = scaleDown(upright, MAX_LONG_EDGE)

        val out = ByteArrayOutputStream()
        if (!scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) {
            throw IllegalStateException("사진을 JPEG로 압축하지 못했습니다.")
        }
        return PreparedImage(scaled, out.toByteArray())
    }

    private fun sampleSizeFor(width: Int, height: Int, maxEdge: Int): Int {
        var sample = 1
        val longEdge = maxOf(width, height)
        // Decode at most ~2x the target edge, then scale the rest down with filtering.
        while (longEdge / (sample * 2) >= maxEdge) {
            sample *= 2
        }
        return sample
    }

    private fun applyOrientation(source: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return source
        }
        return try {
            val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
            if (rotated !== source) source.recycle()
            rotated
        } catch (_: OutOfMemoryError) {
            source
        }
    }

    private fun scaleDown(source: Bitmap, maxEdge: Int): Bitmap {
        val longEdge = maxOf(source.width, source.height)
        if (longEdge <= maxEdge) return source
        val ratio = maxEdge.toFloat() / longEdge.toFloat()
        val targetWidth = (source.width * ratio).toInt().coerceAtLeast(1)
        val targetHeight = (source.height * ratio).toInt().coerceAtLeast(1)
        return try {
            val scaled = Bitmap.createScaledBitmap(source, targetWidth, targetHeight, true)
            if (scaled !== source) source.recycle()
            scaled
        } catch (_: OutOfMemoryError) {
            source
        }
    }
}
