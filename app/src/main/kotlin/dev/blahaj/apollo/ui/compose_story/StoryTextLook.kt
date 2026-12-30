package dev.blahaj.apollo.ui.compose_story

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import dev.blahaj.apollo.ui.theme.PlainFamily
import dev.blahaj.apollo.ui.theme.StoryClassic
import dev.blahaj.apollo.ui.theme.StoryHeavy
import dev.blahaj.apollo.ui.theme.StoryInks
import kotlin.math.roundToInt

// Typing, the editor and the posted picture all take their text from here, so they can't drift apart.

/** No background: the words get a slight shadow instead. */
const val BACKDROP_NONE = 0
const val BACKDROP_BLACK = 1

/** The chosen colour goes behind the words. */
const val BACKDROP_COLOUR = 2
val StoryBackdropNames = listOf("None", "Black", "Colour")

/** Sizes around the words, as fractions of the story's width. */
const val TEXT_MAX_WIDTH = 0.82f
const val TEXT_PAD_X = 0.035f
const val TEXT_PAD_Y = 0.02f
const val TEXT_CORNER = 0.045f

/**
 * How wide the lines of a text may get before it is scaled, so that it wraps to the same width on the story at every
 * size. A word that no longer fits stays whole and may stick out, as long as it fitted at the normal size.
 */
fun textWrapWidth(canvasWidth: Float, scale: Double, longestWord: Int): Int {
    val widest = canvasWidth * TEXT_MAX_WIDTH
    val withPlate = canvasWidth * (TEXT_MAX_WIDTH + 2 * TEXT_PAD_X)
    val lines = withPlate / scale.toFloat() - canvasWidth * 2 * TEXT_PAD_X
    return maxOf(lines, minOf(longestWord.toFloat(), widest)).roundToInt()
}

data class TextLook(val text: Color, val plate: Color?)

fun textLook(ink: Int, backdrop: Int): TextLook {
    val colour = StoryInks.getOrElse(ink) { StoryInks.first() }.second
    return when (backdrop) {
        BACKDROP_BLACK -> TextLook(if (colour == Color.Black) Color.White else colour, Color.Black)
        BACKDROP_COLOUR -> TextLook(readableOn(colour), colour)
        else -> TextLook(colour, null)
    }
}

/** White unless it would be hard to read (under 3:1, enough for text this large). */
internal fun readableOn(background: Color): Color = if (background.luminance() <= 0.3f) Color.White else Color.Black

/** [sizePx] is in pixels of the canvas: story text ignores the phone's font size, because everyone sees the same picture. */
fun storyTextStyle(font: Int, align: Int, look: TextLook, sizePx: Float, density: Density): TextStyle {
    val size = with(density) { sizePx.toSp() }
    return TextStyle(
        fontFamily = when (font) {
            1 -> StoryHeavy
            2, 5 -> FontFamily.Serif
            3 -> FontFamily.Monospace
            4 -> PlainFamily
            else -> StoryClassic
        },
        fontWeight = when (font) {
            1 -> FontWeight.Black
            3 -> FontWeight.Bold
            4 -> FontWeight.Medium
            5 -> FontWeight.Normal
            else -> FontWeight.SemiBold
        },
        fontStyle = if (font == 2) FontStyle.Italic else FontStyle.Normal,
        fontSize = size,
        lineHeight = size * 1.16f,
        color = look.text,
        textAlign = when (align) {
            0 -> TextAlign.Start
            2 -> TextAlign.End
            else -> TextAlign.Center
        },
        shadow = if (look.plate == null) {
            val dark = look.text.luminance() > 0.05f
            Shadow(
                color = if (dark) Color.Black.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.45f),
                offset = Offset(0f, sizePx * 0.04f),
                blurRadius = sizePx * 0.2f,
            )
        } else {
            null
        },
    )
}

/** The caption of a screenshot layout, in the editor and in the posted picture. */
fun layoutCaptionStyle(ink: Color, canvasWidthPx: Float, density: Density): TextStyle =
    storyTextStyle(0, 1, TextLook(ink, ink), canvasWidthPx * LAYOUT_CAPTION_SIZE_FRACTION, density)
