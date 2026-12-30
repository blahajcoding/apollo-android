package dev.blahaj.apollo.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import dev.blahaj.apollo.ui.profile.ImageProcessing
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The one way to turn a picked or stored photo into a bitmap: sampled (a 50 MP photo never fills the heap), upright (EXIF applied)
 * and no larger than the requested edge. Returns null when the photo cannot be read; callers must show that, never post without it.
 */
object Photos {
    const val SCREEN_EDGE = 2160
    const val UPLOAD_EDGE = 1600

    suspend fun decode(context: Context, uri: Uri, maxEdge: Int = SCREEN_EDGE): Bitmap? =
        load(maxEdge) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }

    suspend fun decode(file: File, maxEdge: Int = SCREEN_EDGE): Bitmap? = load(maxEdge) { file.readBytes() }

    suspend fun decode(bytes: ByteArray, maxEdge: Int = SCREEN_EDGE): Bitmap? = load(maxEdge) { bytes }

    /** A plain JPEG ready to upload: resized, upright and without EXIF (no location, time or camera model). */
    suspend fun jpeg(context: Context, uri: Uri, maxEdge: Int = UPLOAD_EDGE, quality: Int = 85): ByteArray? {
        val bitmap = decode(context, uri, maxEdge) ?: return null
        return withContext(Dispatchers.Default) {
            try {
                ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
            } finally {
                bitmap.recycle()
            }
        }
    }

    private suspend fun load(maxEdge: Int, read: () -> ByteArray?): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val decoded = read()?.let { ImageProcessing.decodeSampled(it, maxEdge) } ?: return@withContext null
            val (width, height) = ImageProcessing.fitLongEdge(decoded.width, decoded.height, maxEdge)
            if (width == decoded.width && height == decoded.height) return@withContext decoded
            Bitmap.createScaledBitmap(decoded, width, height, true).also { if (it !== decoded) decoded.recycle() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }
}
