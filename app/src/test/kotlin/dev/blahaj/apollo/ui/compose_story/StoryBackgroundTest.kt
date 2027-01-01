package dev.blahaj.apollo.ui.compose_story

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.captureRoboImage
import dev.blahaj.apollo.ScreenshotTest
import dev.blahaj.apollo.ui.home.UiEnv
import dev.blahaj.apollo.ui.home.demoRepo
import java.time.LocalDate
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryBackgroundTest : ScreenshotTest() {
    private fun plain(background: StoryBackground) =
        StoryDraftFactory.textDraft("d", "c", "Happy New Year!", font = 0, align = 1, ink = 0).copy(background = background.name)

    @Test
    fun onlyEmberIsLeftToApolloToDraw() {
        for (background in StoryBackground.entries) {
            assertEquals(background.name, background == StoryBackground.Ember, shouldSendTextOnly(plain(background)))
            assertEquals(BakeBackground.Plain(background), bakePlan(plain(background)).background)
        }
    }

    @Test
    fun draftsKeepItAndOlderOnesAreEmber() {
        val draft = plain(StoryBackground.Violet)
        assertEquals(draft, Json.decodeFromString<StoryDraft>(Json.encodeToString(draft)))
        assertEquals(StoryBackground.Ember, StoryBackground.named(Json.decodeFromString<StoryDraft>("""{"id":"old"}""").background))
        assertEquals(StoryBackground.Ember, StoryBackground.named("Gone"))
    }

    @Test
    fun newYearIsThereAroundTheTurnOfTheYearOnly() {
        fun offered(month: Int, day: Int) = StoryBackground.NewYear.isOffered(LocalDate.of(2027, month, day))
        assertFalse(offered(12, 26))
        assertTrue(offered(12, 27))
        assertTrue(offered(1, 10))
        assertFalse(offered(1, 11))
        assertTrue(StoryBackground.Ocean.isOffered(LocalDate.of(2027, 7, 1)))
    }

    @Test
    fun whiteTextCanBeReadOnEachAndThePostLooksLikeTheEditor() {
        var draft by mutableStateOf(StoryDraft("d"))
        compose.setContent { UiEnv(repo = demoRepo()) { PhotoEditorContent(EditorState(draft, typing = true)) } }
        for (background in StoryBackground.entries) {
            draft = StoryDraft("d", background = background.name)
            compose.waitForIdle()
            val screen = compose.onRoot().captureToImage().asAndroidBitmap()
            val width = minOf(screen.width, screen.height * 9 / 16)
            val height = width * 16 / 9
            val posted = runBlocking { StoryBakery.renderBitmap(compose.activity, draft, width, height) }
            val left = (screen.width - width) / 2
            val top = (screen.height - height) / 2
            var different = 0
            var total = 0
            for (y in height / 20 until height * 19 / 20 step 4) for (x in width / 20 until width * 19 / 20 step 4) {
                val a = screen.getPixel(left + x, top + y)
                val b = posted.getPixel(x, y)
                total++
                if ((0..16 step 8).any { abs((a shr it and 0xFF) - (b shr it and 0xFF)) > 40 }) different++
            }
            assertTrue("$background differs in $different of $total", different * 100f / total < 1f)
            val middle = Color(posted.getPixel(width / 2, height / 2)).luminance()
            assertTrue("$background is too light: $middle", 1.05f / (middle + 0.05f) >= 3f || background == StoryBackground.Ember)
        }
    }

    @Test
    fun chosenWhileTyping() {
        var background by mutableStateOf(StoryBackground.Ember)
        compose.setContent {
            UiEnv(repo = demoRepo()) {
                StoryTextEditor(StoryTextState("Happy New Year!"), emptyList(), {}, {}, background = background, onBackground = { background = it })
            }
        }
        compose.onNodeWithContentDescription("Story background").performClick()
        compose.onNodeWithContentDescription("Ocean background").performScrollTo().performClick()
        assertEquals(StoryBackground.Ocean, background)
        compose.onNodeWithContentDescription("Ocean background").assertIsSelected()
        background = StoryBackground.NewYear
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("../.crew/shots/story_bg_typing.png")
    }

    @Test
    fun chosenInTheEditorButNotBehindAPhoto() {
        var draft by mutableStateOf(plain(StoryBackground.NewYear))
        compose.setContent {
            UiEnv(repo = demoRepo()) {
                PhotoEditorContent(EditorState(draft), EditorCallbacks(onBackground = { draft = draft.copy(background = it.name) }))
            }
        }
        compose.onRoot().captureRoboImage("../.crew/shots/story_bg_editor.png")
        compose.onNodeWithContentDescription("Violet background").performScrollTo().performClick()
        assertEquals("Violet", draft.background)
        draft = draft.copy(backgroundImagePath = "none")
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Violet background").assertDoesNotExist()
    }

    @Test
    fun pictures() {
        for (background in StoryBackground.entries) {
            val posted = runBlocking { StoryBakery.renderBitmap(compose.activity, plain(background), 540, 960) }
            java.io.File("../.crew/shots/story_bg_post_$background.png").outputStream().use {
                posted.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }
}
