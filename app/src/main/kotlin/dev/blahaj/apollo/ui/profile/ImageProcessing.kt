package dev.blahaj.apollo.ui.profile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Avatar/cover decoding and encoding: sampled decode so a 50 MP photo never fills the heap. */
object ImageProcessing {
    const val AVATAR_EDGE = 512
    const val COVER_EDGE = 1600

    /** Largest power-of-two sample size that keeps the long edge at or above [minLongEdge]. */
    fun sampleSizeFor(width: Int, height: Int, minLongEdge: Int): Int {
        require(minLongEdge > 0)
        var sample = 1
        val longEdge = max(width, height)
        while (longEdge / (sample * 2) >= minLongEdge) sample *= 2
        return sample
    }

    fun centerSquareEdge(width: Int, height: Int): Int = min(width, height)

    /** Destination size preserving aspect ratio; never upscales. */
    fun fitLongEdge(width: Int, height: Int, maxEdge: Int): Pair<Int, Int> {
        val longEdge = max(width, height)
        if (longEdge <= maxEdge) return width to height
        val scale = maxEdge.toFloat() / longEdge
        return max(1, (width * scale).roundToInt()) to max(1, (height * scale).roundToInt())
    }

    fun decodeSampled(bytes: ByteArray, targetLongEdge: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, targetLongEdge)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        return applyExifOrientation(bytes, decoded)
    }

    private fun applyExifOrientation(bytes: ByteArray, bitmap: Bitmap): Bitmap {
        val orientation = try {
            ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    private fun cropCenterSquare(source: Bitmap, size: Int): Bitmap {
        val edge = centerSquareEdge(source.width, source.height)
        val left = (source.width - edge) / 2
        val top = (source.height - edge) / 2
        val square = if (edge == source.width && edge == source.height) {
            source
        } else {
            Bitmap.createBitmap(source, left, top, edge, edge)
        }
        if (square.width == size && square.height == size) return square
        return Bitmap.createScaledBitmap(square, size, size, true)
    }

    private fun compress(bitmap: Bitmap, quality: Int): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return out.toByteArray()
    }

    /** 512x512 center-square JPEG with EXIF rotation applied. */
    fun avatarJpeg(bytes: ByteArray): ByteArray? {
        val decoded = decodeSampled(bytes, AVATAR_EDGE) ?: return null
        val cropped = cropCenterSquare(decoded, AVATAR_EDGE)
        val result = compress(cropped, 88)
        if (cropped !== decoded) cropped.recycle()
        decoded.recycle()
        return result
    }

    /** JPEG whose long edge is at most 1600 px, with EXIF rotation applied. */
    fun coverJpeg(bytes: ByteArray): ByteArray? {
        val decoded = decodeSampled(bytes, COVER_EDGE) ?: return null
        val (width, height) = fitLongEdge(decoded.width, decoded.height, COVER_EDGE)
        val scaled = if (width == decoded.width && height == decoded.height) decoded else Bitmap.createScaledBitmap(decoded, width, height, true)
        val result = compress(scaled, 85)
        if (scaled !== decoded) scaled.recycle()
        decoded.recycle()
        return result
    }

    fun decodeBitmap(bytes: ByteArray): Bitmap? =
        runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()

    private suspend fun readBytes(context: Context, uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
    }

    suspend fun processAvatar(context: Context, uri: Uri): ByteArray? {
        val bytes = readBytes(context, uri) ?: return null
        return withContext(Dispatchers.Default) { avatarJpeg(bytes) }
    }

    /** Base64 JPEG for CreateEventOptions.photo. */
    suspend fun processCoverBase64(context: Context, uri: Uri): String? {
        val bytes = readBytes(context, uri) ?: return null
        val jpeg = withContext(Dispatchers.Default) { coverJpeg(bytes) } ?: return null
        return Base64.getEncoder().encodeToString(jpeg)
    }
}
