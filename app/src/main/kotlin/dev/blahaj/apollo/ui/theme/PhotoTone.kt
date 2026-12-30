package dev.blahaj.apollo.ui.theme

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.core.graphics.scale
import coil3.Image
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Over anything darker than this, white text reads better than black: both have the same contrast here. */
private const val EVEN_LUMINANCE = 0.179f

/** Whether white icons read better than black ones over a background this bright (0 to 1). */
fun whiteIconsOver(luminance: Float): Boolean = luminance < EVEN_LUMINANCE * 1.4f // a tie goes to white, as on iOS

fun whiteIconsOver(color: Color): Boolean = whiteIconsOver(color.luminance())

/** How bright a photo is from top to bottom, to choose readable icons for the part that is behind the status bar. */
class PhotoTone(private val rows: FloatArray) {
    /** Average brightness between two heights, given as fractions of the photo. */
    fun luminance(from: Float, to: Float): Float {
        if (rows.isEmpty()) return 0f
        val first = (from * rows.size).toInt().coerceIn(0, rows.lastIndex)
        val last = (to * rows.size).toInt().coerceIn(first, rows.lastIndex)
        return rows.slice(first..last).average().toFloat()
    }

    companion object {
        private const val WIDTH = 16
        private const val HEIGHT = 48

        /** Null when the photo can't be read back. */
        suspend fun of(image: Image): PhotoTone? = withContext(Dispatchers.Default) {
            runCatching {
                val source = image.toBitmap()
                // Pixels of a hardware bitmap can't be read, so copy it first.
                val readable = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
                of(readable.scale(WIDTH, HEIGHT))
            }.getOrNull()
        }

        fun of(small: Bitmap): PhotoTone = PhotoTone(
            FloatArray(small.height) { y ->
                var sum = 0f
                for (x in 0 until small.width) sum += Color(small.getPixel(x, y)).luminance()
                sum / small.width
            },
        )
    }
}
