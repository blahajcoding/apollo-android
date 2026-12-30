package dev.blahaj.apollo.ui.compose_story

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import com.github.takahirom.roborazzi.captureRoboImage
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

class StoryRenderTest : ScreenshotTest() {
    private fun text(id: String, words: String, y: Double, font: Int = 0, ink: Int = 0, backdrop: Int = 0, align: Int = 1, scale: Double = 1.0, turn: Double = 0.0) =
        StoryLayer(id, LAYER_TEXT, text = words, y = y, font = font, ink = ink, backdrop = backdrop, align = align, scale = scale, rotation = turn)

    private val draft = StoryDraft(
        "d",
        layers = listOf(
            text("a", "Classic with a shadow", 0.1),
            text("b", "Heavy on black", 0.22, font = 1, ink = 4, backdrop = BACKDROP_BLACK),
            text("c", "Serif italic on blue, long enough for two lines", 0.36, font = 2, ink = 6, backdrop = BACKDROP_COLOUR, align = 0),
            text("d", "Mono", 0.5, font = 3, ink = 1, scale = 1.6),
            text("e", "Clean on yellow", 0.63, font = 4, ink = 4, backdrop = BACKDROP_COLOUR, turn = -8.0),
            text("f", "Serif to the right, also on two lines here", 0.8, font = 5, ink = 1, backdrop = BACKDROP_BLACK, align = 2),
        ),
    )

    private fun compare(draft: StoryDraft = this.draft, shot: String = "story_posted_render") {
        // Typing hides the tools, so only the story itself is on screen.
        compose.setContent { UiEnv(repo = demoRepo()) { PhotoEditorContent(EditorState(draft, typing = true)) } }
        compose.waitForIdle()
        val screen = compose.onRoot().captureToImage().asAndroidBitmap()
        val width = minOf(screen.width, screen.height * 9 / 16)
        val height = width * 16 / 9
        val posted = runBlocking { StoryBakery.renderBitmap(compose.activity, draft, width, height) }
        val shown = Bitmap.createBitmap(screen, (screen.width - width) / 2, (screen.height - height) / 2, width, height)
        File("../.crew/shots/$shot.png").outputStream().use { posted.compress(Bitmap.CompressFormat.PNG, 100, it) }
        var different = 0
        var total = 0
        for (y in height / 20 until height * 19 / 20 step 2) for (x in width / 20 until width * 19 / 20 step 2) {
            val a = shown.getPixel(x, y)
            val b = posted.getPixel(x, y)
            total++
            if ((0..16 step 8).any { abs((a shr it and 0xFF) - (b shr it and 0xFF)) > 90 }) different++
        }
        val share = different * 100f / total
        assertTrue("$share% of the posted picture differs from the editor", share < 1f)
    }

    @Test
    fun postedPictureLooksLikeTheEditor() = compare()

    @Test
    @Config(fontScale = 1.3f)
    fun postedPictureLooksLikeTheEditorWithLargePhoneText() = compare()

    private val words = "These words go over a few lines on the story"

    @Test
    fun resizedTextWrapsAgainInTheEditorAndThePost() = compare(
        StoryDraft(
            "d",
            layers = listOf(
                text("small", words, 0.12, backdrop = BACKDROP_BLACK, scale = 0.5),
                text("large", words, 0.55, backdrop = BACKDROP_COLOUR, ink = 6, scale = 2.0, align = 0),
            ),
        ),
        "story_text_resized",
    )

    @Test
    fun pinchedTextStaysInsideTheStory() {
        var scale by mutableStateOf(1.0)
        compose.setContent {
            UiEnv(repo = demoRepo()) {
                PhotoEditorContent(EditorState(StoryDraft("d", layers = listOf(text("a", words, 0.5, scale = scale))), typing = true))
            }
        }
        val root = compose.onRoot().fetchSemanticsNode().size
        val canvas = minOf(root.width, root.height * 9 / 16).toFloat()
        val lines = listOf(0.5, 1.0, 1.5, 2.0).map {
            scale = it
            compose.waitForIdle()
            val layouts = mutableListOf<TextLayoutResult>()
            val node = compose.onNodeWithText(words).fetchSemanticsNode()
            node.config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
            val shown = node.boundsInRoot
            assertTrue("at $it it is ${shown.width / canvas} of the story", shown.width <= canvas * 0.9f)
            assertEquals("centre at $it", root.width / 2f, shown.center.x, 2f)
            layouts.single().lineCount
        }
        assertEquals("larger text needs more lines: $lines", lines.sorted().distinct(), lines)
    }

    @Test
    fun wrappingFollowsTheSize() {
        assertEquals(820, textWrapWidth(1000f, 1.0, 300))
        assertEquals(1710, textWrapWidth(1000f, 0.5, 300))
        assertEquals(375, textWrapWidth(1000f, 2.0, 300))
        // A long word stays whole, but no wider than it was allowed to be at the normal size.
        assertEquals(500, textWrapWidth(1000f, 4.0, 500))
        assertEquals(820, textWrapWidth(1000f, 4.0, 2000))
    }

    @Test
    fun backgroundsStayReadable() {
        for (ink in 0..8) for (backdrop in 0..2) {
            val look = textLook(ink, backdrop)
            val plate = look.plate ?: continue
            val a = maxOf(luminance(look.text), luminance(plate)) + 0.05f
            val b = minOf(luminance(look.text), luminance(plate)) + 0.05f
            assertTrue("ink $ink on backdrop $backdrop is ${a / b}:1", a / b >= 3f)
        }
    }

    private fun luminance(color: Color) = with(androidx.compose.ui.graphics.Color(color.value)) {
        fun channel(c: Float) = if (c <= 0.04045f) c / 12.92f else Math.pow((c + 0.055) / 1.055, 2.4).toFloat()
        0.2126f * channel(red) + 0.7152f * channel(green) + 0.0722f * channel(blue)
    }

    @Test
    fun theDropButtonCyclesTheBackgrounds() {
        val text = StoryTextState("Hi", ink = 2)
        compose.setContent { UiEnv(repo = demoRepo()) { StoryTextEditor(text, emptyList(), {}, {}) } }
        listOf("None" to BACKDROP_BLACK, "Black" to BACKDROP_COLOUR, "Colour" to BACKDROP_NONE).forEach { (name, next) ->
            compose.onNodeWithContentDescription("Text background: $name. Tap to change").performClick()
            assertEquals(next, text.backdrop)
        }
    }

    @Test
    fun postingEndsInAVisibleMoment() {
        var posted by mutableStateOf(false)
        compose.setContent {
            UiEnv(repo = demoRepo()) { PhotoEditorContent(EditorState(draft.copy(isPublic = true), posting = !posted, posted = posted)) }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        posted = true
        compose.waitForIdle()
        listOf(120, 200, 700).forEachIndexed { index, step ->
            compose.mainClock.advanceTimeBy(step.toLong())
            compose.onRoot().captureRoboImage("../.crew/shots/posted_$index.png")
        }
        compose.onNodeWithText("Posted publicly").assertExists()
        compose.onNodeWithText("Post story").assertDoesNotExist()
    }
}
