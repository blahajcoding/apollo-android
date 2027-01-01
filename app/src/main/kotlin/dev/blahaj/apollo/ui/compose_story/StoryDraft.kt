package dev.blahaj.apollo.ui.compose_story

import kotlinx.serialization.Serializable
import kotlin.math.abs

/** Text faces shared by the text composer and the editor; index order matches the cycle. */
val StoryFontNames = listOf("Classic", "Heavy", "Serif italic", "Mono", "Clean", "Serif")
const val STORY_TEXT_LIMIT = 280
const val STORY_TEXT_COUNTER_FROM = 240
const val STORY_CANVAS_ASPECT = 9f / 16f

@Serializable
data class StoryLayer(
    val id: String,
    val kind: String,
    val text: String? = null,
    val imagePath: String? = null,
    val x: Double = 0.5,
    val y: Double = 0.5,
    val scale: Double = 1.0,
    val rotation: Double = 0.0,
    val font: Int = 0,
    val ink: Int = 0,
    val align: Int = 1,
    val backdrop: Int = BACKDROP_NONE,
)

@Serializable
data class DraftPoll(
    val question: String,
    val options: List<String>,
    val x: Double = 0.5,
    val y: Double = 0.5,
    val scale: Double = 1.0,
    val rotation: Double = 0.0,
    val aspect: Double = 0.75,
)

@Serializable
data class DraftSong(
    val songLink: String,
    val country: String = "us",
    val trackId: String = "",
    val title: String? = null,
    val artist: String? = null,
    val appleMusicUrl: String,
)

@Serializable
data class DraftLayout(
    val background: Int = 0,
    val caption: String = "",
    val option: Int = 0,
)

/** The moving background; the draft's background image is then a still picture of it. */
@Serializable
data class DraftVideo(
    val source: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val startMs: Long = 0,
    val endMs: Long = durationMs,
    val muted: Boolean = false,
    /** The part was chosen by hand. */
    val trimmed: Boolean = false,
)

@Serializable
data class StoryDraft(
    val id: String,
    val clientId: String = id,
    val backgroundImagePath: String? = null,
    /** The name of a [StoryBackground], for a story without a photo. */
    val background: String = StoryBackground.Ember.name,
    val video: DraftVideo? = null,
    val backgroundExifRotation: Int = 0,
    val backgroundMirrored: Boolean = false,
    val backgroundZoom: Double = 1.0,
    val backgroundFit: String = BACKGROUND_FILL,
    val backgroundOffsetX: Double = 0.0,
    val backgroundOffsetY: Double = 0.0,
    val layers: List<StoryLayer> = emptyList(),
    val poll: DraftPoll? = null,
    val song: DraftSong? = null,
    val isPublic: Boolean = false,
    val layout: DraftLayout? = null,
    /** Friends to invite as collaborators once the story is up. */
    val collaborators: List<String> = emptyList(),
)

const val BACKGROUND_FILL = "fill"
const val BACKGROUND_FIT = "fit"
const val LAYER_TEXT = "TEXT"
const val LAYER_PHOTO = "PHOTO"
const val POLL_SELECTION_ID = "__poll"

object StoryDraftFactory {
    fun textDraft(
        id: String,
        clientId: String,
        text: String,
        font: Int,
        align: Int,
        ink: Int,
    ) = StoryDraft(
        id = id,
        clientId = clientId,
        layers = listOf(
            StoryLayer(
                id = "text-base",
                kind = LAYER_TEXT,
                text = text,
                x = 0.5,
                y = 0.5,
                scale = 1.0,
                rotation = 0.0,
                font = font,
                ink = ink,
                align = align,
            ),
        ),
    )
}

/** True when the text is plain Classic/white/centred on Ember with no other layers, so `text` alone is sent. */
fun shouldSendTextOnly(draft: StoryDraft): Boolean {
    if (!draft.showsBackground) return false
    // Apollo draws the text on Ember itself; any other background has to be in the picture.
    if (StoryBackground.named(draft.background) != StoryBackground.Ember) return false
    val layer = draft.layers.singleOrNull() ?: return false
    if (layer.kind != LAYER_TEXT) return false
    if (layer.font != 0 || layer.ink != 0 || layer.align != 1 || layer.backdrop != BACKDROP_NONE) return false
    if (abs(layer.x - 0.5) > 0.0001 || abs(layer.y - 0.5) > 0.0001) return false
    if (abs(layer.scale - 1.0) > 0.0001 || abs(layer.rotation) > 0.0001) return false
    return !layer.text.isNullOrBlank()
}

fun overlayText(draft: StoryDraft): String? {
    val text = draft.layers
        .filter { it.kind == LAYER_TEXT }
        .mapNotNull { it.text?.trim()?.takeIf { value -> value.isNotEmpty() } }
        .joinToString("\n")
    return text.ifEmpty { null }
}

// ---------------------------------------------------------------- canvas coordinate mapping

/**
 * All editor layers and stickers are stored as fractions of the canvas plus a scale and a
 * rotation in degrees. Preview and bake both call these functions with their own canvas size,
 * so what the user sees is what gets rendered at 1080x1920.
 */
data class CanvasPoint(val x: Float, val y: Float)

fun layerCenterPx(x: Double, y: Double, canvasWidth: Float, canvasHeight: Float): CanvasPoint =
    CanvasPoint((x * canvasWidth).toFloat(), (y * canvasHeight).toFloat())

fun layerTranslationPx(
    x: Double,
    y: Double,
    layerWidth: Float,
    layerHeight: Float,
    canvasWidth: Float,
    canvasHeight: Float,
): CanvasPoint {
    val center = layerCenterPx(x, y, canvasWidth, canvasHeight)
    return CanvasPoint(center.x - layerWidth / 2f, center.y - layerHeight / 2f)
}

fun fractionFromDrag(startX: Double, startY: Double, dx: Float, dy: Float, canvasWidth: Float, canvasHeight: Float): CanvasPoint =
    CanvasPoint(
        (startX + dx / canvasWidth).toFloat().coerceIn(0f, 1f),
        (startY + dy / canvasHeight).toFloat().coerceIn(0f, 1f),
    )

fun snapToCenter(value: Double, tolerance: Double = 0.018): Pair<Double, Boolean> =
    if (abs(value - 0.5) <= tolerance) 0.5 to true else value to false

/** Poll cards are 62% of the frame width, in both preview and bake. */
const val POLL_WIDTH_FRACTION = 0.62f
const val TEXT_SIZE_FRACTION = 0.08f
const val PHOTO_LAYER_WIDTH_FRACTION = 0.55f
const val LAYOUT_CAPTION_SIZE_FRACTION = 0.062f
const val LAYOUT_CAPTION_WIDTH = 0.8f

fun layerTextSizePx(canvasWidth: Float, scale: Double, font: Int): Float {
    val weightFactor = when (font) {
        1 -> 1.12f
        2 -> 1.0f
        3 -> 0.94f
        else -> 1.0f
    }
    return canvasWidth * TEXT_SIZE_FRACTION * weightFactor * scale.toFloat()
}

// ---------------------------------------------------------------- bake plan (pure, testable)

sealed interface BakeBackground {
    data class Plain(val background: StoryBackground) : BakeBackground
    data class Image(
        val path: String,
        val exifRotation: Int,
        val mirrored: Boolean,
        val zoom: Double,
        val fit: String,
        val offsetX: Double,
        val offsetY: Double,
    ) : BakeBackground
    data class Screenshot(val layout: DraftLayout, val imagePath: String?) : BakeBackground
}

sealed interface BakeItem {
    data class TextItem(
        val text: String,
        val x: Double,
        val y: Double,
        val scale: Double,
        val rotation: Double,
        val font: Int,
        val ink: Int,
        val align: Int,
        val backdrop: Int,
    ) : BakeItem
    data class PhotoItem(
        val path: String,
        val x: Double,
        val y: Double,
        val scale: Double,
        val rotation: Double,
    ) : BakeItem
}

data class BakePlan(
    val background: BakeBackground,
    val items: List<BakeItem>,
)

/** The poll is deliberately absent from [BakePlan.items]; it is sent as poll JSON, never baked. */
fun bakePlan(draft: StoryDraft): BakePlan {
    val background = when {
        draft.layout != null -> BakeBackground.Screenshot(draft.layout, draft.backgroundImagePath)
        draft.backgroundImagePath != null -> BakeBackground.Image(
            path = draft.backgroundImagePath,
            exifRotation = draft.backgroundExifRotation,
            mirrored = draft.backgroundMirrored,
            zoom = draft.backgroundZoom,
            fit = draft.backgroundFit,
            offsetX = draft.backgroundOffsetX,
            offsetY = draft.backgroundOffsetY,
        )
        else -> BakeBackground.Plain(StoryBackground.named(draft.background))
    }
    val items = draft.layers.mapNotNull { layer ->
        when (layer.kind) {
            LAYER_TEXT -> layer.text?.takeIf { it.isNotBlank() }?.let { text ->
                BakeItem.TextItem(
                    text = text,
                    x = layer.x,
                    y = layer.y,
                    scale = layer.scale,
                    rotation = layer.rotation,
                    font = layer.font,
                    ink = layer.ink,
                    align = layer.align,
                    backdrop = layer.backdrop,
                )
            }
            LAYER_PHOTO -> layer.imagePath?.let { path ->
                BakeItem.PhotoItem(
                    path = path,
                    x = layer.x,
                    y = layer.y,
                    scale = layer.scale,
                    rotation = layer.rotation,
                )
            }
            else -> null
        }
    }.sortedBy { layerSortKey(draft, it) }
    return BakePlan(background, items)
}

private fun layerSortKey(draft: StoryDraft, item: BakeItem): Int {
    val index = draft.layers.indexOfFirst { layer ->
        when (item) {
            is BakeItem.TextItem -> layer.kind == LAYER_TEXT && layer.text == item.text && layer.x == item.x && layer.y == item.y
            is BakeItem.PhotoItem -> layer.kind == LAYER_PHOTO && layer.imagePath == item.path && layer.x == item.x && layer.y == item.y
        }
    }
    return if (index < 0) Int.MAX_VALUE else index
}
