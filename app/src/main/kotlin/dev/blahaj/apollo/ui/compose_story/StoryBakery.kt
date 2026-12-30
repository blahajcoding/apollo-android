package dev.blahaj.apollo.ui.compose_story

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import dev.blahaj.apollo.data.Photos
import dev.blahaj.apollo.ui.theme.EmberStops
import dev.blahaj.apollo.ui.theme.LayoutBackgrounds
import dev.blahaj.apollo.ui.theme.MediaColors
import dev.blahaj.apollo.ui.theme.StoryHeavy
import dev.blahaj.apollo.ui.theme.StoryInks
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/** Renders a draft to a 1080x1920 JPEG using the same fractional coordinates as the editor preview. */
object StoryBakery {
    const val WIDTH = 1080
    const val HEIGHT = 1920
    const val UNREADABLE_PHOTO = "Couldn't read this photo. Add it again."
    private const val JPEG_QUALITY = 85

    /** Decode with [Photos] (sampled, EXIF-upright) and apply the front-camera mirror when needed. */
    suspend fun decodeDraftPhoto(
        context: Context,
        path: String,
        mirrored: Boolean = false,
        maxEdge: Int = Photos.SCREEN_EDGE,
    ): Bitmap? {
        val decoded = Photos.decode(File(path), maxEdge) ?: return null
        if (!mirrored) return decoded
        return try {
            val matrix = Matrix().apply { postScale(-1f, 1f) }
            val flipped = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (flipped !== decoded) decoded.recycle()
            flipped
        } catch (_: Exception) {
            decoded.recycle()
            null
        } catch (_: OutOfMemoryError) {
            decoded.recycle()
            null
        }
    }

    suspend fun bakeJpeg(context: Context, draft: StoryDraft): ByteArray = withContext(Dispatchers.Default) {
        renderJpeg(context.applicationContext, draft)
    }

    private suspend fun renderJpeg(context: Context, draft: StoryDraft, width: Int = WIDTH, height: Int = HEIGHT): ByteArray {
        val bitmap = renderBitmap(context, draft, width, height)
        return try {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            out.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

    private suspend fun renderBitmap(context: Context, draft: StoryDraft, width: Int = WIDTH, height: Int = HEIGHT): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            val plan = bakePlan(draft)
            val w = width.toFloat()
            val h = height.toFloat()
            when (val background = plan.background) {
                BakeBackground.Ember -> drawEmber(canvas, w, h)
                is BakeBackground.Image -> drawPhotoBackground(context, canvas, background, w, h)
                is BakeBackground.Screenshot -> drawScreenshotLayout(context, canvas, background, w, h)
            }
            for (item in plan.items) {
                when (item) {
                    is BakeItem.TextItem -> drawTextItem(canvas, item, w, h)
                    is BakeItem.PhotoItem -> drawPhotoItem(context, canvas, item, w, h)
                }
            }
        } catch (e: Throwable) {
            bitmap.recycle()
            throw e
        }
        return bitmap
    }

    fun readExifRotation(path: String): Int = try {
        val exif = android.media.ExifInterface(path)
        when (exif.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL)) {
            android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90
            android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180
            android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (_: Exception) {
        0
    }

    private suspend fun decodeRequired(
        context: Context,
        path: String,
        mirrored: Boolean,
        maxEdge: Int,
    ): Bitmap = decodeDraftPhoto(context, path, mirrored, maxEdge)
        ?: throw IllegalStateException(UNREADABLE_PHOTO)

    private fun drawEmber(canvas: Canvas, w: Float, h: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val colors = EmberStops.map { it.second.toArgb() }.toIntArray()
        val stops = EmberStops.map { it.first }.toFloatArray()
        paint.shader = LinearGradient(w * 0.25f, 0f, w * 0.75f, h, colors, stops, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
    }

    private suspend fun drawPhotoBackground(
        context: Context,
        canvas: Canvas,
        background: BakeBackground.Image,
        w: Float,
        h: Float,
    ) {
        val bitmap = decodeRequired(context, background.path, background.mirrored, Photos.UPLOAD_EDGE)
        try {
            val baseScale = if (background.fit == BACKGROUND_FIT) {
                min(w / bitmap.width, h / bitmap.height)
            } else {
                max(w / bitmap.width, h / bitmap.height)
            }
            val scale = baseScale * background.zoom.toFloat()
            val dw = bitmap.width * scale
            val dh = bitmap.height * scale
            val cx = w / 2f + background.offsetX.toFloat() * w
            val cy = h / 2f + background.offsetY.toFloat() * h
            val dst = RectF(cx - dw / 2f, cy - dh / 2f, cx + dw / 2f, cy + dh / 2f)
            canvas.drawBitmap(bitmap, null, dst, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        } finally {
            bitmap.recycle()
        }
    }

    private suspend fun drawScreenshotLayout(
        context: Context,
        canvas: Canvas,
        background: BakeBackground.Screenshot,
        w: Float,
        h: Float,
    ) {
        val layout = background.layout
        val palette = LayoutBackgrounds[layout.background.coerceIn(LayoutBackgrounds.indices)]
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, h, palette.top.toArgb(), palette.bottom.toArgb(), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        val geometry = layoutGeometry(layout.option)
        val imagePath = background.imagePath
        if (imagePath != null) {
            val bitmap = decodeRequired(context, imagePath, false, Photos.UPLOAD_EDGE)
            try {
                val rect = RectF(
                    w * (geometry.imageX - geometry.imageWFraction / 2f),
                    h * (geometry.imageY - geometry.imageHFraction / 2f),
                    w * (geometry.imageX + geometry.imageWFraction / 2f),
                    h * (geometry.imageY + geometry.imageHFraction / 2f),
                )
                drawClippedImage(canvas, bitmap, rect, geometry.rotation, w * 0.045f)
            } finally {
                bitmap.recycle()
            }
        }
        if (layout.caption.isNotBlank()) {
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.ink.toArgb()
                textSize = w * LAYOUT_CAPTION_SIZE_FRACTION
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(layout.caption, w * geometry.captionX, h * geometry.captionY, textPaint)
        }
    }

    private fun drawClippedImage(canvas: Canvas, bitmap: Bitmap, rect: RectF, rotation: Float, radius: Float) {
        canvas.save()
        if (rotation != 0f) canvas.rotate(rotation, rect.centerX(), rect.centerY())
        val path = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.clipPath(path)
        val scale = max(rect.width() / bitmap.width, rect.height() / bitmap.height)
        val dw = bitmap.width * scale
        val dh = bitmap.height * scale
        val dst = RectF(
            rect.centerX() - dw / 2f,
            rect.centerY() - dh / 2f,
            rect.centerX() + dw / 2f,
            rect.centerY() + dh / 2f,
        )
        canvas.drawBitmap(bitmap, null, dst, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        canvas.restore()
    }

    private fun drawTextItem(canvas: Canvas, item: BakeItem.TextItem, w: Float, h: Float) {
        val sizePx = layerTextSizePx(w, item.scale, item.font).coerceAtLeast(8f)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = StoryInks[item.ink.coerceIn(StoryInks.indices)].second.toArgb()
            textSize = sizePx
            typeface = typefaceFor(item.font)
        }
        val maxWidth = w * 0.82f
        val lines = wrapText(item.text, textPaint, maxWidth)
        val lineHeight = sizePx * 1.12f
        val blockWidth = lines.maxOfOrNull { textPaint.measureText(it) } ?: 0f
        val blockHeight = lineHeight * lines.size
        val cx = item.x.toFloat() * w
        val cy = item.y.toFloat() * h
        canvas.save()
        canvas.rotate(item.rotation.toFloat(), cx, cy)
        if (item.plate) {
            val plate = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textPlateColor(item.ink).toArgb() }
            val padH = sizePx * 0.42f
            val padV = sizePx * 0.24f
            val rect = RectF(
                cx - blockWidth / 2f - padH,
                cy - blockHeight / 2f - padV,
                cx + blockWidth / 2f + padH,
                cy + blockHeight / 2f + padV,
            )
            canvas.drawRoundRect(rect, sizePx * 0.58f, sizePx * 0.58f, plate)
        }
        val align = when (item.align) {
            0 -> Paint.Align.LEFT
            2 -> Paint.Align.RIGHT
            else -> Paint.Align.CENTER
        }
        textPaint.textAlign = align
        val x = when (align) {
            Paint.Align.LEFT -> cx - blockWidth / 2f
            Paint.Align.RIGHT -> cx + blockWidth / 2f
            else -> cx
        }
        var baseline = cy - blockHeight / 2f + sizePx
        for (line in lines) {
            canvas.drawText(line, x, baseline, textPaint)
            baseline += lineHeight
        }
        canvas.restore()
    }

    private suspend fun drawPhotoItem(context: Context, canvas: Canvas, item: BakeItem.PhotoItem, w: Float, h: Float) {
        val bitmap = decodeRequired(context, item.path, false, Photos.UPLOAD_EDGE)
        try {
            val targetW = w * PHOTO_LAYER_WIDTH_FRACTION * item.scale.toFloat()
            val targetH = targetW * bitmap.height / bitmap.width
            val cx = item.x.toFloat() * w
            val cy = item.y.toFloat() * h
            val rect = RectF(cx - targetW / 2f, cy - targetH / 2f, cx + targetW / 2f, cy + targetH / 2f)
            drawClippedImage(canvas, bitmap, rect, item.rotation.toFloat(), w * 0.03f)
        } finally {
            bitmap.recycle()
        }
    }

    private fun typefaceFor(font: Int): Typeface = when (font) {
        1 -> Typeface.create(Typeface.SANS_SERIF, 900, false)
        2 -> Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC)
        3 -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        4 -> Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        5 -> Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        else -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val result = ArrayList<String>()
        for (paragraph in text.split('\n')) {
            if (paragraph.isEmpty()) {
                result.add("")
                continue
            }
            var line = StringBuilder()
            for (word in paragraph.split(' ')) {
                val candidate = if (line.isEmpty()) word else "$line $word"
                if (paint.measureText(candidate) <= maxWidth || line.isEmpty()) {
                    line = StringBuilder(candidate)
                } else {
                    result.add(line.toString())
                    line = StringBuilder(word)
                }
            }
            if (line.isNotEmpty()) result.add(line.toString())
        }
        return result.ifEmpty { listOf(text) }
    }
}

/** Normalised geometry shared by the screenshot-layout preview in the editor and its bake. */
data class LayoutGeometry(
    val captionX: Float,
    val captionY: Float,
    val imageX: Float,
    val imageY: Float,
    val imageWFraction: Float,
    val imageHFraction: Float,
    val rotation: Float,
)

fun layoutGeometry(option: Int): LayoutGeometry = when (option) {
    1 -> LayoutGeometry(0.5f, 0.78f, 0.5f, 0.41f, 0.64f, 0.46f, 0f)
    2 -> LayoutGeometry(0.5f, 0.9f, 0.5f, 0.47f, 0.88f, 0.62f, 0f)
    3 -> LayoutGeometry(0.5f, 0.24f, 0.5f, 0.58f, 0.62f, 0.46f, -6f)
    else -> LayoutGeometry(0.5f, 0.24f, 0.5f, 0.6f, 0.64f, 0.46f, 0f)
}

fun layerStyleFontFamily(font: Int) = when (font) {
    1 -> StoryHeavy
    2 -> androidx.compose.ui.text.font.FontFamily.Serif
    3 -> androidx.compose.ui.text.font.FontFamily.Monospace
    4 -> dev.blahaj.apollo.ui.theme.PlainFamily
    5 -> androidx.compose.ui.text.font.FontFamily.Serif
    else -> dev.blahaj.apollo.ui.theme.StoryClassic
}

fun layerStyleWeight(font: Int) = when (font) {
    0 -> androidx.compose.ui.text.font.FontWeight.SemiBold
    1 -> androidx.compose.ui.text.font.FontWeight.Black
    2 -> androidx.compose.ui.text.font.FontWeight.SemiBold
    3 -> androidx.compose.ui.text.font.FontWeight.Bold
    4 -> androidx.compose.ui.text.font.FontWeight.Medium
    else -> androidx.compose.ui.text.font.FontWeight.Normal
}

fun layerStyleItalic(font: Int) = font == 2
