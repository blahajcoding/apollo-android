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
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextPainter
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import dev.blahaj.apollo.client.MAX_STORY_VIDEO_BYTES
import dev.blahaj.apollo.client.MAX_STORY_VIDEO_SECONDS
import dev.blahaj.apollo.data.Photos
import dev.blahaj.apollo.ui.video.STORY_VIDEO_HEIGHT
import dev.blahaj.apollo.ui.video.STORY_VIDEO_WIDTH
import dev.blahaj.apollo.ui.video.StoryFrame
import dev.blahaj.apollo.ui.video.VideoClip
import dev.blahaj.apollo.ui.video.VideoExport
import dev.blahaj.apollo.ui.video.VideoInfo
import dev.blahaj.apollo.ui.video.VideoTools
import dev.blahaj.apollo.ui.theme.EmberStops
import dev.blahaj.apollo.ui.theme.LayoutBackgrounds
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class StoryMedia(val photo: ByteArray, val video: ByteArray? = null)

/** Renders a draft to a 1080x1920 JPEG using the same fractional coordinates as the editor preview. */
object StoryBakery {
    const val WIDTH = 1080
    const val HEIGHT = 1920
    const val UNREADABLE_PHOTO = "Couldn't read this photo. Add it again."
    private const val JPEG_QUALITY = 85

    /** The canvas is measured in its own pixels, whatever phone it is made on. */
    private val ONE_TO_ONE = Density(1f, 1f)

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

    /** What gets posted: one picture, or the video with everything drawn into it and a still of the result. */
    suspend fun bake(context: Context, tools: VideoTools, draft: StoryDraft): StoryMedia {
        val video = draft.video ?: return StoryMedia(bakeJpeg(context, draft))
        val overlay = withContext(Dispatchers.Default) {
            renderBitmap(context.applicationContext, draft, STORY_VIDEO_WIDTH, STORY_VIDEO_HEIGHT, layersOnly = true)
        }
        val made = try {
            tools.export(
                context,
                VideoExport(
                    clip = VideoClip(video.source, video.startMs, video.endMs),
                    info = VideoInfo(video.durationMs, video.width, video.height),
                    maxSeconds = MAX_STORY_VIDEO_SECONDS,
                    maxBytes = MAX_STORY_VIDEO_BYTES,
                    muted = video.muted,
                    frame = StoryFrame(
                        fill = draft.backgroundFit != BACKGROUND_FIT,
                        zoom = draft.backgroundZoom.toFloat(),
                        offsetX = draft.backgroundOffsetX.toFloat(),
                        offsetY = draft.backgroundOffsetY.toFloat(),
                        overlay = overlay,
                    ),
                ),
            )
        } finally {
            overlay.recycle()
        }
        return StoryMedia(made.preview, made.mp4)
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

    internal suspend fun renderBitmap(context: Context, draft: StoryDraft, width: Int = WIDTH, height: Int = HEIGHT, layersOnly: Boolean = false): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            val plan = bakePlan(draft)
            val text = TextMeasurer(createFontFamilyResolver(context), ONE_TO_ONE, LayoutDirection.Ltr)
            val w = width.toFloat()
            val h = height.toFloat()
            if (!layersOnly) when (val background = plan.background) {
                BakeBackground.Ember -> drawEmber(canvas, w, h)
                is BakeBackground.Image -> drawPhotoBackground(context, canvas, background, w, h)
                is BakeBackground.Screenshot -> drawScreenshotLayout(context, canvas, text, background, w, h)
            }
            for (item in plan.items) {
                when (item) {
                    is BakeItem.TextItem -> drawTextItem(canvas, text, item, w, h)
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
        text: TextMeasurer,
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
            val caption = text.measure(
                text = layout.caption,
                style = layoutCaptionStyle(palette.ink, w, ONE_TO_ONE),
                constraints = Constraints(maxWidth = (w * LAYOUT_CAPTION_WIDTH).roundToInt()),
            )
            canvas.save()
            canvas.translate(w * geometry.captionX - caption.size.width / 2f, h * geometry.captionY - caption.size.height / 2f)
            TextPainter.paint(ComposeCanvas(canvas), caption)
            canvas.restore()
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

    /** Laid out by the same engine and style as on screen, so faces, line breaks and emoji come out the same. */
    private fun drawTextItem(canvas: Canvas, text: TextMeasurer, item: BakeItem.TextItem, w: Float, h: Float) {
        val look = textLook(item.ink, item.backdrop)
        val style = storyTextStyle(item.font, item.align, look, layerTextSizePx(w, 1.0, item.font), ONE_TO_ONE)
        val longestWord = ceil(text.measure(item.text, style).multiParagraph.intrinsics.minIntrinsicWidth).toInt()
        val layout = text.measure(
            text = item.text,
            style = style,
            constraints = Constraints(maxWidth = textWrapWidth(w, item.scale, longestWord)),
        )
        val halfWidth = layout.size.width / 2f
        val halfHeight = layout.size.height / 2f
        canvas.save()
        canvas.translate(item.x.toFloat() * w, item.y.toFloat() * h)
        canvas.rotate(item.rotation.toFloat())
        canvas.scale(item.scale.toFloat(), item.scale.toFloat())
        look.plate?.let { plate ->
            val rect = RectF(-halfWidth - w * TEXT_PAD_X, -halfHeight - w * TEXT_PAD_Y, halfWidth + w * TEXT_PAD_X, halfHeight + w * TEXT_PAD_Y)
            canvas.drawRoundRect(rect, w * TEXT_CORNER, w * TEXT_CORNER, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = plate.toArgb() })
        }
        canvas.translate(-halfWidth, -halfHeight)
        TextPainter.paint(ComposeCanvas(canvas), layout)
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
